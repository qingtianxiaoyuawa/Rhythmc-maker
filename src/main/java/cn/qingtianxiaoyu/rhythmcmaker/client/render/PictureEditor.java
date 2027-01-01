package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.*;
import imgui.type.ImInt;
import imgui.type.ImString;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.*;

/** Full-window drawing workspace owned by one 2.0 editor. No live mutation of the chart. */
final class PictureEditor {
    private static final int BG = 0xff191512, WELL = 0xff201b18, PANEL = 0xff261f1c;
    private static final int TEXT = 0xfff8f2ea, MUTED = 0xffb5a898, HAIR = 0xff403733;
    static final int ACCENT = 0xffc6e37a;
    private static final int ACTIVE = 0xff3e4330, WARN = 0xff99b9ff, DANGER = 0xff8c91ff;
    private static final int[] SWATCHES = {0xf5f7ffff,0x77e6b9ff,0x64c7ffff,0xa8a0ffff,0xff8c9bff,0xffca75ff,0x15181fff};
    private static final String CLOSE = "放弃画面修改？##picture-cancel";
    private static final Kind[] TOOLS = {null,Kind.TEXT,Kind.BRUSH,Kind.LINE,Kind.RECT,Kind.OVAL,Kind.TRIANGLE,Kind.DIAMOND};
    private static final String[] KEYS = {"V","T","B","L","R","O","",""};
    private final PictureDocument doc;
    private final PictureGlyphPreview nativeGlyphs=new PictureGlyphPreview();
    void releaseTextures(){nativeGlyphs.close();}
    private final int columns, rows;
    private final Consumer<List<Item>> commit;
    private final String time;
    private final ImString text = new ImString("RhythMC", 1025);
    private final ImInt font = new ImInt(0);
    private final float[] color = {.47f,.90f,.73f,1}, thickness = {.06f}, textSize = {.5f}, turn = {0};
    private final float[] axisX = {0},axisY = {0};
    private boolean fill = true, grid = true, snap, focusText, blocking = true;
    private boolean requestDiscard, close, apply, modal, invalidText;
    private String error = "";
    private Kind tool;
    private double zoom = 1, panX, panY, scale, fit;
    private float left, top, right, bottom, midX, midY;
    private Point anchor;
    private Item startItem;
    private enum Drag { NONE, PAN, MOVE, SIZE, DRAW }
    private Drag drag = Drag.NONE;
    private final ArrayList<Point> stroke = new ArrayList<>();
    private List<Quad> preview = List.of();
    private Point last;
    private boolean space;
    private int panButton;
    private boolean textColorPicked;
    private double scaleStart;

    PictureEditor(int columns, int rows, double beat, List<Item> items, Consumer<List<Item>> commit) {
        this.columns = Math.max(1, columns); this.rows = Math.max(1, rows);
        this.commit = commit;
        doc = new PictureDocument(items);
        setColor(SWATCHES[1]);
        time = String.format(Locale.ROOT, "第 %.2f 拍", beat + 1);
    }

    private void sync() {
        var item = doc.selected();
        error = ""; invalidText = false;
        if (item == null) return;
        setColor(item.rgba());
        if (item.kind() == Kind.TEXT) {
            font.set(PictureFonts.index(item.glyphs())); text.set(item.glyphs().text());
            textSize[0] = (float)item.width();
        } else {
            thickness[0] = (float)item.width();
            if (item.kind().geometric()) fill = item.fill();
        }
        turn[0] = (float)item.turn();
        axisX[0] = (float)item.centre().x(); axisY[0] = (float)item.centre().y();
    }
    private void setColor(int rgba) {
        for (int i=0; i<4; i++) color[i] = ((rgba >>> (24-i*8)) & 255) / 255f;
    }
    private int rgba() {
        int n = 0;
        for (float value : color) n = (n << 8) | Math.clamp(Math.round(value*255),0,255);
        return n;
    }
    private boolean holdInvalidText() {
        if (!invalidText || doc.selected() == null) return false;
        focusText = true;
        return true;
    }
    private void choose(Kind next) {
        if (drag != Drag.NONE || holdInvalidText()) return;
        doc.finish(); invalidText = false; error = "";
        if (next != null) doc.select(-1);
        tool = next;
        turn[0] = 0;
        if (next == null) sync();
        if (next == Kind.TEXT) {
            if (text.get().isBlank()) text.set("RhythMC");
            setColor(SWATCHES[0]);textColorPicked=false;
        }
    }
    private void act(Runnable operation) {
        if (holdInvalidText()) return;
        try { doc.finish(); operation.run(); if(doc.selected()!=null)tool=null;sync(); }
        catch (IllegalArgumentException e) { error = e.getMessage(); }
    }
    void release(int key) { if (key == GLFW.GLFW_KEY_SPACE) space=false; }
    void key(KeyInput key) {
        int code=key.key();
        boolean ctrl=(key.modifiers() & GLFW.GLFW_MOD_CONTROL)!=0;
        boolean shift=(key.modifiers() & GLFW.GLFW_MOD_SHIFT)!=0;
        if (modal) {
            if (key.isEscape()) requestDiscard=false;
            return;
        }
        if (key.isEscape()) {
            if (drag != Drag.NONE) cancelDrag();
            else if (!ImGui.getIO().getWantTextInput() && !popup()) {
                if (invalidText && doc.selected() != null) sync();
                else requestDiscard=true;
            }
            return;
        }
        if (drag != Drag.NONE || popup()) return;
        if (ctrl && (code==GLFW.GLFW_KEY_ENTER || code==GLFW.GLFW_KEY_S)) {
            if(!holdInvalidText()) apply=true;
            return;
        }
        if (ImGui.getIO().getWantTextInput() || ImGui.isAnyItemActive()) return;
        if (holdInvalidText()) return;
        if (ctrl) {
            switch (code) {
                case GLFW.GLFW_KEY_Z -> { if (shift) act(doc::redo); else act(doc::undo); }
                case GLFW.GLFW_KEY_Y -> act(doc::redo);
                case GLFW.GLFW_KEY_D -> act(doc::duplicate);
                case GLFW.GLFW_KEY_0 -> reset();
            }
            return;
        }
        switch (code) {
            case GLFW.GLFW_KEY_SPACE -> space=true;
            case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> act(doc::delete);
            case GLFW.GLFW_KEY_V -> choose(null);
            case GLFW.GLFW_KEY_B -> choose(Kind.BRUSH);
            case GLFW.GLFW_KEY_T -> choose(Kind.TEXT);
            case GLFW.GLFW_KEY_L -> choose(Kind.LINE);
            case GLFW.GLFW_KEY_R -> choose(Kind.RECT);
            case GLFW.GLFW_KEY_O -> choose(Kind.OVAL);
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                if (doc.selected() == null) return;
                double step = shift ? .25 : .01;
                double dx = code==GLFW.GLFW_KEY_LEFT ? -step : code==GLFW.GLFW_KEY_RIGHT ? step : 0;
                double dy = code==GLFW.GLFW_KEY_DOWN ? -step : code==GLFW.GLFW_KEY_UP ? step : 0;
                act(() -> doc.update(doc.selected().move(dx,dy)));
            }
        }
    }
    private static boolean popup() { return ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopup); }
    private void reset() { zoom=1;panX=panY=0; }
    private void frameAll() {
        var b=doc.bounds();
        if (b==null) {reset();return;}
        panX=(b.left()+b.right())*.5;panY=(b.top()+b.bottom())*.5;
        zoom=Math.clamp(.82*Math.min((right-left)/Math.max(.01,b.right()-b.left()),
                (bottom-top)/Math.max(.01,b.top()-b.bottom()))/fit,.001,64);
    }
    private void zoomAt(double delta,float x,float y) {
        Point p = from(x,y,false);
        zoom = Math.clamp(zoom * Math.pow(1.16,delta),.001,64);
        scale=fit*zoom;
        panX = p.x() - (x-midX)/scale;
        panY = p.y() + (y-midY)/scale;
    }
    private static double snapped(double n) { return Math.rint(n*8)/8; }
    private Point from(float x,float y,boolean magnet) {
        double a=panX+(x-midX)/scale,b=panY-(y-midY)/scale;
        return magnet && snap ? new Point(snapped(a),snapped(b)) : new Point(a,b);
    }
    private float sx(double x) { return midX+(float)((x-panX)*scale); }
    private float sy(double y) { return midY-(float)((y-panY)*scale); }
    private void cancelDrag() {
        doc.cancel(); drag=Drag.NONE;preview=List.of();stroke.clear();last=null;sync();
    }
    private void finishDrag() {
        doc.finish();drag=Drag.NONE;preview=List.of();stroke.clear();last=null;sync();
    }

    private static boolean button(String label, float width, boolean enabled) {
        ImGui.beginDisabled(!enabled);
        boolean clicked = ImGui.button(label,Math.max(1,width),29);
        ImGui.endDisabled();
        return clicked && enabled;
    }
    private static void tip(String label) { if (ImGui.isItemHovered()) ImGui.setTooltip(label); }
    private static void section(String title) {
        ImGui.dummy(0,1);
        ImGui.textColored(MUTED,title);
    }
    private void header(float width) {
        var d=ImGui.getWindowDrawList();
        d.addRectFilled(0,0,width,53,PANEL);
        d.addLine(0,52,width,52,HAIR);
        boolean narrow=width<640;
        if (width>=370) {
            EffectLibraryTile.symbol(d,"MAKER_PICTURE",12,12,29,ACCENT);
            d.addText(48,17,TEXT,NAME);
        }
        if (width>=785) {
            d.addLine(137,16,137,36,HAIR);
            d.addText(152,17,MUTED,time);
        }
        float x = width>=785 ? 280 : width>=515 ? 144 : 8;
        if (width>=515 || width<370 && width>=305) {
            ImGui.setCursorScreenPos(x,12);
            if (button("撤销",55,doc.canUndo())) act(doc::undo);
            tip("Ctrl + Z"); ImGui.sameLine(0,5);
            if (button("重做",55,doc.canRedo())) act(doc::redo);
            tip("Ctrl + Y");
        }
        if (!narrow) {
            ImGui.sameLine(0,12);
            if (button("显示全部",86,true)) frameAll();
        }
        float done = narrow ? 83 : 108;
        ImGui.setCursorScreenPos(Math.max(6,width-done-87),12);
        if (button("取消",62,true)) requestDiscard=true;
        tip("Esc");
        ImGui.sameLine(0,8);
        ImGui.pushStyleColor(ImGuiCol.Button,ACCENT);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered,0xffdaf6a1);
        ImGui.pushStyleColor(ImGuiCol.ButtonActive,0xffb9d168);
        ImGui.pushStyleColor(ImGuiCol.Text,0xff261c10);
        if (button("完成画面",done,!doc.items().isEmpty()&&!invalidText)) apply=true;
        ImGui.popStyleColor(4);
        tip("Ctrl + Enter  ·  应用到时间轴");
    }
    private void confirm(float width, float height) {
        if (requestDiscard && !modal) {
            if (!doc.dirty() && !invalidText) {close=true;return;}
            ImGui.openPopup(CLOSE);
        }
        ImGui.setNextWindowPos(width*.5f,height*.5f,ImGuiCond.Always,.5f,.5f);
        modal=ImGui.beginPopupModal(CLOSE, ImGuiWindowFlags.AlwaysAutoResize|ImGuiWindowFlags.NoMove);
        if (!modal) {requestDiscard=false;return;}
        try {
            ImGui.text("本次画布修改尚未应用到时间轴。");
            boolean back=ImGui.button("继续绘制",127,30);
            ImGui.sameLine();
            if (ImGui.button("放弃修改",127,30)) { close=true;back=true; }
            if (back || !requestDiscard) { ImGui.closeCurrentPopup();modal=false;requestDiscard=false; }
        } finally { ImGui.endPopup(); }
    }
    boolean render(float w,float h,boolean focused) {
        ImGui.setNextWindowPos(0,0);
        ImGui.setNextWindowSize(w,h);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,0,0);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding,0);
        ImGui.pushStyleVar(ImGuiStyleVar.FramePadding,6,5);
        ImGui.pushStyleVar(ImGuiStyleVar.ItemSpacing,6,6);
        ImGui.pushStyleColor(ImGuiCol.WindowBg,BG);
        ImGui.pushStyleColor(ImGuiCol.ChildBg,PANEL);
        ImGui.pushStyleColor(ImGuiCol.Text,TEXT);
        ImGui.pushStyleColor(ImGuiCol.Button,0xff3a312c);
        ImGui.pushStyleColor(ImGuiCol.ButtonHovered,0xff51463c);
        ImGui.pushStyleColor(ImGuiCol.ButtonActive,ACTIVE);
        int flags=ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoMove|ImGuiWindowFlags.NoDocking
                |ImGuiWindowFlags.NoSavedSettings|ImGuiWindowFlags.NoScrollWithMouse|ImGuiWindowFlags.NoNav;
        ImGui.begin("##maker-picture",flags);
        try {
            float panel = Math.min(Math.max(191,w*.235f),Math.min(318,Math.max(146,w*.48f)));
            left=0;top=53;right=Math.max(1,w-panel);bottom=Math.max(top+1,h-39);
            midX=(left+right)*.5f;midY=(top+bottom)*.5f;
            fit=Math.max(.01, Math.min((right-left)*.63/columns,(bottom-top)*.58/rows));
            scale=fit*zoom;
            if(!focused) { space=false;blocking=true;if(drag!=Drag.NONE)cancelDrag(); }
            if(blocking && focused && !ImGui.isMouseDown(0)&&!ImGui.isMouseDown(2))blocking=false;
            header(w);
            stage(!blocking && focused && !popup() && !modal);
            ImGui.setCursorScreenPos(right,top);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,12,10);
            ImGui.beginChild("##canvas-options",panel,Math.max(1,h-top),false,ImGuiWindowFlags.AlwaysUseWindowPadding);
            try { inspector(); } finally { ImGui.endChild(); ImGui.popStyleVar(); }
            ImGui.getWindowDrawList().addLine(right,top,right,h,HAIR);
            footer();
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding,16,14);
            try { confirm(w,h); } finally { ImGui.popStyleVar(); }
            if (apply && !close && !modal && !invalidText && !doc.items().isEmpty() && drag==Drag.NONE) {
                try { doc.finish();commit.accept(doc.items());close=true; }
                catch (IllegalArgumentException|IllegalStateException problem) { error=problem.getMessage(); }
            }
            apply=false;
        } finally { ImGui.end(); ImGui.popStyleColor(6); ImGui.popStyleVar(4); }
        return close;
    }

    private void stage(boolean enabled) {
        var d=ImGui.getWindowDrawList();
        float x=ImGui.getMousePosX(), y=ImGui.getMousePosY();
        boolean over=enabled && x>=left && x<right && y>=top && y<bottom;
        if (over || (enabled && drag!=Drag.NONE)) input(x,y,over);
        d.pushClipRect(left,top,right,bottom,true);
        try {
            d.addRectFilled(left,top,right,bottom,WELL);
            float l=sx(-columns*.5),r=sx(columns*.5),t=sy(rows*.5),b=sy(-rows*.5);
            d.addRectFilled(l,t,r,b,0xff2b2820);
            if (grid) {
                double step=1;
                while (step*scale < 16) step*=2;
                while (step*scale > 49) step*=.5;
                var p=from(left,bottom,false);
                int nx=(int)Math.ceil((right-left)/(step*scale))+2;
                int ny=(int)Math.ceil((bottom-top)/(step*scale))+2;
                double xStart=Math.floor(p.x()/step)*step,yStart=Math.floor(p.y()/step)*step;
                for (int i=0;i<nx;i++) {
                    double value=xStart+i*step;
                    float px=sx(value);
                    d.addLine(px,top,px,bottom,Math.abs(value-Math.rint(value))<1e-7?0x194ea7af:0x0ccebfad);
                }
                for (int i=0;i<ny;i++) {
                    double value=yStart+i*step;
                    float py=sy(value);
                    d.addLine(left,py,right,py,Math.abs(value-Math.rint(value))<1e-7?0x194ea7af:0x0ccebfad);
                }
            }
            if (scale>17) {
                for (int i=1;i<columns;i++) {
                    float x1=sx(i-columns*.5);
                    d.addLine(x1,t,x1,b,0x2fd9ebad);
                }
                for (int i=1;i<rows;i++) {
                    float y1=sy(i-rows*.5);
                    d.addLine(l,y1,r,y1,0x2fd9ebad);
                }
            }
            d.addRect(l,t,r,b,0x897bd392);
            float arm=Math.min(14,Math.min(r-l,b-t)*.2f);
            for(int i=0;i<4;i++){
                float px=(i&1)==0?l:r,py=i<2?t:b;
                d.addLine(px,py,px+((i&1)==0?arm:-arm),py,ACCENT,2);
                d.addLine(px,py,px,py+(i<2?arm:-arm),ACCENT,2);
            }
            if(r-l>133 && t>top+26)d.addText(l,t-25,0xffacc6a1,"判定框  "+columns+" × "+rows);
            int flags=d.getImDrawListFlags();
            try {
                // Do not AA the shared edges of adjacent fill runs. It exposes the grid through glyphs.
                d.setImDrawListFlags(flags & ~ImDrawListFlags.AntiAliasedFill);
                for(var q:doc.quads()) primitive(d,q);
                for(var q:preview) primitive(d,q);
            } finally { d.setImDrawListFlags(flags); }
            if(doc.selected()!=null && drag!=Drag.DRAW) {
                var box=doc.selectedBounds();
                float x0=sx(box.left())-4,y0=sy(box.top())-4,x1=sx(box.right())+4,y1=sy(box.bottom())+4;
                d.addRect(x0,y0,x1,y1,0xaa151112,2,0,3);
                d.addRect(x0,y0,x1,y1,ACCENT,2,0,1.3f);
                for(int i=0;i<4;i++){
                    float px=(i&1)==0?x0:x1,py=i<2?y0:y1;
                    d.addRectFilled(px-4,py-4,px+4,py+4,BG,1);
                    d.addRect(px-4,py-4,px+4,py+4,ACCENT,1);
                }
            }
            if(over && tool!=null && drag==Drag.NONE) {
                Point p=from(x,y,true);
                float a=sx(p.x()),v=sy(p.y());
                if (tool==Kind.BRUSH) d.addCircle(a,v,Math.max(2,(float)scale*thickness[0]*.5f),0xccffffff,24,1.4f);
                else {
                    d.addLine(a-7,v,a+7,v,0xccffffff);
                    d.addLine(a,v-7,a,v+7,0xccffffff);
                }
            }
            if (doc.items().isEmpty() && drag==Drag.NONE && right-left>300 && bottom-top>180) {
                String hint = tool==null ? "在右侧选择工具开始绘制" : tool==Kind.TEXT ? "单击画布放置文字" : "拖动绘制"+tool.label;
                ImGui.calcTextSize(hintSize,hint);
                d.addText(midX-hintSize.x*.5f,midY-10,MUTED,hint);
            }
            if (!error.isEmpty()) {
                float x0=left+10,y0=bottom-44;
                ImGui.calcTextSize(hintSize,error);
                d.addRectFilled(x0,y0,Math.min(right-8,x0+hintSize.x+24),y0+34,0xfa312127,7);
                d.addText(x0+12,y0+8,WARN,error);
                if (over && y>y0) ImGui.setTooltip(error);
            }
        } finally {d.popClipRect();}
    }
    private final imgui.ImVec2 hintSize=new imgui.ImVec2();
    private void primitive(ImDrawList d,Quad q) {
        double span=(q.w()+q.h())*.5*scale;
        float x=sx(q.x()),y=sy(q.y());
        if(x+span<left || x-span>right || y+span<top || y-span>bottom)return;
        int color=Integer.reverseBytes(q.rgba());
        if (q.text()!=null) { if(!nativeGlyphs.draw(d,q,x,y,scale))glyphs(d,q,x,y,color);return; }
        double c=Math.cos(q.radians())*scale*.5,s=Math.sin(q.radians())*scale*.5;
        float ax=(float)(q.w()*c),ay=(float)(-q.w()*s),bx=(float)(-q.h()*s),by=(float)(-q.h()*c);
        d.addQuadFilled(x-ax-bx,y-ay-by,x-ax+bx,y-ay+by,x+ax+bx,y+ay+by,x+ax-bx,y+ay-by,color);
    }
    // Use the Unicode editor atlas for the native font preview. Fit each row to the Minecraft
    // width that will be stored in the draft; custom fonts already use their exact frozen planes.
    private void glyphs(ImDrawList d,Quad q,float x,float y,int color) {
        var f=ImGui.getFont();int texture=ImGui.getIO().getFonts().getTexID();
        float total=0;
        String value=q.text();
        for(int i=0;i<value.length();i++)total+=f.getCharAdvance(value.charAt(i));
        if(total<=0)return;
        float a=(float)(q.w()*scale/total),b=(float)(q.h()*scale/f.getFontSize());
        float co=(float)Math.cos(q.radians()),si=(float)Math.sin(q.radians());
        float pos=-total*.5f,base=-f.getFontSize()*.5f;
        for(int i=0;i<value.length();i++){
            var g=f.findGlyph(value.charAt(i));
            if (g==null)continue;
            if(g.getVisible()!=0){
                float l=(pos+g.getX0())*a,r=(pos+g.getX1())*a,t=(base+g.getY0())*b,v=(base+g.getY1())*b;
                float u0=g.getU0(),u1=g.getU1(),v0=g.getV0(),v1=g.getV1();
                d.addImageQuad(texture,x+l*co+t*si,y-l*si+t*co,x+r*co+t*si,y-r*si+t*co,
                        x+r*co+v*si,y-r*si+v*co,x+l*co+v*si,y-l*si+v*co,u0,v0,u1,v0,u1,v1,u0,v1,color);
            }
            pos+=g.getAdvanceX();
        }
    }

    private void footer() {
        var draw=ImGui.getWindowDrawList();
        draw.addRectFilled(left,bottom,right,bottom+39,PANEL);
        draw.addLine(left,bottom,right,bottom,HAIR);
        draw.pushClipRect(left,bottom,right,bottom+39,true);
        try {
            float width=right-left;
            if (width>=505) {
                String hint = tool==null ? "拖动移动  ·  拖角缩放" : tool==Kind.TEXT ? "单击放置  ·  V 选择" :
                        tool==Kind.BRUSH ? "拖动绘制  ·  V 选择" : "Shift 约束  ·  V 选择";
                if (width>=835) hint+="     中键平移  ·  滚轮缩放";
                draw.addText(14,bottom+11,MUTED,hint);
            }
            if(width>=282) {
                int n=doc.quads().size();
                draw.addText(Math.max(8,right-277),bottom+11,n>300?WARN:MUTED,n+" 个展示实体");
            }
        } finally {draw.popClipRect();}
        if (right-left>=165) {
            ImGui.setCursorScreenPos(right-157,bottom+5);
            if(button("−##zoom",31,true))zoomAt(-1,midX,midY);
            ImGui.sameLine(0,3);
            if(button(Math.round(zoom*100)+"%##reset",75,true))reset();
            tip("复位视图  ·  Ctrl + 0");
            ImGui.sameLine(0,3);
            if(button("+##zoom",31,true))zoomAt(1,midX,midY);
        }
    }
    private boolean handle(float x,float y) {
        var b=doc.selectedBounds();
        return b!=null && (Math.abs(x-sx(b.left())+4)<8 || Math.abs(x-sx(b.right())-4)<8)
                && (Math.abs(y-sy(b.top())+4)<8 || Math.abs(y-sy(b.bottom())-4)<8);
    }
    private void input(float x,float y,boolean over) {
        var io=ImGui.getIO();
        if (over && drag==Drag.NONE && io.getMouseWheel()!=0) zoomAt(io.getMouseWheel(),x,y);
        Point world=from(x,y,false);
        if (over && drag==Drag.NONE && (ImGui.isMouseClicked(2) || space && ImGui.isMouseClicked(0))) {
            panButton=ImGui.isMouseClicked(2)?2:0;drag=Drag.PAN;
        }
        if (drag==Drag.PAN) {
            if(ImGui.isMouseDown(panButton)){
                panX-=io.getMouseDeltaX()/scale;panY+=io.getMouseDeltaY()/scale;
            }else drag=Drag.NONE;
            return;
        }
        if (over && ImGui.isMouseClicked(1)) {
            if(drag!=Drag.NONE)cancelDrag();
            choose(null);return;
        }
        if (drag==Drag.NONE && over && ImGui.isMouseClicked(0)) {
            if (holdInvalidText()) return;
            error="";doc.finish();
            anchor=from(x,y,true);
            if (tool==null) {
                boolean resize=handle(x,y);
                if (!resize) doc.select(doc.hit(world.x(),world.y(),4/scale));
                sync(); startItem=doc.selected();
                if (startItem==null) return;
                if(!resize && startItem.kind()==Kind.TEXT && ImGui.isMouseDoubleClicked(0)){
                    focusText=true;return;
                }
                drag=resize?Drag.SIZE:Drag.MOVE;
                scaleStart=Math.max(.000001,startItem.centre().distance(world));
                doc.begin();
            } else if (tool==Kind.TEXT) {
                try {
                    var glyphs=PictureFonts.make(text.get(),font.get());
                    if(!textColorPicked) {
                        int under=doc.hit(anchor.x(),anchor.y(),0);
                        int background=under<0?SWATCHES[6]:doc.items().get(under).rgba();
                        double light=(.299*(background>>>24)+.587*((background>>>16)&255)+.114*((background>>>8)&255))*(background&255)/255;
                        setColor(light>=134?SWATCHES[6]:SWATCHES[0]);
                    }
                    doc.add(new Item(tool,List.of(anchor),rgba(),textSize[0],false,0,glyphs));
                    tool=null;sync();focusText=true;
                } catch(IllegalArgumentException invalid){error=invalid.getMessage();}
                return;
            } else {
                drag=Drag.DRAW;last=null;stroke.clear();stroke.add(anchor);
            }
        }
        if (drag==Drag.NONE) return;
        boolean done=!ImGui.isMouseDown(0);
        try {
            Point p=from(x,y,true);
            if(drag==Drag.MOVE || drag==Drag.SIZE) {
                if (drag==Drag.MOVE) doc.update(startItem.move(p.x()-anchor.x(),p.y()-anchor.y()));
                else doc.update(startItem.scale(Math.clamp(startItem.centre().distance(world)/scaleStart,.015,100)));
                if(done)finishDrag();
                return;
            }
            if (io.getKeyShift() && tool!=Kind.BRUSH) {
                double dx=p.x()-anchor.x(),dy=p.y()-anchor.y();
                if(tool==Kind.LINE){
                    double angle=Math.rint(Math.atan2(dy,dx)*4/Math.PI)*Math.PI/4;
                    double len=Math.hypot(dx,dy);
                    p=anchor.move(len*Math.cos(angle),len*Math.sin(angle));
                }else {
                    double side=Math.max(Math.abs(dx),Math.abs(dy));
                    p=anchor.move(Math.copySign(side,dx),Math.copySign(side,dy));
                }
            }
            if (tool==Kind.BRUSH && p.distance(stroke.getLast())*scale>1.6) {
                if (stroke.size()>=MAX_POINTS) throw new IllegalArgumentException("笔画采样已满，请分段绘制");
                stroke.add(p);
            }
            if (!done && p.equals(last))return;
            last=p;
            if(done && tool!=Kind.BRUSH && p.distance(anchor)*scale<2) {cancelDrag();return;}
            List<Point> points = tool==Kind.BRUSH ? simplify(stroke,Math.max(.65/scale,thickness[0]*.14)) : List.of(anchor,p);
            var item=new Item(tool,points,rgba(),thickness[0],tool.geometric() && fill,0,null);
            if (done) {
                doc.add(item);
                // The brush stays ready for the next stroke. Geometric objects
                // return to selection so changing their handles edits the new shape.
                if(tool==Kind.BRUSH)doc.select(-1);else tool=null;
                finishDrag();
            }
            else preview=plan(List.of(item)).quads();
        } catch (IllegalArgumentException bad) {
            if(done)cancelDrag();
            preview=List.of();error=bad.getMessage();
        }
    }

    private static void symbol(ImDrawList d,Kind type,float x,float y,int c) {
        if (type==null) {
            d.addTriangleFilled(x-5,y-8,x-4,y+7,x+6,y+2,c);
            d.addLine(x,y,x+6,y+8,c,2);
            return;
        }
        switch(type) {
            case BRUSH -> {
                d.addLine(x-3,y+3,x+6,y-6,c,3.4f);d.addCircleFilled(x-5,y+5,2.5f,c);
                d.addLine(x-5,y+6,x-9,y+7,c,1.6f);
            }
            case TEXT -> {
                d.addLine(x-6,y-6,x+6,y-6,c,2.2f);
                d.addLine(x,y-6,x,y+7,c,2.2f);
                d.addLine(x-3,y+7,x+3,y+7,c,2);
            }
            case LINE -> {
                d.addLine(x-6,y+6,x+6,y-6,c,1.7f);
                d.addCircleFilled(x-6,y+6,2,c);d.addCircleFilled(x+6,y-6,2,c);
            }
            case RECT -> d.addRect(x-7,y-6,x+7,y+6,c,2,0,1.7f);
            case OVAL -> d.addCircle(x,y,7,c,24,1.7f);
            case TRIANGLE -> d.addTriangle(x,y-7,x-8,y+6,x+8,y+6,c,1.7f);
            case DIAMOND -> d.addQuad(x,y-8,x+7,y,x,y+8,x-7,y,c,1.7f);
        }
    }
    private void tools() {
        float w=ImGui.getContentRegionAvailX(),gap=4;
        int count=w>=144?4:2;
        float unit=(w-gap*(count-1))/count;
        boolean tight=count==2 && w<170;
        for (int i=0;i<TOOLS.length;i++) {
            if(i%count!=0) ImGui.sameLine(0,gap);
            var kind=TOOLS[i];
            boolean active=tool==kind;
            String title=kind==null?"选择":kind==Kind.TRIANGLE&&unit<48?"三角":kind.label;
            float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY(),h=count==4?55:32;
            ImGui.pushID(i);
            ImGui.pushStyleColor(ImGuiCol.Button,active?ACTIVE:0xff312a25);
            if (ImGui.button("##tool",Math.max(1,unit),h)) choose(kind);
            ImGui.popStyleColor();
            if (ImGui.isItemVisible()) {
                var d=ImGui.getWindowDrawList();
                int c=active?ACCENT:TEXT;
                ImGui.calcTextSize(hintSize,title);
                if (active) d.addRect(x,y,x+unit,y+h,0x907dd6ac,6,0,1.2f);
                if (count==4) {
                    symbol(d,kind,x+unit*.5f,y+15,c);
                    d.addText(x+(unit-hintSize.x)*.5f,y+29,c,title);
                } else if (tight) d.addText(x+(unit-hintSize.x)*.5f,y+7,c,title);
                else {
                    symbol(d,kind,x+15,y+16,c);
                    d.addText(x+30,y+7,c,title);
                }
            }
            tip(KEYS[i].isEmpty()?title:title+"    "+KEYS[i]);
            ImGui.popID();
        }
    }
    private static boolean slide(String id,float[] data,float lo,float hi,String suffix) {
        ImGui.setNextItemWidth(-1);
        return ImGui.sliderFloat(id,data,lo,hi,suffix,ImGuiSliderFlags.AlwaysClamp);
    }
    private void properties(Kind kind) {
        Item selected=doc.selected();
        boolean changed=false,glyphChange=false,instant=false;
        if (kind==Kind.TEXT) {
            section("文字");
            ImGui.setNextItemWidth(-1);
            if (focusText) {ImGui.setKeyboardFocusHere();focusText=false;}
            glyphChange=ImGui.inputTextWithHint("##content","输入文字",text,ImGuiInputTextFlags.AutoSelectAll);
            if (invalidText && selected != null) {
                if (ImGui.smallButton("恢复原文字")) sync();
            }
            ImGui.setNextItemWidth(-1);
            if (ImGui.combo("##font",font,PictureFonts.LABELS)) {glyphChange=true;instant=true;}
            tip(font.get()==0?"原版字体按一行生成一个实体":"字形合并为矩形，换设备后也能显示");
            changed=slide("##height",textSize,.08f,4f,"字高   %.2f 格");
        }
        section("外观");
        if (kind.geometric()) {
            float w=(ImGui.getContentRegionAvailX()-6)*.5f;
            ImGui.pushStyleColor(ImGuiCol.Button,fill?ACTIVE:0xff39302b);
            if (button("填充",w,true) && !fill) {fill=true;changed=instant=true;}
            ImGui.popStyleColor();
            ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.Button,!fill?ACTIVE:0xff39302b);
            if (button("描边",w,true) && fill) {fill=false;changed=instant=true;}
            ImGui.popStyleColor();
        }
        if (kind!=Kind.TEXT && (!kind.geometric()||!fill)) changed|=slide("##stroke",thickness,.01f,.65f,"粗细   %.2f 格");
        int previousColor=rgba();
        float gap=4,diam=Math.max(7,Math.min(32,(ImGui.getContentRegionAvailX()-gap*(SWATCHES.length-1))/SWATCHES.length));
        for (int i=0;i<SWATCHES.length;i++) {
            if (i>0)ImGui.sameLine(0,gap);
            int value=SWATCHES[i];
            float x=ImGui.getCursorScreenPosX()+diam*.5f,y=ImGui.getCursorScreenPosY()+diam*.5f;
            ImGui.pushID(i);
            if (ImGui.invisibleButton("##swatch",diam,diam)) {
                setColor((value&0xffffff00)|(rgba()&255));changed=instant=true;
                if(kind==Kind.TEXT)textColorPicked=true;
            }
            if(ImGui.isItemVisible()){
                var draw=ImGui.getWindowDrawList();
                draw.addCircleFilled(x,y,diam*.38f,Integer.reverseBytes(value),24);
                if (ImGui.isItemHovered() || (rgba()>>>8)==(value>>>8))
                    draw.addCircle(x,y,diam*.48f,TEXT,24,1.3f);
            }
            ImGui.popID();
        }
        ImGui.setNextItemWidth(-1);
        changed |= ImGui.colorEdit4("##rgba",color,ImGuiColorEditFlags.AlphaBar|ImGuiColorEditFlags.AlphaPreviewHalf
                |ImGuiColorEditFlags.DisplayHex|ImGuiColorEditFlags.NoLabel);
        if(kind==Kind.TEXT && previousColor!=rgba())textColorPicked=true;
        tip("点击色块调整颜色与不透明度");
        if (selected!=null) {
            section("变换");
            float w=(ImGui.getContentRegionAvailX()-6)*.5f;
            ImGui.setNextItemWidth(w);
            changed|=ImGui.dragFloat("##x",axisX,.01f,-29999999,29999999,"X %.2f");
            ImGui.sameLine();ImGui.setNextItemWidth(w);
            changed|=ImGui.dragFloat("##y",axisY,.01f,-29999999,29999999,"Y %.2f");
            if(slide("##rotation",turn,-180,180,"旋转   %.0f°")){turn[0]=Math.round(turn[0]);changed=true;}
        }
        if (changed || glyphChange) {
            try {
                var glyphs = kind!=Kind.TEXT ? null : (glyphChange || invalidText || selected==null)
                        ? PictureFonts.make(text.get(),font.get()) : selected.glyphs();
                if (selected!=null) {
                    doc.begin();
                    var item=new Item(kind,selected.points(),rgba(),kind==Kind.TEXT?textSize[0]:thickness[0],
                            kind.geometric()&&fill,turn[0],glyphs);
                    var center = selected.centre();
                    double dx=axisX[0]-(float)center.x(),dy=axisY[0]-(float)center.y();
                    doc.update(dx==0 && dy==0 ? item : item.move(dx,dy));
                    if (instant) doc.finish();
                }
                invalidText=false;error="";
            } catch (IllegalArgumentException invalid) {
                // Keep a rejected text draft editable. For numeric or shape capacity failures,
                // roll the inspector back to the item actually accepted by the document.
                if (kind != Kind.TEXT && selected != null) { doc.finish(); sync(); }
                invalidText=kind==Kind.TEXT;
                error=invalid.getMessage()+(invalidText && selected!=null?"，按 Esc 恢复":"");
            }
        }
        if (drag==Drag.NONE && !ImGui.isAnyItemActive() && !popup()) doc.finish();
    }

    private void inspector() {
        ImGui.pushID("drawing");
        ImGui.beginDisabled(drag!=Drag.NONE);
        try {
            ImGui.textColored(TEXT,"绘制工具");
            tools();
            ImGui.spacing();ImGui.separator();
            Kind kind=doc.selected()==null?tool:doc.selected().kind();
            if (kind!=null) properties(kind);
            if (doc.selected()!=null) {
                float w=(ImGui.getContentRegionAvailX()-6)*.5f;
                if(button("上移一层",w,doc.index()+1<doc.items().size()))act(()->doc.order(1));
                ImGui.sameLine();
                if(button("下移一层",w,doc.index()>0))act(()->doc.order(-1));
                if(button("复制",w,true))act(doc::duplicate);
                tip("Ctrl + D");
                ImGui.sameLine();
                ImGui.pushStyleColor(ImGuiCol.Text,DANGER);
                if(button("删除",w,true))act(doc::delete);
                ImGui.popStyleColor();tip("Delete");
            }
            section("画布");
            if (ImGui.checkbox("网格",grid)) grid=!grid;
            if (ImGui.getContentRegionAvailX()>=138) ImGui.sameLine(0,12);
            if (ImGui.checkbox("吸附",snap)) snap=!snap;
            tip("按 1/8 格吸附");
            if (doc.items().isEmpty()){
                ImGui.spacing();
                ImGui.textWrapped("判定框用于定位，框外也能绘制。");
                if(right-left<835)ImGui.textWrapped("中键平移  ·  滚轮缩放");
            } else {
                section("对象  "+doc.items().size());
                imgui.ImGuiListClipper.forEach(doc.items().size(), objectRow);
            }
        } finally { ImGui.endDisabled();ImGui.popID(); }
    }

    private final imgui.callback.ImListClipperCallback objectRow = new imgui.callback.ImListClipperCallback() {
        @Override public void accept(int row) {
            int i = doc.items().size() - 1 - row;
            var item=doc.items().get(i);
            String label=item.kind()==Kind.TEXT?item.glyphs().text():item.kind().label;
            ImGui.pushID(i);
            if(ImGui.selectable("##entry",doc.index()==i,0,0,26) && !holdInvalidText()){
                tool=null;doc.select(i);sync();
            }
            if (ImGui.isItemVisible()) {
                var a=ImGui.getItemRectMin();var b=ImGui.getItemRectMax();var d=ImGui.getWindowDrawList();
                d.pushClipRect(a.x,a.y,b.x-5,b.y,true);
                d.addCircleFilled(a.x+10,(a.y+b.y)*.5f,4,Integer.reverseBytes(item.rgba()|255));
                d.addText(a.x+22,a.y+6,TEXT,(i+1)+"   "+label);
                d.popClipRect();
            }
            ImGui.popID();
        }
    };
}
