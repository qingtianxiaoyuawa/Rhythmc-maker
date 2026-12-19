package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.type.ImInt;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

/** Raster-level regression for the shared transport toolbar glyphs. */
public final class EditorTimelineControlsRegression {
    private record Box(float left, float top, float right, float bottom, int icon) {}
    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    private static void renderTimelineDots(ImGuiImplGl3 renderer) {
        ImGui.newFrame();
        ImGui.setNextWindowPos(0, 0);
        ImGui.setNextWindowSize(280, 64);
        ImGui.begin("##dot-test", ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoBackground);
        var draw = ImGui.getWindowDrawList();
        TimelineDot.draw(draw, 24, 32, 0xfff6b564, false, true);
        TimelineDot.label(draw, 24, 32, 90, "long text that needs shortening");
        TimelineDot.draw(draw, 90, 32, 0xfff6b564, true, false);
        TimelineDot.draw(draw, 140, 32, 0xfff6b564, false, false);
        ImGui.end();
        ImGui.render();
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        renderer.renderDrawData(ImGui.getDrawData());
        ByteBuffer pixels = BufferUtils.createByteBuffer(280 * 64 * 4);
        GL11.glReadPixels(0, 0, 280, 64, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        for (int x : new int[]{24, 90, 140}) {
            int diameter = 0;
            for (int dx = -14; dx < 14; dx++)
                if ((pixels.get((32 * 280 + x + dx) * 4 + 2) & 255) > 40) diameter++;
            int expected = x == 90 ? 22 : 18;
            require(Math.abs(diameter - expected) <= 2, "unexpected marker width " + diameter);
        }
        require(TimelineDot.HIT == 12 && TimelineDot.ROW == 34, "shared marker geometry");
        System.out.println("Timeline dot raster regression passed");
    }

    public static void main(String[] args) {
        for (float scale : new float[]{1, 1.25f, 1.5f, 2}) for (float coordinate : new float[]{-4.37f, 0, 3.14159f, 28.7f}) {
            float mapped = EditorTimelineControls.pixel(coordinate, scale) * scale;
            require(Math.abs(mapped - Math.round(mapped)) < 1e-5f, "coordinate missed physical pixel grid at scale " + scale);
        }
        if (!GLFW.glfwInit()) throw new IllegalStateException("GLFW init");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(280, 64, "timeline glyph regression", 0, 0);
        if (window == 0) throw new IllegalStateException("GLFW window");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        ImGui.createContext();
        ImGuiImplGl3 renderer = new ImGuiImplGl3();
        try {
            ImGui.styleColorsDark();
            var io = ImGui.getIO(); io.setIniFilename(null); io.setDisplaySize(280,64); io.setDisplayFramebufferScale(1,1); io.setDeltaTime(1f/60f);
            io.getFonts().getTexDataAsRGBA32(new ImInt(),new ImInt());
            renderer.init("#version 150");
            List<Integer> icons=List.of(EditorTimelineControls.PLAY,EditorTimelineControls.PAUSE,EditorTimelineControls.STOP,EditorTimelineControls.PREVIOUS,EditorTimelineControls.NEXT);
            Set<Integer> edgeColors=new HashSet<>();var boxes=new java.util.ArrayList<Box>();
            ImGui.newFrame();ImGui.setNextWindowPos(10.35f,11.65f);ImGui.setNextWindowSize(260,50);
            ImGui.begin("##glyph-test",ImGuiWindowFlags.NoDecoration|ImGuiWindowFlags.NoMove|ImGuiWindowFlags.NoSavedSettings|ImGuiWindowFlags.NoBackground);
            for(int i=0;i<icons.size();i++){
                if(i>0)ImGui.sameLine(0,4);
                int flags=ImGui.getWindowDrawList().getImDrawListFlags();
                EditorTimelineControls.button("probe-"+i,"",icons.get(i));
                require(ImGui.getWindowDrawList().getImDrawListFlags()==flags,"transport draw leaked ImDrawList flags");
                boxes.add(new Box(ImGui.getItemRectMinX(),ImGui.getItemRectMinY(),ImGui.getItemRectMaxX(),ImGui.getItemRectMaxY(),icons.get(i)));
            }
            ImGui.sameLine(0,12); ImGui.invisibleButton("##chevron",24,24);
            float cx=(ImGui.getItemRectMinX()+ImGui.getItemRectMaxX())*.5f,cy=(ImGui.getItemRectMinY()+ImGui.getItemRectMaxY())*.5f;
            int flags=ImGui.getWindowDrawList().getImDrawListFlags();EditorTimelineControls.sharpChevron(ImGui.getWindowDrawList(),cx,cy,0xffd5e2ef);
            require(ImGui.getWindowDrawList().getImDrawListFlags()==flags,"chevron draw leaked ImDrawList flags");
            boxes.add(new Box(cx-4,cy-6,cx+4,cy+6,-1));
            ImGui.end();ImGui.render();
            GL11.glViewport(0,0,280,64);GL11.glClearColor(0,0,0,1);GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);renderer.renderDrawData(ImGui.getDrawData());GL11.glFinish();
            ByteBuffer pixels=BufferUtils.createByteBuffer(280*64*4);GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,1);GL11.glReadPixels(0,0,280,64,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
            BufferedImage image = new BufferedImage(280,64,BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<64;y++)for(int x=0;x<280;x++){int i=(y*280+x)*4;image.setRGB(x,63-y,(pixels.get(i)&255)<<16|(pixels.get(i+1)&255)<<8|pixels.get(i+2)&255);}
            try { javax.imageio.ImageIO.write(image,"PNG",java.nio.file.Path.of("timeline-controls-crisp.png").toFile()); }
            catch (java.io.IOException e) { throw new AssertionError("Could not write raster evidence",e); }
            for(Box box:boxes){Set<Integer> shades=new HashSet<>();int x0=Math.max(0,(int)box.left()+1),x1=Math.min(280,(int)box.right()-1);int y0=Math.max(0,64-(int)box.bottom()+1),y1=Math.min(64,64-(int)box.top()-1);
                for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){int i=(y*280+x)*4,r=pixels.get(i)&255,g=pixels.get(i+1)&255,b=pixels.get(i+2)&255;if(r+g+b>60)shades.add(r<<16|g<<8|b);}
                require(!shades.isEmpty(),"glyph emitted no pixels: "+box.icon());edgeColors.addAll(shades);System.out.println("timeline glyph="+box.icon()+" raster colors="+shades.size());
                require(shades.size()==1,"soft antialiased edge pixels remain in timeline glyph "+box.icon()+": "+shades.size());
            }
            System.out.println("Pixel-snapped timeline controls: transport icons and version chevron render with crisp, single-color pixel coverage");
            renderTimelineDots(renderer);
            TimelineDot.upload();
            try {
                ImGui.newFrame();
                int[] colors = {0xff55d8ff,0xfff0a052,0xff595aef};
                for (int i=0;i<6;i++)
                    TimelineDot.note(ImGui.getForegroundDrawList(),24+i*44,32,colors[i/2],i%2==1,3000);
                ImGui.render();
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                renderer.renderDrawData(ImGui.getDrawData());
                GL11.glReadPixels(0,0,280,64,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
                for (int i=0;i<6;i++) {
                    int center=(32*280+24+i*44)*4;
                    for(int k=0;k<3;k++) {
                        require((pixels.get(center+k)&255)==((colors[i/2]>>8*k)&255),"note color");
                        require((pixels.get(center+10*4+k)&255)==(i%2==1?255:0),"selection ring");
                    }
                    for (int dx : new int[]{-9,8}) require((pixels.get(center+dx*4)&255)>40,"note diameter");
                    require(pixels.get(center+9*4)==0,"note rim extends beyond diameter");
                }
            } finally { TimelineDot.dispose(); }
            System.out.println("Note atlas raster regression passed");
        } finally { renderer.dispose(); ImGui.destroyContext(); GLFW.glfwDestroyWindow(window); GLFW.glfwTerminate(); }
    }
}
