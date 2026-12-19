package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.type.ImInt;

import net.minecraft.util.Formatting;

import java.util.Locale;

/** Read-only reference opened from Settings. Copying an example never runs a command. */
final class SettingsHelpPage {
    private static final String[] TOPICS = {"常用命令", "快捷键与鼠标", "右键菜单", "& 颜色与格式代码"};
    private final ImInt topic = new ImInt();
    private String copied;

    record Entry(String label, String meaning, String example) {
        Entry(String label, String meaning) {
            this(label, meaning, null);
        }
    }

    record Section(String title, Entry... entries) {}

    static final Section[] COMMANDS = {
        new Section("返回大厅", new Entry("/hub", "离开当前谱面，返回制谱器大厅。", "/hub"))
    };
    static final Section[] KEYS = {
        new Section(
                "世界中（未打开编辑界面）",
                new Entry("H", "打开设置。H、轨道轮盘 B 和选择起始拍的左 Alt 是默认绑定，可在 Minecraft 的按键设置中更改。"),
                new Entry("按住 B → 指向轨道 → 松开", "有多条可编辑轨道时打开轮盘，松开切换；滚轮翻页，Esc 取消。"),
                new Entry(
                        "左 Alt + 滚轮 ／ Alt + 右键方块",
                        "滚轮向上将播放起点加 1 拍，向下减 1 拍。按住 Alt 右键方块则选取人物所在拍，不是准星指向的远处拍点。"),
                new Entry("Ctrl + 1 / 2 / 3 / 4", "可飞行时，用主键盘数字键切换 1 / 2 / 4 / 8 倍飞行速度；不改变歌曲播放倍速。"),
                new Entry("丢弃键（默认 Q）", "手持 Hold 或 Hold 组时切换放置工具；已放下组头、尚未放组尾时，先取消本次放置。")),
        new Section(
                "音符、轨道和特效编辑器：共用操作",
                new Entry(
                        "空格 ／ ←、→ ／ Shift + ←、→",
                        "播放或暂停预览；左右键移动一个网格分拍，加 Shift 移动一整拍。编辑文本时，请先结束输入再使用时间轴快捷键。"),
                new Entry("Ctrl + Z ／ Ctrl + Y 或 Ctrl + Shift + Z", "撤销／恢复当前编辑器的操作。"),
                new Entry(
                        "Ctrl + 左键 ／ 拖动空白 ／ Ctrl + A",
                        "左键增减选区；从时间轴空白处拖动可框选。鼠标在时间轴上（或时间轴获得焦点）时可全选。"),
                new Entry("Ctrl + 滚轮 ／ 普通滚轮", "在时间轴内容区水平缩放／上下浏览轨道行。标尺可拖动播放头，底部范围条可平移可见区间。"),
                new Entry("中央画面：中键拖动 ／ 滚轮", "平移预览相机／调整相机高度，不移动谱面事件。")),
        new Section(
                "各编辑器的区别",
                new Entry("B：播放区域视角（轨道、特效 1.0 / 2.0）", "进入播放区域实时预览草稿，不会自动保存。按住画面左键转动视角，WASD 移动，空格上升，Shift 下降，Ctrl 加速，滚轮或 Ctrl+1～4 调速。松开保留偏移，再按 B 返回并重置。"),
                new Entry("R：在鼠标处新增事件", "轨道、特效时间轴空行按分拍新增；特效 2.0 支持关键帧的长条内部新增关键帧。已有点直接选中。"),
                new Entry("Ctrl+C / Ctrl+V：复制与粘贴", "轨道和两版特效各自保留剪贴板。Ctrl+V 粘贴到播放头，右键粘贴到鼠标拍点。轨道事件只能粘贴到原通道。"),
                new Entry(
                        "轨道、特效时间轴：Shift / Alt + 滚轮",
                        "移动播放头 1 / 10 拍；向上回退、向下前进。不要与世界里的 Alt + 滚轮混淆。"),
                new Entry(
                        "轨道、特效时间轴：Delete 或 Backspace",
                        "删除选中的事件；特效 2.0 单独选中白框菱形时，仅删除该关键帧。音符编辑器请用属性区的删除及确认控件。"),
                new Entry("轨道变换、音符变换滑条：Ctrl + 左键", "在滑条上直接输入精确数值；时间轴上的同一组合是增减选择。"),
                new Entry("长条中间 ／ 左右边缘", "在特效时间轴拖中间平移，拖边缘调整起止拍；音符时间轴中，单选 Hold 组后可拖两端改变组头、组尾。"))
    };
    static final Section[] MENUS = {
        new Section(
                "物品栏：拿什么右键？",
                new Entry("开始写谱 ／ 谱面菜单 ／ 更多选项", "分别打开谱面工作区、当前谱面菜单或更多工具栏。「返回」切回原工具栏。"),
                new Entry(
                        "播放 ／ Shift + 右键播放",
                        "普通右键切换播放；按住 Shift 右键打开播放菜单，选择滚动、正式、轨道播放及倍速。播放工具栏的快进、快退每次 1 拍。"),
                new Entry(
                        "音符物品 ／ 修改音符 ／ 音符编辑器",
                        "拿音符在有效位置右键放置；Hold 组先放组头，再放组尾。「修改音符」要瞄准已有音符右键。「音符编辑器」打开当前谱面的音符时间轴，可批量编辑。"),
                new Entry("轨道编辑器 ／ 特效编辑器", "轨道编辑器管理轨道变换和音符入场。右键特效编辑器后选 1.0（事件点）或 2.0（片段和关键帧）。"),
                new Entry("设置 ／ 场景编辑器", "分别打开制谱器设置或场景管理。"),
                new Entry(
                        "谱面菜单 → 导出",
                        "右键「谱面菜单」，选择「导出」并确认。成功后在聊天栏点击打开导出目录；保留 layout 文件才能重建特效 2.0 的编辑结构。")),
        new Section(
                "在时间轴上右键：点哪里？",
                new Entry("音符时间轴 → 重叠的音符", "从列表选择要编辑的音符。单音符属性和 Hold 首尾在右侧；多选后可批量调整变换或设置入场覆盖。"),
                new Entry("轨道时间轴 → 空白通道 ／ 已选事件", "双击或右键空白处插入点；仅可横拖，起点可改值但不可移动和删除。点控制到下一点的曲线，末点保持。Ctrl+C 复制，Ctrl+V 在播放头粘贴；右键可在指定拍粘贴、复制曲线或删除选中点。"),
                new Entry(
                        "轨道编辑器 → 全谱 BPM",
                        "R、双击或右键新增。首点固定，可修改基础 BPM。Ctrl+S 保存后，其他 BPM 点保留拍位，音符、特效和轨道事件保持音乐时间。Esc 返回 Track 0。"),
                new Entry("轨道编辑器 → 左侧轨道名", "右键非当前轨道可删除；要删当前轨道先切换。默认轨道不能删除。"),
                new Entry(
                        "特效时间轴 → 轨道名 ／ 轨道空白",
                        "右键轨道名可复制、清空或删除轨道；右键轨道空白，在鼠标对应拍点新增特效。2.0 单轨类型禁止复制轨道，允许复制事件。"),
                new Entry(
                        "特效时间轴 → 事件 ／ 2.0 长条内部",
                        "右键事件可复制、粘贴或删除；重叠时可选择目标。支持关键帧的 2.0"
                                + " 长条可在右键位置新增关键帧，不会移动播放头；不能加在端点、条外或已有关键帧的同一拍。"),
                new Entry(
                        "特效 2.0 → 长条剪辑",
                        "拖边裁剪，向外拖恢复隐藏帧。Shift 拖边拉伸；Alt 拖边暂时关闭磁吸，Alt 拖片段复制。M 切换磁吸，分拍吸附在剪辑菜单独立设置；Ctrl+D 快速复制，Ctrl+G 组合，Ctrl+Shift+G 解组。"),
                new Entry("特效 2.0 → 分割与波纹删除", "Ctrl+B 在播放头切分，Ctrl+Shift+B 切分所选。不能保证连续的片段会拒绝切分。Shift+Delete 确认后仅前移同轨后续事件。"),
                new Entry("特效 2.0 → 轨道管理", "右键轨道名展开属性子轨、改名、锁定或设置行高。静音、独奏只影响本次播放预览。"),
                new Entry("特效 2.0 → 属性动画与预设", "属性旁菱形切换关键帧，左右箭头跳转；已有动画时在长条内修改对应值会自动记帧。文本展示的位移、旋转、缩放和不透明度可编辑曲线。预设双击放到播放头，拖到时间轴定位，右键按原秒数插入。"),
                new Entry(
                        "特效 2.0 → 菱形关键帧",
                        "选中菱形用 Ctrl+C 复制同拍各属性和曲线，Ctrl+V 在播放头粘贴，或在同类长条内右键粘贴。右键菱形可删除该帧，不删除整条。左键选中后右侧编辑这一拍的属性；点长条本体改初始值和整段设置。药水长条不新增关键帧。")),
        new Section(
                "场景设置",
                new Entry("选择站位或判定框位置", "先在场景设置启用选点，再右键工作区内方块；站位点选方块顶面。手持指南针对空气右键可取消。"),
                new Entry("判定框调色板 → 方块色块", "左键更换材质，右键恢复该颜色的默认混凝土。"))
    };
    static final String CODES = "0123456789abcdef";
    static final String[] NAMES = {
        "黑色", "深蓝色", "深绿色", "深青色", "深红色", "深紫色", "金色", "灰色", "深灰色", "蓝色", "绿色", "青色", "红色", "浅紫色",
        "黄色", "白色"
    };

    void render() {
        ImGui.text("制谱帮助");
        ImGui.spacing();
        ImGui.setNextItemWidth(Math.max(1, ImGui.getContentRegionAvailX()));
        if (ImGui.combo("##settings-help-topic", topic, TOPICS)) copied = null;
        ImGui.spacing();
        if (topic.get() == 3) {
            colors();
            return;
        }
        if (topic.get() == 0) {
            Entry hub = COMMANDS[0].entries()[0];
            ImGui.textColored(0xFFFFCE95, hub.label());
            ImGui.textWrapped(hub.meaning());
            ImGui.spacing();
            if (ImGui.button(hub.example().equals(copied) ? "已复制##copy" : "复制命令##copy")) {
                ImGui.setClipboardText(hub.example());
                copied = hub.example();
            }
            return;
        }
        Section[] sections = topic.get() == 1 ? KEYS : MENUS;
        ImGui.textWrapped(topic.get() == 1
                ? "同一个按键在世界、时间轴和输入框中的用途不同。先看操作位置，再看按键。"
                : "右键的结果取决于手持物品和鼠标目标。没有对应选项时，先检查选中对象和所在轨道。");
        for (int i = 0; i < sections.length; i++) {
            Section s = sections[i];
            ImGui.spacing();
            ImGui.setNextItemOpen(i == 0, ImGuiCond.Once);
            if (!ImGui.collapsingHeader(s.title())) continue;
            for (Entry entry : s.entries()) {
                ImGui.spacing();
                ImGui.textWrapped(entry.label());
                ImGui.textWrapped(entry.meaning());
                ImGui.separator();
            }
        }
    }

    private static void colors() {
        ImGui.textWrapped(
                "在标题、副标题、全息文字、聊天消息和文本展示等特效的文字字段中，把代码写在要变色的文字前。这里的 #RRGGBB 用于对照，不是要输入的代码。");
        boolean table =
                ImGui.beginTable(
                        "##format-code-table",
                        3,
                        imgui.flag.ImGuiTableFlags.RowBg
                                | imgui.flag.ImGuiTableFlags.BordersInnerH);
        if (table) {
            try {
                ImGui.tableSetupColumn("输入");
                ImGui.tableSetupColumn("颜色");
                ImGui.tableSetupColumn("RGB");
                ImGui.tableHeadersRow();
                for (int i = 0; i < CODES.length(); i++) {
                    char c = CODES.charAt(i);
                    int rgb = Formatting.byCode(c).getColorValue();
                    ImGui.tableNextRow();
                    ImGui.tableSetColumnIndex(0);
                    ImGui.text("&" + c);
                    ImGui.tableSetColumnIndex(1);
                    float x = ImGui.getCursorScreenPosX(),
                            y = ImGui.getCursorScreenPosY() + 2,
                            side = Math.max(9, ImGui.getTextLineHeight() - 4);
                    int abgr = 0xff000000 | (rgb & 255) << 16 | (rgb & 0xff00) | rgb >>> 16;
                    var draw = ImGui.getWindowDrawList();
                    draw.addRectFilled(x, y, x + side, y + side, abgr, 2);
                    draw.addRect(x, y, x + side, y + side, 0xffa4a4a4, 2);
                    ImGui.dummy(side, side);
                    ImGui.sameLine();
                    ImGui.text(NAMES[i]);
                    ImGui.tableSetColumnIndex(2);
                    ImGui.text(String.format(Locale.ROOT, "#%06X", rgb));
                }
            } finally {
                ImGui.endTable();
            }
        }
        ImGui.spacing();
        ImGui.textWrapped("样式：&l 粗体，&o 斜体，&n 下划线，&m 删除线，&k 随机字符，&r 重置为字段的默认颜色和样式。");
        ImGui.textWrapped(
                "例：&6&l副歌&r · &b第二段　→"
                    + "　“副歌”为金色粗体，分隔符恢复默认，“第二段”为青色。先写颜色，再写样式；换颜色会清除先前的粗体等样式。代码不区分大小写。");
    }
}
