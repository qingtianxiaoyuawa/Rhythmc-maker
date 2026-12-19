package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import java.util.ArrayList;
import java.util.List;

/** Normalised editor segment. Only the sampled official events leave the layout. */
public record StudioBezier(double x1,double y1,double x2,double y2) {
    public static final StudioBezier DEFAULT=new StudioBezier(.25,.1,.75,.9);

    public StudioBezier {
        if(!(0<=x1&&x1<=x2&&x2<=1&&-1<=y1&&y1<=2&&-1<=y2&&y2<=2))
            throw new IllegalArgumentException("贝塞尔控制点越界");
    }
    public static StudioBezier parse(String encoded){
        if(!encoded.startsWith("cubic:")||encoded.length()>128)throw new IllegalArgumentException("曲线格式无效");
        String[] a=encoded.substring(6).split(",",-1);
        if(a.length!=4)throw new IllegalArgumentException("需要两个控制点");
        return new StudioBezier(Double.parseDouble(a[0]),Double.parseDouble(a[1]),Double.parseDouble(a[2]),Double.parseDouble(a[3]));
    }
    public String encode(){return "cubic:"+x1+","+y1+","+x2+","+y2;}
    private static double coordinate(double u,double a,double b){
        double v=1-u;
        return u*(3*v*v*a+3*u*v*b+u*u);
    }
    public double value(double x){
        if(x<=0)return 0;
        if(x>=1)return 1;
        double lo=0,hi=1;
        for(int i=0;i<30;i++){
            double m=(lo+hi)*.5;
            if(coordinate(m,x1,x2)<x)lo=m;else hi=m;
        }
        return coordinate((lo+hi)*.5,y1,y2);
    }
    public List<Double> samples(double beats){
        if(!(beats>=0&&beats<=512))throw new IllegalArgumentException("曲线段过长，请分段");
        List<Double> result=new ArrayList<>();
        visit(result,0,0,1,1,beats,0);
        return result;
    }
    private void visit(List<Double> out,double a,double ya,double b,double yb,double beats,int depth){
        if(out.size()>=8190)throw new IllegalArgumentException("曲线生成事件过多，请缩短范围");
        double m=(a+b)*.5,ym=value(m);
        // Check both quarters too: the midpoint of an S curve can be indistinguishable from a line.
        boolean refine=(b-a)*beats>.125||Math.abs(yb-ya)>.04||Math.abs(ym-(ya+yb)*.5)>.002
                ||Math.abs(value((a+m)*.5)-(.75*ya+.25*yb))>.002
                ||Math.abs(value((m+b)*.5)-(.25*ya+.75*yb))>.002;
        if(refine&&depth<20){
            visit(out,a,ya,m,ym,beats,depth+1);
            visit(out,m,ym,b,yb,beats,depth+1);
        }else out.add(b);
    }
}
