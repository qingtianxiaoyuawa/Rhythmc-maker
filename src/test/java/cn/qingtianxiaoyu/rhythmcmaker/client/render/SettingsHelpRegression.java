package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;

import imgui.ImGui;
import imgui.type.ImInt;

import net.minecraft.util.Formatting;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;

public final class SettingsHelpRegression {
    private static void check(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        Path base = Path.of("src/main/java/cn/qingtianxiaoyu/rhythmcmaker");
        String server = Files.readString(base.resolve("RhythmcMaker.java"));
        var names = new HashSet<String>();
        for (var section : SettingsHelpPage.COMMANDS)
            for (var entry : section.entries()) {
                String command = entry.label().split(" ")[0];
                check(
                        command.startsWith("/") && names.add(command),
                        "missing or repeated command: " + command);
                check(
                        server.contains("CommandManager.literal(\"" + command.substring(1) + "\")"),
                        "unregistered command: " + command);
                check(
                        command.equals(entry.example().split(" ")[0])
                                && !entry.example().contains("<"),
                        "non-runnable example: " + entry.example());
            }
        check(names.equals(java.util.Set.of("/hub")), "only /hub belongs on the commands page");
        check(!Files.readString(base.resolve("client/render/SettingsHelpPage.java")).contains("关于设置输入"),
                "settings input advice does not belong in help");
        check(
                Files.readString(base.resolve("client/render/SettingsImGuiView.java"))
                        .contains("help.render();"),
                "settings entry missing");
        check(
                !Files.readString(base.resolve("client/ChartMenuScreen.java"))
                        .contains("SettingsHelpPage"),
                "help leaked into chart menu");
        var formatter = EffectTextFormatter.getInstance();
        int fallback = 0x123456;
        check(
                SettingsHelpPage.CODES.length() == 16 && SettingsHelpPage.NAMES.length == 16,
                "incomplete table");
        for (char code : SettingsHelpPage.CODES.toCharArray()) {
            var fmt = Formatting.byCode(code);
            check(
                    fmt != null
                            && fmt.isColor()
                            && formatter.preview("&" + code + "样例", fallback).getFirst().color()
                                    == fmt.getColorValue(),
                    "preview/table mismatch: " + code);
        }
        var example = formatter.preview("&6&l副歌&r · &b第二段", fallback);
        check(
                example.size() == 3
                        && example.get(0).color() == 0xffaa00
                        && example.get(0).bold()
                        && example.get(1).color() == fallback
                        && !example.get(1).bold()
                        && example.get(2).color() == 0x55ffff,
                "worked example");
        check(!formatter.preview("&l&cX", fallback).getFirst().bold(), "color should reset styles");
        if (System.getProperty("os.name").startsWith("Windows")) {
            ImGui.createContext();
            try {
                var io = ImGui.getIO();
                io.setIniFilename(null);
                io.setDisplaySize(1200, 820);
                io.setDeltaTime(1f / 60f);
                io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
                var page = new SettingsHelpPage();
                var topic = SettingsHelpPage.class.getDeclaredField("topic");
                topic.setAccessible(true);
                for (int width : new int[] {220, 720})
                    for (int index = 0; index < 4; index++) {
                        ((ImInt) topic.get(page)).set(index);
                        for (int frame = 0; frame < 2; frame++) {
                            ImGui.newFrame();
                            ImGui.setNextWindowSize(width, 380);
                            ImGui.begin("help-layout");
                            page.render();
                            ImGui.end();
                            ImGui.render();
                        }
                        check(
                                ImGui.getDrawData().getTotalVtxCount() > 0,
                                "empty help page " + index);
                    }
            } finally {
                ImGui.destroyContext();
            }
        }
        System.out.println(
                "Settings help: command registration, runnable examples, 16 formatter colors, style"
                    + " reset and four native UI topics passed");
    }
}
