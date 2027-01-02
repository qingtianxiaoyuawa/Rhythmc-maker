package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.InternalAudioEngine;
import cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestRecords.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.entity.decoration.DisplayEntity;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.particle.DustColorTransitionParticleEffect;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3d;
import java.util.*;

public final class PlayTestClient {
    private static final MinecraftClient MC=MinecraftClient.getInstance();
    private static PlayTestClient current;
    private static InternalAudioEngine audio;
    final PlayTestRecords book;
    final PlayTest game;
    final PlayTest.Link link;
    private final UUID owner;
    private final int savedSlot;
    private long countdown,tail,tailPause,feedback,started=System.nanoTime();
    private int emitted;
    private boolean loaded,paused,wasPaused,running,startedPlayback,ending,submitted;
    private final Map<String,ChartManifest.Note> notes;
    private static PlayTest.Hit locating;
    private static String locationChart;
    private static long deadline,highlighted;
    private static boolean switched;
    private record DetailReturn(String chartId, PlayTestPanel panel) {}
    private static DetailReturn pendingDetail,returnDetail;
    private static int locationRequest;

    static void clearLocation(){
        locationRequest++;
        locating=null;mark=null;pendingDetail=null;returnDetail=null;locationChart=null;
    }

    private static DetailReturn consumeDetail(String chartId){
        var detail=returnDetail;
        returnDetail=null;
        return detail!=null && detail.chartId().equals(chartId) ? detail : null;
    }

    static net.minecraft.client.gui.screen.Screen chartMenu(String chartId){
        var detail=consumeDetail(chartId);
        return detail==null ? new ChartMenuScreen() : detail.panel();
    }

    // A fault inside a native swap-buffers overlay terminates the JVM before
    // Java can handle it. Query only this process, never load or unload the DLL.
    private static boolean recordingOverlayPresent() {
        if (Util.getOperatingSystem() != Util.OperatingSystem.WINDOWS) return false;
        try {
            return com.sun.jna.platform.win32.Kernel32.INSTANCE.GetModuleHandle("n_overlay.x64.dll") != null;
        } catch (LinkageError | RuntimeException unavailable) {
            return false;
        }
    }

    static void start(PlayTestRecords book,PlayTest.Setup setup){
        if (active() || MC.player == null || MC.getServer() == null) return;
        if (setup.auto() && recordingOverlayPresent()) {
            warnRecordingOverlay(book, setup);
            return;
        }
        startTrial(book, setup);
    }

    private static void warnRecordingOverlay(PlayTestRecords book, PlayTest.Setup setup) {
        var parent = MC.currentScreen;
        var server = MC.getServer();
        MC.setScreen(new ConfirmScreen(proceed -> {
            if (MC.getServer() != server || MC.player == null) return;
            MC.setScreen(parent);
            if (proceed) startTrial(book, setup);
        }, Text.literal("检测到录屏悬浮层"),
                Text.literal("AQ_Record 的游戏悬浮层可能导致画面刷新时崩溃。建议先保存，关闭游戏捕获和悬浮层，重启 Minecraft 后再使用 Auto Play。"),
                Text.literal("仍然开始"), Text.literal("返回")));
    }

    private static void startTrial(PlayTestRecords book,PlayTest.Setup setup){
        if(active() || MC.player==null || MC.getServer()==null)return;
        if(!RhythmcMakerClient.canEditTracks(MC)){ClientChartAccess.status("请等待当前编辑操作完成");return;}
        var currentChart=ClientChartAccess.resolveActiveChart();
        if(currentChart==null || !currentChart.id.equals(book.chart.id))return;
        var trial=new PlayTestClient(book,setup);
        if(trial.game.total()==0){ClientChartAccess.status("此范围没有可判定的音符");return;}
        // Judgements and display lookups are keyed by note ID. A corrupt
        // duplicate would make hits.size() permanently smaller than total().
        if(trial.notes.size()!=trial.game.total()){
            ClientChartAccess.status("谱面中有重复的音符编号，无法开始实机测试");
            return;
        }
        if(!Double.isFinite(trial.link.start) || !Double.isFinite(trial.game.end)){
            ClientChartAccess.status("谱面时间无效，无法开始实机测试");
            return;
        }
        current=trial;
        clearLocation();
        MC.setScreen(null);
        if(audio==null)audio=new InternalAudioEngine();
        audio.open(book.audio,trial.link.start,setup.rate(),ClientChartAccess.config().musicVolumeMultiplier,false)
                .whenComplete((ignored,error)->MC.execute(()->{
                    if(trial!=current)return;
                    if(error!=null || trial.link.start>=audio.durationSeconds())trial.stop(false,false,"音频不可用或起点超出歌曲");
                    else trial.loaded=true;
                }));
    }
    private PlayTestClient(PlayTestRecords book,PlayTest.Setup setup){
        this.book=book;
        owner=MC.player.getUuid();savedSlot=MC.player.getInventory().getSelectedSlot();
        var chart=book.chart;
        double beat=setup.origin()==1?chart.playbackStart(chart.selectedStartBeat):setup.beat()-1;
        double start=setup.origin()==0?0:Math.max(0,ChartTiming.prepare(chart).beatToSeconds(beat)+chart.offsetMillis/1000.0);
        if(setup.practice()!=null)start=Authoring.time(chart,Math.max(0,setup.practice().from()-setup.practice().lead()));
        link=new PlayTest.Link(setup,chart.id,start);
        game=new PlayTest(chart,link);
        notes=HashMap.newHashMap(game.total());
        game.notes.forEach(n->notes.put(n.id,n));
    }
    public static boolean active(){return current!=null;}
    public static void renderDodge(int entityId,DisplayEntityRenderState state){
        var s=current;
        if(s==null || state.displayRenderState==null)return;
        var id=s.link.dodgeDisplays.get(entityId);
        if(id==null)return;
        var note=s.notes.get(id);
        if(note!=null && note.type==3 && s.link.center!=null)applyDodgeFrame(s.game,note,state);
    }
    private static void applyDodgeFrame(PlayTest game,ChartManifest.Note note,DisplayEntityRenderState state){
        if(game.link.judged.contains(note.id)){
            state.displayRenderState=null;
            return;
        }
        // Vanilla's interpolated entity can still be approaching when the audio frame judges it.
        // Render the same rotated/scaled block the collision test sees, without moving the entity.
        var target=game.target(note,game.link.seconds);
        var base=state.displayRenderState;
        state.x=target.point().x;
        state.y=target.point().y;
        state.z=target.point().z;
        state.displayRenderState=new DisplayEntity.RenderState(
                DisplayEntity.AbstractInterpolator.constant(NoteGeometry.centeredTransform(target.rotation(),target.scale())),
                base.billboardConstraints(),base.brightnessOverride(),base.shadowRadius(),base.shadowStrength(),base.glowColorOverride());
    }
    public static boolean auto(){return active()&&current.link.setup.auto();}
    public static boolean pause(){
        if(!active())return false;
        var s=current;
        if(!s.ending && !s.paused){
            s.paused=true;s.wasPaused=true;s.link.playing=false;
            if(s.running)s.pauseAudio();
            s.running=false;s.countdown=0;
            MC.setScreen(PlayTestPanel.pause());
        }
        return true;
    }
    static void resume(){
        if(!active())return;
        MC.setScreen(null);
        current.paused=false;
        current.countdown=0;
    }
    static void leave(boolean retry){
        if(!active())return;
        if(MC.currentScreen instanceof PlayTestPanel)MC.setScreen(null);
        current.stop(retry,false,null);
    }
    public static boolean use(boolean fresh){
        if(!active())return false;
        if(fresh && MC.player!=null && MC.currentScreen==null){
            int slot=MC.player.getInventory().getSelectedSlot();
            if(slot==4||slot==8)leave(slot==4);
        }
        return true;
    }
    private static Vector3d vec(Vec3d p){return new Vector3d(p.x,p.y,p.z);}
    private static PlayTest.View view(){
        var p=MC.player;
        return new PlayTest.View(vec(p.getEyePos()),new Vector3d(p.getX(),p.getY(),p.getZ()),vec(p.getRotationVector()));
    }
    public static boolean attack(){
        if(!active())return false;
        if(!auto() && current.running && !current.ending && MC.currentScreen==null){
            current.game.click(view(),current.time());
            MC.player.swingHand(Hand.MAIN_HAND);
        }
        return true;
    }
    private void pauseAudio(){
        audio.pause();
        if(tail!=0)tailPause=System.nanoTime();
    }
    static double profileSeconds(){
        var s=current;
        return s!=null&&s.running&&s.startedPlayback&&audio.isPlaying()?audio.seconds():Double.NaN;
    }
    private double time(){
        if(!audio.isAtEnd())return Math.max(link.seconds,audio.seconds());
        if(tail==0)tail=System.nanoTime();
        return audio.durationSeconds()+(System.nanoTime()-tail)*1e-9*link.setup.rate();
    }
    static boolean tick(){
        if(!active()){locateTick();return false;}
        var s=current;
        if(s.ending)return true;
        if(MC.player==null || MC.world==null || MC.getServer()==null || !RhythmcMakerClient.isEditorDimension(MC)
                || s.link.closed || s.link.error!=null || audio.outputFailure()!=null){
            s.stop(false,false,s.link.error==null?"测试已中断":s.link.error);return true;
        }
        if(!s.link.ready && System.nanoTime()-s.started>120_000_000_000L){
            s.stop(false,false,"播放区准备超时");return true;
        }
        if(s.loaded && !s.submitted && !RhythmcMaker.isChartImporting(s.link.chart)){
            s.submitted=true;
            var server=MC.getServer();
            server.execute(()->RhythmcMaker.beginPlayTest(server,s.owner,s.link));
        }
        if(MC.currentScreen==null && s.link.ready && !s.paused && !s.running && s.countdown==0){
            if(!s.wasPaused)MC.player.getInventory().setSelectedSlot(0);
            s.countdown=System.nanoTime()+(s.rounds.isEmpty()||s.link.setup.practice()==null?1_000_000_000L:
                    Math.max(1L,Math.round(s.link.setup.practice().waitSeconds()*1e9)));
        }
        if(s.running && MC.currentScreen!=null && !(MC.currentScreen instanceof PlayTestPanel)){
            if(!s.paused){s.pauseAudio();s.link.playing=false;s.wasPaused=true;s.running=false;s.countdown=0;}
        }
        return true;
    }
    public static void frame(float tickProgress){
        if(!active() || current.ending || current.paused || MC.player==null || MC.world==null || MC.currentScreen!=null)return;
        var s=current;
        if(s.countdown==0 || !s.link.ready)return;
        long now=System.nanoTime();
        if(!s.running && now>=s.countdown){
            if(s.tailPause!=0){s.tail+=now-s.tailPause;s.tailPause=0;}
            else audio.resume();
            s.running=true;s.startedPlayback=true;s.link.playing=true;
        }
        double seconds=s.running?s.time():s.link.seconds;
        var body=view();
        var camera=body;
        int between=0;
        if(auto()){
            var player=MC.player;
            var eye=vec(player.getCameraPosVec(tickProgress));
            var v=new PlayTest.View(eye,body.feet(),body.aim());
            // Preroll is only for a fresh play. Replaying the previous second
            // here used to rewind the path and snap the view when resuming.
            double t=s.startedPlayback?seconds:seconds-(s.countdown-now)*1e-9*s.link.setup.rate();
            if(s.running&&Double.isFinite(s.lastAimTime))
                between=s.game.advanceAim(body,s.lastEye,eye,Math.max(s.link.start-1e-6,s.lastAimTime),t);
            s.lastEye=eye;s.lastAimTime=t;
            var ray=s.game.steer(v,t);
            camera=new PlayTest.View(eye,body.feet(),ray);
            float yaw=(float)Math.toDegrees(Math.atan2(-ray.x,ray.z));
            player.setYaw(player.getYaw()+net.minecraft.util.math.MathHelper.wrapDegrees(yaw-player.getYaw()));
            player.setPitch((float)-Math.toDegrees(Math.asin(Math.clamp(ray.y,-1,1))));
            player.lastYaw=player.getYaw();player.lastPitch=player.getPitch();
        }
        if(!s.running)return;
        s.link.seconds=seconds;
        if(auto() && s.game.autoClicks(camera,seconds)+between>0)MC.player.swingHand(Hand.MAIN_HAND);
        s.game.update(body,seconds,camera);
        s.emit(camera,seconds);
        var practice=s.link.setup.practice();
        boolean done=s.game.hits.size()==s.game.total()&&seconds>=s.game.end&&(practice!=null||audio.isAtEnd());
        if(practice!=null&&!s.ending){
            boolean miss=practice.retryMiss()&&s.game.miss>0;
            if(done||miss){
                if(done||s.rounds.size()+1<practice.attempts()){
                    s.rounds.add(done?s.game.acc():-1.);
                    s.streak=done&&!miss&&practice.target()>0&&s.game.acc()>=practice.target()?s.streak+1:0;
                    if(s.rounds.size()<practice.attempts()&&s.streak<practice.consecutive()){
                        s.stop(true,false,null);return;
                    }
                }
            }
        }
        if(done)s.stop(false,true,null);
    }
    private Vector3d lastEye;
    private double lastAimTime=Double.NaN;
    private final java.util.List<Double> rounds=new java.util.ArrayList<>();
    private int streak;
    private long pointerAt;
    private void emit(PlayTest.View view,double time){
        var opt=book.options;
        if(opt.pointer && System.nanoTime()>pointerAt){
            pointerAt=System.nanoTime()+50_000_000L;
            var pt=game.pointer(view,time);
            if(pt!=null)MC.world.addParticleClient(ParticleTypes.END_ROD,pt.x,pt.y,pt.z,0,0,0);
        }
        while(emitted<game.hits.size()){
            var hit=game.hits.get(emitted++);
            feedback=System.nanoTime();
            switch(game.cue(hit)){
                case NOTE -> sound(opt);
                case PRESS -> MC.player.playSound(SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON,opt.volume*.1f,1);
                case RELEASE -> MC.player.playSound(SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_OFF,opt.volume*.1f,1);
                case NONE -> {}
            }
            if(opt.particles>0 && hit.dustColor()>=0)
                particles(hit,game.particlePoint(notes.get(hit.id()),time),opt.particles);
        }
    }
    private void particles(PlayTest.Hit hit,Vector3d at,int quality){
        int count=switch(quality){case 1->5;case 2->25;default->50;};
        boolean glass=link.setup.glass();
        var item=switch(hit.type()){
            case 1 -> glass?Items.GLASS:Items.OBSERVER;
            case 2 -> glass?Items.LIGHT_BLUE_STAINED_GLASS:Items.DIAMOND_BLOCK;
            default -> glass?Items.LIGHT_GRAY_STAINED_GLASS:Items.TNT;
        };
        int color=hit.dustColor();
        var debris=new ItemStackParticleEffect(ParticleTypes.ITEM,new ItemStack(item));
        var dust=new DustColorTransitionParticleEffect(color,color,.5f);
        var rng=MC.world.random;
        for(int i=0;i<count;i++){
            MC.world.addParticleClient(debris,at.x+rng.nextGaussian()*.2,at.y+rng.nextGaussian()*.2,at.z+rng.nextGaussian()*.2,
                    rng.nextGaussian()*.1,rng.nextGaussian()*.1,rng.nextGaussian()*.1);
            if(i%4==0)MC.world.addParticleClient(dust,at.x+rng.nextGaussian()*.1,at.y+rng.nextGaussian()*.1,
                    at.z+rng.nextGaussian()*.1,0,0,0);
        }
    }
    static void sound(Options o){
        if(MC.player==null||o.volume==0)return;
        float pitch=o.sound==5?.595f:.5f;
        for(var layer:cn.qingtianxiaoyu.rhythmcmaker.Personalization.layers(o.sound))
            MC.player.playSound(layer,o.volume*.1f,pitch);
    }
    private void stop(boolean retry,boolean finished,String error){
        if(ending)return;
        ending=true;link.playing=false;audio.stop();
        var server=MC.getServer();
        if(server==null){current=null;return;}
        server.execute(()->{
            RhythmcMaker.endPlayTest(server,owner,link);
            MC.execute(()->{
                if(current!=this)return;
                current=null;
                if(MC.player==null || MC.getServer()!=server)return;
                MC.player.getInventory().setSelectedSlot(savedSlot);
                if(MC.currentScreen instanceof PlayTestPanel)MC.setScreen(null);
                if(error!=null){ClientChartAccess.status(error);return;}
                if(retry){
                    startTrial(book,link.setup);
                    if(current!=null&&link.setup.practice()!=null){current.rounds.addAll(rounds);current.streak=streak;}
                    return;
                }
                if(finished){
                    var result=book.finish(game,wasPaused,rounds);
                    var write=book.save(result);
                    if(link.setup.practice()==null||link.setup.practice().results())MC.setScreen(PlayTestPanel.result(book,result,write));
                    else write.whenComplete((v,f)->MC.execute(()->Workstation.toast(f==null?"区间成绩已保存":"成绩保存失败",Workstation.number(result.acc())+"%")));
                }
            });
        });
    }
    static void disconnect(){
        clearLocation();
        var session=current;
        current=null;
        if(session!=null){
            session.ending=true;
            session.link.playing=false;
            if(audio!=null)audio.stop();
        }
    }
    static void shutdown(){
        if(audio!=null)audio.close();
        PlayTestRecords.flush();
    }
    static boolean locate(PlayTestPanel panel,PlayTestRecords book,PlayTest.Hit hit){
        var updated=RhythmcMaker.activeChartSnapshot(MC.getServer(),book.chart.id);
        if(updated==null || updated.notes.stream().noneMatch(hit::matches)){
            ClientChartAccess.status("该音符已被修改或删除");return false;
        }
        clearLocation();
        pendingDetail=new DetailReturn(book.chart.id,panel);
        locating=hit;locationChart=book.chart.id;switched=false;
        deadline=System.nanoTime()+30_000_000_000L;
        MC.setScreen(null);
        return true;
    }
    static void locateIssue(String chartId,PlayTest.Hit hit){
        clearLocation();locating=hit;locationChart=chartId;switched=false;
        deadline=System.nanoTime()+30_000_000_000L;
        MC.setScreen(null);
    }
    private static void locateTick(){
        if(locationChart==null)return;
        if(MC.player==null || MC.getServer()==null || !locationChart.equals(RhythmcMakerClient.confirmedEditorChartId())){
            clearLocation();return;
        }
        if(locating==null)return;
        if(System.nanoTime()>deadline){clearLocation();return;}
        var state=TrackEditorClient.state;
        if(state==null || TrackEditorClient.busy())return;
        if(state.active()!=locating.track()){
            if(!switched)switched=TrackEditorClient.send(TrackEditorPackets.Action.SELECT,locating.track(),null);
            return;
        }
        var chart=RhythmcMaker.activeChartSnapshot(MC.getServer(),locationChart);
        var hit=locating;locating=null;
        var detail=pendingDetail;pendingDetail=null;
        if(chart==null)return;
        for(var n:chart.notes)if(hit.matches(n)){
            var server=MC.getServer();
            var owner=MC.player.getUuid();
            String chartId=locationChart;
            int request=locationRequest;
            server.execute(()->{
                boolean moved=RhythmcMaker.locatePlayTestNote(server,owner,chartId,hit);
                MC.execute(()->{
                    if(request!=locationRequest || server!=MC.getServer() || MC.player==null
                            || !owner.equals(MC.player.getUuid()) || !chartId.equals(RhythmcMakerClient.confirmedEditorChartId()))return;
                    if(!moved){ClientChartAccess.status("定位失败，请检查轨道和音符");return;}
                    returnDetail=detail;
                    highlighted=System.nanoTime()+4_000_000_000L;
                    mark=n;
                });
            });
            return;
        }
    }
    private static ChartManifest.Note mark;
    static void highlight(){
        if(mark==null||MC.world==null||active()||!locationChart.equals(RhythmcMakerClient.confirmedEditorChartId())||System.nanoTime()>highlighted){mark=null;return;}
        double a=System.nanoTime()*1e-8;
        MC.world.addParticleClient(ParticleTypes.END_ROD,mark.x+.5+.8*Math.cos(a),mark.y+.5+.8*Math.sin(a),mark.z+.5,0,0,0);
    }
    static void hud(DrawContext context){
        if(active() && MC.player!=null && !MC.options.hudHidden && MC.currentScreen==null)
            PlayTestHud.render(context,current.game,current.book,current.running,current.feedback);
    }
}
