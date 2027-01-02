package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig;
import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.*;

/** Per-world revisions. Only immutable snapshots and resolved paths enter the I/O queue. */
public final class RevisionStore {
    private static final Gson JSON=new Gson();
    private static final Pattern BLOB=Pattern.compile("[a-f0-9]{64}");
    private static final Pattern FILE=Pattern.compile("audio/[a-zA-Z0-9_-]+[.][a-zA-Z0-9]+|arenas/(?:[a-zA-Z0-9_-]+[.]rma|drafts/[a-zA-Z0-9_-]+/(?:draft[.]rma|state[.]json))");
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"Maker revisions");t.setDaemon(true);return t;});
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(RevisionStore.class);
    public record Policy(int recent,int days,long bytes){
        public static Policy of(RhythmcMakerConfig c){return new Policy(c.snapshotCount,c.snapshotDaily,1048576L*c.snapshotMiB);}
    }
    public record Entry(String key,long at,String name,boolean pinned,String source,Map<String,String> files,
                        int notes,int effects,int tracks,int marks,double bpm){
        Entry pin(boolean value){return new Entry(key,at,name,value,source,files,notes,effects,tracks,marks,bpm);}
        Set<String> blobs(){var set=new HashSet<>(files.values());set.add(source);return set;}
    }
    public record Listing(List<Entry> items,long bytes,boolean interrupted){}
    @FunctionalInterface public interface Job<T>{T run() throws IOException;}
    public static <T> CompletableFuture<T> async(Job<T> job){
        return CompletableFuture.supplyAsync(()->{
            try{return job.run();}catch(IOException e){throw new CompletionException(e);}
        },IO);
    }
    public static void drain(){async(()->null).join();}
    private final Path dir,project,blobs,index,marker;
    private final String id;
    private boolean interrupted;
    public RevisionStore(Path project){
        this.project=project.toAbsolutePath().normalize();
        id=this.project.getFileName().toString();
        if(!id.matches("[a-zA-Z0-9_-]+")||!"projects".equals(this.project.getParent().getFileName().toString()))
            throw new IllegalArgumentException("工程路径无效");
        dir=this.project.getParent().getParent().resolve(".revisions").resolve(id);
        blobs=dir.resolve("objects");index=dir.resolve("versions.json");marker=dir.resolve("editing");
    }
    private void init() throws IOException{
        for(Path p:List.of(dir.getParent(),dir,blobs)){
            if(!Files.exists(p,NOFOLLOW_LINKS))Files.createDirectory(p);
            if(!Files.isDirectory(p,NOFOLLOW_LINKS))throw new IOException("快照目录不可用");
        }
    }
    public boolean enter() throws IOException{
        init();interrupted=Files.exists(marker,NOFOLLOW_LINKS);
        if(!interrupted)Files.createFile(marker);
        return interrupted;
    }
    public void close() throws IOException{Files.deleteIfExists(marker);}
    private List<Entry> read() throws IOException{
        init();var result=new ArrayList<Entry>();
        if(!Files.exists(index,NOFOLLOW_LINKS))return result;
        if(!Files.isRegularFile(index,NOFOLLOW_LINKS)||Files.size(index)>32L*1024*1024)throw new IOException("快照索引异常");
        try{
            var keys=new HashSet<String>();
            for(var e:JSON.fromJson(Files.readString(index),Entry[].class)){
                if(!keys.add(e.key)||e.key==null||e.name==null||e.files.size()>4096
                        ||!e.files.keySet().stream().allMatch(n->FILE.matcher(n).matches())
                        ||!e.blobs().stream().allMatch(n->BLOB.matcher(n).matches()))throw new IOException("快照索引异常");
                result.add(e);
            }
            return result;
        }catch(RuntimeException ex){throw new IOException("快照索引损坏，保留原文件",ex);}
    }
    private void commit(List<Entry> entries) throws IOException{
        Path tmp=Files.createTempFile(dir,"version-",".part");
        try{
            Files.writeString(tmp,JSON.toJson(entries));
            if(Files.size(tmp)>32L*1024*1024)throw new IOException("快照索引超出限制");
            Files.move(tmp,index,ATOMIC_MOVE,REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
        var keep=new HashSet<String>();entries.forEach(e->keep.addAll(e.blobs()));
        try(var paths=Files.list(blobs)){
            for(var path:paths.toList()){
                var hash=path.getFileName().toString();
                if(!keep.contains(hash)&&BLOB.matcher(hash).matches()&&Files.isRegularFile(path,NOFOLLOW_LINKS))Files.deleteIfExists(path);
            }
        }catch(IOException ex){LOG.warn("Unused Maker revision data retained",ex);}
    }
    private long size(Entry e,Set<String> used) throws IOException{
        long n=0;
        for(String h:e.blobs())if(!used.contains(h)&&Files.isRegularFile(blobs.resolve(h),NOFOLLOW_LINKS))n+=Files.size(blobs.resolve(h));
        return n;
    }
    public Listing list() throws IOException{
        var entries=read();var used=new HashSet<String>();long bytes=0;
        for(var e:entries){bytes+=size(e,used);used.addAll(e.blobs());}
        return new Listing(List.copyOf(entries),bytes,interrupted);
    }
    private void trim(List<Entry> entries,Policy policy) throws IOException{
        var used=new HashSet<String>();long remaining=policy.bytes;
        for(var e:entries)if(e.pinned){remaining-=size(e,used);used.addAll(e.blobs());}
        Set<LocalDate> daily=new HashSet<>();int count=0;
        for(var it=entries.iterator();it.hasNext();){
            var e=it.next();if(e.pinned)continue;
            var day=Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).toLocalDate();
            boolean checkpoint=daily.size()<policy.days&&daily.add(day);
            long added=size(e,used);
            if(count>0&&((count>=policy.recent&&!checkpoint)||added>remaining)){it.remove();continue;}
            remaining-=added;used.addAll(e.blobs());count++;
        }
    }
    private static void requireFile(Path path) throws IOException{
        if(!Files.isRegularFile(path,NOFOLLOW_LINKS)||Files.size(path)==0)throw new IOException("缺少快照资源，操作已取消");
    }
    private String keepFile(Path src,boolean copy) throws IOException{
        requireFile(src);
        var hash=MakerRmcd.fileHash(src);Path target=blobs.resolve(hash);
        if(Files.isRegularFile(target,NOFOLLOW_LINKS)&&Files.size(target)==Files.size(src)
                &&hash.equals(MakerRmcd.fileHash(target)))return hash;
        Path tmp=Files.createTempFile(blobs,"object-",".part");
        try{
            if(copy)Files.copy(src,tmp,REPLACE_EXISTING,NOFOLLOW_LINKS);
            else Files.move(src,tmp,REPLACE_EXISTING);
            if(!hash.equals(MakerRmcd.fileHash(tmp)))throw new IOException("资源已变化，请重新创建快照");
            Files.move(tmp,target,ATOMIC_MOVE,REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
        return hash;
    }
    private Map<String,String> resources(String song,boolean copy) throws IOException{
        String audio="audio/"+song;
        if(!FILE.matcher(audio).matches()||!Files.isDirectory(project.resolve("audio"),NOFOLLOW_LINKS))throw new IOException("歌曲路径异常");
        var files=new TreeMap<String,String>();
        Path path=project.resolve(audio);requireFile(path);
        files.put(audio,copy?keepFile(path,true):MakerRmcd.fileHash(path));
        Path arenas=project.resolve("arenas");
        if(Files.isDirectory(arenas,NOFOLLOW_LINKS))try(var paths=Files.walk(arenas,4)){
            for(var file:paths.toList()){
                String name=project.relativize(file).toString().replace('\\','/');
                if(FILE.matcher(name).matches()){
                    if(files.size()>=4096)throw new IOException("场景文件过多");
                    files.put(name,copy?keepFile(file,true):MakerRmcd.fileHash(file));
                }
            }
        }
        return files;
    }
    public Entry capture(ChartManifest chart,String name,boolean manual,Policy policy) throws IOException{
        if(chart==null||!id.equals(chart.id)||chart.partialSnapshot||chart.sceneImportIncomplete)
            throw new IOException("当前谱面尚未完整加载");
        var entries=read();
        var files=resources(chart.audioFile,true);
        var tmp=dir.resolve("snapshot-"+UUID.randomUUID()+".part");String hash;
        try{MakerRmcd.writeNew(tmp,chart,false);hash=keepFile(tmp,false);}
        finally{Files.deleteIfExists(tmp);}
        if(!manual&&!entries.isEmpty()&&entries.getFirst().source.equals(hash)&&entries.getFirst().files.equals(files))return entries.getFirst();
        var entry=new Entry(UUID.randomUUID().toString(),System.currentTimeMillis(),name.strip().isEmpty()?"手动快照":name.strip(),
                false,hash,Map.copyOf(files),(int)chart.notes.stream().filter(n->n!=null&&!n.visualOnly).count(),
                chart.effects.size(),chart.tracks.size(),Authoring.copy(chart.authoring).marks.size(),chart.bpm);
        entries.addFirst(entry);trim(entries,policy);commit(entries);
        return entry;
    }
    public void pin(String key,boolean pin) throws IOException{
        var entries=read();
        for(int i=0;i<entries.size();i++)if(entries.get(i).key.equals(key)){
            entries.set(i,entries.get(i).pin(pin));commit(entries);return;
        }
        throw new IOException("快照已过期");
    }
    private Entry get(String key) throws IOException{
        return read().stream().filter(e->e.key.equals(key)).findFirst().orElseThrow(()->new IOException("找不到快照"));
    }
    private ChartManifest checked(Entry e) throws IOException{
        var chart=MakerRmcd.read(blobs.resolve(e.source),e.source);
        if(!id.equals(chart.id)||!e.files.containsKey("audio/"+chart.audioFile))throw new IOException("快照和当前工程不匹配");
        for(var h:new HashSet<>(e.files.values())){
            requireFile(blobs.resolve(h));
            if(!MakerRmcd.fileHash(blobs.resolve(h)).equals(h))throw new IOException("快照资源校验未通过");
        }
        return chart;
    }
    public String copy(String key) throws IOException{
        var e=get(key);var chart=checked(e);
        chart.id=UUID.randomUUID().toString();chart.title+=" · 快照副本";
        MakerRmcd.clearWorldState(chart);
        var stage=Files.createTempDirectory(project.getParent(),".restore-");
        try{
            for(var file:e.files.entrySet()){
                Path to=stage.resolve(file.getKey());Files.createDirectories(to.getParent());
                Files.copy(blobs.resolve(file.getValue()),to,NOFOLLOW_LINKS);
                if(!MakerRmcd.fileHash(to).equals(file.getValue()))throw new IOException("复制资源校验失败");
            }
            LocalProject.save(stage,chart);LocalProject.checked(stage);
            Files.move(stage,project.resolveSibling(chart.id),ATOMIC_MOVE);
        }finally{if(Files.exists(stage,NOFOLLOW_LINKS))ChartStorage.deleteTree(stage);}
        return chart.id;
    }
    /** Keep the dimension and its actual old footprint for cleanup on the next entry. */
    public void restore(String key,Policy policy) throws IOException{
        var e=get(key);var restored=checked(e);
        var current=LocalProject.checked(project);
        if(!current.id.equals(id)||!current.audioFile.equals(restored.audioFile)
                ||!resources(current.audioFile,false).equals(e.files))
            throw new IOException("歌曲或场景资源不同，请使用「恢复为副本」");
        // Read and check the target first. A small retention budget can evict the requested version.
        capture(current,"恢复前",true,policy);
        restored.dimensionId=current.dimensionId;
        restored.editorTrackBuiltLength=current.editorTrackBuiltLength;
        restored.editorTrackBuiltLaneCount=current.editorTrackBuiltLaneCount;
        restored.editorTrackBuiltDivisionsPerBeat=current.editorTrackBuiltDivisionsPerBeat;
        restored.editorTrackBuiltHeight=current.editorTrackBuiltHeight;
        restored.editorTrackStyleStamp=null;
        restored.noteDisplayRevision=current.noteDisplayRevision+1;
        restored.noteDisplayCleanupTrackLength=Math.max(current.trackLength,current.noteDisplayCleanupTrackLength);
        restored.noteDisplayCleanupLaneCount=Math.max(current.editorTrackBuiltLaneCount,current.noteDisplayCleanupLaneCount);
        restored.playbackStageInitialized=false;
        LocalProject.saveExisting(project,restored);LocalProject.checked(project);
    }
}
