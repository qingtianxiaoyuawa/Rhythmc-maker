package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class ItemPickerScreen extends Screen {
    static void drawCover(DrawContext context, String itemId, float screenX, float screenY, float screenSize) {
        if (context == null) return;
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        var matrices = context.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(screenX / scale, screenY / scale);
            matrices.scale(screenSize / scale / 16.0f, screenSize / scale / 16.0f);
            context.drawItem(ClientChartAccess.coverStack(itemId), 0, 0);
        } finally { matrices.popMatrix(); }
    }

    private final Screen parent;
    private final Consumer<ItemStack> onSelected;
    private final Predicate<Item> filter;
    private final ImString search = new ImString(128);
    private final ItemSearchIndex searchIndex = new ItemSearchIndex();
    private final List<ItemEntry> items;

    ItemPickerScreen(Screen parent, Consumer<ItemStack> onSelected) {
        this(parent, onSelected, item -> true);
    }

    ItemPickerScreen(Screen parent, Consumer<ItemStack> onSelected, Predicate<Item> filter) {
        super(Text.literal(parent instanceof RegionScreen ? "选择方块" : "选择物品图标"));
        this.parent = parent;
        this.onSelected = onSelected;
        this.filter = filter;
        this.items = loadItems();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (!ImGuiRuntime.beginFrame(MinecraftClient.getInstance())) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            float width = Math.max(1.0f, Math.min(displayWidth - 24.0f, 704.0f));
            float height = Math.max(1.0f, Math.min(displayHeight - 24.0f, 562.0f));
            ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f, ImGuiCond.Always);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Always);
            boolean visible = ImGui.begin(getTitle().getString()+"###chart-cover-picker", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoBackground | ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse);
            if (visible) { PanelBackdrop.window(context, false); renderPicker(context); }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
        }
    }

    private void renderPicker(DrawContext context) {
        float gap=ImGui.getStyle().getItemSpacingX();
        float line=ImGui.getFrameHeightWithSpacing();
        ImGui.setNextItemWidth(Math.max(1,ImGui.getContentRegionAvailX()-gap-66));
        boolean reset=ImGui.inputTextWithHint("##cover-search","搜索名称、拼音或物品 ID",search);
        ImGui.sameLine();
        if(ImGui.button("清空",66,0)){search.set("");reset=true;}
        List<ItemEntry> matches=filteredItems();
        float height=Math.max(1,ImGui.getContentRegionAvailY()-line);
        ItemEntry hovered=null, chosen=null;
        if(ImGui.beginChild("item-grid##picker",0,height,true,ImGuiWindowFlags.NoBackground|ImGuiWindowFlags.AlwaysVerticalScrollbar)){
            PanelBackdrop.window(context,true);
            if(reset)ImGui.setScrollY(0);
            float width=ImGui.getContentRegionAvailX();
            int columns=Math.max(1,(int)((width+gap)/(46+gap)));
            float cell=(float)Math.floor((width+gap)/columns-gap);
            float pitch=cell+ImGui.getStyle().getItemSpacingY();
            int rows=(matches.size()+columns-1)/columns;
            float origin=ImGui.getCursorPosY(),left=ImGui.getCursorPosX();
            float top=ImGui.getWindowPosY()+2,bottom=top+ImGui.getWindowHeight()-4;
            float scale=(float)MinecraftClient.getInstance().getWindow().getScaleFactor();
            int first=Math.max(0,(int)(ImGui.getScrollY()/pitch)-1);
            int end=Math.min(rows,first+(int)Math.ceil(height/pitch)+3);
            context.enableScissor((int)Math.ceil(ImGui.getWindowPosX()/scale),(int)Math.ceil(top/scale),
                    (int)((ImGui.getWindowPosX()+ImGui.getWindowWidth())/scale),(int)(bottom/scale));
            try{
                for(int index=first*columns;index<Math.min(end*columns,matches.size());index++){
                    ItemEntry entry=matches.get(index);
                    ImGui.setCursorPos(left+index%columns*(cell+gap),origin+index/columns*pitch);
                    float x=ImGui.getCursorScreenPosX(), y=ImGui.getCursorScreenPosY();
                    if(ImGui.invisibleButton("##item-"+entry.id(),cell,cell))chosen=entry;
                    if(!ImGui.isItemVisible())continue;
                    boolean hot=ImGui.isItemHovered() || ImGui.isItemFocused();
                    if(hot)hovered=entry;
                    if(y>=top && y+cell<=bottom)PanelBackdrop.card(context,x,y,cell,cell,hot?0xff38618b:0xff223246);
                    float icon=Math.min(32,cell-6),pad=(cell-icon)/2;
                    if(y+pad<top || y+pad+icon>bottom)continue;
                    var matrices=context.getMatrices();
                    matrices.pushMatrix();
                    try{
                        matrices.translate((x+pad)/scale,(y+pad)/scale);
                        matrices.scale(icon/scale/16,icon/scale/16);
                        context.drawItem(entry.item().getDefaultStack(),0,0);
                    }finally{matrices.popMatrix();}
                }
            }finally{context.disableScissor();}
            ImGui.setCursorPos(left,origin);
            if(rows==0)ImGui.textDisabled("没有匹配结果，请更换关键词。");
            else ImGui.dummy(1,rows*pitch);
        }
        ImGui.endChild();
        boolean cancel=ImGui.button("取消",66,0);
        ImGui.sameLine();
        ImGui.alignTextToFramePadding();
        ImGui.textDisabled(matches.size()+" 项");
        if(hovered!=null){
            ImGui.sameLine();
            ImGui.textUnformatted(hovered.name()+"   "+hovered.id());
        }
        if(chosen!=null)onSelected.accept(chosen.item().getDefaultStack());
        if(cancel || chosen!=null)MinecraftClient.getInstance().setScreen(parent);
    }

    private List<ItemEntry> filteredItems() {
        String query = search.get();
        if (query.isBlank()) return items;
        return items.stream().filter(entry -> searchIndex.matches(entry.id(), entry.name(), entry.pinyin(), query)).toList();
    }

    private List<ItemEntry> loadItems() {
        List<ItemEntry> items = new ArrayList<>();
        Registries.ITEM.forEach(item -> {
            if (!item.getDefaultStack().isEmpty() && !isMakerMenuItem(item) && filter.test(item)) {
                String id = Registries.ITEM.getId(item).toString();
                String name = item.getName().getString();
                items.add(new ItemEntry(item, id, name, searchIndex.pinyin(name)));
            }
        });
        return List.copyOf(items);
    }

    private static boolean isMakerMenuItem(Item item) {
        String id = Registries.ITEM.getId(item).toString();
        return id.startsWith("rhythmc_maker:");
    }

    private record ItemEntry(Item item, String id, String name, String pinyin) {}

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.isEscape()) { MinecraftClient.getInstance().setScreen(parent); return true; }
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) { return true; }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) { }

    @Override
    public void close() { MinecraftClient.getInstance().setScreen(parent); }

    @Override
    public void removed() { ImGuiRuntime.discardPendingDrawData(); }
}
