package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NotePhrases;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Locale;

final class RegionComposer {
    private RegionComposer(){}
    static final Op[] MODES={Op.CURVE,Op.CONFIG,Op.RANDOM};
    static final String[] NOISE={"白噪声","柏林噪声","蓝噪声"};
    static final Settings curve=new Settings(),config=new Settings(),random=new Settings();
    static int mode;
    static boolean replace,skip,custom,saving;
    static Point anchor;
    static Phrase pendingSave,loaded;
    static String seed="";
    static {
        config.phrase=NotePhrases.PRESETS.getFirst();
        random.seed=fresh();
    }
    private static long fresh(){return ThreadLocalRandom.current().nextLong(1_000_000_000);}
    static void roll(){
        long prior=random.seed;
        do{random.seed=fresh();}while(random.seed==prior);
        if(!seed.isBlank())seed=Long.toString(random.seed);
    }
    static boolean picking(){return custom&&config.phrase==null;}
    static void select(Phrase phrase,boolean own){
        if(phrase==null)anchor=null;
        custom=own;pendingSave=null;
        if(own)loaded=phrase;
        config.phrase=phrase;
        config.interval=phrase==null?.25:phrase.interval();
        config.alternate=false;
    }
    static Settings bind(Settings value,Settings area){
        value.a=area.a;value.b=area.b;value.target=area.target;value.range=area.range;
        value.expand=area.expand;value.mask=area.mask;value.replace=replace;value.skip=skip;
        if(value==config){value.a=anchor;value.b=null;value.target=anchor;value.mask=15;}
        return value;
    }
    static Settings request(Settings area,Op op){
        var data=bind(switch(op){case CONFIG->config;case RANDOM->random;default->curve;},area);
        if(op==Op.RANDOM && !seed.isBlank()){
            try{data.seed=Long.parseLong(seed.trim());}
            catch(NumberFormatException invalid){throw new IllegalArgumentException("随机数须为整数，留空自动生成");}
        }
        require(op!=Op.CONFIG || data.phrase!=null,"请读取当前选区或应用预设");
        if(op==Op.CONFIG)require(anchor!=null,"请点击轨道设置起点");
        data.op=op;
        return data;
    }
    static String beats(double n){return String.format(Locale.ROOT,"%.4f",n).replaceAll("0+$","").replaceAll("[.]$","");}
    static String fraction(double n){
        for(int d=1;d<=4096;d++)if(Math.abs(n*d-Math.round(n*d))<1e-7)return Math.round(n*d)+"/"+d;
        return beats(n);
    }
    static String summary(Op action){
        return switch(action){
            case CURVE -> curve.curve.label+" · "+fraction(curve.interval)+" Beat";
            case CONFIG -> config.phrase==null?"自定义 · 待读取":config.phrase.name()+" · "+beats(config.phrase.duration()*config.interval/config.phrase.interval())+" Beat";
            case RANDOM -> NOISE[random.noise.ordinal()]+" · "+fraction(random.interval)+" Beat";
            default -> action.label;
        };
    }
}
