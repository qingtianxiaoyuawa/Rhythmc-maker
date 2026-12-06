package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import cn.qingtianxiaoyu.rhythmcmaker.client.ChartMenuScreen;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import imgui.ImGui;
import imgui.type.ImInt;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class ChartMenuExportRegression {
    public static void main(String[] args) throws Exception {
        System.setProperty("fabric.development", "true");
        System.setProperty(net.fabricmc.loader.impl.util.SystemProperties.UNIT_TEST, "true");
        var knot = new net.fabricmc.loader.impl.launch.knot.Knot(net.fabricmc.api.EnvType.CLIENT);
        var loader = knot.init(new String[0]);
        knot.addToClassPath(
                Path.of(
                        ChartMenuExportRegression.class
                                .getProtectionDomain()
                                .getCodeSource()
                                .getLocation()
                                .toURI()));
        loader.loadClass(ChartMenuExportRegression.class.getName())
                .getMethod("runProbe")
                .invoke(null);
    }

    public static void runProbe() throws Exception {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        var menuStack = new ItemStack(RhythmcMaker.CHART_MENU_ITEM);
        var old = Registries.ITEM.get(Identifier.of("rhythmc_maker", "export"));
        check(old != Items.AIR, "old inventory ID must remain decodable");
        var inventory = new SimpleInventory(12);
        inventory.setStack(0, menuStack);
        inventory.setStack(4, new ItemStack(old));
        inventory.setStack(10, new ItemStack(old));
        inventory.setStack(8, new ItemStack(Items.ELYTRA));
        var retire =
                RhythmcMaker.class.getDeclaredMethod("removeRetiredExportItem", Inventory.class);
        retire.setAccessible(true);
        check(
                (boolean) retire.invoke(null, inventory)
                        && inventory.getStack(4).isEmpty()
                        && inventory.getStack(10).isEmpty(),
                "legacy export stacks still issued");
        check(
                inventory.getStack(0) == menuStack
                        && inventory.getStack(8).isOf(Items.ELYTRA)
                        && !(boolean) retire.invoke(null, inventory),
                "cleanup affected other slots");

        var fill = RhythmcMaker.class.getDeclaredMethod("fillMoreOptionsHotbar", Inventory.class);
        fill.setAccessible(true);
        fill.invoke(null, inventory);
        check(
                inventory.getStack(4).isEmpty()
                        && inventory.getStack(3).isOf(RhythmcMaker.NOTE_WORKSPACE_ITEM)
                        && inventory.getStack(7).isOf(RhythmcMaker.SETTINGS_ITEM)
                        && inventory.getStack(8).isOf(RhythmcMaker.MORE_OPTIONS_RETURN_ITEM),
                "export slot or neighboring tools incorrect");

        var chart = new ChartManifest();
        chart.id = "probe-menu-export";
        chart.title = "Menu probe";
        chart.artist = "Author";
        chart.charter = "Tester";
        chart.difficulty = "world";
        chart.bpm = 120;
        chart.tracks.add(new ChartManifest.Track(0));
        chart.tracks.add(new ChartManifest.Track(3));
        var note = new ChartManifest.Note();
        note.id = "tracked-note";
        note.beat = 7.5;
        note.type = 0;
        note.trackId = 3;
        note.x = 1;
        note.y = 66;
        note.z = -33;
        chart.notes.add(note);
        var event =
                JsonParser.parseString(
                                "{\"eventType\":\"MESSAGE\",\"beat\":2,\"properties\":{\"contents\":[\"hello\"]}}")
                        .getAsJsonObject();
        chart.effects.add(event);
        chart.effectEditorLayout = new EffectEditorLayout();
        chart.effectEditorLayout.second = new EffectEditorLayout();
        var cacheField = RhythmcMaker.class.getDeclaredField("CHART_CACHE_BY_ID");
        cacheField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var cache = (Map<String, Object>) cacheField.get(null);
        var constructor =
                Class.forName(RhythmcMaker.class.getName() + "$CachedChartState")
                        .getDeclaredConstructor(ChartManifest.class);
        constructor.setAccessible(true);
        check(
                cache.putIfAbsent(chart.id, constructor.newInstance(chart)) == null,
                "unexpected fixture collision");
        try {
            var menu = RhythmcMaker.activeChartMenuSnapshot(null, chart.id);
            check(
                    menu.effects.isEmpty() && menu.notes.getFirst().trackId != 3,
                    "fixture must exercise the partial menu snapshot");
            var getExport =
                    Class.forName("cn.qingtianxiaoyu.rhythmcmaker.client.ClientChartAccess")
                            .getDeclaredMethod(
                                    "exportSnapshot",
                                    net.minecraft.server.MinecraftServer.class,
                                    String.class,
                                    String.class,
                                    net.minecraft.registry.RegistryKey.class);
            getExport.setAccessible(true);
            var dimension = cn.qingtianxiaoyu.rhythmcmaker.ChartDimensionManager.key(menu.id);
            var full = (ChartManifest) getExport.invoke(null, null, menu.id, menu.id, dimension);
            for (boolean wrongWorld : new boolean[] {true, false}) {
                try {
                    getExport.invoke(
                            null,
                            null,
                            menu.id,
                            wrongWorld ? menu.id : "another-chart",
                            wrongWorld ? net.minecraft.world.World.OVERWORLD : dimension);
                    throw new AssertionError("export accepted wrong chart/world");
                } catch (java.lang.reflect.InvocationTargetException expected) {
                    check(
                            expected.getCause() instanceof java.io.IOException,
                            "wrong export gate failure");
                }
            }
            check(full.effectEditorLayout.second != null, "layout lost");
            note.beat = 99;
            event.addProperty("beat", 99);
            var directory = Files.createTempDirectory("chart-menu-export-");
            var chartFile = directory.resolve("world.rmcc");
            try {
                Rhythmc3Exporter.writeChart(directory, full, "");
                JsonObject official =
                        JsonParser.parseString(Files.readString(chartFile)).getAsJsonObject();
                var tracks = official.getAsJsonArray("tracks");
                check(
                        tracks.size() == 2
                                && tracks.get(1)
                                                .getAsJsonObject()
                                                .getAsJsonArray("notes")
                                                .get(0)
                                                .getAsJsonObject()
                                                .get("beat")
                                                .getAsDouble()
                                        == 7.5,
                        "export lost original note/track");
                check(
                        official.getAsJsonArray("effects")
                                        .get(0)
                                        .getAsJsonObject()
                                        .get("beat")
                                        .getAsInt()
                                == 2,
                        "export lost the effect or shared mutable source");
            } finally {
                Files.deleteIfExists(chartFile);
                Files.deleteIfExists(directory);
            }
            if (System.getProperty("os.name").startsWith("Windows")) drawMenu(menu);
        } finally {
            cache.remove(chart.id);
        }
        System.out.println(
                "Chart menu export: retired item only, full independent note/track/effect/layout"
                        + " snapshot and native wide/narrow page verified");
    }

    private static void drawMenu(ChartManifest summary) throws Exception {
        var render =
                Class.forName("cn.qingtianxiaoyu.rhythmcmaker.client.ChartExportPage")
                        .getDeclaredMethod("render", ChartManifest.class, boolean.class);
        render.setAccessible(true);
        var labels = ChartMenuScreen.class.getDeclaredField("PAGE_LABELS");
        labels.setAccessible(true);
        var id = ChartMenuScreen.class.getDeclaredField("PAGE_EXPORT");
        id.setAccessible(true);
        check(
                "导出".equals(((String[]) labels.get(null))[id.getInt(null)]),
                "export not in the chart menu navigation");
        for (int width : new int[] {1080, 415}) {
            ImGui.createContext();
            try {
                var io = ImGui.getIO();
                io.setIniFilename(null);
                io.setDisplaySize(width, 620);
                io.setDeltaTime(1f / 60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
                for (var current : new ChartManifest[] {null, summary}) {
                    for (int i = 0; i < 2; i++) {
                        ImGui.newFrame();
                        ImGui.setNextWindowSize(width - 16, 450);
                        ImGui.begin("chart-export-probe");
                        try {
                            render.invoke(null, current, i == 0);
                        } finally {
                            ImGui.end();
                        }
                        ImGui.render();
                    }
                    check(ImGui.getDrawData().getTotalVtxCount() > 0, "empty export page");
                }
            } finally {
                ImGui.destroyContext();
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
