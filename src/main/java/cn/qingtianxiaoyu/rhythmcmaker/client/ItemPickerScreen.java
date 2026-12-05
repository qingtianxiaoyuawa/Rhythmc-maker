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
        super(Text.literal("选择物品"));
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
            float width = Math.max(1.0f, Math.min(displayWidth - 24.0f, 560.0f));
            float height = Math.max(1.0f, Math.min(displayHeight - 24.0f, 480.0f));
            ImGui.setNextWindowPos((displayWidth - width) * .5f, (displayHeight - height) * .5f, ImGuiCond.Always);
            ImGui.setNextWindowSize(width, height, ImGuiCond.Always);
            ImGui.setNextWindowSizeConstraints(Math.min(360.0f, width), Math.min(260.0f, height), width, height);
            boolean visible = ImGui.begin("选择物品##chart-cover-picker", ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoBackground | ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse);
            if (visible) { fillCurrentWindow(context); renderPicker(context); }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
        }
    }

    private void renderPicker(DrawContext context) {
        ImGui.setNextItemWidth(-1);
        ImGui.inputText("搜索物品##cover-search", search);
        float cellSize = 40.0f;
        float iconSize = 24.0f;
        float spacing = ImGui.getStyle().getItemSpacingX();
        int columns = Math.max(1, (int) ((ImGui.getContentRegionAvailX() + spacing) / (cellSize + spacing)));
        List<ItemEntry> filtered = filteredItems();
        ImGui.text(filtered.size() + " 个物品");
        float gridHeight = Math.max(80.0f, ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing());
        boolean gridVisible = ImGui.beginChild("item-grid##picker", 0, gridHeight, true, ImGuiWindowFlags.NoBackground);
        if (gridVisible) fillCurrentWindow(context);
        if (gridVisible) for (int index = 0; index < filtered.size(); index++) {
            if (index > 0 && index % columns != 0) ImGui.sameLine();
            ItemEntry entry = filtered.get(index);
            Item item = entry.item();
            float x = ImGui.getCursorScreenPosX();
            float y = ImGui.getCursorScreenPosY();
            if (ImGui.invisibleButton("##item-" + Registries.ITEM.getId(item), cellSize, cellSize)) {
                onSelected.accept(new ItemStack(item));
                MinecraftClient.getInstance().setScreen(parent);
            }
            if (ImGui.isItemVisible()) {
                float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
                var matrices = context.getMatrices();
                matrices.pushMatrix();
                matrices.translate((x + (cellSize - iconSize) * .5f) / scale, (y + (cellSize - iconSize) * .5f) / scale);
                matrices.scale(iconSize / scale / 16.0f, iconSize / scale / 16.0f);
                context.drawItem(new ItemStack(item), 0, 0);
                matrices.popMatrix();
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(entry.id());
        }
        ImGui.endChild();
        if (ImGui.button("取消##item-cancel")) MinecraftClient.getInstance().setScreen(parent);
    }

    private void fillCurrentWindow(DrawContext context) {
        fillPanel(context, ImGui.getWindowPosX(), ImGui.getWindowPosY(), ImGui.getWindowSizeX(), ImGui.getWindowSizeY(), 0xF0141820);
    }

    private void fillPanel(DrawContext context, float x, float y, float width, float height, int color) {
        float scale = (float) MinecraftClient.getInstance().getWindow().getScaleFactor();
        context.fill((int) (x / scale), (int) (y / scale), (int) ((x + width) / scale), (int) ((y + height) / scale), color);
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
