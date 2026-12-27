package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextMotion.Preset;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectGradient;
import com.google.gson.JsonObject;
import imgui.ImGui;
import imgui.ImDrawList;
import java.util.Locale;

/** Render the font atlas glyphs on a local plane so rotation and per-axis scale remain visible. */
final class MotionHint {
    private int lastFrame=-2,lastId;
    private double started;
    void hover(Preset preset,JsonObject block,JsonObject clip){
        if(!ImGui.isItemHovered())return;
        int id=ImGui.getID(preset.name()),frame=ImGui.getFrameCount();
        double now=ImGui.getTime();
        if(lastId!=id||frame>lastFrame+1){started=now;lastId=id;}
        lastFrame=frame;
        boolean loop=preset.group()==TextMotion.Group.LOOP;
        double beats=loop?block.get("period").getAsDouble():block.get("end").getAsDouble()-block.get("start").getAsDouble();
        double phase=((now-started)/Math.clamp(beats*.6,loop?1.1:1.65,3.5))%1;
        String text=EffectGradient.strip(clip.getAsJsonObject("properties").get("text").getAsString())
                .replaceAll("(?i)[&§][0-9a-fk-or]","").strip().lines().findFirst().orElse("");
        if(text.isBlank())text="RhythMC";
        if(text.codePointCount(0,text.length())>9)text=text.substring(0,text.offsetByCodePoints(0,9));
        var pose=TextMotion.preview(block,phase,text);
        int accent=InspectorPanel.tint(preset.group().ordinal());
        // Keep the list and the hovered name visible, even with a dock against the right edge.
        var io=ImGui.getIO();
        float left=ImGui.getWindowPosX(),right=left+ImGui.getWindowSizeX();
        float w=Math.min(256,Math.max(80,io.getDisplaySizeX()-50)),h=106;
        float margin=ImGui.getStyle().getWindowPaddingX()*2+12;
        float top=Math.clamp(ImGui.getItemRectMinY()-55,6,Math.max(6,io.getDisplaySizeY()-165));
        if(left>w+margin)ImGui.setNextWindowPos(left-w-margin,top);
        else if(right+w+margin<io.getDisplaySizeX())ImGui.setNextWindowPos(right+10,top);
        ImGui.beginTooltip();
        try{
            ImGui.textColored(accent,preset.label);
            ImGui.sameLine();
            String duration=String.format(Locale.ROOT,"%.3f",beats).replaceFirst("0+$","").replaceFirst("[.]$","");
            ImGui.textDisabled(loop?"每 "+duration+" 拍循环":duration+" 拍");
            float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
            ImGui.dummy(w,h+5);
            var draw=ImGui.getWindowDrawList();
            draw.addRectFilled(x,y,x+w,y+h,0xff201b18,6);
            draw.pushClipRect(x,y,x+w,y+h,true);
            try{
                for(int i=1;i<8;i++)draw.addLine(x+w*i/8,y,x+w*i/8,y+h,0x18ffffff,1);
                for(int i=1;i<4;i++)draw.addLine(x,y+h*i/4,x+w,y+h*i/4,0x18ffffff,1);
                glyphs(draw,pose,text,x+w/2,y+h/2,w,accent);
            }finally{draw.popClipRect();}
            draw.addRectFilled(x,y+h+2,x+w*(float)phase,y+h+5,accent,2);
        }finally{ImGui.endTooltip();}
    }
    private static void glyphs(ImDrawList draw,TextMotion.Preview pose,String full,float x,float y,float width,int color){
        if(pose.alpha()<=0||pose.text().equals("\u200b"))return;
        var font=ImGui.getFont();
        var measure=new imgui.ImVec2();
        ImGui.calcTextSize(measure,full);
        float unit=Math.min(1.65f,width*.63f/Math.max(measure.x,1))*ImGui.getFontSize()/font.getFontSize();
        double sx=unit*Math.clamp(pose.sx(),0,3)*Math.cos(pose.yaw()),sy=unit*Math.clamp(pose.sy(),0,3);
        double co=Math.cos(pose.roll()),si=Math.sin(pose.roll());
        x+=Math.clamp(pose.x()*44,-width*.45,width*.45);
        y-=Math.clamp(pose.y()*35,-48,48);
        float pen=-measure.x*font.getFontSize()/ImGui.getFontSize()/2;
        int tex=ImGui.getIO().getFonts().getTexID();
        int ink=(color&0xffffff)|((int)Math.round(pose.alpha()*255)<<24);
        for(int i=0;i<pose.text().length();){
            int code=pose.text().codePointAt(i);
            i+=Character.charCount(code);
            var glyph=font.findGlyph(code<=0xffff?code:'?');
            if(glyph==null)continue;
            double l=(pen+glyph.getX0())*sx,r=(pen+glyph.getX1())*sx;
            double t=(glyph.getY0()-font.getFontSize()/2)*sy,b=(glyph.getY1()-font.getFontSize()/2)*sy;
            pen+=glyph.getAdvanceX();
            if(glyph.getVisible()==0)continue;
            draw.addImageQuad(tex,(float)(x+l*co+t*si),(float)(y-l*si+t*co),
                    (float)(x+r*co+t*si),(float)(y-r*si+t*co),(float)(x+r*co+b*si),(float)(y-r*si+b*co),
                    (float)(x+l*co+b*si),(float)(y-l*si+b*co),
                    glyph.getU0(),glyph.getV0(),glyph.getU1(),glyph.getV0(),
                    glyph.getU1(),glyph.getV1(),glyph.getU0(),glyph.getV1(),ink);
        }
    }
}
