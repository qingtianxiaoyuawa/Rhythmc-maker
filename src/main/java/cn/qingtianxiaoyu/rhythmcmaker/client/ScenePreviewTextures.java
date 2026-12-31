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
    private static final Map<String, Integer> TEXTURES = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private ScenePreviewTextures() {}

    static int cachedBuilding(String key){return TEXTURES.getOrDefault(key,0);}
    static void uploadBuilding(String key,int[] argb){
        // Resolve to 400 x 225 for the hover image. Mips integrate coverage again for small cards.
        int[] output=new int[400*225];
        int background=argb[0]&0xffffff;
        int left=400,right=0,top=225,bottom=0;
        for(int y=0;y<225;y++)for(int x=0;x<400;x++){
            int r=0,g=0,b=0;
            boolean hit=false;
            for(int j=0;j<2;j++)for(int i=0;i<2;i++){
                int rgb=argb[(y*2+j)*800+x*2+i]&0xffffff;
                if(rgb!=background)hit=true;
                r+=rgb>>16&255;g+=rgb>>8&255;b+=rgb&255;
            }
            if(hit){
                left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);
                output[y*400+x]=0xff000000|light(r)<<16|light(g)<<8|light(b);
            }else output[y*400+x]=0xff1a2532;
        }
        if(right<=left || bottom<=top){left=0;right=399;top=0;bottom=224;}
        int w=Math.min(400-left,right-left+1),h=Math.min(225-top,bottom-top+1);
        int[] cropped=new int[w*h];
        for(int y=0;y<h;y++)System.arraycopy(output,(top+y)*400+left,cropped,y*w,w);
        BUILDING_ASPECT.put(key,(float)w/h);
        upload(key,new PixelData(w,h,cropped));
    }
    private static final Map<String,Float> BUILDING_ASPECT=new ConcurrentHashMap<>();
    static float aspect(String key){return BUILDING_ASPECT.getOrDefault(key,16f/9);}
    private static int light(int sum){return Math.min(255,(int)(Math.sqrt(sum*.25)*6+sum*.19));}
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
        for (var entry : TEXTURES.entrySet()) {
            if (entry.getKey().equals(keepSceneId)) continue;
            if (TEXTURES.remove(entry.getKey(), entry.getValue())) {
                BUILDING_ASPECT.remove(entry.getKey());
                GL11.glDeleteTextures(entry.getValue()); break;
            }
        }
    }

    private record PixelData(int width, int height, int[] pixels) {}
}
