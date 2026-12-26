package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import java.util.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NotePhrases;
import java.io.IOException;
import java.nio.file.*;
import net.fabricmc.loader.api.FabricLoader;

final class RegionLibrary {
    private RegionLibrary(){}
    private static final Path PATH=FabricLoader.getInstance().getConfigDir().resolve("rhythmc-maker-note-configs.json");
    private static List<Phrase> saved;
    private static String read(Path p,long limit)throws IOException{
        if(Files.size(p)>limit)throw new IOException("预设文件过大");
        return Files.readString(p);
    }
    private static Phrase checked(Phrase p){
        NotePhrases.validate(p);
        require(!p.name().contains("##") && p.name().chars().noneMatch(Character::isISOControl),"预设名称无效");
        return p;
    }
    static List<Phrase> list(){
        if(saved==null)try{
            var records=new ArrayList<Phrase>();
            if(Files.exists(PATH))for(var raw:com.google.gson.JsonParser.parseString(read(PATH,32L<<20)).getAsJsonArray())
                records.add(checked(JSON.fromJson(raw,Phrase.class)));
            saved=List.copyOf(records);
        }catch(Exception e){RegionClient.status="本地预设库读取失败，已禁止覆盖";return List.of();}
        return saved;
    }
    static boolean change(Phrase old,Phrase rule){
        try{
            var next=new ArrayList<>(list());if(saved==null)return false;
            if(old!=null)require(next.remove(old),"预设已变化，请刷新");
            if(rule!=null){
                checked(rule);
                require(next.size()<128 && next.stream().noneMatch(p->p.name().equals(rule.name())),"名称重复或预设库已满");
                next.addFirst(rule);
            }
            Path tmp=Files.createTempFile(PATH.getParent(),"region-",".tmp");
            try{
                Files.writeString(tmp,JSON.toJson(next));
                require(Files.size(tmp)<=32L<<20,"预设库已满，请先导出并清理");
                Files.move(tmp,PATH,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
            saved=List.copyOf(next);RegionClient.status="已更新本地预设库";return true;
        }catch(IllegalArgumentException e){RegionClient.status=e.getMessage();}
        catch(Exception e){RegionClient.status="预设保存失败，原预设已保留";}
        return false;
    }
    static void importFile(Path path){
        try{change(null,Objects.requireNonNull(JSON.fromJson(read(path,2L<<20),Phrase.class)));}
        catch(Exception e){RegionClient.status="预设导入失败";}
    }
    static void open(){
        GenericFileChooser.choose("音符生成预设|*.json",RegionLibrary::importFile);
    }
    static void exportFile(Phrase s,Path p){
        try{Files.writeString(p,JSON.toJson(s),StandardOpenOption.CREATE_NEW);RegionClient.status="已导出预设";}
        catch(IOException e){RegionClient.status="预设导出失败，请使用新文件名";}
    }
    static void exportRule(Phrase s){
        GenericFileChooser.chooseSave("区域编辑器预设","note-config.json",p->exportFile(s,p));
    }
}
