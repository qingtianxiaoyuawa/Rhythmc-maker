package cn.qingtianxiaoyu.rhythmcmaker.client;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import java.io.IOException;
import java.nio.file.*;
import java.util.function.Consumer;

/** Only explicit preset operations touch disk. Native choosers run off the render thread. */
public final class StudioPresetFiles {
    private StudioPresetFiles(){}
    private static final int LIMIT=2*1024*1024;
    private static Path local(){return FabricLoader.getInstance().getConfigDir().resolve("rhythmc-maker-studio.json");}
    private static JsonObject read(Path path)throws IOException{
        try(var input=Files.newInputStream(path)){
            byte[] bytes=input.readNBytes(LIMIT+1);
            if(bytes.length>LIMIT)throw new IOException("预设文件超过 2 MiB");
            return JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
    public record Scene(String id,String name){}
    public static void choices(Consumer<java.util.List<Scene>> ready,Consumer<String> failed){
        ClientSceneAccess.listAsync(scenes->ready.accept(scenes.stream()
                .filter(s->s.saved&&s.sceneId!=null&&s.displayName!=null)
                .map(s->new Scene(s.sceneId,s.displayName)).toList()),failed);
    }
    public static JsonObject load()throws IOException{
        var path=local();
        return Files.notExists(path)?new JsonObject():read(path);
    }
    public static void store(JsonObject data)throws IOException{
        Path path=local();
        byte[] bytes=data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if(bytes.length>LIMIT)throw new IOException("本地预设库超过 2 MiB");
        Path temp=Files.createTempFile(path.getParent(),"maker-studio-",".tmp");
        try{
            Files.write(temp,bytes);
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
    public static void open(Consumer<JsonObject> use,Consumer<String> errors){
        GenericFileChooser.choose("特效预设|*.json",path->{
            try{use.accept(read(path));}
            catch(IOException|RuntimeException invalid){errors.accept("预设导入失败："+invalid.getMessage());}
        });
    }
    public static void export(JsonObject data,Consumer<String> status){
        GenericFileChooser.chooseSave("特效预设","studio-preset.json",path->{
            try{
                Files.writeString(path,data.toString(),StandardOpenOption.CREATE_NEW);
                status.accept("已导出特效预设");
            }catch(FileAlreadyExistsException exists){status.accept("文件已存在，请使用新文件名");}
            catch(IOException invalid){status.accept("导出失败："+invalid.getMessage());}
        });
    }
}
