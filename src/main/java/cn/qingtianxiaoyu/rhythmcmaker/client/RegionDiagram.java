package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest.Note;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionGenerator;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole;
import imgui.ImGui;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionRandom;
import java.util.List;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;

/** The panel samples the same points as the server. World collision checks stay on the server. */
final class RegionDiagram {
    private static final int GRID=0xff40332a, TEXT=0xffd6c5ad, START=0xffaaed73, END=0xffffb885;
    private static final int[] COLORS={0xffffc57c,0xffed9bf3,0xff7ce6b2,0xff8690ff};
    private List<Note> notes=List.of();
    private Settings source;
    private Bounds previous;
    private Op mode;
    private String error="";
    private RegionRandom.NoiseMap noise;
    private record Inputs(Bounds bounds,Point a,Point b,int range,int type,double interval,long excluded,
                          long seed,Noise mode,int strength,int chance,int amount,int min,int max,
                          double hold,double maxHold,boolean variable){}
    private Inputs prior;
    private String invalid;

    void noise(Settings s,Bounds bounds){
        var next=new Inputs(bounds,s.a,s.b,s.range,s.type,s.interval,s.excluded,s.seed,s.noise,s.strength,
                s.chance,s.simultaneous,s.minCount,s.maxCount,s.hold,s.maxHold,s.variableHold);
        if(!next.equals(prior)){
            prior=next;
            try{noise=RegionRandom.preview(s,bounds);}
            catch(IllegalArgumentException ex){noise=null;invalid=ex.getMessage();}
        }
        if(noise==null){ImGui.textWrapped(invalid);return;}
        int cols=noise.flags().length,rows=noise.rows().size();
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        float w=Math.max(1,ImGui.getContentRegionAvailX()),h=Math.clamp(rows*8,54,108);
        ImGui.invisibleButton("##noise",w,h);
        if(!ImGui.isItemVisible())return;
        var d=ImGui.getWindowDrawList();
        float dx=w/cols,dy=h/rows;
        for(int i=0;i<cols;i++)for(int j=0;j<rows;j++){
            float a=x+i*dx,b=y+j*dy,v=noise.scores()[i][j];
            int color=switch(noise.flags()[i][j]){
                case 2 -> 0xffcfdf64;
                case 1 -> 0xff628dd6;
                default -> ImGui.getColorU32(.07f+v*.1f,.11f+v*.22f,.17f+v*.28f,1f);
            };
            d.addRectFilled(a,b,a+dx-Math.min(1,dx*.1f),b+dy-Math.min(1,dy*.1f),color);
        }
        if(ImGui.isItemHovered()){
            int i=Math.clamp((int)((ImGui.getMousePosX()-x)/dx),0,cols-1);
            int j=Math.clamp((int)((ImGui.getMousePosY()-y)/dy),0,rows-1);
            var cell=noise.rows().get(j);
            ImGui.setTooltip(RegionComposer.beats(noise.start()+i*s.interval)+" Beat   X "+cell.x()+"   Y "+
                    (cell.y()==65?"HOLD":cell.y()-66)+"\n"+switch(noise.flags()[i][j]){
                        case 2 -> "命中，待检查撞位";case 1 -> "概率未命中";default -> "未选中";});
        }
        ImGui.textColored(TEXT,"拍点 →");ImGui.sameLine();
        ImGui.textColored(0xffcfdf64,"命中");ImGui.sameLine();
        ImGui.textColored(0xff628dd6,"未命中");ImGui.sameLine();
        ImGui.textDisabled(cols==48?"前 48 列 · 每行一个 XY":"每行一个 XY");
    }

    void show(Settings settings,Bounds box,Op op,boolean changed){
        if(box==null || box.divisions()==0)return;
        if(changed || source!=settings || !box.equals(previous) || mode!=op){
            previous=box;mode=op;source=settings;
            Settings copy=settings.copy();copy.op=op;
            try{notes=RegionGenerator.generate(copy,box,0);error="";}
            catch(IllegalArgumentException invalid){notes=List.of();error=invalid.getMessage();}
        }
        if(notes.isEmpty()){ImGui.textWrapped(error);return;}
        boolean curve=op==Op.CURVE;
        float x=ImGui.getCursorScreenPosX(), y=ImGui.getCursorScreenPosY();
        float width=Math.max(1,ImGui.getContentRegionAvailX()),height=108;
        var pen=ImGui.getWindowDrawList();
        ImGui.dummy(width,height);
        if(!ImGui.isItemVisible())return;
        pen.addRectFilled(x,y,x+width,y+height,0xff21160f,6);
        pen.addText(x+9,y+5,TEXT,curve?"正视图   X 向右   Y 向上":"横轴  拍点    纵轴  X 位置");
        if(width>320)pen.addText(x+width-85,y+5,TEXT,notes.size()+" 个音符");
        float left=x+18,right=x+width-18,top=y+30,bottom=y+height-12;
        for(int i=0;i<=4;i++){
            float u=left+(right-left)*i/4,v=top+(bottom-top)*i/4;
            pen.addLine(u,top,u,bottom,GRID);
            pen.addLine(left,v,right,v,GRID);
        }
        double xmin=box.min().x(),xmax=box.max().x(),ymin=66,ymax=box.max().y();
        for(Note n:notes){
            xmin=Math.min(xmin,n.x);xmax=Math.max(xmax,n.x);
            ymin=Math.min(ymin,n.y);ymax=Math.max(ymax,n.y);
        }
        var span=RegionGenerator.interval(settings,box);
        double length=Math.max(.000001,span.end()-span.start());
        float prevX=0,prevY=0;
        int stride=Math.ceilDiv(notes.size(),256);
        for(int i=0;i<notes.size();i++){
            if(i%stride!=0 && i!=notes.size()-1)continue;
            Note n=notes.get(i);
            double xf=(n.x-xmin)/Math.max(1,xmax-xmin);
            float cx=left+(right-left)*(float)(curve?xf:(n.beat-span.start())/length);
            float cy=bottom-(bottom-top)*(float)(curve?(n.y-ymin)/Math.max(1,ymax-ymin):xf);
            boolean valid=box.inside(n.x,n.y,-3-n.beat*box.divisions()) && n.beat<=box.limit();
            int color=valid?COLORS[n.type]:0xff5858ff;
            if(curve && i>0)pen.addLine(prevX,prevY,cx,cy,0xffaa9770,1.7f);
            if(!curve && n.holdRole==HoldRole.HEAD)
                pen.addLine(cx,cy,Math.min(right,cx+(right-left)*(float)(settings.hold/length)),cy,color,4);
            pen.addCircleFilled(cx,cy,stride>1?1.8f:3.1f,color,10);
            if(curve && (i==0 || i==notes.size()-1))pen.addCircle(cx,cy,5,i==0?START:END,14,1.8f);
            prevX=cx;prevY=cy;
        }
    }


}
