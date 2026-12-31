package cn.qingtianxiaoyu.rhythmcmaker.client;

import static cn.qingtianxiaoyu.rhythmcmaker.client.RegionClient.*;
import static cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool.*;
import imgui.ImGui;
import imgui.type.ImString;

import java.util.*;

/** Keep the directory stable while models for visible rows arrive independently. */
final class BuildingGallery {
    private final ImString search=new ImString(128);
    private String group="",selected="平原村庄",parentTitle="平原村庄";
    private int revision,count=-1;
    private boolean reset,failed;
    private final Map<Integer,Building> entries=new HashMap<>();
    private final Map<String,Building> models=new LinkedHashMap<>(128,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Building> e){return size()>128;}
    };
    void open(boolean saved){
        group=saved?"presets":"";
        search.set("");
        reload();
    }
    private void reload(){
        revision++;count=-1;entries.clear();reset=true;failed=false;
    }
    private void fetch(int page){
        int expected=revision;
        browse(group,page,search.get(),list->{
            if(expected!=revision)return;
            if(list==null){failed=true;return;}
            boolean saved=group.equals("presets");
            int index=saved?page*6:page==0?0:(page-1)*galleryBatch(group);
            count=list.count();
            for(Building b:list.entries()){
                if(!saved && b.width()>=0)models.put(b.id(),b);
                entries.put(index++,b);
            }
        });
    }
    private Building at(int i){
        Building b=entries.get(i);
        return b!=null && b.width()<0?models.getOrDefault(b.id(),b):b;
    }
    boolean draw(boolean saved,float limit){
        if(!saved && !group.isEmpty()){
            if(ImGui.button("全部结构"))open(false);
            ImGui.sameLine();
            if(ImGui.button("选完整结构") && !group.isEmpty()){
                s.structure=group;selected=parentTitle;return true;
            }
        }
        float gap=ImGui.getStyle().getItemSpacingX();
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-62-gap));
        if(ImGui.inputTextWithHint("##find-build",saved?"搜索预设名称":group.isEmpty()?"搜索结构名称或 ID":"搜索部件，如铁匠铺",search))reload();
        ImGui.sameLine();
        if(ImGui.button("刷新",62,0)){models.clear();reload();}
        if(failed){ImGui.textDisabled("读取失败，请刷新重试");return false;}
        if(count<0)fetch(0);
        if(count==0){
            ImGui.textWrapped(saved?"没有匹配的建筑。可在设置中保存 A/B 选区，或输入旧预设名称。":"没有匹配的结构");
            return false;
        }
        float width=Math.max(1,ImGui.getContentRegionAvailX());
        int columns=Math.clamp((int)((width-14+gap)/155),2,5);
        float picture=Math.clamp((width/columns-10)*.68f,96,148);
        float gapY=ImGui.getStyle().getItemSpacingY();
        float pitch=picture+ImGui.getFontSize()+18+gapY;
        int rows=count<0?3:Math.ceilDiv(count,columns);
        float room=Math.max(88,limit>0?limit-ImGui.getCursorPosY()-ImGui.getFrameHeightWithSpacing()-24:ImGui.getContentRegionAvailY());
        int fit=Math.min(rows,(int)Math.ceil(room/pitch));
        float compact=(float)Math.floor(room/fit);
        if(fit==1 || compact>=pitch*.8f)pitch=Math.min(pitch,compact);
        float height=pitch-gapY;
        float viewport=Math.min(rows*pitch,room);
        Building chosen=null;
        BuildingImages.beginGrid();
        if(ImGui.beginChild("##building-grid",width,viewport,false)){
            if(reset){ImGui.setScrollY(0);reset=false;}
            float cell=(ImGui.getContentRegionAvailX()-(columns-1)*gap)/columns;
            float top=ImGui.getCursorPosY(),left=ImGui.getCursorPosX();
            int first=Math.max(0,(int)(ImGui.getScrollY()/pitch));
            int last=Math.min(rows,1+(int)((ImGui.getScrollY()+viewport)/pitch));
            int request=-1;
            for(int i=first*columns;i<Math.min(count,(last+1)*columns);i++){
                var entry=at(i);
                if(request<0 && (entry==null || entry.width()<0))request=saved?i/6:1+i/galleryBatch(group);
                if(i>=last*columns){
                    if(entry!=null)BuildingImages.texture(entry);
                    continue;
                }
                ImGui.setCursorPos(left+i%columns*(cell+gap),top+i/columns*pitch);
                if(entry==null){ImGui.dummy(cell,height);continue;}
                boolean on=entry.id().equals(saved?s.name:s.structure);
                if(card(entry,cell,height,on,entry.id().equals(group)))chosen=entry;
            }
            ImGui.setCursorPos(left,top+rows*pitch-ImGui.getStyle().getItemSpacingY()-1);
            ImGui.dummy(1,1);
            if(request>=0)fetch(request);
        }
        ImGui.endChild();
        if(chosen==null)return false;
        if(saved)s.name=chosen.id();
        else{
            s.structure=chosen.id();selected=chosen.title();
            if(group.isEmpty()){
                group=chosen.id();parentTitle=chosen.title();
                search.set("");reload();
            }
        }
        return true;
    }
    String selection(){return selected;}
    private boolean card(Building entry,float width,float height,boolean on,boolean full){
        float x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        boolean click=ImGui.invisibleButton("##card-"+entry.id(),width,height);
        if(!ImGui.isItemVisible())return false;
        boolean hover=ImGui.isItemHovered();
        var pen=ImGui.getWindowDrawList();
        pen.pushClipRect(x,y,x+width,y+height,true);
        pen.addRectFilled(x,y,x+width,y+height,0xff32251a,6);
        if(on || hover)pen.addRectFilled(x+1,y+height-ImGui.getFontSize()-12,x+width-1,y+height-1,on?0xff543c35:0xff493729,5);
        if(on)pen.addRect(x+1,y+1,x+width-1,y+height-1,0xffffbbce,6);
        int texture=BuildingImages.texture(entry);
        if(texture!=0){
            float ratio=BuildingImages.aspect(entry);
            float picture=height-ImGui.getFontSize()-18;
            float w=Math.min(width-16,picture*ratio),h=w/ratio,l=Math.round(x+(width-w)*.5f),t=Math.round(y+7+(picture-h)*.5f);
            pen.addImage(texture,l,t,l+Math.round(w),t+Math.round(h));
        }else if(entry.width()==0 || BuildingImages.failed(entry))pen.addText(x+9,y+28,0xffcfb9a7,"无可见方块");
        else{
            float cx=x+width*.5f,cy=y+(height-ImGui.getFontSize())*.5f;
            pen.addRect(cx-12,cy-10,cx+12,cy+10,0xff665447,4);
            pen.addLine(cx-9,cy+6,cx-2,cy-2,0xff897666,2);
            pen.addLine(cx-2,cy-2,cx+8,cy+6,0xff897666,2);
        }
        String caption=full?"完整结构":entry.title();
        var extent=new imgui.ImVec2();ImGui.calcTextSize(extent,caption);float t=extent.x;
        while(t>width-14 && caption.length()>2){
            caption=caption.substring(0,caption.length()-2)+"…";
            ImGui.calcTextSize(extent,caption);t=extent.x;
        }
        pen.addText(x+(width-t)/2,y+height-ImGui.getFontSize()-6,on?0xffffbbce:0xfffdf6ef,caption);
        pen.popClipRect();
        if(hover){
            ImGui.beginTooltip();
            ImGui.pushTextWrapPos(Math.min(540,ImGui.getIO().getDisplaySizeX()*.49f));
            ImGui.textUnformatted(entry.title()+(entry.width()>0?"    "+entry.width()+" × "+entry.height()+" × "+entry.depth():""));
            if(texture!=0){
                float aspect=BuildingImages.aspect(entry);
                float w=Math.min(Math.min(540,ImGui.getIO().getDisplaySizeX()*.49f),
                        Math.min(350,ImGui.getIO().getDisplaySizeY()*.45f)*aspect);
                float l=ImGui.getCursorScreenPosX(),top=ImGui.getCursorScreenPosY();
                ImGui.getWindowDrawList().addImage(texture,l,top,l+w,top+w/aspect);
                ImGui.dummy(w,w/aspect);
            }
            if(!entry.id().equals(entry.title()))ImGui.textDisabled(entry.id().replace("%","%%"));
            ImGui.popTextWrapPos();
            ImGui.endTooltip();
        }
        return click && entry.width()!=0;
    }
}
