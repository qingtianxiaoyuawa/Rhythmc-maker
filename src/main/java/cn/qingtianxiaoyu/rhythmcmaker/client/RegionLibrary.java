package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import java.util.*;
import java.io.IOException;
import java.nio.file.*;
import net.fabricmc.loader.api.FabricLoader;

final class RegionLibrary {
    private RegionLibrary(){}
    private static final Path PATH=FabricLoader.getInstance().getConfigDir().resolve("rhythmc-maker-regions.json");
    private static List<Settings> saved;
    // Keep retired presets verbatim when the player saves other rules.
    private static final List<com.google.gson.JsonElement> archived=new ArrayList<>();
    private static final List<Pattern> recent=new ArrayList<>();
    private static final Set<Pattern> favorites=EnumSet.noneOf(Pattern.class);
    static List<Pattern> order(boolean recentOnly){return recentOnly?List.copyOf(recent):List.of(Pattern.values());}
    static boolean favorite(Pattern p){return favorites.contains(p);}
    static void toggleFavorite(Pattern p){if(!favorites.remove(p))favorites.add(p);}
    static void recent(Pattern p){recent.remove(p);recent.addFirst(p);if(recent.size()>12)recent.removeLast();}
    private static String read(Path p)throws IOException{
        if(Files.size(p)>1048576)throw new IOException("预设文件过大");
        return Files.readString(p);
    }
    private static void checkRule(Settings s){
        s.check();require(s.op==Op.CURVE || s.op==Op.GENERATE,"不支持的预设");
        require(s.name!=null && !s.name.isBlank() && s.name.length()<=64 && !s.name.contains("##") && s.custom!=null && s.custom.length()<=384,"预设名称或排列无效");
    }
    static List<Settings> list(){
        if(saved==null)try{
            var records=new ArrayList<Settings>();
            archived.clear();
            if(Files.exists(PATH))for(var raw:com.google.gson.JsonParser.parseString(read(PATH)).getAsJsonArray()){
                if("STACK".equals(raw.getAsJsonObject().get("op").getAsString())){archived.add(raw);continue;}
                var rule=JSON.fromJson(raw,Settings.class);
                checkRule(rule);
                records.add(rule);
            }
            saved=List.copyOf(records);
        }catch(Exception e){RegionClient.status="本地预设库读取失败，已禁止覆盖";return List.of();}
        return saved;
    }
    static void rename(Settings s,String name){
        Settings copy=s.copy();copy.name=name;change(s,copy);
    }
    static void remove(Settings s){change(s,null);}
    static void save(Settings s){change(null,s);}
    private static void change(Settings old,Settings rule){
        try{
            var next=new ArrayList<>(list());if(saved==null)return;
            if(old!=null)next.remove(old);
            if(rule!=null){
                checkRule(rule);require(next.size()<128 && next.stream().noneMatch(p->p.name.equals(rule.name)),"名称重复或预设库已满");
                rule.a=rule.b=rule.target=null;rule.start=rule.end=-1;
                next.addFirst(rule);
            }
            Path tmp=Files.createTempFile(PATH.getParent(),"region-",".tmp");
            try{
                var output=JSON.toJsonTree(next).getAsJsonArray();
                archived.forEach(output::add);
                Files.writeString(tmp,JSON.toJson(output));
                Files.move(tmp,PATH,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
            saved=List.copyOf(next);RegionClient.status="已更新本地预设库";
        }catch(IllegalArgumentException e){RegionClient.status=e.getMessage();}
        catch(Exception e){RegionClient.status="预设保存失败，原预设已保留";}
    }
    static void open(){
        GenericFileChooser.choose("音符生成预设|*.json",path->{
            try{save(JSON.fromJson(read(path),Settings.class));}
            catch(Exception e){RegionClient.status="预设导入失败";}
        });
    }
    static void exportRule(Settings s){
        GenericFileChooser.chooseSave("区域编辑器预设","region-preset.json",p->{
            try{Files.writeString(p,JSON.toJson(s),StandardOpenOption.CREATE_NEW);RegionClient.status="已导出预设";}
            catch(IOException e){RegionClient.status="预设导出失败，请使用新文件名";}
        });
    }
}
