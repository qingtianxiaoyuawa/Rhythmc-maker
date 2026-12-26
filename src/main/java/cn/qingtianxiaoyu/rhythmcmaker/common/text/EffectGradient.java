package cn.qingtianxiaoyu.rhythmcmaker.common.text;

import java.util.*;
import java.util.regex.*;

/** Official <#RRGGBB>text</#RRGGBB> runs. Keep style codes attached to visible characters. */
public final class EffectGradient {
    private EffectGradient() {}
    private static final Pattern TAG=Pattern.compile("</?#[0-9a-fA-F]{6}>");
    private static final Pattern RUN=Pattern.compile("<#([0-9a-fA-F]{6})>((?:(?!</?#[0-9a-fA-F]{6}>).)*?)</#([0-9a-fA-F]{6})>");
    private static final Pattern UNIT=Pattern.compile("(?:(?:[&§][0-9a-fk-orA-FK-OR]|<#[0-9a-fA-F]{6}>))*\\X");
    public record Stop(double at,int rgb) {}
    public static String strip(String text){return TAG.matcher(text).replaceAll("");}
    private static List<String> units(String text){
        var m=UNIT.matcher(text);
        List<String> result=new ArrayList<>();
        while(m.find())result.add(m.group());
        return result;
    }
    public static int mix(int a,int b,double t){
        int rgb=0;
        for(int shift=0;shift<=16;shift+=8)
            rgb|=(int)Math.round(((a>>shift)&255)*(1-t)+((b>>shift)&255)*t)<<shift;
        return rgb;
    }
    public static int sample(List<Stop> stops,double at){
        Stop left=stops.getFirst();
        for(int i=1;i<stops.size();i++){
            Stop right=stops.get(i);
            if(at<=right.at)return mix(left.rgb,right.rgb,Math.clamp((at-left.at)/(right.at-left.at),0,1));
            left=right;
        }
        return left.rgb;
    }
    private static String hex(int rgb){return String.format(Locale.ROOT,"%06X",rgb&0xffffff);}
    public static String markup(String text,List<Stop> stops){
        if(stops.size()<2||stops.size()>8||stops.getFirst().at!=0||stops.getLast().at!=1)
            throw new IllegalArgumentException("渐变需要首尾色标");
        for(int i=1;i<stops.size();i++)if(!(stops.get(i).at-stops.get(i-1).at>=.009999))
            throw new IllegalArgumentException("色标至少相隔 1%");
        var out=new StringJoiner("\n");
        for(String line:strip(text).split("\n",-1)){
            var u=units(line);
            int n=u.size();
            var piece=new StringBuilder();
            int start=0;
            for(int i=1;i<stops.size();i++){
                int end=i==stops.size()-1?n:(int)Math.round(stops.get(i).at*(n-1));
                if(end<=start)continue;
                int from=sample(stops,start/(double)Math.max(1,n-1));
                int to=sample(stops,(end-1)/(double)Math.max(1,n-1));
                piece.append("<#").append(hex(from)).append('>');
                for(int j=start;j<end;j++)piece.append(u.get(j));
                if(end-start>1)piece.append("</#").append(hex(to)).append('>');
                start=end;
            }
            out.add(piece);
        }
        return out.toString();
    }
    public static String expand(String raw){
        if(!raw.contains("</#"))return raw;
        return RUN.matcher(raw).replaceAll(match->{
            var u=units(match.group(2));
            int a=Integer.parseInt(match.group(1),16),b=Integer.parseInt(match.group(3),16);
            var run=new StringBuilder();
            for(int i=0;i<u.size();i++)run.append("<#").append(hex(mix(a,b,i/(double)Math.max(1,u.size()-1)))).append('>').append(u.get(i));
            return Matcher.quoteReplacement(run.toString());
        });
    }
    public static String prefix(String text,double progress){
        if(progress>=1)return text;
        var u=units(expand(text));
        int n=(int)Math.floor(Math.max(0,progress)*u.size()+1e-9);
        // Blank TEXT_DISPLAY is a removal in the seek bootstrap.
        return n==0?"\u200b":String.join("",u.subList(0,n));
    }
}
