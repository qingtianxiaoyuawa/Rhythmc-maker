package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteWorkspace.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.*;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import java.util.*;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.math.AffineTransformation;

public final class NoteWorkspaceRepairRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development","true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST,"true");
        var knot=new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader=knot.init(new String[0]);
        knot.addToClassPath(java.nio.file.Path.of(NoteWorkspaceRepairRegression.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
        loader.loadClass(NoteWorkspaceRepairRegression.class.getName()).getMethod("runProbe").invoke(null);
    }
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static void near(double a,double b){check(Math.abs(a-b)<1e-8,a+" != "+b);}
    static Note note(String id,double beat,HoldRole role){var n=new Note();n.id=id;n.beat=beat;n.z=-3-beat*4;n.y=65;n.type=2;n.holdGroup=1;n.holdRole=role;return n;}
    static Edit entrance(List<String> ids,double delay,boolean disabled){return new Edit(ids,0,0,0,0,0,null,null,delay,disabled);}
    static Note find(ChartManifest c,String id){return c.notes.stream().filter(n->n.id.equals(id)).findFirst().orElseThrow();}
    static ChartManifest chart(){var c=new ChartManifest();c.bpm=120;c.divisionsPerBeat=4;c.laneCount=1;c.tracks.add(new ChartManifest.Track(0));
        c.notes.add(note("head",4,HoldRole.HEAD));c.notes.add(note("mid",6,HoldRole.MEMBER));c.notes.add(note("tail",8,HoldRole.TAIL));HoldGroupModel.getInstance().reconcileGroup(c,0,1);return c;}
    public static void runProbe(){
        SharedConstants.createGameVersion();Bootstrap.initialize();
        var c=chart();var tap=new Note();tap.id="tap";tap.y=66;tap.beat=2;tap.animationDisabled=true;tap.animationDelayBeats=.25;c.notes.add(tap);
        var untouched=new Note();untouched.id="outside";untouched.animationDelayBeats=9;c.notes.add(untouched);
        var ids=List.of("head","tap");var change=NoteWorkspace.plan(c,0,Action.ENTRANCE_DELAY_TO,entrance(ids,1.25,false));
        change.apply(c);for(var n:c.notes)if(n!=untouched)near(n.animationDelayBeats,1.25);
        check(find(c,"tap").animationDisabled&&!find(c,"head").animationDisabled,"delay overwrote mixed disable flags");
        var off=NoteWorkspace.plan(c,0,Action.ENTRANCE_DISABLED_TO,entrance(ids,0,true));off.apply(c);
        for(var n:c.notes)if(n!=untouched){check(n.animationDisabled,"disabled override missed selected member");near(n.animationDelayBeats,1.25);}
        var samples=HoldFillPlanner.samples(HoldInterval.fromChart(c).getFirst(),new PlaybackScore(c,1));
        check(samples.size()>3 && samples.stream().allMatch(s->s.note().animationDisabled && s.note().animationDelayBeats==1.25),"playback fills ignored overrides");
        near(untouched.animationDelayBeats,9);NoteWorkspace.reverse(off).apply(c);check(!find(c,"head").animationDisabled&&find(c,"tap").animationDisabled,"undo lost mixed values");
        try{NoteWorkspace.plan(c,0,Action.ENTRANCE_DELAY_TO,entrance(ids,-1,false));throw new AssertionError("negative delay");}catch(IllegalArgumentException expected){}
        var state=new BlockDisplayEntityRenderState();var transform=DisplayEntity.AbstractInterpolator.constant(AffineTransformation.identity());var zero=DisplayEntity.FloatLerper.constant(0);
        var original=new DisplayEntity.RenderState(transform,DisplayEntity.BillboardMode.FIXED,-1,zero,zero,-1);state.displayRenderState=original;state.light=0;
        NoteSelectionView.applyAuthoringPose(state,1,2,3,AffineTransformation.identity(),false);
        check(state.light==LightmapTextureManager.MAX_LIGHT_COORDINATE && state.displayRenderState.brightnessOverride()==state.light&&!state.hasOutline(),"unselected preview is dark or glowing");
        NoteSelectionView.applyAuthoringPose(state,1,2,3,AffineTransformation.identity(),true);
        check(state.hasOutline()&&state.light==LightmapTextureManager.MAX_LIGHT_COORDINATE&&original.brightnessOverride()==-1,"outline changed brightness/source state");
        if(System.getProperty("os.name").startsWith("Windows"))new Native().run();
        System.out.println("Independent batch entrance To fields, Hold fill overrides, undo and editor-only full light passed");
    }
    private static final class Native {
        final ImDouble[] offsets=vals(3),factors=vals(6);double[][] bounds;int releases;boolean holdSelected=true;float left,top,axis,unit,y;boolean sliders=true;
        final ChartManifest c=chart();final NoteLaneTimeline lane=new NoteLaneTimeline();final Set<String> selected=new LinkedHashSet<>();final NoteGestureHistory history=new NoteGestureHistory();int stretchCommits,shiftCommits;
        static ImDouble[] vals(int n){var result=new ImDouble[n];Arrays.setAll(result,i->new ImDouble(0));return result;}
        void frame(){ImGui.newFrame();ImGui.setNextWindowPos(10,10);ImGui.setNextWindowSize(800,550);
            ImGui.begin("probe",ImGuiWindowFlags.NoTitleBar);try{left=ImGui.getCursorScreenPosX();top=ImGui.getCursorScreenPosY();
                if(sliders){if(bounds==null){bounds=new double[9][2];for(var b:bounds){b[0]=-2;b[1]=2;}if(holdSelected)bounds[1][0]=bounds[1][1]=0;}
                    NoteBatchSliders.draw(bounds,offsets,factors,()->{},i->{bounds=null;releases++;});
                }else{float w=ImGui.getContentRegionAvailX();axis=left+Math.min(w*.24f,240);unit=(left+w-12-axis)/16;y=top+34+5*21+10*24+12;
                    lane.draw(16,4,0,selected,true,b->{},d->shiftCommits++,this::resize);}
            }finally{ImGui.end();ImGui.render();}}
        void resize(Note n,EditorBeat beat,boolean commit){if(beat==null){lane.overlay=Map.of();return;}
            var t=Arrays.stream(NoteTransformField.values()).mapToDouble(f->f.get(n)).toArray();
            var edit=new Edit(List.of(n.id),2,n.x,0,0,0,beat,t,n.animationDelayBeats,n.animationDisabled);
            var plan=NoteWorkspace.plan(c,0,Action.LIVE_SET,edit);
            if(commit){stretchCommits++;history.add(UUID.randomUUID(),plan);plan.apply(c);lane.overlay=Map.of();lane.reset(NoteWorkspace.items(c.notes,0),EditorTrackLayout.of(c));}
            else lane.overlay=plan.after();}
        void mouse(float x,float y,boolean down){var io=ImGui.getIO();io.setMousePos(x,y);io.setMouseDown(0,down);frame();}
        void edge(double from,double to){mouse(axis+(float)from*unit,y,true);mouse(axis+(float)to*unit,y,true);mouse(axis+(float)to*unit,y,false);frame();}
        void run(){ImGui.createContext();try{var io=ImGui.getIO();io.setIniFilename(null);io.setDisplaySize(1200,820);io.setDeltaTime(1f/60f);io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());frame();frame();
            for(int i=0;i<9;i++){float sy=top+(i/3+1)*ImGui.getTextLineHeightWithSpacing()+i*ImGui.getFrameHeightWithSpacing()+6;
                int old=releases;mouse(left+30,sy,true);mouse(left+190,sy,true);mouse(left+190,sy,false);frame();check(releases-old==(i==1?0:1),"release failed on axis "+i);}
            holdSelected=false;bounds=null;frame();float sy=top+ImGui.getTextLineHeightWithSpacing()+ImGui.getFrameHeightWithSpacing()+6;
            int before=releases;mouse(left+30,sy,true);mouse(left+190,sy,true);mouse(left+190,sy,false);frame();check(releases==before+1,"enabled Y release failed");
            sliders=false;lane.reset(NoteWorkspace.items(c.notes,0),EditorTrackLayout.of(c));frame();frame();
            edge(4.02,2.52);near(find(c,"head").beat,2.5);near(find(c,"tail").beat,8);near(find(c,"mid").beat,5.25);
            edge(7.98,9.23);near(find(c,"tail").beat,9.25);near(find(c,"mid").beat,5.875);check(stretchCommits==2&&shiftCommits==0,"multiple commits per stretch");
            edge(9.23,1);near(find(c,"tail").beat,2.75);check(stretchCommits==3,"tail crossed head");
            var source=NoteWorkspace.items(c.notes,0).getFirst();near(NoteLaneTimeline.stretchTarget(source,true,100,4)==null?source.start():NoteLaneTimeline.stretchTarget(source,true,100,4).value(),2.5);
            for(int i=0;i<3;i++){var undo=history.recall(true,history.top(true),c.notes,0);undo.apply(c);history.advance(true);}
            near(find(c,"head").beat,4);near(find(c,"mid").beat,6);near(find(c,"tail").beat,8);
            lane.reset(NoteWorkspace.items(c.notes,0),EditorTrackLayout.of(c));frame();edge(6,7);check(shiftCommits==1&&stretchCommits==3,"body drag accidentally resized");
            System.out.println("Native ImGui: all relative slider releases incl. disabled Y, head/tail resize/snap/limit and whole-body drag passed");
        }finally{ImGui.destroyContext();}}
    }
}
