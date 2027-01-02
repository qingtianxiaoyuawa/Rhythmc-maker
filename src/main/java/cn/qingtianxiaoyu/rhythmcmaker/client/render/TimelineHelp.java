package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import imgui.ImGui;
import imgui.flag.*;
import imgui.type.ImBoolean;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;
import java.util.Locale;

/** A modal owned by the editor toolbar. No screen switch or draft save on open. */
public final class TimelineHelp {
    public enum Mode {
        TRACK("轨道编辑器"), TEMPO("全谱 BPM"), CLASSIC("特效编辑器 1.0"), STUDIO("特效编辑器 2.0");
        final String title;
        Mode(String title){this.title=title;}
        boolean effects(){return this==CLASSIC||this==STUDIO;}
    }
    private boolean request,visible,dismiss;
    private int page;
    public boolean active(){return visible||request;}
    public boolean key(KeyInput key,boolean blocked){
        if(active()){
            if(key.isEscape()||key.key()==GLFW.GLFW_KEY_F1)dismiss=true;
            return true;
        }
        if(!blocked&&key.key()==GLFW.GLFW_KEY_F1){request=true;return true;}
        return false;
    }

    public void button(Mode mode){
        if(ImGui.button("帮助##timeline-help"))request=true;
        if(ImGui.isItemHovered())ImGui.setTooltip("F1  查看当前时间轴的操作");
        String title=mode.title+"   /   操作帮助###timeline-help-window";
        if(request){request=false;page=0;ImGui.openPopup(title);}
        if(!ImGui.isPopupOpen(title)){visible=dismiss=false;return;}
        var io=ImGui.getIO();
        float w=Math.min(740,Math.max(1,io.getDisplaySizeX()-32));
        float h=Math.min(640,Math.max(1,io.getDisplaySizeY()-36));
        ImGui.setNextWindowPos((io.getDisplaySizeX()-w)/2,(io.getDisplaySizeY()-h)/2,ImGuiCond.Always);
        ImGui.setNextWindowSize(w,h,ImGuiCond.Always);
        var open=new ImBoolean(true);
        visible=ImGui.beginPopupModal(title,open,ImGuiWindowFlags.NoResize|ImGuiWindowFlags.NoMove|ImGuiWindowFlags.NoSavedSettings);
        if(!visible){dismiss=false;return;}
        try{
            if(mode.effects())page=InspectorPanel.tabs("reference",new String[]{"快捷键与操作","& 颜色代码"},page);
            else ImGui.textColored(InspectorPanel.MINT,"快捷键与操作");
            float spare=ImGui.getFrameHeightWithSpacing()+ImGui.getStyle().getItemSpacingY();
            if(ImGui.beginChild("##help-scroll-"+page,0,-spare,false)){
                if(page==1&&mode.effects())colors();else shortcuts(mode);
            }
            ImGui.endChild();
            if(ImGui.button("关闭帮助",105,0)||dismiss||!open.get()){
                ImGui.closeCurrentPopup();dismiss=false;visible=false;
            }
            ImGui.sameLine();ImGui.textDisabled("Esc / F1");
        }finally{ImGui.endPopup();}
    }
    static void heading(String title){
        ImGui.spacing();
        ImGui.textColored(InspectorPanel.MINT,title);
        ImGui.separator();
    }
    static void row(String key,String meaning){
        float available=ImGui.getContentRegionAvailX();
        float col=Math.min(227,available*.39f);
        var measure=new imgui.ImVec2();
        ImGui.calcTextSize(measure,key);
        ImGui.pushStyleColor(ImGuiCol.Text,0xfffbe5c7);
        ImGui.textWrapped(key);
        ImGui.popStyleColor();
        if(available>400&&measure.x<col-10)ImGui.sameLine(ImGui.getWindowContentRegionMaxX()-available+col);
        ImGui.textWrapped(meaning);
        ImGui.spacing();
    }
    private static void shortcuts(Mode mode){
        boolean tempo=mode==Mode.TEMPO,studio=mode==Mode.STUDIO;
        heading("播放与定位");
        row("空格","播放或暂停预览。输入文字或数值时先结束输入。");
        row("← / →","后退或前进一个分拍。按住 Shift 时移动一整拍。");
        row("Shift / Alt + 滚轮","移动播放头 1 / 10 拍。向上回退，向下前进。");
        if(mode.effects()){
            row("M","在播放头处添加书签。复合片段按全谱位置记录。");
            row("音频波形","跟随时间轴缩放与平移，单击或拖动可定位播放头。");
            if(studio)row("Alt + ←","从复合片段返回上一级。");
        }else{
            heading("波形、区间与书签");
            row("左侧波形标题","单击收起或展开波形，右键调整样式与高度。");
            row("单击 / 滚轮","定位播放头 / 缩放时间轴。");
            row("I / O","按播放头设置入点 / 出点。区间使用谱面原始拍点。");
            row("M","在播放头处添加书签。");
            row("Alt + ← / Alt + →","将播放头移至上一枚 / 下一枚书签。");
        }
        row("右键波形或标尺","空白处添加书签。靠近书签可编辑或删除，重叠时按名称选择。");
        row("书签吸附","拖动播放头靠近书签时吸附。按住 Alt 临时跳过，可在设置的操作页关闭。");
        heading("时间轴视图");
        row("左键拖动标尺","定位播放头。拖动底部范围条平移，双击范围条恢复全览。");
        row("Ctrl + 滚轮","以鼠标所在拍点为中心缩放时间轴。");
        row("中键拖动时间轴",tempo?"左右平移可见区间。":"左右平移可见区间。普通滚轮上下浏览各行。");
        heading(tempo?"编辑 BPM 点":"选择与编辑");
        row("R",tempo?"在鼠标处新增 BPM 点，已有点则选中。":studio?"在鼠标处新增事件。指向支持关键帧的片段内部时新增关键帧。":"在鼠标所在行和拍点新增事件，已有点则选中。");
        if(!mode.effects())row("双击空白处",tempo?"新增 BPM 点。首个 BPM 点固定在起点。":"在当前通道新增事件。");
        row("左键 / Ctrl + 左键","选择对象 / 增减选择。拖动空白处框选，拖动已选对象移动。");
        row("Ctrl + A",tempo?"全选 BPM 点。":"时间轴获得焦点时全选。");
        row("Ctrl + C / Ctrl + V",tempo?"复制选中的 BPM 点，粘贴到播放头。":mode==Mode.TRACK?"复制并粘贴到播放头，保留原通道。":"复制并粘贴到播放头。"+(studio?"选中关键帧时优先复制关键帧。":""));
        row("右键","在鼠标拍点打开菜单，可从剪贴板粘贴。");
        row("Delete / Backspace",studio?"删除所选对象。选中菱形时只删除所选关键帧。":"删除所选对象。");
        heading("撤销、重做与保存");
        row("Ctrl + Z",tempo?"只撤销 BPM 表中的操作，轨道草稿保持不变。":mode==Mode.TRACK
                ?"只撤销当前轨道的草稿操作。每条轨道、全谱 BPM 和制谱场景的音符分别记录。"
                :studio?"撤销当前层的特效 2.0 编辑。复合片段内只影响本层。":"撤销特效 1.0 的编辑，特效 2.0 使用独立历史。");
        row("Ctrl + Y / Ctrl + Shift + Z","重做当前编辑环境中已撤销的一步。");
        if(tempo)row("Alt + S","保存全谱 BPM 表并重新计算时间。");
        else row("Alt + S",mode==Mode.TRACK?"保存已修改的轨道草稿。":"保存当前特效编辑器中的修改。");
        if(mode==Mode.TRACK)row("Ctrl + 单击滑条","直接输入精确的变换值。");
        if(studio){
            heading("片段与关键帧");
            row("双击片段","跳至片段起点并聚焦参数面板。");
            row("菱形 / 两侧箭头","空心添加、实心移除当前属性关键帧。箭头跳到上一帧或下一帧。");
            row("Ctrl + 单击菱形","增减关键帧选择。拖动已选帧可一起移动。");
            row("Ctrl + D / Alt + 拖动","快速复制片段 / 拖出副本。");
            row("Ctrl + B / Ctrl + Shift + B","在播放头处分割当前片段 / 分割所选可切分片段。");
            row("Ctrl + X","剪切所选事件或关键帧，移动播放头后按 Ctrl + V 粘贴。");
            row("Ctrl + G / Ctrl + Shift + G","组合 / 取消组合。右键可进入组内编辑或保存为预设。");
            row("Alt + G / F2","将文本展示实体创建为复合片段 / 重命名片段。");
            row("双击 / Alt + ← / Esc","进入片段 / 返回上级。Esc 优先取消当前操作。右键返回可放弃本层未保存的修改。");
            row("右键 → 等比调整时长","固定选择起点，按目标拍长同步缩放所选事件的间隔、动画、淡化和关键帧。");
            row("Shift + M / Alt + 拖动边缘","切换磁吸 / 暂时忽略磁吸裁剪。");
            row("拖动片段边缘","裁剪起点或终点。按住 Shift 拖动可等比拉伸关键帧和动画。");
            row("Shift + Delete","打开波纹删除确认。");
            row("双击 / 拖动预设","插入预设 / 放到时间轴。右键可管理预设。");
            row("拖动曲线控制点","调整自定义缓动曲线。Esc 优先退出曲线编辑。");
            row("悬停动画名称","循环预览该动画，不会修改片段或关键帧。");
        }
        if (studio) {
            heading("自定义画面 · 仅在画布内");
            row("新建 / 双击画面片段","从特效库新建画面，或双击已有片段继续绘制。判定框只作参考，可以在框外作画。");
            row("V / T / B / L / R / O","选择、文字、画笔、直线、矩形、椭圆。右键回到选择工具。退出画布后再用 B 切换预览。");
            row("左键 / Shift + 拖动","单击放置文字，双击修改。拖动图形或角点移动、缩放。绘制时按 Shift 约束角度或比例。");
            row("中键 / 空格 + 拖动","平移画布。滚轮以鼠标为中心缩放，Ctrl + 0 复位视图。");
            row("方向键 / Shift + 方向键","将所选对象移动 0.01 格 / 0.25 格。");
            row("Ctrl + D / Delete","复制 / 删除所选对象。Ctrl + Z 撤销，Ctrl + Y 或 Ctrl + Shift + Z 重做。");
            row("Ctrl + Enter / Alt + S","完成画面并应用到时间轴。仍需在时间轴保存谱面。Esc 取消拖动或退出画布。");
            heading("三维编辑 · B 正式播放预览");
            row("暂停并选中事件","拖动彩色轴沿单轴移动，拖动白色中心在屏幕平面内移动。空白处仍可控制视角。");
            row("旋转 / 缩放","文本变换可拖动彩色圆环旋转，拖方头分轴缩放，拖中心等比缩放。");
            row("画面选取","单击文字或发射点选中事件，双击文字编辑内容，单击空白取消选择。");
            row("多个发射点","单击烟花方框中心或用左右箭头切换。");
            row("Shift / Ctrl","按住 Shift 精调，Ctrl 吸附至 0.25 格、15° 或 0.1 倍。");
            row("Esc / 右键","取消本次拖动。松开左键完成变换，一次撤销可还原整次拖动。");
            row("关键帧 / 复合片段","已动画化的轴在当前拍写入关键帧。选中同一拍的关键帧时只改所选轴。跨拍多选时暂停拖动。片段外调整整体，进入后调整子图层。");
        }
        heading("预览视角");
        row("中键拖动 / 滚轮","在中央编辑画面平移视角 / 调整高度。");
        row("B","切换播放区域视角，实时查看草稿。再按一次返回编辑视角。");
        row("Alt + X","在正式播放或 B 预览中切换判定路径。");
        row("X","正式播放或 B 预览中，显示或隐藏各轨道的判定面和飞行通道。");
        row("按住画面左键","转动视角并启用飞行操作。松开保留视角，Esc 可释放鼠标。");
        row("W A S D / 空格 / Shift","前后左右移动 / 上升 / 下降。");
        row("Ctrl / 滚轮 / Ctrl + 1～4","临时加速 / 逐级调速 / 选择 1、2、4、8 倍速度。");
        heading("窗口");
        row("F1 / Esc","F1 打开或关闭帮助。Esc 优先关闭帮助或当前工具，再退出编辑。");
    }
    static final String CODES = "0123456789abcdef";
    static final String[] NAMES = {
        "黑色", "深蓝色", "深绿色", "深青色", "深红色", "深紫色", "金色", "灰色", "深灰色", "蓝色", "绿色", "青色", "红色", "浅紫色",
        "黄色", "白色"
    };

    private static void colors() {
        ImGui.textWrapped(
                "在标题、副标题、全息文字、聊天消息和文本展示等特效的文字字段中，把代码写在要变色的文字前。点击色码即可复制，RGB 列用于对照。");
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
                    if(ImGui.selectable("&"+c))ImGui.setClipboardText("&"+c);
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
        ImGui.textWrapped("&l 粗体，&o 斜体，&n 下划线，&m 删除线，&k 随机字符，&r 重置为字段的默认颜色和样式。");
        ImGui.textWrapped(
                "&6&l副歌&r · &b第二段　→"
                    + "　“副歌”为金色粗体，分隔符恢复默认，“第二段”为青色。先写颜色，再写样式；换颜色会清除先前的粗体等样式。代码不区分大小写。");
    }
}
