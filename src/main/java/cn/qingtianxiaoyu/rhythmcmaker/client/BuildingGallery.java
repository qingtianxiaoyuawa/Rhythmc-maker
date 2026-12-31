package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import imgui.ImGui;
import imgui.type.ImString;

/** The client receives six tiny depth-buffer renders, never a full structure or a filesystem path. */
final class BuildingGallery {
    private final ImString search=new ImString(128);
    private String group="",selected="平原村庄",parentTitle="平原村庄";
    private int page;
    void open(boolean saved){
        group=saved?"presets":"";
        search.set("");
        load(0);
    }
    private void load(int p){
        page=p;
        browse(group,p,search.get());
    }
    boolean draw(boolean saved){
        if(!saved && !group.isEmpty()){
            if(ImGui.button("全部结构"))open(false);
            ImGui.sameLine();
            if(ImGui.button("选完整结构") && !group.isEmpty()){
                s.structure=group;selected=parentTitle;return true;
            }
        }
        float gap=ImGui.getStyle().getItemSpacingX();
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-62-gap));
        if(ImGui.inputTextWithHint("##find-build",saved?"搜索预设名称":group.isEmpty()?"搜索结构名称或 ID":"搜索部件，如铁匠铺",search))load(0);
        ImGui.sameLine();
        if(ImGui.button("刷新",62,0))load(0);
        var list=gallery;
        if(list==null){
            ImGui.textDisabled("正在读取建筑…");
            return false;
        }
        int pages=Math.max(1,(list.count()+5)/6);
        ImGui.beginDisabled(page==0);
        if(ImGui.button("上一页"))load(page-1);
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.textDisabled((list.page()+1)+" / "+pages+"    "+list.count()+" 项");
        ImGui.sameLine();
        ImGui.beginDisabled(page+1>=pages);
        if(ImGui.button("下一页"))load(page+1);
        ImGui.endDisabled();
        if(list.entries().isEmpty()){
            ImGui.textWrapped(saved?"没有匹配的建筑。可在设置中保存 A/B 选区，或输入旧预设名称。":"没有匹配的结构");
            return false;
        }
        float width=ImGui.getContentRegionAvailX();
        int columns=width>=430?3:2;
        float cell=(width-(columns-1)*gap)/columns;
        Building chosen=null;
        for(int i=0;i<list.entries().size();i++){
            var entry=list.entries().get(i);
            if(i%columns!=0)ImGui.sameLine();
            boolean full=entry.id().equals(group);
            boolean on=entry.id().equals(saved?s.name:s.structure);
            if(card(entry,cell,on,full,i))chosen=entry;
        }
        if(chosen!=null){
            if(saved)s.name=chosen.id();
            else{
                s.structure=chosen.id();
                selected=chosen.title();
                if(group.isEmpty()){
                    group=chosen.id();parentTitle=chosen.title();
                    search.set("");load(0);
                }
            }
            return true;
        }
        return false;
    }
    String selection(){return selected;}
    private boolean card(Building entry,float width,boolean on,boolean full,int i){
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        float height=100+ImGui.getFontSize();
        boolean click=ImGui.invisibleButton("##card-"+i,width,height);
        if(!ImGui.isItemVisible())return false;
        boolean hover=ImGui.isItemHovered();
        var pen=ImGui.getWindowDrawList();
        pen.pushClipRect(x,y,x+width,y+height,true);
        pen.addRectFilled(x,y,x+width,y+height,on?0xff543c35:hover?0xff493729:0xff32251a,6);
        if(on)pen.addRect(x+1,y+1,x+width-1,y+height-1,0xffffbbce,6);
        int texture=BuildingImages.texture(entry);
        if(texture!=0){
            float ratio=BuildingImages.aspect(entry);
            float w=Math.min(width-18,84*ratio),h=w/ratio,l=x+(width-w)*.5f,t=y+48-h/2;
            pen.addImage(texture,l,t,l+w,t+h);
        }else pen.addText(x+9,y+28,0xffcfb9a7,entry.width()==0?"无可见方块":"渲染中…");
        String caption=full?"完整结构":entry.title();
        var extent=new imgui.ImVec2();ImGui.calcTextSize(extent,caption);float t=extent.x;
        while(t>width-14 && caption.length()>2){
            caption=caption.substring(0,caption.length()-2)+"…";
            ImGui.calcTextSize(extent,caption);t=extent.x;
        }
        pen.addText(x+(width-t)/2,y+94,on?0xffffbbce:0xfffdf6ef,caption);
        pen.popClipRect();
        if(hover){
            ImGui.beginTooltip();
            ImGui.textUnformatted(entry.title()+"    "+entry.width()+" × "+entry.height()+" × "+entry.depth());
            if(texture!=0){
                float aspect=BuildingImages.aspect(entry);
                float w=Math.min(Math.min(380,ImGui.getIO().getDisplaySizeX()*.46f),
                        Math.min(228,ImGui.getIO().getDisplaySizeY()*.42f)*aspect);
                float l=ImGui.getCursorScreenPosX(),top=ImGui.getCursorScreenPosY();
                ImGui.getWindowDrawList().addImage(texture,l,top,l+w,top+w/aspect);
                ImGui.dummy(w,w/aspect);
            }
            if(!entry.id().equals(entry.title()))ImGui.textDisabled(entry.id());
            ImGui.endTooltip();
        }
        return click && entry.width()>0;
    }
}
