package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest;
import com.google.gson.Gson;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.*;
import java.time.format.DateTimeFormatter;

/** One immutable file per completed attempt. A broken record cannot overwrite the library. */
final class PlayTestRecords {
    static final Gson JSON=new Gson();
    static final class Options {
        int speed=10,skin,particles=2,indicator,bar,volume=10,sound=5,instrument,tone=5,octave,level=10;
        boolean pointer=true,sharp,basic;
        int[] lines={1,2,3,0,4};
        void validate(){
            speed=Math.clamp(speed,1,50);skin=Math.clamp(skin,0,1);particles=Math.clamp(particles,0,3);
            indicator=Math.clamp(indicator,0,2);bar=Math.clamp(bar,0,5);volume=Math.clamp(volume,0,10);
            sound=Math.clamp(sound,0,6);instrument=Math.clamp(instrument,0,7);tone=Math.clamp(tone,0,6);
            octave=Math.clamp(octave,0,2);level=Math.clamp(level,0,10);
            if(lines==null||lines.length!=5)lines=new Options().lines;
            for(int i=0;i<5;i++)lines[i]=Math.clamp(lines[i],0,4);
        }
    }
    record Result(long timestamp,String title,String difficulty,String version,PlayTest.Setup setup,
                  boolean paused,boolean best,int maxCombo,int[][] counts,List<PlayTest.Hit> issues) {
        int sum(int grade){int n=0;for(var row:counts)n+=row[grade];return n;}
        int total(){return sum(0)+sum(1)+sum(2)+sum(3);}
        double acc(){return PlayTest.acc(sum(0),sum(1)+sum(2),total());}
        String clear(){return PlayTest.clear(sum(0),sum(3),total(),acc());}
        boolean ranked(){return eligible(setup,paused)&&total()>0;}
        String mode(){return setup.auto()?"AUTO":ranked()?"手动":"练习";}
        String date(){return Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));}
    }
    static boolean eligible(PlayTest.Setup s,boolean paused){
        return !paused && !s.auto() && s.origin()==0 && !s.basic() && s.rate()==1;
    }
    final ChartManifest chart;
    final Path root,history,audio;
    final List<Result> entries=new ArrayList<>();
    String version;
    Options options=new Options();
    int skipped;
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{
        var t=new Thread(r,"Maker playtest records");t.setDaemon(true);return t;
    });
    static void flush(){
        IO.shutdown();
        try{IO.awaitTermination(10,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
    }
    PlayTestRecords(ChartManifest chart,Path root,Path audio){
        this.chart=chart;this.root=root;this.audio=audio;
        history=root.resolve(UUID.nameUUIDFromBytes((chart.id+"\n"+chart.difficulty).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
    }
    static String fingerprint(ChartManifest chart,Path scenes,Path audio) throws Exception {
        var data=JSON.toJsonTree(chart).getAsJsonObject();
        data.keySet().retainAll(Set.of("bpm","bpms","offsetMillis","laneCount","trackHeight","speedEvents","tracks",
                "noteAnimations","effects","notes","initialArena","arenaBindings","initialTime","initialWeather","initialGlowColor"));
        var notes=data.getAsJsonArray("notes");
        for(var element:notes)if(element.isJsonObject()){
            var n=element.getAsJsonObject();
            n.remove("id");n.remove("z");n.remove("time");
        }
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        digest.update(data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Set<String> refs=new TreeSet<>();
        if(chart.initialArena!=null)refs.add(chart.initialArena);
        if(chart.arenaBindings!=null)refs.addAll(chart.arenaBindings.values());
        if(scenes!=null && Files.isDirectory(scenes)){
            String effects=JSON.toJson(chart.effects);
            try(var paths=Files.newDirectoryStream(scenes,"*.rma")){
                for(var path:paths){
                    var id=path.getFileName().toString().replace(".rma","");
                    if(effects.contains(id))refs.add(id);
                }
            }
            for(var id:refs)if(id.matches("arena_[a-z0-9]{26}")){
                var file=scenes.resolve(id+".rma");
                if(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))hashFile(file,digest);
            }
        }
        if(audio!=null)hashFile(audio,digest);
        return HexFormat.of().formatHex(digest.digest());
    }
    static void hashFile(Path file,java.security.MessageDigest digest) throws IOException{
        try(var stream=new java.security.DigestInputStream(Files.newInputStream(file),digest)){
            stream.transferTo(OutputStream.nullOutputStream());
        }
    }
    CompletableFuture<PlayTestRecords> load(Path scenes){
        return CompletableFuture.supplyAsync(()->{
            try{
                version=fingerprint(chart,scenes,audio);
                var config=root.resolve("options.json");
                if(Files.isRegularFile(config))try{
                    var value=JSON.fromJson(Files.readString(config),Options.class);
                    value.validate();options=value;
                }catch(Exception ex){skipped++;}
                if(Files.isDirectory(history))try(var list=Files.newDirectoryStream(history,"*.json")){
                    for(var file:list)try{
                        var r=JSON.fromJson(Files.readString(file),Result.class);
                        if(r.version==null||r.setup==null||r.issues==null||r.counts.length!=4
                                ||Arrays.stream(r.counts).anyMatch(row->row==null||row.length!=4||Arrays.stream(row).anyMatch(v->v<0))
                                ||r.total()<1 ||r.issues.stream().anyMatch(h->h==null||h.type()<0||h.type()>3
                                ||h.result()<1||h.result()>3||h.id()==null))throw new IOException();
                        entries.add(r);
                    }catch(Exception ex){skipped++;}
                }
                entries.sort(Comparator.comparingLong(Result::timestamp).reversed());
                return this;
            }catch(Exception ex){throw new CompletionException(ex);}
        },IO);
    }
    Result best(){
        return entries.stream().filter(r->r.version.equals(version)&&r.ranked())
                .max(Comparator.comparingDouble(Result::acc).thenComparingLong(r->-r.timestamp)).orElse(null);
    }
    Result finish(PlayTest game,boolean paused){
        Result prior=best();
        boolean pb=eligible(game.link.setup,paused)&&game.total()>0&&(prior==null||game.acc()>prior.acc());
        var counts=Arrays.stream(game.counts).map(int[]::clone).toArray(int[][]::new);
        var result=new Result(System.currentTimeMillis(),chart.title,chart.difficulty,version,game.link.setup,paused,pb,
                game.maxCombo,counts,game.hits.stream().filter(h->h.result()!=0).toList());
        entries.addFirst(result);
        return result;
    }
    CompletableFuture<Void> save(Result result){
        return write(history.resolve(result.timestamp+"-"+UUID.randomUUID()+".json"),result);
    }
    CompletableFuture<Void> saveOptions(){return write(root.resolve("options.json"),JSON.fromJson(JSON.toJson(options),Options.class));}
    private static CompletableFuture<Void> write(Path file,Object snapshot){
        return CompletableFuture.runAsync(()->{
            try{
                Files.createDirectories(file.getParent());
                var tmp=Files.createTempFile(file.getParent(),"play-",".tmp");
                try{
                    Files.writeString(tmp,JSON.toJson(snapshot));
                    try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                    catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
                }finally{Files.deleteIfExists(tmp);}
            }catch(IOException ex){throw new CompletionException(ex);}
        },IO);
    }
}
