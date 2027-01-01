package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest;
import cn.qingtianxiaoyu.rhythmcmaker.client.PlayTestClient;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest.Point;
import com.google.gson.JsonObject;
import net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.math.AffineTransformation;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.List;
import static cn.qingtianxiaoyu.rhythmcmaker.client.render.EffectClipsRegression.*;

public final class CaptionJudgementRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        var test=CaptionJudgementRegression.class;
        knot.addToClassPath(Path.of(test.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(test.getName()).getMethod("probe").invoke(null);
    }
    public static void probe() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        text();
        feedback();
        dodge();
        System.out.println("CaptionJudgementRegression OK");
    }
    private static StageSelection.Pick at(JsonObject d,double local){
        return new StageSelection.Pick(0,d,local,-1,1,false);
    }
    private static void text(){
        var c=chart();
        var d=clip(c,"TEXT_DISPLAY",3);
        at(d,.5).write("initial");
        check(d.getAsJsonArray("frames").isEmpty(),"static caption");
        key(d,"text",1,"\"later\"","step");
        var first=at(d,.5);
        check(first.canInsertTextKey(),"before first key");
        first.writeAtPlayhead("between");
        check(at(d,.1).value().equals("initial")&&at(d,.9).value().equals("between"),"initial overwritten");
        at(d,1.5).writeAtPlayhead("end");
        check(at(d,1.2).value().equals("later")&&at(d,1.7).value().equals("end"),"preceding key overwritten");
        at(d,1.5-1e-9).writeAtPlayhead("revised");
        check(d.getAsJsonArray("frames").size()==3&&at(d,1.5).value().equals("revised"),"duplicate key");
        at(d,0).write("origin");
        check(p(d).get("text").getAsString().equals("origin"),"clip origin");
        var out=EffectClips.compile(c,d);
        check(out.stream().anyMatch(e->EffectClips.number(e,"beat",0)==4.5
                && p(e).has("text") && "revised".equals(p(e).get("text").getAsString())),"compiled key");
        var trim=StudioEdit.resize(c,d,4.1,5,false,0);
        var hidden=trim.get("trimKeys").deepCopy();
        var part=at(trim,.1);
        part.writeAtPlayhead("new part");
        check(part.value().equals("new part")&&at(trim,.05).value().equals("later")
                && hidden.equals(trim.get("trimKeys")),"insert after trim");
        at(trim,.2).write("whole part");
        check(part.value().equals("whole part") && at(trim,.5).value().equals("revised"),"edit current segment");
        var holo=clip(c,"HOLOGRAM",1);
        key(holo,"contents",.5,"[\"old\"]","step");
        at(holo,1).writeAtPlayhead("a\nb");
        check(at(holo,.75).value().equals("old")&&at(holo,1).value().equals("a\nb"),"multiline key");
        EffectClips.compile(c,holo);
        var rows=new EffectTrackLayoutModel(null,true);
        rows.addEvent("TEXT_DISPLAY",3,4,rows.addTrack("TEXT_DISPLAY").id);
        var group=TextCompound.create("group",6,5,List.of(d),rows.snapshot());
        var leaf=TextCompound.children(group).getFirst();
        at(leaf,1.25).writeAtPlayhead("child");
        check(at(leaf,1.25).value().equals("child") && at(leaf,1.5).value().equals("revised"),"local child keys");
        EffectClips.compile(c,group);
    }
    private static PlayTest.Hit hit(int type,int grade){
        return new PlayTest.Hit("test",type,0,0,0,0,grade,0,"");
    }
    private static ChartManifest.Note note(String id,int type,double beat,double x){
        var n=new ChartManifest.Note();
        n.id=id;n.type=type;n.beat=beat;n.x=x;n.y=type==2?65:66;
        return n;
    }
    private static PlayTest game(ChartManifest c){
        var link=new PlayTest.Link(new PlayTest.Setup(false,0,1,1,false,1,false),c.id,0);
        link.center=new Point(.5,65,-4.5);
        return new PlayTest(c,link);
    }
    private static final PlayTest.View VIEW=new PlayTest.View(
            new Vector3d(.5,65.5,0),new Vector3d(.5,64,0),new Vector3d(0,0,-1));
    private static void feedback(){
        var c=new ChartManifest();c.bpm=60;
        c.notes.addAll(List.of(note("a",2,1,0),note("b",2,2,0),note("c",2,3,3)));
        var g=game(c);
        g.update(VIEW,1);g.update(VIEW,1.01);g.update(VIEW,2.12);g.update(VIEW,3);
        check(g.hits.stream().map(g::cue).toList().equals(List.of(
                PlayTest.Cue.PRESS,PlayTest.Cue.PRESS,PlayTest.Cue.NONE)),"two ungrouped HOLDs and a miss");
        for(int t:List.of(0,1)){
            check(hit(t,PlayTest.CRIT).dustColor()==0xffa500 && hit(t,PlayTest.FAST).dustColor()==0x0000ff
                    && hit(t,PlayTest.LATE).dustColor()==0x008000,"Bukkit judgement palette");
        }
        for(int i=0;i<4;i++){
            check(hit(2,i).dustColor()==(i==PlayTest.MISS?-1:0x00ffff),"hold dust");
            check(hit(i,PlayTest.MISS).dustColor()==-1&&hit(3,i).dustColor()==-1,"silent particle exclusions");
        }
    }
    private static void dodge() throws Exception {
        var c=new ChartManifest();c.bpm=60;
        var n=note("d",3,1,2);n.scaleX=1.25;n.rotationZ=15;
        c.notes.add(n);
        var game=game(c);
        var apply=PlayTestClient.class.getDeclaredMethod("applyDodgeFrame",PlayTest.class,ChartManifest.Note.class,DisplayEntityRenderState.class);
        apply.setAccessible(true);
        var state=new BlockDisplayEntityRenderState();
        var zero=DisplayEntity.FloatLerper.constant(0);
        var initial=new DisplayEntity.RenderState(DisplayEntity.AbstractInterpolator.constant(AffineTransformation.identity()),
                DisplayEntity.BillboardMode.FIXED,-1,zero,zero,-1);
        state.displayRenderState=initial;
        for(double time:new double[]{.9,.95,.99,.999,1}){
            game.link.seconds=time;
            game.update(VIEW,time);
            state.z=-6.5;
            apply.invoke(null,game,n,state);
            if(time<1){
                check(state.displayRenderState!=null && Math.abs(state.z-(-4.5-20*(1-time)))<1e-5,"stale dodge frame");
                check(Math.abs(state.x-2.5)<1e-6 && Math.abs(state.y-65.5)<1e-6,"dodge coordinates");
            }else check(state.displayRenderState==null && game.perfect==1,"dodge disappears on judgement");
        }
        n.x=0;
        var blocked=game(c);blocked.link.seconds=1;blocked.update(VIEW,1);
        state.displayRenderState=initial;
        apply.invoke(null,blocked,n,state);
        check(state.displayRenderState!=null&&blocked.hits.isEmpty(),"collision must remain pending");
    }
}
