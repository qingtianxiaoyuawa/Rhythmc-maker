package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImGui;
import imgui.type.ImInt;

/** General Maker guide. Each timeline owns its detailed bindings. */
final class SettingsHelpPage {
    private static final String[] TOPICS={"用法指引","快捷键","常用命令"};
    private final ImInt topic=new ImInt();
    private String copied;
    // Shared identifiers for the formatter. Only effect timelines render the table.
    static final String CODES=TimelineHelp.CODES;
    static final String[] NAMES=TimelineHelp.NAMES;
    record Entry(String label,String meaning,String example) {
        Entry(String label,String meaning){this(label,meaning,null);}
    }
    record Section(String title,Entry... entries) {}
    static final Section[] COMMANDS={
        new Section("大厅导航",new Entry("/hub","离开当前谱面，返回制谱器大厅。","/hub"))
    };
    private static final Section[] GUIDE={
        new Section("制作第一张谱面",
            new Entry("创建或导入","在大厅新建谱面，选择音频并设置 BPM 和偏移。已有 RhythMC 3.0 谱面也可以直接导入。"),
            new Entry("对齐节奏","试听音乐，检查拍点是否落在节奏上。遇到变速歌曲，在轨道编辑器的「全谱 BPM」中添加变化点。"),
            new Entry("编排音符","在制谱器轨道上放置 Tap、Hold 等音符。用区域编辑器选取一段，批量调整属性或按曲线、配置生成音符。")),
        new Section("设计表现",
            new Entry("轨道与特效","用轨道事件控制移动、旋转与缩放。在特效编辑器中加入标题、文字动画、烟花和药水效果。"),
            new Entry("场景与外观","场景编辑用于搭建谱面的播放环境。大厅的外观工坊只改变本机的制谱器轨道与平台样式。")),
        new Section("试听与分享",
            new Entry("检查与导出","从需要检查的拍点开始播放，确认判定、轨道和特效配合无误。保存后导出 RhythMC 3.0 谱面。"))
    };
    private static final Section[] KEYS={
        new Section("制谱时",
            new Entry("H","打开设置。"),
            new Entry("快捷工具键（默认 Tab）","短按打开最近使用的工具，长按选择，松开确认。在制谱器设置可更改。"),
            new Entry("Ctrl + M / Alt + ← 或 →","添加书签 / 跳至相邻书签。"),
            new Entry("Ctrl + Z / Ctrl + Y","撤销 / 重做当前环境的操作。Ctrl + S 保存谱面。"),
            new Entry("手持播放物品时 Shift + 右键","打开播放设置，按住 Shift 拖动波形设置区间。"),
            new Entry("I / O / L","播放时设入点、设出点、切换循环。Shift + L 清除区间。"),
            new Entry("X / Alt + X","正式播放时切换轨道轮廓 / 判定路径。"),
            new Entry("按住 B","有多条轨道时打开轨道轮盘。滚轮翻页，松开切换，Esc 取消。"),
            new Entry("左 Alt + 滚轮","调整播放起点。向上增加一拍，向下减少一拍。"),
            new Entry("左 Alt + 右键方块","把人物所在拍设为播放起点。"),
            new Entry("Q","手持 Hold 或 Hold 组时切换工具。已有组头时先取消本次放置。"),
            new Entry("Ctrl + 1 / 2 / 3 / 4","可飞行时切换为 1、2、4、8 倍飞行速度。")),
        new Section("外观工坊",
            new Entry("左键 / 右键","挖掘 / 放置装饰方块。播放初始平台只读，自动同步制谱器起点平台。"),
            new Entry("中键 / 第 9 格右键","选取方块 / 打开外观工坊菜单。"),
            new Entry("Ctrl + Z / Ctrl + Y","撤销 / 恢复一次外观修改。"))
    };
    void render(){
        topic.set(Math.clamp(topic.get(),0,TOPICS.length-1));
        topic.set(InspectorPanel.tabs("settings-guide",TOPICS,topic.get()));
        ImGui.spacing();
        if(topic.get()==1)ImGui.textWrapped("以下为默认按键，可在 Minecraft 控制设置中查看已修改的绑定。");
        for(var section:topic.get()==0?GUIDE:topic.get()==1?KEYS:COMMANDS){
            TimelineHelp.heading(section.title());
            for(var entry:section.entries()){
                TimelineHelp.row(entry.label(),entry.meaning());
                if(entry.example()!=null&&ImGui.smallButton(entry.example().equals(copied)?"已复制":"复制命令")){
                    ImGui.setClipboardText(entry.example());copied=entry.example();
                }
            }
        }
    }
}
