package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldGroupRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditRules;
import cn.qingtianxiaoyu.rhythmcmaker.client.render.ImGuiRuntime;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteKind;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteTransformField;
import cn.qingtianxiaoyu.rhythmcmaker.common.ui.NoteEditorWindowSize;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDataType;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiSliderFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.entity.state.DisplayEntityRenderState;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.text.Text;

import java.util.Locale;

public final class NoteEditScreen extends Screen {
    private ChartManifest chart;
    private ChartManifest.Note note;
    private final boolean showOnRight;
    private boolean fieldsNeedRefresh;
    private boolean refreshInFlight;
    private String operationStatus = "";
    private int operationStatusColor;
    private long operationStatusUntilNanos;
    private String pendingEditCommand;
    private NoteEditAnimation dragAnimation;
    private boolean sliderActive;
    private final ImInt beatWhole = new ImInt();
    private final ImInt beatNumerator = new ImInt();
    private final ImInt beatDenominator = new ImInt(1);
    private final ImDouble relativeX = new ImDouble();
    private final ImDouble relativeY = new ImDouble();
    private final ImDouble entranceDelay = new ImDouble();
    private final imgui.type.ImBoolean entranceDisabled = new imgui.type.ImBoolean();
    private final ImDouble[] transforms = new ImDouble[NoteTransformField.values().length];

    public NoteEditScreen(ChartManifest chart, ChartManifest.Note note) {
        super(Text.literal("修改音符"));
        this.chart = chart;
        this.note = note;
        MinecraftClient client = MinecraftClient.getInstance();
        double yaw = Math.toRadians(client.gameRenderer.getCamera().getYaw());
        this.showOnRight = client.player != null && (note.x - client.player.getX()) * Math.cos(yaw)
                + (client.player == null ? 0.0 : note.z - client.player.getZ()) * Math.sin(yaw) < 0.0;
        for (NoteTransformField field : NoteTransformField.values()) transforms[field.ordinal()] = new ImDouble();
        syncFields();
    }

    private void syncFields() {
        relativeX.set(note.x);
        relativeY.set(note.type == 2 ? 0.0 : NoteEditRules.editorRelativeY(note.y, note.type));
        EditorBeat beat = note.editorBeat != null && note.editorBeat.represents(note.beat)
                ? note.editorBeat : EditorBeat.fromValue(note.beat, chart.divisionsPerBeat);
        setBeatFields(beat);
        for (NoteTransformField field : NoteTransformField.values()) transforms[field.ordinal()].set(field.get(note));
        entranceDelay.set(note.animationDelayBeats);
        entranceDisabled.set(note.animationDisabled);
        fieldsNeedRefresh = false;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!ImGuiRuntime.beginFrame(client)) return;
        try {
            float displayWidth = ImGui.getIO().getDisplaySizeX();
            float displayHeight = ImGui.getIO().getDisplaySizeY();
            NoteEditorWindowSize size = NoteEditorWindowSize.defaultSize(displayWidth, displayHeight);
            if (size.width() <= 0.0f || size.height() <= 0.0f) return;
            ImGui.setNextWindowSize(size.width(), size.height(), ImGuiCond.FirstUseEver);
            ImGui.setNextWindowPos(showOnRight ? Math.max(0.0f, displayWidth - size.width() - 16.0f) : 16.0f,
                    Math.max(0.0f, (displayHeight - size.height()) * 0.5f), ImGuiCond.FirstUseEver);
            ImGui.setNextWindowSizeConstraints(Math.min(260.0f, size.width()), Math.min(220.0f, size.height()),
                    Math.max(1.0f, displayWidth - 16.0f), Math.max(1.0f, displayHeight - 16.0f));
            if (ImGui.begin("修改音符##rhythmc-note", ImGuiWindowFlags.NoCollapse)) {
                ImGuiRuntime.keepFloatingWindowVisible(displayWidth, displayHeight);
                if (fieldsNeedRefresh && dragAnimation == null && !ImGui.isAnyItemActive()) {
                    refreshSelectedNote();
                    syncFields();
                }
                if (operationStatusUntilNanos > 0 && System.nanoTime() >= operationStatusUntilNanos) operationStatus = "";
                float footerHeight = ImGui.getFrameHeightWithSpacing() + ImGui.getStyle().getItemSpacingY() + 4.0f;
                boolean contentVisible = ImGui.beginChild("note-edit-content", -1.0f,
                        Math.max(1.0f, ImGui.getContentRegionAvailY() - footerHeight), true);
                sliderActive = false;
                if (contentVisible) renderEditableFields(client);
                ImGui.endChild();
                flushEditCommand(client);
                if (!sliderActive && dragAnimation != null && dragAnimation.settled(System.nanoTime())) finishDrag(client);
                ImGui.separator();
                float buttonWidth = Math.max(1.0f, (ImGui.getContentRegionAvailX() - ImGui.getStyle().getItemSpacingX()) * 0.5f);
                if (ImGui.button("删除音符##note-delete", buttonWidth, 0.0f)) {
                    send(client, "rhythmc_note_delete " + note.id);
                    client.setScreen(null);
                }
                ImGui.sameLine();
                if (ImGui.button("关闭##note-close", buttonWidth, 0.0f)) client.setScreen(null);
            }
            ImGui.end();
        } finally {
            ImGuiRuntime.endFrame();
        }
    }

    private void renderEditableFields(MinecraftClient client) {
        boolean group = note.type == 2 && note.holdGroup >= 0;
        boolean canEdit = NoteEditingModel.getInstance().canEdit(chart, note);
        ImGui.text("音符类型");
        ImGui.beginDisabled(group || !canEdit);
        ImGui.setNextItemWidth(-1.0f);
        if (ImGui.beginCombo("##note-type", group ? NoteKind.HOLD_GROUP.label() : NoteKind.ofType(note.type).label())) {
            for (int type = 0; type <= 3; type++) {
                if (ImGui.selectable(NoteKind.ofType(type).label() + "##note-type-" + type, type == note.type)
                        && type != note.type) {
                    send(client, "rhythmc_note_type " + note.id + " " + type);
                    fieldsNeedRefresh = true;
                }
            }
            ImGui.endCombo();
        }
        ImGui.endDisabled();
        if (group) ImGui.textWrapped("HOLD组 音符类型固定，只能修改头尾或删除整个组。");
        if (!operationStatus.isBlank()) ImGui.textColored(operationStatusColor, operationStatus);
        if (!canEdit) ImGui.textWrapped("HOLD组头尾顺序无效，数值编辑已禁用；仍可删除整个组。");
        ImGui.separator();
        ImGui.beginDisabled(!canEdit);
        EditorTrackLayout layout = EditorTrackLayout.of(chart);
        renderCoordinate(client, "X 相对坐标", "x", relativeX, -layout.halfWidth(), layout.halfWidth(), false);
        renderCoordinate(client, "Y 相对坐标", "y", relativeY, 0.0,
                note.type == 2 ? 0.0 : layout.maximumRelativeY(), note.type == 2);
        ImGui.separator();
        ImGui.text("修改时机：n + a / b beat");
        renderBeatPart(client, "整数 n", beatWhole, 0);
        renderBeatPart(client, "分子 a", beatNumerator, 1);
        renderBeatPart(client, "分母 b（1–1000）", beatDenominator, 2);
        ImGui.separator();
        for (NoteTransformField field : NoteTransformField.values()) {
            ImDouble value = transforms[field.ordinal()];
            double previous = value.get();
            ImGui.text(transformLabel(field));
            ImGui.setNextItemWidth(-1.0f);
            boolean changed = ImGui.sliderScalar("##transform-" + field.name(), ImGuiDataType.Double, value,
                    field.minimum(), field.maximum(), field.ordinal() < 3 ? "%.1f" : "%.0f°", ImGuiSliderFlags.AlwaysClamp);
            sliderActive |= ImGui.isItemActive();
            if (changed) {
                double snapped = Double.isFinite(value.get())
                        ? NoteGeometry.stepped(value.get(), field.minimum(), field.maximum(), field.ordinal() < 3 ? field.step() : 1.0) : previous;
                value.set(snapped);
                if (Math.abs(snapped - previous) > 1.0e-9) queueEditCommand(client, "rhythmc_note_transform " + note.id + " "
                        + field.name().toLowerCase(Locale.ROOT) + " " + Double.toString(snapped));
            }
        }
        ImGui.endDisabled();
        ImGui.textDisabled("滑条支持 Ctrl + 左键输入数值。");
        if (canEdit && ImGui.collapsingHeader("音符入场覆盖")) {
            ImGui.textWrapped("沿用轨道入场预设。延迟过长时自动截断，保证在判定拍前结束。");
            ImGui.checkbox("禁用此音符入场", entranceDisabled);
            ImGui.setNextItemWidth(120);
            ImGui.inputDouble("延迟（拍）", entranceDelay, 0, 0, "%.5g");
            double delay = entranceDelay.get();
            ImGui.beginDisabled(!Double.isFinite(delay) || delay < 0);
            if (ImGui.button("应用入场覆盖")) {
                send(client, "rhythmc_note_entrance " + note.id + " " + delay + " " + entranceDisabled.get());
                fieldsNeedRefresh = true;
            }
            ImGui.endDisabled();
        }
    }

    private void renderCoordinate(MinecraftClient client, String label, String axis, ImDouble value,
                                  double minimum, double maximum, boolean disabled) {
        ImGui.text(label);
        double previous = value.get();
        ImGui.beginDisabled(disabled || maximum <= minimum);
        ImGui.setNextItemWidth(-1.0f);
        boolean changed = ImGui.sliderScalar("##coordinate-" + axis, ImGuiDataType.Double, value, minimum, maximum,
                "%.2f", ImGuiSliderFlags.AlwaysClamp);
        sliderActive |= ImGui.isItemActive();
        if (changed) {
            double snapped = Double.isFinite(value.get()) ? NoteGeometry.stepped(value.get(), minimum, maximum, 0.05) : previous;
            value.set(snapped);
            if (Math.abs(snapped - previous) > 1.0e-9) queueEditCommand(client, "rhythmc_note_coordinate " + note.id + " "
                    + axis + " " + Double.toString(snapped));
        }
        ImGui.endDisabled();
        if (previous < minimum || previous > maximum || Math.abs(previous / 0.05 - Math.rint(previous / 0.05)) > 1.0e-7) {
            ImGui.textWrapped("历史值：" + Double.toString(value.get()) + "；操作滑条后才进入当前范围及 0.05 步进。");
        }
    }

    private void renderBeatPart(MinecraftClient client, String label, ImInt field, int part) {
        ImGui.text(label);
        EditorBeat previous = beatFields();
        ImGui.setNextItemWidth(Math.max(1.0f, ImGui.getContentRegionAvailX() - 72.0f));
        if (ImGui.inputInt("##beat-input-" + part, field, 0, 0, ImGuiInputTextFlags.CharsDecimal)) {
            EditorBeat changed = beatFields();
            if (allowedBeat(changed)) submitBeat(client, changed);
            else setBeatFields(previous);
        }
        ImGui.sameLine();
        renderBeatStep(client, field, part, -1);
        ImGui.sameLine();
        renderBeatStep(client, field, part, 1);
    }

    private void renderBeatStep(MinecraftClient client, ImInt field, int part, int direction) {
        int previous = field.get();
        long next = (long) previous + direction;
        field.set(next < Integer.MIN_VALUE || next > Integer.MAX_VALUE ? previous : (int) next);
        EditorBeat candidate = beatFields();
        field.set(previous);
        ImGui.beginDisabled(!allowedBeat(candidate) || next < Integer.MIN_VALUE || next > Integer.MAX_VALUE);
        if (ImGui.button((direction < 0 ? "-" : "+") + "##beat-step-" + part + "-" + direction, 28.0f, 0.0f)) {
            setBeatFields(candidate);
            submitBeat(client, candidate);
        }
        ImGui.endDisabled();
    }

    private boolean allowedBeat(EditorBeat beat) {
        return beat.isValid() && HoldGroupRules.canSetBeat(chart, note, beat.value());
    }

    private EditorBeat beatFields() {
        return new EditorBeat(beatWhole.get(), beatNumerator.get(), beatDenominator.get());
    }

    private void setBeatFields(EditorBeat beat) {
        beatWhole.set(beat.whole());
        beatNumerator.set(beat.numerator());
        beatDenominator.set(beat.denominator());
    }

    private void submitBeat(MinecraftClient client, EditorBeat beat) {
        send(client, "rhythmc_note_fraction " + note.id + " " + beat.whole() + " " + beat.numerator() + " " + beat.denominator());
    }

    private static void send(MinecraftClient client, String command) {
        if (client.player != null) client.player.networkHandler.sendChatCommand(command);
    }

    private void queueEditCommand(MinecraftClient client, String command) {
        if (dragAnimation == null) {
            dragAnimation = new NoteEditAnimation(NoteEditAnimation.Pose.from(note));
            send(client, "rhythmc_note_drag_begin " + note.id);
        }
        double height = note.type == 2 ? note.y : NoteEditRules.editorAbsoluteY(relativeY.get(), note.type);
        dragAnimation.retarget(new NoteEditAnimation.Pose(relativeX.get(), height, note.z,
                transforms[0].get(), transforms[1].get(), transforms[2].get(),
                transforms[3].get(), transforms[4].get(), transforms[5].get()), System.nanoTime());
        pendingEditCommand = command;
    }

    private void flushEditCommand(MinecraftClient client) {
        if (pendingEditCommand == null) return;
        send(client, pendingEditCommand);
        pendingEditCommand = null;
    }

    private void finishDrag(MinecraftClient client) {
        if (dragAnimation == null) return;
        dragAnimation = null;
        send(client, "rhythmc_note_drag_end");
        fieldsNeedRefresh = true;
    }

    public void applyDragPreview(DisplayEntity entity, DisplayEntityRenderState state) {
        if (dragAnimation == null || !(entity instanceof DisplayEntity.BlockDisplayEntity)
                || state.displayRenderState == null || !note.id.equals(NoteTargetResolver.resolveNoteId(entity, chart.id))) return;
        var pose = dragAnimation.at(System.nanoTime());
        var base = state.displayRenderState;
        state.x = pose.x() + 0.5;
        state.y = pose.y() + 0.5;
        state.z = pose.z() + 0.5;
        state.displayRenderState = new DisplayEntity.RenderState(
                DisplayEntity.AbstractInterpolator.constant(pose.transform()), base.billboardConstraints(),
                base.brightnessOverride(), base.shadowRadius(), base.shadowStrength(), base.glowColorOverride());
    }

    public void showServerStatus(String message, boolean success) {
        if (pendingEditCommand != null) flushEditCommand(MinecraftClient.getInstance());
        operationStatus = message;
        operationStatusColor = success ? 0xFF66FF66 : 0xFF7777FF;
        operationStatusUntilNanos = System.nanoTime() + 2_500_000_000L;
        fieldsNeedRefresh = true;
    }

    private void refreshSelectedNote() {
        if (refreshInFlight) return;
        refreshInFlight = true;
        String chartId = chart.id;
        String noteId = note.id;
        MinecraftClient client = MinecraftClient.getInstance();
        ClientChartAccess.noteEditingSnapshotAsync(chartId, noteId, 0, 0, 0).whenComplete((target, failure) ->
                client.execute(() -> {
                    refreshInFlight = false;
                    fieldsNeedRefresh = false;
                    if (client.currentScreen != this || dragAnimation != null || failure != null || target == null) return;
                    chart = target.chart();
                    note = target.note();
                    syncFields();
                }));
    }

    private static String transformLabel(NoteTransformField field) {
        return switch (field) {
            case SCALE_X -> "缩放 X";
            case SCALE_Y -> "缩放 Y";
            case SCALE_Z -> "缩放 Z";
            case ROTATION_X -> "旋转 X";
            case ROTATION_Y -> "旋转 Y";
            case ROTATION_Z -> "旋转 Z";
        };
    }

    @Override public void removed() {
        var client = MinecraftClient.getInstance();
        flushEditCommand(client);
        finishDrag(client);
        ImGuiRuntime.saveWindowSettings();
    }
    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) { return true; }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        if (input.isEscape()) MinecraftClient.getInstance().setScreen(null);
        return true;
    }
}
