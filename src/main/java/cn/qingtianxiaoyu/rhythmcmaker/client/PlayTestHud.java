package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import java.util.Locale;

final class PlayTestHud {
    static final int[] COLOR={0xffff751e,0xff6294ff,0xff52df88,0xffaaaaaa};
    // The judge already returns integral thousandths. Avoid building a
    // Formatter for every HUD row, while retaining rounding for other callers.
    static String percent(double acc){
        long value = Math.round(acc * 1000);
        if (value < 0 || value > 100000 || Math.abs(value - acc*1000) > 1e-7 || !Double.isFinite(acc))
            return String.format(Locale.ROOT,"%.3f%%",acc);
        long digits = value % 1000;
        return (value / 1000) + "." + (digits < 10 ? "00" : digits < 100 ? "0" : "") + digits + "%";
    }
    private static String two(int value) { return value < 10 ? "0"+value : Integer.toString(value); }
    static String time(double seconds){
        int t=(int)seconds;
        return t < 0 ? String.format(Locale.ROOT,"%02d:%02d",t/60,t%60) : two(t/60)+":"+two(t%60);
    }
    static String line(int index,PlayTest game){
        return switch(index){
            case 1->"连击  §e"+(game==null?"326 §7/ §6412":game.combo+" §7/ §6"+game.maxCombo);
            case 2->"准度  §d"+(game==null?"40.125% §7/ §d99.625%":percent(game.acc())+" §7/ §d"+percent(game.possible()));
            case 3->"统计  §e"+(game==null?"510 P  §a6 G  §c1 M":game.perfect+" P  §a"+game.great+" G  §c"+game.miss+" M");
            case 4->"已完成  §b"+(game==null?"517 / 1284":game.hits.size()+" / "+game.total());
            default->"";
        };
    }
    static void render(DrawContext ctx,PlayTest game,PlayTestRecords book,boolean playing,long stamp){
        var font=MinecraftClient.getInstance().textRenderer;
        int w=ctx.getScaledWindowWidth(),h=ctx.getScaledWindowHeight(),mid=w/2;
        var opt=book.options;
        double seconds=game.link.seconds;
        double progress=Math.clamp(seconds/Math.max(.001,game.end),0,1);
        int width=Math.min(146,w/3);
        int y=Math.max(28,h/2-50);
        int left=w-width-4;
        int lineHeight=Math.max(10,font.fontHeight+1);
        int hintY=y+36+lineHeight*opt.lines.length+3;
        int bottom=game.link.setup.auto()?hintY+lineHeight+3:Math.max(y+88,hintY);
        ctx.fill(left,y-3,w-1,bottom,0x90090810);
        ctx.fill(left,y-3,w-1,y+9,0xb3172532);
        if(game.link.setup.auto()){
            ctx.fill(left,y-3,w-1,y+10,0xff694409);
            ctx.drawCenteredTextWithShadow(font,"§e§lAUTOPLAY",left+width/2,y,0xffffffff);
            String hint=game.assistingHold()?"HOLD · 自动跟随":"自由移动 · 自行闪避";
            ctx.drawCenteredTextWithShadow(font,font.trimToWidth(hint,width-4),left+width/2,hintY,0xffffdd88);
        }else ctx.drawCenteredTextWithShadow(font,"§bRhythMC",left+width/2,y,0xffffffff);
        y+=13;
        ctx.drawTextWithShadow(font,"§a"+font.trimToWidth(book.chart.title+"  Lv."+book.chart.level,width-6),left+4,y,0xffffffff);
        ctx.drawTextWithShadow(font,"§b"+time(seconds)+" §7/ §3"+time(game.end)+"  §6"+(int)(progress*100)+"%",left+4,y+11,0xffffffff);
        y+=23;
        for(int row:opt.lines){
            ctx.drawTextWithShadow(font,font.trimToWidth(line(row,game),width-6),left+4,y,0xffffffff);
            y+=lineHeight;
        }
        if(opt.bar!=0){
            double part=switch(opt.bar){
                case 1->progress;case 2->game.hits.size()/(double)game.total();
                case 3->game.acc()/100;default->game.possible()/100;
            };
            String label=switch(opt.bar){
                case 1->time(seconds)+" / "+time(game.end);case 2->game.hits.size()+" / "+game.total();
                case 3,4->percent(part*100)+"  "+PlayTest.rank(part*100);default->game.miss!=0?"连击中断":game.great==0?"ALL PERFECT":"FULL COMBO";
            };
            ctx.drawCenteredTextWithShadow(font,label,mid,4,0xffffffff);
            int x=Math.min(92,mid-6);
            ctx.fill(mid-x,15,mid+x,20,0xcc242633);
            ctx.fill(mid-x,15,mid-x+(int)(part*2*x),20,opt.bar==5?(game.miss>0?0xffee5664:game.great==0?0xffffd44c:0xff52df88):0xff4ccbe7);
        }
        if(!playing){
            ctx.drawCenteredTextWithShadow(font,game.link.ready?"§e§lGET READY...":"正在准备播放区…",mid,h/2-26,0xffffffff);
        }else if(opt.indicator!=2 && game.last>=0 && System.nanoTime()-stamp<440_000_000L){
            int row=opt.indicator==0?h/2+18:h-67;
            ctx.drawCenteredTextWithShadow(font,"§l"+PlayTest.LABEL[game.last]+(game.combo>=5?"  §f"+game.combo+" COMBO":""),mid,row,COLOR[game.last]);
        }
    }
}
