package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;

/** World-grid displacement. Rotate the view to change the next step, never the accumulated offset. */
record RegionPlacement(Op tool,int x,int y,int z) {
    RegionPlacement {
        require(tool==Op.DUPLICATE || tool==Op.MOVE,"请选择复制粘贴或移动");
    }

    static Point direction(double x,double y,double z){
        double ax=Math.abs(x),ay=Math.abs(y),az=Math.abs(z);
        if(ay>=ax && ay>=az)return new Point(0,y<0?-1:1,0);
        if(ax>az)return new Point(x<0?-1:1,0,0);
        return new Point(0,0,z<0?-1:1);
    }
    RegionPlacement step(Point axis,int steps){
        return new RegionPlacement(tool,Math.clamp(x+axis.x()*steps,-256,256),
                Math.clamp(y+axis.y()*steps,-256,256),Math.clamp(z+axis.z()*steps,-100000,100000));
    }
    boolean origin(){return x==0 && y==0 && z==0;}
    Settings request(Settings source,Bounds bounds){
        Settings data=source.copy();
        data.op=tool;
        data.dx=x;data.dy=y;data.dz=z;
        data.moveAbsolute=false;
        data.absolute=false;
        data.shift=bounds.divisions()>0?-z/(double)bounds.divisions():0;
        return data;
    }
    private static String signed(int value){return value>0?"+"+value:Integer.toString(value);}
    String offset(int divisions){
        return "X "+signed(x)+"   Y "+signed(y)+(divisions==0?"   Z "+signed(z):"   "+signed(-z)+"/"+divisions+" 拍");
    }
    static String axisName(Point dir,boolean scene){
        if(dir.x()!=0)return dir.x()>0?"+X":"−X";
        if(dir.y()!=0)return dir.y()>0?"+Y":"−Y";
        if(scene)return dir.z()>0?"+Z":"−Z";
        return dir.z()>0?"前移一分拍":"后移一分拍";
    }
}
