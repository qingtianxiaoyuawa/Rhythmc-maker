package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture.Quad;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import com.mojang.blaze3d.textures.TextureFormat;
import imgui.ImDrawList;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextDrawable;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.GlTexture;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;

import java.util.*;

import static org.lwjgl.opengl.GL11.*;

/** Project the client's current font onto ImGui quads, keeping Minecraft's texture/sampler state intact. */
final class PictureGlyphPreview implements AutoCloseable {
    private record Key(String text, int color) {}
    private record Face(GlTexture source, float[] xyuv, int rgb) {}
    private record Row(int width, List<Face> faces) {}
    private final HashMap<Key,Row> cache = new HashMap<>();
    private final IdentityHashMap<GlTexture,Integer> textures = new IdentityHashMap<>();
    private final float[] transformed = new float[8];
    private boolean unavailable;
    private int reader;

    boolean draw(ImDrawList draw, Quad quad, float x, float y, double scale) {
        var client=MinecraftClient.getInstance();
        if(client==null || client.textRenderer==null || unavailable)return false;
        Key key=new Key(quad.text(),quad.rgba()>>>8);
        Row row=cache.get(key);
        if(row!=null && row.faces.stream().anyMatch(f->f.source.isClosed())){
            // An atlas may be retired by a resource reload while the drawing is open.
            close();
            row=null;
        }
        if(row==null){
            var text=EffectTextFormatter.getInstance().text(key.text,key.color);
            var renderer=client.textRenderer;
            var collector=new Collector();
            renderer.prepare(text.asOrderedText(),0,0,0xffffffff,false,false,0).draw(collector);
            if(!collector.supported || collector.faces.isEmpty()) { unavailable=true;return false; }
            row=new Row(renderer.getWidth(text),List.copyOf(collector.faces));
            if(cache.size()>=512)cache.clear();
            cache.put(key,row);
            // FontStorage bakes new glyphs lazily. Refresh each affected page at most once per new string.
            var updated=Collections.newSetFromMap(new IdentityHashMap<GlTexture,Boolean>());
            for(var f:row.faces)if(updated.add(f.source) && !refresh(f.source)){unavailable=true;return false;}
        }
        double unit=scale*quad.h()/10;
        float c=(float)(Math.cos(quad.radians())*unit),s=(float)(Math.sin(quad.radians())*unit);
        float aspect=(float)(quad.w() * 10 / (Math.max(1,row.width)*quad.h()));
        var p=transformed;
        for(var face:row.faces){
            float[] v=face.xyuv;
            for(int i=0;i<4;i++){
                float dx=(v[i*4]+.5f-row.width*.5f)*aspect, dy=v[i*4+1]-4;
                p[2*i]=x+dx*c+dy*s;
                p[2*i+1]=y-dx*s+dy*c;
            }
            draw.addImageQuad(textures.get(face.source),p[0],p[1],p[2],p[3],p[4],p[5],p[6],p[7],
                    v[2],v[3],v[6],v[7],v[10],v[11],v[14],v[15],
                    Integer.reverseBytes((face.rgb<<8)|(quad.rgba()&255)));
        }
        return true;
    }

    private boolean refresh(GlTexture source) {
        int w=source.getWidth(0),h=source.getHeight(0);
        // Minecraft 1.21.11 can request a 3.2 context even on newer hardware.
        // Copy through a read-only FBO. Do not replace MC's sampler or read pages to the CPU.
        int previous=glGetInteger(GL_TEXTURE_BINDING_2D);
        int oldRead=glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        if(reader==0)reader=GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,reader);
        try {
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,
                    GL_TEXTURE_2D,source.getGlId(),0);
            if(GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER)!=GL30.GL_FRAMEBUFFER_COMPLETE)return false;
            boolean mask=source.getFormat()==TextureFormat.RED8;
            var caps=GL.getCapabilities();
            if(mask && !(caps.OpenGL33 || caps.GL_ARB_texture_swizzle))return false;
            Integer id=textures.get(source);
            if(id==null){
                id=glGenTextures();
                textures.put(source,id);
                glBindTexture(GL_TEXTURE_2D,id);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
                if(mask){
                    glTexParameteri(GL_TEXTURE_2D,GL33.GL_TEXTURE_SWIZZLE_R,GL_ONE);
                    glTexParameteri(GL_TEXTURE_2D,GL33.GL_TEXTURE_SWIZZLE_G,GL_ONE);
                    glTexParameteri(GL_TEXTURE_2D,GL33.GL_TEXTURE_SWIZZLE_B,GL_ONE);
                    glTexParameteri(GL_TEXTURE_2D,GL33.GL_TEXTURE_SWIZZLE_A,GL_RED);
                }
                glCopyTexImage2D(GL_TEXTURE_2D,0,mask?GL30.GL_R8:GL_RGBA8,0,0,w,h,0);
            }else{
                glBindTexture(GL_TEXTURE_2D,id);
                glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,w,h);
            }
            return true;
        }finally{
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,0,0);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,oldRead);
            glBindTexture(GL_TEXTURE_2D,previous);
        }
    }

    @Override public void close(){
        for(int id:textures.values())glDeleteTextures(id);
        textures.clear();cache.clear();
        if(reader!=0){GL30.glDeleteFramebuffers(reader);reader=0;}
        unavailable=false;
    }

    private static final class Collector implements TextRenderer.GlyphDrawer, VertexConsumer {
        private final Matrix4f identity=new Matrix4f();
        final List<Face> faces=new ArrayList<>();
        private GlTexture texture;
        private int index,rgb;
        private float[] vertices;
        private boolean supported=true;
        @Override public void drawGlyph(TextDrawable.DrawnGlyphRect glyph) { capture(glyph); }
        @Override public void drawRectangle(TextDrawable rect) { capture(rect); }
        private void capture(TextDrawable glyph) {
            if(glyph.textureView()==null || !(glyph.textureView().texture() instanceof GlTexture t) || t.isClosed()
                    || t.getFormat()!=TextureFormat.RED8 && t.getFormat()!=TextureFormat.RGBA8
                    || t.getWidth(0)>1024 || t.getHeight(0)>1024){supported=false;return;}
            texture=t;
            glyph.render(identity,this,0xf000f0,false);
        }
        @Override public VertexConsumer vertex(float x,float y,float z){
            if(index==0)vertices=new float[16];
            vertices[index]=x;vertices[index+1]=y;return this;
        }
        @Override public VertexConsumer color(int argb){rgb=argb&0xffffff;return this;}
        @Override public VertexConsumer color(int r,int g,int b,int a){rgb=(r<<16)|(g<<8)|b;return this;}
        @Override public VertexConsumer texture(float u,float v){
            vertices[index+2]=u;vertices[index+3]=v;index+=4;
            if(index==16){faces.add(new Face(texture,vertices,rgb));index=0;}
            return this;
        }
        @Override public VertexConsumer overlay(int u,int v){return this;}
        @Override public VertexConsumer light(int u,int v){return this;}
        @Override public VertexConsumer normal(float x,float y,float z){return this;}
        @Override public VertexConsumer lineWidth(float w){return this;}
    }
}
