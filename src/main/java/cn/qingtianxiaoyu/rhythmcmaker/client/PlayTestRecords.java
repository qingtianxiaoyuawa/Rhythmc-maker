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
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    static final class Options {
        int speed=10,skin,particles=2,indicator,bar,volume=10,sound=5;
        boolean pointer=true,basic;
        int[] lines={1,2,3,0,4};
        void validate(){
            speed=Math.clamp(speed,1,50);skin=Math.clamp(skin,0,1);particles=Math.clamp(particles,0,3);
            indicator=Math.clamp(indicator,0,2);bar=Math.clamp(bar,0,5);volume=Math.clamp(volume,0,10);
            if(sound<0 || sound>5)sound=5;
            if(lines==null||lines.length!=5)lines=new Options().lines;
            for(int i=0;i<5;i++)lines[i]=Math.clamp(lines[i],0,4);
        }
    }
    record Result(long timestamp,String title,String difficulty,String version,PlayTest.Setup setup,
                  boolean paused,boolean best,int maxCombo,int[][] counts,List<PlayTest.Hit> issues,List<Double> rounds) {
        Result(long timestamp,String title,String difficulty,String version,PlayTest.Setup setup,
               boolean paused,boolean best,int maxCombo,int[][] counts,List<PlayTest.Hit> issues){
            this(timestamp,title,difficulty,version,setup,paused,best,maxCombo,counts,issues,List.of());
        }
        Result{rounds=rounds==null?List.of():List.copyOf(rounds);}
        int sum(int grade){int n=0;for(var row:counts)n+=row[grade];return n;}
        int total(){return sum(0)+sum(1)+sum(2)+sum(3);}
        double acc(){return PlayTest.acc(sum(0),sum(1)+sum(2),total());}
        String clear(){return PlayTest.clear(sum(0),sum(3),total(),acc());}
        boolean ranked(){return eligible(setup,paused)&&total()>0;}
        String mode(){return setup.practice()!=null?(setup.auto()?"区间 AUTO":"区间练习"):setup.auto()?"AUTO":ranked()?"手动":"练习";}
        String date(){return Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
                .format(DATE);}
    }
    static boolean eligible(PlayTest.Setup s,boolean paused){
        return s.practice()==null && !paused && !s.auto() && s.origin()==0 && !s.basic() && s.rate()==1;
    }
    final ChartManifest chart;
    final Path root,history,audio,optionsFile;
    final List<Result> entries=new ArrayList<>();
    String version;
    Options options=new Options();
    int skipped;
    private int noteCount, bestCombo;
    private Result personalBest;

    int noteCount(){return noteCount;}
    int bestCombo(){return bestCombo;}
    private void consider(Result score){
        if(!score.version.equals(version) || !score.ranked())return;
        bestCombo=Math.max(bestCombo,score.maxCombo);
        if(personalBest==null || score.acc()>personalBest.acc()
                || score.acc()==personalBest.acc() && score.timestamp<personalBest.timestamp)personalBest=score;
    }
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{
        var t=new Thread(r,"Maker playtest records");t.setDaemon(true);return t;
    });
    static void flush(){
        IO.shutdown();
        try{IO.awaitTermination(10,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
    }
    PlayTestRecords(ChartManifest chart,Path root,Path audio){
        this(chart,root,audio,root.resolve("options.json"));
    }
    PlayTestRecords(ChartManifest chart,Path root,Path audio,Path optionsFile){
        this.chart=chart;this.root=root;this.audio=audio;this.optionsFile=optionsFile;
        history=root.resolve(UUID.nameUUIDFromBytes((chart.id+"\n"+chart.difficulty).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
    }
    // Keep the exact historical JSON field order and exclusions, but stream the
    // projected data directly. The editor layout can itself contain a full copy
    // of the effects and must never be materialized just to discard it.
    private static final Set<String> GAME_FIELDS=Set.of("bpm","bpms","offsetMillis","laneCount","trackHeight",
            "speedEvents","tracks","noteAnimations","effects","notes","initialArena","arenaBindings",
            "initialTime","initialWeather","initialGlowColor");
    private static final Set<String> EDITOR_NOTE_FIELDS=Set.of("id","z","time");
    private static final Gson GAMEPLAY=new com.google.gson.GsonBuilder().disableHtmlEscaping()
            .addSerializationExclusionStrategy(new com.google.gson.ExclusionStrategy(){
                @Override public boolean shouldSkipField(com.google.gson.FieldAttributes field){
                    return field.getDeclaringClass()==ChartManifest.class && !GAME_FIELDS.contains(field.getName())
                            || field.getDeclaringClass()==ChartManifest.Note.class && EDITOR_NOTE_FIELDS.contains(field.getName());
                }
                @Override public boolean shouldSkipClass(Class<?> type){return false;}
            }).create();
    private static final java.util.regex.Pattern ARENA=java.util.regex.Pattern.compile("arena_[a-z0-9]{26}");

    static String fingerprint(ChartManifest chart,Path scenes,Path audio) throws Exception {
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        try(var out=new BufferedWriter(new OutputStreamWriter(
                new java.security.DigestOutputStream(OutputStream.nullOutputStream(),digest),
                java.nio.charset.StandardCharsets.UTF_8))){
            GAMEPLAY.toJson(chart,out);
        }
        if(scenes!=null && Files.isDirectory(scenes)){
            Set<String> refs=new TreeSet<>();
            if(chart.initialArena!=null)refs.add(chart.initialArena);
            if(chart.arenaBindings!=null)for(var id:chart.arenaBindings.values())if(id!=null)refs.add(id);
            if(chart.effects!=null)for(var effect:chart.effects){
                if(effect==null)continue;
                // Arena IDs are ASCII. Search one event at a time, once for all
                // referenced scenes instead of scanning the whole chart per file.
                var match=ARENA.matcher(effect.toString());
                int from=0;
                while(match.find(from)){refs.add(match.group());from=match.start()+1;}
            }
            for(var id:refs)if(ARENA.matcher(id).matches()){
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
    // Malformed local records are left on disk, but cannot break the results
    // screen or overflow a grade total. Older scores need no format conversion.
    private static boolean readable(Result r){
        if(r==null || r.version==null || r.setup==null || r.issues==null || r.counts==null || r.counts.length!=4
                || r.maxCombo<0 || !Double.isFinite(r.setup.rate()) || !Float.isFinite(r.setup.speed()))return false;
        long total=0;
        for(var row:r.counts){
            if(row==null || row.length!=4)return false;
            for(int v:row){
                if(v<0)return false;
                total+=v;
            }
        }
        if(total<1 || total>Integer.MAX_VALUE || r.maxCombo>total)return false;
        for(var h:r.issues)if(h==null || h.type()<0 || h.type()>3 || h.result()<1 || h.result()>3
                || h.id()==null || !Double.isFinite(h.beat()) || !Double.isFinite(h.x()) || !Double.isFinite(h.y()))return false;
        return true;
    }

    CompletableFuture<PlayTestRecords> load(Path scenes){
        return CompletableFuture.supplyAsync(()->{
            try{
                version=fingerprint(chart,scenes,audio);
                for(var note:chart.notes)if(note!=null && !note.visualOnly)noteCount++;
                var config=optionsFile;
                if(Files.isRegularFile(config))try(var in=Files.newBufferedReader(config)){
                    var value=JSON.fromJson(in,Options.class);
                    value.validate();options=value;
                }catch(Exception ex){skipped++;}
                if(Files.isDirectory(history))try(var list=Files.newDirectoryStream(history,"*.json")){
                    for(var file:list)try(var in=Files.newBufferedReader(file)){
                        var r=JSON.fromJson(in,Result.class);
                        if(!readable(r)){skipped++;continue;}
                        entries.add(r);
                        consider(r);
                    }catch(Exception ex){skipped++;}
                }
                entries.sort(Comparator.comparingLong(Result::timestamp).reversed());
                return this;
            }catch(Exception ex){throw new CompletionException(ex);}
        },IO);
    }
    Result best(){return personalBest;}
    Result finish(PlayTest game,boolean paused){return finish(game,paused,List.of());}
    Result finish(PlayTest game,boolean paused,List<Double> rounds){
        Result prior=best();
        boolean pb=eligible(game.link.setup,paused)&&game.total()>0&&(prior==null||game.acc()>prior.acc());
        var counts=Arrays.stream(game.counts).map(int[]::clone).toArray(int[][]::new);
        var result=new Result(System.currentTimeMillis(),chart.title,chart.difficulty,version,game.link.setup,paused,pb,
                game.maxCombo,counts,game.hits.stream().filter(h->h.result()!=0).toList(),rounds);
        entries.addFirst(result);
        consider(result);
        return result;
    }
    CompletableFuture<Void> save(Result result){
        return write(history.resolve(result.timestamp+"-"+UUID.randomUUID()+".json"),result);
    }
    CompletableFuture<Void> saveOptions(){return write(optionsFile,JSON.fromJson(JSON.toJson(options),Options.class));}
    private static CompletableFuture<Void> write(Path file,Object snapshot){
        return CompletableFuture.runAsync(()->{
            try{
                Files.createDirectories(file.getParent());
                var tmp=Files.createTempFile(file.getParent(),"play-",".tmp");
                try{
                    try(var out=Files.newBufferedWriter(tmp)){JSON.toJson(snapshot,out);}
                    try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                    catch(AtomicMoveNotSupportedException ex){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
                }finally{Files.deleteIfExists(tmp);}
            }catch(IOException ex){throw new CompletionException(ex);}
        },IO);
    }
}
