package cn.qingtianxiaoyu.rhythmcmaker.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class ScenePreviewTextures {
    private static final int MAX_TEXTURES = 64;
    // Texture access and deletion happen on the client thread. Access order protects visible cards.
    private static final Map<String, Integer> TEXTURES = new java.util.LinkedHashMap<>(64,.75f,true);
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private ScenePreviewTextures() {}

    static int cachedBuilding(String key){return TEXTURES.getOrDefault(key,0);}
    static final int CARD_WIDTH=800,CARD_HEIGHT=600;
    private static final Map<String,Float> BUILDING_ASPECT=new java.util.HashMap<>();
    static float aspect(String key){return BUILDING_ASPECT.getOrDefault(key,4f/3);}
    static void uploadBuilding(String key,int[] argb){
        PixelData crop=cropBuilding(argb);
        BUILDING_ASPECT.put(key,(float)crop.width/crop.height);
        upload(key,crop);
    }
    static PixelData cropBuilding(int[] argb){
        int background=argb[0]&0xffffff;
        int left=CARD_WIDTH,right=-1,top=CARD_HEIGHT,bottom=-1;
        for(int y=0;y<CARD_HEIGHT;y++)for(int x=0;x<CARD_WIDTH;x++){
            if((argb[y*CARD_WIDTH+x]&0xffffff)==background)continue;
            left=Math.min(left,x);right=Math.max(right,x);
            top=Math.min(top,y);bottom=Math.max(bottom,y);
        }
        if(right<left)return new PixelData(1,1,new int[]{0xff1a2532});
        int pad=Math.max(2,Math.round(Math.min(right-left+1,bottom-top+1)*.045f));
        int w=right-left+1+pad*2,h=bottom-top+1+pad*2;
        int[] pixels=new int[w*h];
        java.util.Arrays.fill(pixels,0xff1a2532);
        for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
            int rgb=argb[y*CARD_WIDTH+x]&0xffffff;
            if(rgb!=background)pixels[(y-top+pad)*w+x-left+pad]=0xff000000|LIGHT[rgb>>16]<<16|LIGHT[rgb>>8&255]<<8|LIGHT[rgb&255];
        }
        return new PixelData(w,h,pixels);
    }
    private static final int[] LIGHT=java.util.stream.IntStream.range(0,256)
            .map(v->Math.min(255,(int)(Math.sqrt(v)*7+v*.77))).toArray();

    static int texture(String sceneId) {
        Integer texture = TEXTURES.get(sceneId);
        if (texture != null) return texture;
        if (!FAILED.contains(sceneId) && LOADING.add(sceneId)) ClientSceneAccess.loadPreviewAsync(sceneId, bytes -> {
            if (bytes == null) { LOADING.remove(sceneId); FAILED.add(sceneId); return; }
            Thread.ofPlatform().daemon().name("rhythmc-scene-preview-decode").start(() -> decode(sceneId, bytes));
        });
        return 0;
    }

    static void invalidate(String sceneId) {
        Integer texture = TEXTURES.remove(sceneId);
        if (texture != null) GL11.glDeleteTextures(texture);
        LOADING.remove(sceneId);
        FAILED.remove(sceneId);
    }

    private static void decode(String sceneId, byte[] bytes) {
        try (NativeImage image = NativeImage.read(bytes)) {
            PixelData data = new PixelData(image.getWidth(), image.getHeight(), image.copyPixelsArgb());
            MinecraftClient.getInstance().execute(() -> upload(sceneId, data));
        } catch (Exception ignored) {
            LOADING.remove(sceneId);
            FAILED.add(sceneId);
        }
    }

    private static void upload(String sceneId, PixelData data) {
        int width = data.width(), height = data.height();
        int[] pixels = data.pixels();
        ByteBuffer rgba = ByteBuffer.allocateDirect(pixels.length * 4);
        for (int pixel : pixels) rgba.put((byte) (pixel >> 16)).put((byte) (pixel >> 8)).put((byte) pixel).put((byte) (pixel >> 24));
        rgba.flip();
        int previousActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousUnpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int previousUnpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int previousUnpackRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int previousUnpackSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int previousUnpackSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        int texture = GL11.glGenTextures();
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
            if(BUILDING_ASPECT.containsKey(sceneId)){
                org.lwjgl.opengl.GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
                GL11.glTexParameterf(GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL14.GL_TEXTURE_LOD_BIAS,-.45f);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
            }
            TEXTURES.put(sceneId, texture);
            FAILED.remove(sceneId);
            evictIfNeeded(sceneId);
        } catch (RuntimeException exception) {
            GL11.glDeleteTextures(texture);
            FAILED.add(sceneId);
        } finally {
            LOADING.remove(sceneId);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, previousUnpackAlignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, previousUnpackRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, previousUnpackSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, previousUnpackSkipPixels);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, previousUnpackBuffer);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousActive);
        }
    }

    private static void evictIfNeeded(String keepSceneId) {
        if (TEXTURES.size() <= MAX_TEXTURES) return;
        var oldest=TEXTURES.entrySet().iterator();
        while(oldest.hasNext()){
            var entry=oldest.next();
            if(entry.getKey().equals(keepSceneId))continue;
            BUILDING_ASPECT.remove(entry.getKey());
            GL11.glDeleteTextures(entry.getValue());
            oldest.remove();
            break;
        }
    }

    record PixelData(int width, int height, int[] pixels) {}
}
