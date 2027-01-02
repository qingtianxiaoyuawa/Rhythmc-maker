package cn.qingtianxiaoyu.rhythmcmaker.client.playback;

import cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.CRC32;

/** Immutable minification pyramid. Shared by every timeline and the in-world overlay. */
public final class AudioWave {
    public static final int BANDS=24;
    private static final int STRIDE=5+BANDS, N=1024, MAX=240_000, MAGIC=0x57415632;
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{
        var t=new Thread(r,"Maker waveform");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY+1);return t;
    });
    private static volatile AudioWave active;
    private static volatile long epoch;
    private static volatile boolean failed;
    private static java.util.concurrent.Future<?> job;
    private final double secondsPerBin;
    private final byte[][] levels;
    private final int bins;
    private AudioWave(byte[] raw,double dt){
        secondsPerBin=dt;bins=raw.length/STRIDE;
        var list=new ArrayList<byte[]>();list.add(raw);
        while(raw.length>STRIDE){
            var next=new byte[((raw.length/STRIDE+1)/2)*STRIDE];
            for(int i=0;i<raw.length;i++){
                int j=i/(STRIDE*2)*STRIDE+i%STRIDE;
                if((next[j]&255)<(raw[i]&255))next[j]=raw[i];
            }
            list.add(next);raw=next;
        }
        levels=list.toArray(byte[][]::new);
    }
    public static AudioWave active(){return active;}
    public static boolean failed(){return failed;}
    static synchronized void reset(){
        epoch++;active=null;failed=false;
        if(job!=null)job.cancel(true);
        job=null;
    }
    static synchronized void request(InternalAudioEngine.DecodedPcm pcm){
        reset();long generation=epoch;
        job=IO.submit(()->{
            try{
                var wave=cache(pcm.bytes(),pcm.channels(),(int)pcm.sampleRate());
                synchronized(AudioWave.class){if(epoch==generation)active=wave;}
            }catch(CancellationException ignored) {
            }catch(Exception ex){
                synchronized(AudioWave.class){if(epoch==generation)failed=true;}
                org.slf4j.LoggerFactory.getLogger("Maker/Waveform").warn("Waveform unavailable: {}",ex.getClass().getSimpleName());
            }
        });
    }
    private static AudioWave cache(byte[] pcm,int channels,int hz)throws Exception{
        var digest=MessageDigest.getInstance("SHA-256");
        digest.update((channels+"-"+hz+"-").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String key=HexFormat.of().formatHex(digest.digest(pcm));
        Path dir=MakerPaths.root().resolve("waveforms");
        Path file=dir.resolve(key+".wavemap");
        int frames=pcm.length/2/channels,step=step(frames), count=Math.ceilDiv(frames,step);
        if(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&Files.size(file)==12L+count*STRIDE){
            try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
                if(in.readInt()==MAGIC){
                    long crc=in.readLong();var data=new byte[count*STRIDE];in.readFully(data);
                    var check=new CRC32();check.update(data);
                    if(check.getValue()==crc)return new AudioWave(data,step/(double)hz);
                }
            }catch(IOException ignored){}
        }
        var result=build(pcm,channels,hz);
        if(Thread.interrupted())throw new CancellationException();
        try{
            Files.createDirectories(dir);
            if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))return result;
            Path part=Files.createTempFile(dir,"wave-",".part");
            try{
                var check=new CRC32();check.update(result.levels[0]);
                try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(part)))){
                    out.writeInt(MAGIC);out.writeLong(check.getValue());out.write(result.levels[0]);
                }
                Files.move(part,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                try(var entries=Files.list(dir)){
                    var maps=entries.filter(f->f.getFileName().toString().matches("[a-f0-9]{64}[.]wavemap")&&Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS))
                            .sorted(Comparator.comparingLong(f->f.toFile().lastModified())).toList();
                    for(int i=0;i<maps.size()-64;i++)Files.deleteIfExists(maps.get(i));
                }
            }finally{Files.deleteIfExists(part);}
        }catch(IOException ignored){/* Disk cache is optional. */}
        return result;
    }
    private static int step(int frames){return Math.max(256,Math.ceilDiv(frames,MAX));}
    public static AudioWave build(byte[] pcm,int channels,int hz){
        if(channels<1||hz<=0||pcm.length<channels*2)throw new IllegalArgumentException("PCM");
        int frames=pcm.length/2/channels,step=step(frames),count=Math.ceilDiv(frames,step);
        var data=new byte[count*STRIDE];
        double[] re=new double[N],im=new double[N],hann=new double[N],cos=new double[N/2],sin=new double[N/2];
        int[] band=new int[N/2],group=new int[N/2];
        for(int i=0;i<N;i++){
            hann[i]=.5-.5*Math.cos(2*Math.PI*i/(N-1));
            if(i>=N/2)continue;
            cos[i]=Math.cos(2*Math.PI*i/N);sin[i]=-Math.sin(2*Math.PI*i/N);
            double f=i*(double)hz/N;
            band[i]=5+Math.clamp((int)(Math.log(Math.max(f,40)/40)*BANDS/Math.log(500)),0,BANDS-1);
            group[i]=f<250?1:f<2400?2:3;
        }
        double[] powers=new double[STRIDE],last=new double[STRIDE];double avg=0;
        for(int k=0;k<count;k++){
            if((k&127)==0&&Thread.currentThread().isInterrupted())throw new CancellationException();
            int off=k*STRIDE,start=k*step,end=Math.min(start+step,frames);
            int peak=0,strong=0;
            for(int f=start*channels;f<end*channels;f++){
                int v=Math.abs((short)((pcm[f*2]&255)|(pcm[2*f+1]<<8)));
                if(v>peak){peak=v;strong=f%channels;}
            }
            data[off]=(byte)Math.min(255,Math.round(Math.sqrt(peak/32768.)*255));
            for(int j=0;j<N;j++){
                int f=start+step/2+j-N/2;
                int p=(f*channels+strong)*2;
                re[Integer.reverse(j)>>>22]=f<0||f>=frames?0:((short)((pcm[p]&255)|(pcm[p+1]<<8)))*hann[j]/8388608.;
            }
            Arrays.fill(im,0);Arrays.fill(powers,0);
            for(int n=2;n<=N;n*=2){
                int half=n/2;
                for(int i=0;i<N;i+=n)for(int j=0;j<half;j++){
                    int a=i+j,b=a+half,idx=j*(N/n);
                    double x=re[b]*cos[idx]-im[b]*sin[idx],y=im[b]*cos[idx]+re[b]*sin[idx];
                    re[b]=re[a]-x;im[b]=im[a]-y;re[a]+=x;im[a]+=y;
                }
            }
            for(int j=1;j<N/2;j++){
                double power=re[j]*re[j]+im[j]*im[j];
                powers[band[j]]+=power;powers[group[j]]+=power;
            }
            double flux=0;
            for(int b=1;b<STRIDE;b++)if(b!=4){
                double v=Math.sqrt(powers[b]);
                if(b>=5)flux+=Math.max(0,v-last[b]);
                last[b]=v;
                data[off+b]=(byte)Math.min(255,Math.round(255*(b>=5?Math.log1p(v*120)/Math.log(121):Math.sqrt(v))));
            }
            if(flux>.06&&flux>avg*2.8)data[off+4]=(byte)255;
            avg=.93*avg+.07*flux;
        }
        return new AudioWave(data,step/(double)hz);
    }
    /** channel 0 peak, 1..3 low/mid/high, 4 onset, 5..28 log spectrum. */
    public float value(double a,double b,int channel){
        if(b<0||a>=bins*secondsPerBin||channel<0||channel>=STRIDE)return 0;
        int from=Math.clamp((int)(a/secondsPerBin),0,bins-1);
        int to=Math.clamp((int)Math.ceil(b/secondsPerBin),from+1,bins);
        int level=Math.max(0,30-Integer.numberOfLeadingZeros(to-from));
        byte[] data=levels[level];int max=0;
        for(int i=from>>level;i<=((to-1)>>level);i++)max=Math.max(max,data[i*STRIDE+channel]&255);
        return max/255f;
    }
    public double nearest(double seconds,double tolerance){
        int center=(int)Math.round(seconds/secondsPerBin),limit=(int)Math.ceil(tolerance/secondsPerBin);
        for(int d=0;d<=limit;d++){
            if(center-d>=0&&center-d<bins&&levels[0][(center-d)*STRIDE+4]!=0)return (center-d)*secondsPerBin;
            if(center+d>=0&&center+d<bins&&levels[0][(center+d)*STRIDE+4]!=0)return (center+d)*secondsPerBin;
        }
        return seconds;
    }
}
