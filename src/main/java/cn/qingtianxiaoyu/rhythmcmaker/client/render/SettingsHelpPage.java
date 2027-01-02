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
            new Entry("波形显示","在「显示设置」开启制谱器轨道波形。每次打开默认收起，单击标题展开或收起参数。收起后仍显示波形。"),
            new Entry("指定区间","手持播放物品按 Shift + 右键。实机测试单独选择区间，默认全曲，书签仅用于快速定位。"),
            new Entry("操作历史与快照","在工程管理中按编辑环境查看历史。恢复快照前可先恢复为副本，歌曲或场景文件变化后请使用副本。"),
            new Entry("检查与导出","用谱面检查定位问题，试听确认判定、轨道和特效后保存并导出 RhythMC 3.0 谱面。"))
    };
    private static final Section[] KEYS={
        new Section("制谱时",
            new Entry("H","打开设置。"),
            new Entry("Ctrl + F8","关闭菜单后重试右上角网页界面。连续失败时会自动使用游戏内提示。"),
            new Entry("快捷工具键（默认 Tab）","短按打开最近使用的工具。长按选择，松开确认，移回中心松开取消。"),
            new Entry("Alt + S","在制谱场景中关闭面板后保存当前谱面。"),
            new Entry("M","在当前位置添加书签。"),
            new Entry("Alt + ← / Alt + →","传送到上一枚或下一枚书签。"),
            new Entry("按住 B","有多条轨道时打开轨道轮盘。滚轮翻页，松开切换，Esc 取消。"),
            new Entry("左 Alt + 滚轮","调整播放起点。向上增加一拍，向下减少一拍。"),
            new Entry("左 Alt + 右键方块","把人物所在拍设为播放起点。"),
            new Entry("Q","手持 Hold 或 Hold 组时切换工具。已有组头时先取消本次放置。"),
            new Entry("Ctrl + 1 / 2 / 3 / 4","可飞行时切换为 1、2、4、8 倍飞行速度。")),
        new Section("区域与场景编辑",
            new Entry("R / G","手持区域工具时按 R 打开或关闭面板。操作可用时按生成键（默认 G）应用，输入文字或打开区域设置时除外。"),
            new Entry("左键 / 右键","关闭面板后选取 A / B 点。单点模式用左键设起点。潜行时左键清除选区。"),
            new Entry("Ctrl + 滚轮","调整瞄准距离，范围为 1 至 128 格。"),
            new Entry("Ctrl + C 或 Ctrl + V","关闭面板后，任一组合键都可进入复制放置模式。右键确认，左键或 Esc 取消。"),
            new Entry("Delete","关闭面板且未在放置时，请求删除选区内容。"),
            new Entry("Ctrl + Z","撤销一步。手工音符与同轨区域操作共用历史，场景方块单独记录。"),
            new Entry("Ctrl + Y / Ctrl + Shift + Z","重做一步。在区域面板中请先结束文本输入并退出设置。"),
            new Entry("Alt + 滚轮","区域推拉时调整距离，转头切换方向。右键确认，左键取消。")),
        new Section("播放设置与播放中",
            new Entry("Shift + 右键","手持播放物品时打开播放设置。"),
            new Entry("左键 / 右键","播放设置和实机测试中分别调整起点和终点。优先吸附书签，其次吸附分拍，Alt 暂停吸附。"),
            new Entry("滚轮 / 中键拖动","缩放或平移波形。双击中键恢复全曲视图。"),
            new Entry("I / O","关闭面板后，在播放中将当前拍设为入点 / 出点。"),
            new Entry("双击左键","在谱面定位和书签管理的波形图上传送。点击传送至制谱器平台可直接返回。"),
            new Entry("F2 / Delete","编辑或删除所选书签。拖动波形上方的书签标记可以调整位置。"),
            new Entry("↑ / ↓ / Enter","在谱面检查中选择、定位问题。双击也可定位，右键可忽略或恢复。"),
            new Entry("X / Alt + X","正式播放时分别切换轨道轮廓和判定路径。两项可同时显示。")),
        new Section("轨道、全谱 BPM 与特效时间轴",
            new Entry("F1 / Esc","在各时间轴按 F1 查看本页操作，再按 F1 或 Esc 关闭帮助。"),
            new Entry("空格 / ← / →","播放或暂停预览 / 移动一个分拍。按住 Shift 加方向键移动一拍。"),
            new Entry("I / O","轨道与 BPM 时间轴按播放头设入点、出点。特效时间轴仅显示波形。"),
            new Entry("M","在轨道、BPM 和两代特效时间轴的播放头处添加书签。"),
            new Entry("右键波形或标尺","添加书签，或在已有书签附近编辑、删除。按住 Alt 临时跳过吸附。"),
            new Entry("Shift + M","在特效 2.0 时间轴切换磁吸。"),
            new Entry("Alt + ← 或 →","轨道与 BPM 时间轴跳至相邻书签。复合片段内 Alt + ← 返回上级。"),
            new Entry("Ctrl + Z / Ctrl + Y","撤销 / 重做。轨道按轨记录，全谱 BPM、特效 1.0 和 2.0 各自独立。"),
            new Entry("B / X / Alt + X","按 B 切换播放区域预览。在预览中按 X 切换轮廓，Alt + X 切换判定路径。"),
            new Entry("Alt + S","保存当前轨道、全谱 BPM 表或特效修改。画布内先应用画面，再在时间轴保存。")),
        new Section("实机测试",
            new Entry("选中物品后右键","第 5 格重新开始，第 9 格退出测试。AUTOPLAY 会跟随 HOLD，结束后自由移动，DODGE 需自行闪避。")),
        new Section("外观工坊",
            new Entry("左键 / 右键","挖掘 / 放置装饰方块。播放初始平台只读，自动同步制谱器起点平台。"),
            new Entry("中键 / 第 9 格右键","选取方块 / 打开外观工坊菜单。"),
            new Entry("Ctrl + Z / Ctrl + Y","撤销 / 恢复一次外观修改。"))
    };
    void render(){
        topic.set(Math.clamp(topic.get(),0,TOPICS.length-1));
        topic.set(InspectorPanel.tabs("settings-guide",TOPICS,topic.get()));
        ImGui.spacing();
        if(topic.get()==1)ImGui.textWrapped("以下列出默认按键。快捷工具键可在「操作」中修改。设置键、轨道轮盘键、区域生成键和播放起点键以 Minecraft 控制设置为准。");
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
