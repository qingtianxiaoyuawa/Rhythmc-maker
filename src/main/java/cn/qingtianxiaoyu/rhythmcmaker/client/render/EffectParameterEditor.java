package cn.qingtianxiaoyu.rhythmcmaker.client.render;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming;
import cn.qingtianxiaoyu.rhythmcmaker.client.ClientSceneAccess;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.WeatherOptions;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterCodec;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterControl;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterField;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterResult;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterSchema;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.EffectParameterType;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import imgui.ImGui;
import imgui.flag.ImGuiInputTextFlags;
import imgui.type.ImBoolean;
import imgui.type.ImDouble;
import imgui.type.ImInt;
import imgui.type.ImString;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class EffectParameterEditor {
    private final EffectParameterCodec codec = EffectParameterCodec.getInstance();
    private final EffectParameterLabels labels = EffectParameterLabels.getInstance();
    private final Map<JsonObject, EventForm> forms = new IdentityHashMap<>();
    private final Runnable beforeMutation;

    public EffectParameterEditor() {
        this(() -> {});
    }

    EffectParameterEditor(Runnable beforeMutation) {
        this.beforeMutation = beforeMutation;
    }

    private void writeParameter(JsonObject event, String name, JsonElement value) {
        beforeMutation.run();
        codec.write(event, name, value);
    }

    private void removeParameter(JsonObject event, String name) {
        beforeMutation.run();
        codec.remove(event, name);
    }

    private boolean changed;
    InspectorPanel panel=new InspectorPanel();
    private boolean studio;
    private final EffectPalette palette=new EffectPalette();
    java.util.function.BiPredicate<JsonObject,String> animatedField=(event,field)->false;
    private List<JsonObject> availableEvents = List.of();
    private List<SceneOption> availableScenes = List.of();
    private String sceneReadError = "";
    private List<Integer> availableTrackIds = List.of();
    private ChartManifest currentChart;
    private List<JsonObject> availableEventsSource;
    private ChartManifest availableTrackIdsSource;
    private ChartManifest availableScenesSource;

    public boolean render(JsonObject event, List<JsonObject> events, ChartManifest chart) {
        return render(event,events,chart,false);
    }
    public boolean render(JsonObject event, List<JsonObject> events, ChartManifest chart, boolean second) {
        studio=second;
        changed = false;
        if (availableEventsSource != events) {
            availableEventsSource = events;
            availableEvents = events == null ? List.of(event) : events;
        }
        if (availableScenesSource != chart
                && (!second || Set.of("ARENA", "JUDGE_FRAME_COLOR").contains(codec.type(event)))) {
            availableScenesSource = chart;
            availableScenes = sceneOptions(chart);
        }
        if (availableTrackIdsSource != chart) {
            availableTrackIdsSource = chart;
            availableTrackIds = trackIds(chart);
        }
        currentChart = chart;
        EffectParameterType type = EffectParameterSchema.getInstance().find(codec.type(event));
        if (type == null) return false;
        EventForm form = form(event);
        if (event.has("properties") && !event.get("properties").isJsonObject()) {
            ImGui.textColored(0xFF7777FF, "properties 格式错误，请在下方 JSON 编辑器修复。");
        } else {
            JsonElement branchValue = codec.read(event, "type");
            String branch = branchValue != null && branchValue.isJsonPrimitive() && branchValue.getAsJsonPrimitive().isString()
                    ? branchValue.getAsString() : "";
            if (second) {
                Map<String, List<EffectParameterField>> groups = new java.util.LinkedHashMap<>();
                for (var field : type.fields()) {
                    if (!field.active(branch)
                            || field.name().equals("duration")
                            || ((type.eventType().equals("HOLOGRAM")
                                            || type.eventType().equals("TEXT_DISPLAY"))
                                    && field.name().equals("id"))
                            || type.eventType().equals("TITLE") && field.name().equals("stay"))
                        continue;
                    groups.computeIfAbsent(
                                    section(type.eventType(), field.name()), k -> new ArrayList<>())
                            .add(field);
                }
                panel.header(event,null,groups.keySet());
                for (var group : groups.entrySet()) {
                    if (!panel.show(group.getValue().getFirst().name()))continue;
                    for(var field:group.getValue()){
                        ImGui.pushID(field.name());
                        try {
                            ImGui.separator();
                            if(!animatedField.test(event,field.name()))renderField(form,field,true);
                        } finally { ImGui.popID(); }
                    }
                }
            } else
                for (var field : type.fields()) {
                    if (!field.active(branch)) continue;
                    ImGui.pushID(field.name());
                    renderField(form, field, false);
                    ImGui.popID();
                    ImGui.separator();
            }
        }
        if (!second) renderRawProperties(form);
        for (String error : codec.validateEvent(event)) ImGui.textColored(0xFF7777FF, error);
        return changed;
    }

    public List<String> errors(List<JsonObject> events) {
        Set<JsonObject> currentEvents = Collections.newSetFromMap(new IdentityHashMap<>());
        currentEvents.addAll(events);
        forms.keySet().removeIf(event -> !currentEvents.contains(event));
        List<String> errors = new ArrayList<>();
        for (int index = 0; index < events.size(); index++) {
            JsonObject event = events.get(index);
            for (String error : codec.validateEvent(event))
                errors.add("特效 #" + (index + 1) + "：" + error);
            EventForm form = forms.get(event);
            if (form != null) {
                JsonElement branchValue = codec.read(event, "type");
                String branch = branchValue != null && branchValue.isJsonPrimitive() && branchValue.getAsJsonPrimitive().isString()
                        ? branchValue.getAsString() : "";
                for (FieldState state : form.fields) {
                    if (!state.error.isEmpty() && state.definition.active(branch) && codec.read(event, state.definition.name()) != null) {
                        errors.add(
                                "特效 #"
                                        + (index + 1)
                                        + " "
                                        + state.definition.label()
                                        + "："
                                        + state.error);
                    }
                }
                if (!form.rawError.isEmpty())
                    errors.add("特效 #" + (index + 1) + "：" + form.rawError);
                if (form.rawPending)
                    errors.add("特效 #" + (index + 1) + "：完整 JSON 尚未应用，请应用或重新读取已应用参数");
            }
        }
        return List.copyOf(errors);
    }

    void refresh(JsonObject event) { forms.remove(event); }

    boolean pendingInput(JsonObject event) {
        var form = forms.get(event);
        return form != null && (form.rawPending || !form.rawError.isEmpty()
                || form.fields.stream().anyMatch(field -> !field.error.isEmpty()));
    }

    public void clear() {
        forms.clear();
        availableEventsSource = null;
        availableTrackIdsSource = null;
        availableScenesSource = null;
        availableEvents = List.of();
        availableTrackIds = List.of();
        availableScenes = List.of();
    }

    private EventForm form(JsonObject event) {
        EventForm existing = forms.get(event);
        if (existing != null) return existing;
        EventForm form = new EventForm(event);
        forms.put(event, form);
        return form;
    }

    private FieldState state(EventForm form, EffectParameterField field) {
        JsonElement actual = codec.read(form.event, field.name());
        for (FieldState state : form.fields) {
            if (!state.definition.name().equals(field.name())) continue;
            if (state.error.isEmpty() && !java.util.Objects.equals(state.committed, actual)) state.load(actual, codec);
            return state;
        }
        FieldState state = new FieldState(field);
        state.load(actual, codec);
        form.fields.add(state);
        return state;
    }

    private void renderDurationField(EventForm form, EffectParameterField field, FieldState state, JsonElement actual, ChartManifest chart) {
        ImGui.textWrapped(field.label());
        if (!field.help().isBlank()) ImGui.textWrapped(field.help());
        if (field.optional()) {
            ImBoolean enabled = new ImBoolean(actual != null);
            if (ImGui.checkbox("启用此可选参数", enabled)) {
                if (enabled.get()) {
                    writeParameter(
                            form.event, field.name(), JsonParser.parseString(field.defaultJson()));
                    state.durationPreferredOnly = true;
                    state.durationDenominator.set(Math.max(1, Math.min(32, chart == null ? 1 : chart.divisionsPerBeat)));
                } else removeParameter(form.event, field.name());
                state.load(codec.read(form.event, field.name()), codec);
                actual = codec.read(form.event, field.name());
                changed = true;
            }
            if (actual == null) {
                ImGui.textDisabled("未设置：沿用 Reborn 官方默认持续时间（31536000000 毫秒）。");
                return;
            }
        }
        if (!state.durationPartsInitialized) {
            DurationParts parts = durationParts(chart, form.event, actual.getAsLong(),
                    Math.max(1, Math.min(32, chart == null ? 1 : chart.divisionsPerBeat)), state.durationPreferredOnly);
            state.durationWhole.set(parts.whole());
            state.durationNumerator.set(parts.numerator());
            state.durationDenominator.set(parts.denominator());
            state.durationPartsInitialized = true;
            state.durationPreferredOnly = false;
        }
        ImGui.setNextItemWidth(112.0f);
        boolean updated = ImGui.inputInt("n##duration-beat", state.durationWhole, 1, 1);
        ImGui.sameLine();
        ImGui.text("+");
        ImGui.sameLine();
        ImGui.setNextItemWidth(112.0f);
        updated |= ImGui.inputInt("a##duration-beat", state.durationNumerator, 1, 1);
        ImGui.sameLine();
        ImGui.text("/");
        ImGui.sameLine();
        ImGui.setNextItemWidth(112.0f);
        updated |= ImGui.inputInt("b##duration-beat", state.durationDenominator, 1, 1);
        ImGui.sameLine();
        ImGui.text("beat");
        int whole = state.durationWhole.get();
        int numerator = state.durationNumerator.get();
        int denominator = state.durationDenominator.get();
        if (denominator < 1 || denominator > 32 || numerator < 0 || numerator >= denominator || whole < 0) {
            state.error = "持续时间需满足 n≥0、1≤b≤32、0≤a<b。";
        } else if (updated) {
            long durationMillis = durationMillis(chart, form.event, whole + numerator / (double) denominator);
            JsonPrimitive value = new JsonPrimitive(durationMillis);
            state.error = codec.validate(field, value);
            if (state.error.isEmpty()) {
                writeParameter(form.event, field.name(), value);
                state.value = value.deepCopy();
                state.committed = value.deepCopy();
                state.input.set(value.getAsString());
                state.repair.set(value.toString());
                changed = true;
            }
        } else state.error = "";
        if (!state.error.isEmpty()) ImGui.textColored(0xFF7777FF, state.error);
    }

    private static DurationParts durationParts(ChartManifest chart, JsonObject event, long durationMillis, int preferredDenominator, boolean preferredOnly) {
        double startBeat = event.has("beat") ? event.get("beat").getAsDouble() : 0.0;
        ChartTiming.Prepared timing = chart == null ? null : ChartTiming.prepare(chart);
        double startSeconds =
                timing == null ? startBeat * 60.0 / 120.0 : timing.beatToSeconds(startBeat);
        double targetSeconds = startSeconds + Math.max(0L, durationMillis) / 1000.0;
        double targetBeat =
                (timing == null ? targetSeconds * 2.0 : timing.secondsToBeat(targetSeconds))
                        - startBeat;
        int whole = (int) Math.floor(Math.max(0.0, targetBeat));
        double fraction = Math.max(0.0, targetBeat - whole);
        int firstDenominator = preferredOnly ? preferredDenominator : 1;
        int lastDenominator = preferredOnly ? preferredDenominator : 32;
        int bestDenominator = firstDenominator;
        int bestNumerator = 0;
        double bestError = Double.POSITIVE_INFINITY;
        for (int denominator = firstDenominator; denominator <= lastDenominator; denominator++) {
            int candidate = (int) Math.round(fraction * denominator);
            double candidateBeat = whole + candidate / (double) denominator;
            double candidateSeconds =
                    timing == null
                            ? candidateBeat * 0.5
                            : timing.beatToSeconds(startBeat + candidateBeat) - startSeconds;
            double error = Math.abs(candidateSeconds - durationMillis / 1000.0);
            if (error < bestError) {
                bestError = error;
                bestDenominator = denominator;
                bestNumerator = candidate;
            }
        }
        if (bestNumerator >= bestDenominator) {
            whole++;
            bestNumerator = 0;
        }
        if (preferredOnly) {
            return new DurationParts(whole, bestNumerator, bestDenominator);
        }
        int divisor = greatestCommonDivisor(bestNumerator, bestDenominator);
        return new DurationParts(whole, bestNumerator / divisor, bestDenominator / divisor);
    }

    private static long durationMillis(ChartManifest chart, JsonObject event, double durationBeats) {
        double startBeat = event.has("beat") ? event.get("beat").getAsDouble() : 0.0;
        double seconds = chart == null ? durationBeats * 0.5 : ChartTiming.beatToSeconds(chart, startBeat + durationBeats) - ChartTiming.beatToSeconds(chart, startBeat);
        return Math.max(0L, Math.round(seconds * 1000.0));
    }

    private static int greatestCommonDivisor(int first, int second) {
        int left = Math.abs(first);
        int right = Math.abs(second);
        while (right != 0) {
            int remainder = left % right;
            left = right;
            right = remainder;
        }
        return Math.max(1, left);
    }

    private record DurationParts(int whole, int numerator, int denominator) {}

    private static String section(String type, String key) {
        return InspectorPanel.section(key);
    }

    private void renderField(EventForm form, EffectParameterField field, boolean compact) {
        JsonElement actual = codec.read(form.event, field.name());
        FieldState state = state(form, field);
        if(compact&&codec.type(form.event).equals("TITLE")&&Set.of("fadeIn","fadeOut").contains(field.name())){
            var d=form.event;
            var name=field.name();
            var units=panel.duration(name,name.equals("fadeIn")?"淡入时长":"淡出时长",
                    cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.fadeBeats(currentChart,d,name));
            if(ImGui.smallButton("恢复默认"))units=1d/panel.divisions();
            if(units!=null){
                beforeMutation.run();
                cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.setFade(currentChart,d,name,units);
                state.load(codec.read(d,name),codec);
                changed=true;
            }
            return;
        }
        if (isTextDisplayGlowingField(form, field) && actual == null) {
            writeParameter(form.event, field.name(), new JsonPrimitive(false));
            state.load(codec.read(form.event, field.name()), codec);
            actual = codec.read(form.event, field.name());
            changed = true;
        }
        if (field.name().equals("duration")) {
            renderDurationField(form, field, state, actual, currentChart);
            return;
        }
        if(!compact||!cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames.canAuthorKeys(codec.type(form.event))
                ||!cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClipFrames.valid(codec.type(form.event),field.name()))
            ImGui.textWrapped(field.label());
        if (!field.help().isBlank()) {
            if (compact) {
                if (ImGui.isItemHovered()) ImGui.setTooltip(field.help());
            } else ImGui.textWrapped(field.help());
        }
        if (isWeatherField(form, field)) { renderWeather(form, state); return; }
        if (isArenaField(form, field)) { renderArena(form, state); return; }
        if (isNoteTypesField(form, field)) { renderNoteTypesMenu(form, state); return; }
        if (isTextDisplayTrackField(form, field)) { renderTextDisplayTrack(form, state); return; }
        if (isTracksField(form, field)) { renderTracksMenu(form, state); return; }
        if (isClearEffectsField(form, field)) {
            renderClearEffects(form, state, actual == null);
            return;
        }
        if (field.optional()) {
            ImBoolean enabled = new ImBoolean(actual != null);
            if (compact?InspectorPanel.toggle("optional",enabled):ImGui.checkbox("启用此可选参数", enabled)) {
                if (enabled.get())
                    writeParameter(
                            form.event, field.name(), JsonParser.parseString(field.defaultJson()));
                else removeParameter(form.event, field.name());
                state.load(codec.read(form.event, field.name()), codec);
                changed = true;
                actual = codec.read(form.event, field.name());
            }
            if (actual == null) {
                if (field.name().equals("duration"))
                    ImGui.textDisabled("省略时使用官方默认值：31536000000 毫秒。");
                else ImGui.textDisabled("未设置：沿用 Reborn 官方的省略语义。");
                return;
            }
            if (actual.isJsonArray()) {
                ImGui.textDisabled(actual.getAsJsonArray().isEmpty()
                        ? "显式空数组：不处理任何目标，不等同于省略该参数。"
                        : "显式数组值：仅处理列出的目标。" );
            }
        } else if (actual == null) {
            ImGui.textColored(0xFF7777FF, "缺少必填参数，请填写后保存。");
            if (!isRequiredHologramId(form, field)) return;
            state.value = new JsonPrimitive("");
            state.input.set("");
        }
        ImGui.setNextItemWidth(-1);
        if (!shapeMatches(field.control(), state.value)) {
            if (ImGui.inputTextMultiline(
                    "##repair-value", state.repair, -1, 70, ImGuiInputTextFlags.CallbackResize)) {
                commitJson(form, state, state.repair.get());
            }
        } else {
            if(compact && Set.of("amplifier","time").contains(field.name())){
                boolean time=field.name().equals("time");
                var amount=InspectorPanel.scalar("amount",state.value.getAsDouble(),0,time?23999:10,true);
                if(amount!=null)commitValue(form,state,new JsonPrimitive(Math.max(0,amount.longValue())));
            }else if(compact && field.control()==EffectParameterControl.VECTOR){
                var updated=InspectorPanel.vector(field.name(),state.value.getAsJsonArray(),false);
                if(updated!=null)commitValue(form,state,updated);
            }else switch (field.control()) {
                case TEXT, LONG, DECIMAL, INTEGER_LIST -> {
                    if (ImGui.inputText("##value", state.input, ImGuiInputTextFlags.CallbackResize))
                        commitInput(form, state);
                }
                case INTEGER -> {
                    if (field.name().equals("effectId")) renderPotion(form, state);
                    else if (ImGui.inputText(
                            "##value", state.input, ImGuiInputTextFlags.CallbackResize))
                        commitInput(form, state);
                }
                case MULTILINE_TEXT -> {
                    if (ImGui.inputTextMultiline(
                            "##value", state.input, -1, 80, ImGuiInputTextFlags.CallbackResize))
                        commitInput(form, state);
                }
                case ENUM -> renderEnum(form, state);
                case FRAME_COLOR -> renderFrameColor(form, state);
                case BOOLEAN -> {
                    ImBoolean value = new ImBoolean(state.value.getAsBoolean());
                    String checkboxLabel =
                            field.name().equals("glowing") ? "发光##value" : "开启##value";
                    if (compact?InspectorPanel.toggle("value",value):ImGui.checkbox(checkboxLabel, value)) commitValue(form, state, new JsonPrimitive(value.get()));
                }
                case VECTOR, RGBA -> {
                    if(compact&&field.control()==EffectParameterControl.RGBA){
                        var result=EffectPalette.color(state.value.getAsJsonArray());
                        if(result!=null)commitValue(form,state,result);
                    }else if (isTextDisplayRotation(form, field)) renderAngleVector(form, state);
                    else renderVector(form, state, state.value.getAsJsonArray(), -1);
                }
                case VECTOR_LIST, RGB_LIST -> renderVectorList(form, state);
                case STRING_LIST -> renderStringList(form, state);
                case NOTE_TYPES -> renderNoteTypes(form, state);
            }
        }
        boolean previewInPalette=false;
        if(compact&&isPreviewField(form,field)&&state.error.isEmpty()&&state.value!=null
                &&(state.value.isJsonPrimitive()||isMessageContents(form,state))){
            String result=palette.text(state.input.get());
            previewInPalette=palette.expanded();
            if(result!=null){state.input.set(result);commitInput(form,state);}
        }
        if(!previewInPalette)renderTextPreview(form, field, state, compact);
        if (isHologramId(form, field) || isTextDisplayId(form, field)) {
            if (ImGui.smallButton("随机生成 ID")) {
                commitValue(form, state, new JsonPrimitive(isTextDisplayId(form, field)
                        ? generateTextDisplayId() : generateHologramId()));
            }
        }
        if (!state.error.isEmpty()) ImGui.textColored(0xFF7777FF, state.error);
        if (shouldShowDefaultReset(form, field)
                && ImGui.smallButton(compact ? "恢复默认" : "恢复该参数默认值")) {
            commitValue(form, state, JsonParser.parseString(field.defaultJson()));
        }
    }

    private boolean isRequiredHologramId(EventForm form, EffectParameterField field) {
        String type = codec.type(form.event);
        return (type.equals("HOLOGRAM") || type.equals("REMOVE_HOLOGRAM"))
                && field.name().equals("id");
    }

    private boolean isHologramId(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("HOLOGRAM") && field.name().equals("id");
    }

    private boolean isTextDisplayId(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("TEXT_DISPLAY") && field.name().equals("id");
    }

    private boolean isTextDisplayRotation(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("TEXT_DISPLAY") && field.name().equals("rotation");
    }

    private boolean isTextDisplayTrackField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("TEXT_DISPLAY_SYNC_TRACK")
                && field.name().equals("track");
    }

    private boolean isTextDisplayResetField(EventForm form, EffectParameterField field) {
        String type = codec.type(form.event);
        if (type.equals("TEXT_DISPLAY")
                && (field.name().equals("text") || field.name().equals("id"))) return true;
        if (type.equals("TEXT_DISPLAY_EFFECT")
                && (field.name().equals("id")
                        || field.name().equals("type")
                        || field.name().equals("text")
                        || field.name().equals("shadowed")
                        || field.name().equals("glowing"))) return true;
        if (type.equals("TEXT_DISPLAY_REMOVE") && field.name().equals("id")) return true;
        if (type.equals("TEXT_DISPLAY_SYNC_TRACK")
                && (field.name().equals("id") || field.name().equals("track"))) return true;
        return type.equals("TEXT_DISPLAY_DESYNC_TRACK") && field.name().equals("id");
    }

    private boolean isTextDisplayGlowingField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("TEXT_DISPLAY_EFFECT")
                && field.name().equals("glowing")
                && "GLOWING".equals(codec.read(form.event, "type").getAsString());
    }

    private boolean isHologramContents(EventForm form, FieldState state) {
        return codec.type(form.event).equals("HOLOGRAM")
                && state.definition.name().equals("contents");
    }

    private boolean shouldShowDefaultReset(EventForm form, EffectParameterField field) {
        String type = codec.type(form.event);
        if (isRequiredHologramId(form, field)) return false;
        if (isTextDisplayResetField(form, field)) return false;
        if (type.equals("HOLOGRAM") && field.name().equals("contents")) return false;
        if (type.equals("TITLE")
                && (field.name().equals("title") || field.name().equals("subtitle"))) return false;
        if (type.equals("FIREWORK") && field.name().equals("type")) return false;
        if (type.equals("EFFECT") && field.name().equals("effectId")) return false;
        if (type.equals("CLEAR_EFFECT") && field.name().equals("effects")) return false;
        if (type.equals("WEATHER") && field.name().equals("weather")) return false;
        if (type.equals("ARENA") && field.name().equals("arena")) return false;
        if (type.equals("HIDE_NOTES") && field.name().equals("noteTypes")) return false;
        if (type.equals("GLOW_COLOR") && field.name().equals("color")) return false;
        return !isVectorListWithItemReset(field);
    }

    private String generateHologramId() {
        return generateUniqueEffectId("H", Set.of("HOLOGRAM", "REMOVE_HOLOGRAM"), "全息文字");
    }

    private String generateTextDisplayId() {
        return generateUniqueEffectId(
                "T",
                Set.of(
                        "TEXT_DISPLAY",
                        "TEXT_DISPLAY_EFFECT",
                        "TEXT_DISPLAY_SYNC_TRACK",
                        "TEXT_DISPLAY_DESYNC_TRACK",
                        "TEXT_DISPLAY_REMOVE"),
                "文本展示实体");
    }

    private String generateUniqueEffectId(String prefix, Set<String> types, String displayName) {
        List<JsonObject> used=new ArrayList<>(availableEvents);
        if(currentChart!=null && currentChart.effects!=null)used.addAll(currentChart.effects);
        return codec.nextEffectId(prefix, types, used);
    }

    private boolean isVectorListWithItemReset(EffectParameterField field) {
        return field.control() == EffectParameterControl.VECTOR_LIST || field.control() == EffectParameterControl.RGB_LIST;
    }

    private String vectorListItemDefault(EffectParameterField field) {
        return field.control() == EffectParameterControl.RGB_LIST ? "[255,255,255]" : "[0,2,0]";
    }

    private boolean shapeMatches(EffectParameterControl control, JsonElement value) {
        if (value == null || value.isJsonNull()) return false;
        return switch (control) {
            case TEXT, MULTILINE_TEXT, ENUM, FRAME_COLOR -> value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
            case INTEGER, LONG, DECIMAL -> value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
            case BOOLEAN -> value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
            case VECTOR, RGBA -> numericVector(value, control == EffectParameterControl.RGBA ? 4 : 3);
            case VECTOR_LIST, RGB_LIST -> value.isJsonArray() && value.getAsJsonArray().asList().stream().allMatch(row -> numericVector(row, 3));
            case STRING_LIST, NOTE_TYPES -> value.isJsonArray() && value.getAsJsonArray().asList().stream()
                    .allMatch(item -> item.isJsonPrimitive() && item.getAsJsonPrimitive().isString());
            case INTEGER_LIST -> value.isJsonArray();
        };
    }

    private boolean numericVector(JsonElement value, int size) {
        return value.isJsonArray() && value.getAsJsonArray().size() == size && value.getAsJsonArray().asList().stream()
                .allMatch(component -> component.isJsonPrimitive() && component.getAsJsonPrimitive().isNumber()
                        && Double.isFinite(component.getAsDouble()));
    }

    private boolean isWeatherField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("WEATHER") && field.name().equals("weather");
    }

    private boolean isArenaField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("ARENA") && field.name().equals("arena");
    }

    private boolean isNoteTypesField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("HIDE_NOTES") && field.name().equals("noteTypes");
    }

    private boolean isTracksField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("HIDE_NOTES") && field.name().equals("tracks");
    }

    private List<SceneOption> sceneOptions(ChartManifest chart) {
        sceneReadError = "";
        try {
            List<SceneEditStorage.Scene> scenes = ClientSceneAccess.savedScenes().stream().filter(scene -> scene.saved).toList();
            Map<String, Long> nameCounts = scenes.stream().collect(java.util.stream.Collectors.groupingBy(scene -> scene.displayName, java.util.stream.Collectors.counting()));
            List<SceneOption> options = scenes.stream().filter(scene -> nameCounts.getOrDefault(scene.displayName, 0L) == 1L)
                    .map(scene -> new SceneOption(scene.sceneId, scene.displayName, scene.colors)).toList();
            if (options.size() != scenes.size()) sceneReadError = "存在同名场景；请先重命名，歧义场景不会用于特效。";
            return options;
        } catch (java.io.IOException exception) {
            sceneReadError = "读取已保存场景失败：" + exception.getMessage();
            return List.of();
        }
    }

    private record SceneOption(String id, String displayName, SceneManifest.Colors colors) {}

    private List<Integer> trackIds(ChartManifest chart) {
        if (chart == null) return List.of();
        Set<Integer> ids = new java.util.TreeSet<>();
        if (chart.tracks != null) for (ChartManifest.Track track : chart.tracks) if (track != null) ids.add(track.id);
        if (chart.notes != null) for (ChartManifest.Note note : chart.notes) if (note != null) ids.add(note.trackId);
        return List.copyOf(ids);
    }

    private void renderWeather(EventForm form, FieldState state) {
        String value = state.value == null ? "CLEAR" : state.value.getAsString();
        if (ImGui.beginCombo("##weather", weatherName(value))) {
            for (WeatherOptions.Option weather : WeatherOptions.VALUES) {
                if (ImGui.selectable(
                        weather.label() + "##weather-" + weather.code(),
                        weather.code().equals(value))) {
                    commitValue(form, state, new JsonPrimitive(weather.code()));
                }
            }
            ImGui.endCombo();
        }
    }

    private String weatherName(String weather) {
        WeatherOptions.Option option = WeatherOptions.parse(weather);
        return option == null ? weather : option.label();
    }

    private void renderArena(EventForm form, FieldState state) {
        if (!sceneReadError.isEmpty()) {
            ImGui.textColored(0xFF7777FF, sceneReadError);
            return;
        }
        String value = state.value == null ? "" : state.value.getAsString();
        if (availableScenes.isEmpty()) {
            ImGui.textColored(0xFF7777FF, "当前谱面没有可用场景。");
            return;
        }
        String storedValue = value;
        SceneOption selected = availableScenes.stream()
                .filter(scene -> scene.id().equals(storedValue))
                .findFirst().orElse(null);
        if (selected != null && !selected.id().equals(value)) {
            commitValue(form, state, new JsonPrimitive(selected.id()));
            value = selected.id();
        }
        if (ImGui.beginCombo("##arena", selected == null ? value : selected.displayName())) {
            for (SceneOption scene : availableScenes)
                if (ImGui.selectable(
                        scene.displayName() + "##arena-" + scene.id(), scene.id().equals(value)))
                    commitValue(form, state, new JsonPrimitive(scene.id()));
            ImGui.endCombo();
        }
        if (selected == null) ImGui.textColored(0xFF7777FF, "当前场景不存在，请重新选择。");
    }

    private void renderNoteTypesMenu(EventForm form, FieldState state) {
        JsonElement value = state.value;
        boolean unrestricted = value == null || !value.isJsonArray() || value.getAsJsonArray().isEmpty();
        String preview = unrestricted ? "不限定类型" : studio && value.getAsJsonArray().size()==state.definition.choices().size()
                ? "全部音符类型" : selectedNoteTypesPreview(value.getAsJsonArray());
        if (ImGui.beginCombo("##note-types", preview)) {
            if(studio && ImGui.selectable("全部音符类型",!unrestricted && value.getAsJsonArray().size()==state.definition.choices().size())){
                var all=new JsonArray();
                state.definition.choices().forEach(all::add);
                commitValue(form,state,all);
            }
            if (ImGui.selectable("不限定类型##note-types-unrestricted", unrestricted))
                commitValue(form, state, new JsonArray());
            ImGui.separator();
            for (String type : state.definition.choices()) {
                boolean selected = containsString(value, type);
                ImBoolean enabled = new ImBoolean(selected);
                if (ImGui.checkbox(labels.choice(type) + "##note-type-" + type, enabled)) {
                    JsonArray values = value != null && value.isJsonArray() ? value.getAsJsonArray().deepCopy() : new JsonArray();
                    if (enabled.get()) values.add(type); else removeString(values, type);
                    commitValue(form, state, values);
                }
            }
            ImGui.endCombo();
        }
    }

    private String selectedNoteTypesPreview(JsonArray values) {
        List<String> names = new ArrayList<>();
        for (JsonElement value : values) if (value.isJsonPrimitive()) names.add(labels.choice(value.getAsString()));
        return names.isEmpty() ? "不限定类型" : String.join("、", names);
    }

    private boolean containsString(JsonElement values, String expected) {
        if (values == null || !values.isJsonArray()) return false;
        for (JsonElement value : values.getAsJsonArray()) if (value.isJsonPrimitive() && expected.equals(value.getAsString())) return true;
        return false;
    }

    private void removeString(JsonArray values, String expected) {
        for (int index = values.size() - 1; index >= 0; index--) if (expected.equals(values.get(index).getAsString())) values.remove(index);
    }

    private void renderTracksMenu(EventForm form, FieldState state) {
        JsonElement value = state.value;
        boolean unrestricted = value == null || !value.isJsonArray() || value.getAsJsonArray().isEmpty();
        boolean all = !unrestricted && selectedAllTracks(value.getAsJsonArray());
        String preview =
                unrestricted
                        ? "不限定轨道"
                        : all ? "全部轨道" : selectedTracksPreview(value.getAsJsonArray());
        if (ImGui.beginCombo("##tracks", preview)) {
            if (ImGui.selectable("不限定轨道##tracks-unrestricted", unrestricted))
                commitValue(form, state, new JsonArray());
            ImGui.separator();
            if (ImGui.selectable("全部轨道##tracks-all", all))
                commitValue(form, state, all ? new JsonArray() : allTrackArray());
            ImGui.separator();
            for (Integer trackId : availableTrackIds) {
                boolean selected = containsInteger(value, trackId);
                ImBoolean enabled = new ImBoolean(selected);
                if (all) ImGui.beginDisabled();
                if (ImGui.checkbox("轨道 " + trackId + "##track-" + trackId, enabled)) {
                    JsonArray values = value != null && value.isJsonArray() ? value.getAsJsonArray().deepCopy() : new JsonArray();
                    if (all) values = new JsonArray();
                    if (enabled.get()) values.add(trackId); else removeInteger(values, trackId);
                    commitValue(form, state, values);
                }
                if (all) ImGui.endDisabled();
            }
            ImGui.endCombo();
        }
    }

    private JsonArray allTrackArray() {
        JsonArray values = new JsonArray();
        for (Integer trackId : availableTrackIds) values.add(trackId);
        return values;
    }

    private boolean selectedAllTracks(JsonArray values) {
        return !availableTrackIds.isEmpty() && values.size() == availableTrackIds.size() && availableTrackIds.stream().allMatch(id -> containsInteger(values, id));
    }

    private String selectedTracksPreview(JsonArray values) {
        List<String> names = new ArrayList<>();
        for (JsonElement value : values)
            if (value.isJsonPrimitive()) names.add("轨道 " + value.getAsInt());
        return names.isEmpty() ? "不限定轨道" : String.join("、", names);
    }

    private boolean containsInteger(JsonElement values, int expected) {
        if (values == null || !values.isJsonArray()) return false;
        for (JsonElement value : values.getAsJsonArray()) if (value.isJsonPrimitive() && value.getAsInt() == expected) return true;
        return false;
    }

    private void removeInteger(JsonArray values, int expected) {
        for (int index = values.size() - 1; index >= 0; index--) if (values.get(index).isJsonPrimitive() && values.get(index).getAsInt() == expected) values.remove(index);
    }

    private boolean isClearEffectsField(EventForm form, EffectParameterField field) {
        return codec.type(form.event).equals("CLEAR_EFFECT") && field.name().equals("effects");
    }

    private static final int[] POTION_ORDER={1,2,8,15,33,25,28,3,4,5,6,7,9,10,11,12,13,14,16,17,18,19,20,21,22,23,24,26,27,29,30,31,32};
    private boolean potionIcon(int id){
        if(!studio||id<1||id>33)return false;
        var client=net.minecraft.client.MinecraftClient.getInstance();
        if(client==null||client.getAtlasManager()==null)return false;
        String name=cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.PotionIds.path(String.valueOf(id));
        var atlas=client.getAtlasManager().getAtlasTexture(net.minecraft.util.Atlases.GUI);
        if(atlas==null)return false;
        var sprite=atlas.getSprite(net.minecraft.util.Identifier.ofVanilla("mob_effect/"+name));
        if(sprite==atlas.getMissingSprite()||!(atlas.getGlTexture() instanceof net.minecraft.client.texture.GlTexture texture))return false;
        float side=Math.min(24,ImGui.getTextLineHeight()+3),x=ImGui.getCursorScreenPosX(),y=ImGui.getCursorScreenPosY();
        ImGui.getWindowDrawList().addImage(texture.getGlId(),x,y,x+side,y+side,
                sprite.getMinU(),sprite.getMinV(),sprite.getMaxU(),sprite.getMaxV());
        ImGui.dummy(side,side);
        boolean clicked=ImGui.isItemClicked();
        if(ImGui.isItemHovered())ImGui.setTooltip(labels.potionName(id)+"  ·  ID "+id);
        ImGui.sameLine();
        return clicked;
    }

    private void renderPotion(EventForm form, FieldState state) {
        int selected = state.value.getAsInt();
        if(studio){potionIcon(selected);ImGui.setNextItemWidth(-1);}
        if (ImGui.beginCombo("##value", labels.potionName(selected))) {
            for (int id : POTION_ORDER) {
                boolean icon=potionIcon(id);
                if (ImGui.selectable(labels.potionName(id) + "##potion-" + id, id == selected)||icon) {
                    if(icon)ImGui.closeCurrentPopup();
                    commitValue(form, state, new JsonPrimitive(id));
                }
            }
            ImGui.endCombo();
        }
    }

    private void renderTextDisplayTrack(EventForm form, FieldState state) {
        if (availableTrackIds.isEmpty()) {
            ImGui.textDisabled("暂无可用轨道");
            return;
        }
        int selected = state.value == null ? availableTrackIds.get(0) : state.value.getAsInt();
        String preview =
                availableTrackIds.contains(selected) ? "轨道 " + selected : "轨道不存在：" + selected;
        if (ImGui.beginCombo("##text-display-track", preview)) {
            for (Integer trackId : availableTrackIds) {
                if (ImGui.selectable(
                        "轨道 " + trackId + "##text-display-track-" + trackId, trackId == selected)) {
                    commitValue(form, state, new JsonPrimitive(trackId));
                }
            }
            ImGui.endCombo();
        }
        if (!availableTrackIds.contains(selected)) ImGui.textColored(0xFF7777FF, "当前轨道不存在，请重新选择。");
    }

    private void renderClearEffects(EventForm form, FieldState state, boolean allEffects) {
        if (state.value != null && state.value.isJsonArray() && state.value.getAsJsonArray().isEmpty()) {
            state.error = "至少选择一个药水效果，或选择全部药水效果；若不清除药水效果，请删除此特效。";
        }
        String preview = allEffects ? "全部药水效果" : clearEffectsPreview(state.value);
        if (ImGui.beginCombo("##clear-effects", preview)) {
            if (ImGui.selectable("全部药水效果##clear-all", allEffects) && !allEffects) {
                removeParameter(form.event, "effects");
                state.load(null, codec);
                changed = true;
                allEffects = true;
            }
            ImGui.separator();
            for (int id : POTION_ORDER) {
                boolean icon=potionIcon(id);
                boolean selected = containsPotion(state.value, id);
                ImBoolean enabled = new ImBoolean(icon?!selected:selected);
                if (ImGui.checkbox(labels.potionName(id) + "##clear-" + id, enabled)||icon) {
                    JsonArray values = state.value == null ? new JsonArray() : state.value.getAsJsonArray().deepCopy();
                    if (enabled.get()) values.add(id);
                    else {
                        for (int index = values.size() - 1; index >= 0; index--) {
                            if (values.get(index).getAsInt() == id) values.remove(index);
                        }
                    }
                    commitValue(form, state, values);
                    if (values.isEmpty()) state.error = "至少选择一个药水效果，或选择全部药水效果。";
                    allEffects = false;
                }
            }
            ImGui.endCombo();
        }
        if (!state.error.isEmpty()) ImGui.textColored(0xFF7777FF, state.error);
    }

    private boolean containsPotion(JsonElement selectedEffects, int potionId) {
        if (selectedEffects == null || !selectedEffects.isJsonArray()) return false;
        for (JsonElement selectedEffect : selectedEffects.getAsJsonArray()) {
            if (selectedEffect.isJsonPrimitive() && selectedEffect.getAsJsonPrimitive().isNumber()
                    && selectedEffect.getAsInt() == potionId) return true;
        }
        return false;
    }

    private String clearEffectsPreview(JsonElement selectedEffects) {
        if (selectedEffects == null
                || !selectedEffects.isJsonArray()
                || selectedEffects.getAsJsonArray().isEmpty()) return "请选择药水效果";
        List<String> names = new ArrayList<>();
        for (JsonElement selectedEffect : selectedEffects.getAsJsonArray()) {
            if (selectedEffect.isJsonPrimitive() && selectedEffect.getAsJsonPrimitive().isNumber()) {
                names.add(labels.potionName(selectedEffect.getAsInt()));
            }
        }
        return names.isEmpty() ? "请选择药水效果" : String.join("、", names);
    }

    private void renderFrameColor(EventForm form, FieldState state) {
        String border = SceneManifest.DEFAULT_FRAME_COLOR;
        List<String> choices = new ArrayList<>();
        choices.add(border);
        if (currentChart != null) {
            String sceneId = frameColorSceneReference(currentChart.initialArena);
            double target = frameColorBeat(form.event), latest = Double.NEGATIVE_INFINITY;
            for (JsonObject event : availableEvents) {
                if (!codec.type(event).equals("ARENA")) continue;
                double beat = frameColorBeat(event);
                if (!Double.isFinite(beat) || !Double.isFinite(target) || beat > target || beat < latest) continue;
                JsonElement arena = codec.read(event, "arena");
                if (arena == null || !arena.isJsonPrimitive() || !arena.getAsJsonPrimitive().isString()
                        || arena.getAsString().isBlank()) continue;
                latest = beat;
                sceneId = frameColorSceneReference(arena.getAsString());
            }
            if (sceneId.isEmpty()) choices.addAll(SceneManifest.COLOR_NAMES);
            else for (SceneOption scene : availableScenes) if (scene.id().equals(sceneId) || scene.displayName().equals(sceneId)) {
                choices.addAll(scene.colors().palette().keySet());
                break;
            }
        }
        String current = SceneManifest.normalizeFrameColor(state.value.getAsString());
        if (ImGui.beginCombo("##value", current.equals(border) ? "默认色（border）" : current)) {
            for (String choice : choices) {
                String label = choice.equals(border) ? "默认色（border）" : choice;
                if (ImGui.selectable(label + "##" + choice, choice.equals(current)))
                    commitValue(form, state, new JsonPrimitive(choice));
            }
            ImGui.endCombo();
        }
        if (!choices.contains(current) && !availableScenes.isEmpty())
            ImGui.textDisabled("此颜色不在当前拍点的场景选项中。");
    }

    private String frameColorSceneReference(String reference) {
        String value = reference == null ? "" : reference.strip();
        return currentChart.arenaBindings == null ? value : currentChart.arenaBindings.getOrDefault(value, value);
    }

    private static double frameColorBeat(JsonObject event) {
        try { return event.get("beat").getAsDouble(); }
        catch (RuntimeException ignored) { return Double.NaN; }
    }

    private void renderEnum(EventForm form, FieldState state) {
        if (ImGui.beginCombo("##value", labels.choice(state.value.getAsString()))) {
            for (String choice : state.definition.choices()) {
                if (ImGui.selectable(
                        labels.choice(choice) + "##" + choice,
                        choice.equals(state.value.getAsString())))
                    commitValue(form, state, new JsonPrimitive(choice));
            }
            ImGui.endCombo();
        }
    }

    private void renderVector(EventForm form, FieldState state, JsonArray row, int rowIndex) {
        float width = Math.max(32, (ImGui.getContentRegionAvailX() - 12) / row.size());
        JsonArray edited = row.deepCopy();
        boolean editedValue = false;
        for (int component = 0; component < row.size(); component++) {
            if (component > 0) ImGui.sameLine();
            ImGui.beginGroup();
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + width);
            ImGui.textWrapped(labels.component(state.definition, component));
            ImGui.popTextWrapPos();
            ImGui.setNextItemWidth(width);
            ImDouble value = new ImDouble(row.get(component).getAsDouble());
            if (ImGui.inputDouble(
                    "##component-" + rowIndex + "-" + component, value, 0, 0, "%.9g")) {
                edited.set(component, new JsonPrimitive(value.get()));
                editedValue = true;
            }
            ImGui.endGroup();
        }
        if (editedValue) {
            if (rowIndex < 0) commitValue(form, state, edited);
            else {
                JsonArray values = state.value.getAsJsonArray().deepCopy();
                values.set(rowIndex, edited);
                commitValue(form, state, values);
            }
        }
    }

    private void renderAngleVector(EventForm form, FieldState state) {
        JsonArray row = state.value.getAsJsonArray();
        JsonArray edited = row.deepCopy();
        float width = Math.max(32, (ImGui.getContentRegionAvailX() - 12) / row.size());
        boolean editedValue = false;
        for (int component = 0; component < row.size(); component++) {
            if (component > 0) ImGui.sameLine();
            ImGui.beginGroup();
            ImGui.pushTextWrapPos(ImGui.getCursorPosX() + width);
            ImGui.textWrapped(labels.component(state.definition, component));
            ImGui.popTextWrapPos();
            ImGui.setNextItemWidth(width);
            ImString angle = state.angleText(component, formatAngle(Math.toDegrees(row.get(component).getAsDouble())));
            if (ImGui.inputText(
                    "##angle-" + component, angle, ImGuiInputTextFlags.CallbackResize)) {
                try {
                    double degrees = Double.parseDouble(angle.get().trim());
                    if (Double.isFinite(degrees)) {
                        edited.set(component, new JsonPrimitive(Math.toRadians(degrees)));
                        editedValue = true;
                        state.error = "";
                    }
                } catch (NumberFormatException exception) {
                    state.error = "请输入有效角度。";
                }
            }
            ImGui.endGroup();
        }
        if (editedValue) commitValue(form, state, edited);
    }

    private String formatAngle(double degrees) {
        String value = String.format(Locale.ROOT, "%.6f", degrees);
        while (value.contains(".") && value.endsWith("0"))
            value = value.substring(0, value.length() - 1);
        if (value.endsWith(".")) value = value.substring(0, value.length() - 1);
        return value;
    }

    private void renderVectorList(EventForm form, FieldState state) {
        if(studio&&state.definition.control()==EffectParameterControl.RGB_LIST){
            var rgb=palette.colors();
            if(rgb!=null)commitValue(form,state,rgb);
        }
        JsonArray values = state.value.getAsJsonArray();
        int removeIndex = -1;
        int resetIndex = -1;
        for (int index = 0; index < values.size(); index++) {
            ImGui.pushID(index);
            ImGui.text("第 " + (index + 1) + " 项");
            if(studio&&state.definition.control()==EffectParameterControl.RGB_LIST){
                var rgb=EffectPalette.color(values.get(index).getAsJsonArray());
                if(rgb!=null){
                    var updated=values.deepCopy();
                    updated.set(index,rgb);
                    commitValue(form,state,updated);
                }
            }else renderVector(form, state, values.get(index).getAsJsonArray(), index);
            if (ImGui.smallButton("删除此项")) removeIndex = index;
            if (isVectorListWithItemReset(state.definition) && ImGui.smallButton("恢复此项默认值"))
                resetIndex = index;
            ImGui.popID();
        }
        if (resetIndex >= 0 && resetIndex < state.value.getAsJsonArray().size()) {
            JsonArray edited = state.value.getAsJsonArray().deepCopy();
            edited.set(resetIndex, JsonParser.parseString(vectorListItemDefault(state.definition)));
            commitValue(form, state, edited);
        }
        if (removeIndex >= 0) {
            JsonArray edited = state.value.getAsJsonArray().deepCopy();
            edited.remove(removeIndex);
            commitValue(form, state, edited);
        }
        if (ImGui.button("新增一项")) {
            JsonArray edited = state.value.getAsJsonArray().deepCopy();
            edited.add(
                    JsonParser.parseString(
                            state.definition.control() == EffectParameterControl.RGB_LIST
                                    ? "[255,255,255]"
                                    : "[0,0,0]"));
            commitValue(form, state, edited);
        }
    }

    private void renderStringList(EventForm form, FieldState state) {
        if (isMessageContents(form, state)) {
            if (ImGui.inputTextMultiline(
                    "##message-contents", state.input, -1, 90, ImGuiInputTextFlags.CallbackResize))
                commitInput(form, state);
            return;
        }
        JsonArray values = state.value.getAsJsonArray();
        int removeIndex = -1;
        for (int index = 0; index < values.size(); index++) {
            ImGui.pushID(index);
            ImString text = state.rowText(index, values.get(index).getAsString());
            if (ImGui.inputTextMultiline(
                    "##line", text, -1, 54, ImGuiInputTextFlags.CallbackResize)) {
                JsonArray edited = state.value.getAsJsonArray().deepCopy();
                edited.set(index, new JsonPrimitive(text.get()));
                commitValue(form, state, edited);
            }
            if(studio&&isPreviewField(form,state.definition)){
                var result=palette.text(text.get());
                if(result!=null){
                    JsonArray edited=state.value.getAsJsonArray().deepCopy();
                    edited.set(index,new JsonPrimitive(result));
                    commitValue(form,state,edited);
                }
            }
            if (!isHologramContents(form, state) && ImGui.smallButton("删除此条")) removeIndex = index;
            ImGui.popID();
        }
        if (removeIndex >= 0) {
            JsonArray edited = state.value.getAsJsonArray().deepCopy();
            edited.remove(removeIndex);
            state.rowTexts.clear();
            commitValue(form, state, edited);
        }
        if (!isHologramContents(form, state) && ImGui.button("新增文字条目")) {
            JsonArray edited = state.value.getAsJsonArray().deepCopy();
            edited.add("");
            commitValue(form, state, edited);
        }
    }

    private boolean isMessageContents(EventForm form, FieldState state) {
        return codec.type(form.event).equals("MESSAGE")
                && state.definition.name().equals("contents");
    }

    private void renderTextPreview(
            EventForm form, EffectParameterField field, FieldState state, boolean compact) {
        if (!isPreviewField(form, field) || !state.error.isEmpty()) return;
        List<String> values = new ArrayList<>();
        if (field.control() == EffectParameterControl.STRING_LIST && state.value.isJsonArray()) {
            for (JsonElement value : state.value.getAsJsonArray()) values.add(value.getAsString());
        } else if (state.value.isJsonPrimitive() && state.value.getAsJsonPrimitive().isString()) values.add(state.value.getAsString());
        if (values.isEmpty()) return;
        ImGui.textDisabled(compact ? "预览　" : "预览");
        int lineIndex = 0;
        for (String value : values) {
            for (EffectTextFormatter.PreviewSegment segment : EffectTextFormatter.getInstance().preview(value, 0xFFFFFF)) {
                ImGui.sameLine(0, 0);
                float textX = ImGui.getCursorScreenPosX();
                float textY = ImGui.getCursorScreenPosY();
                int colour = imguiColor(segment.color());
                String text = segment.obfuscated() ? obfuscate(segment.text()) : segment.text();
                ImGui.textColored(colour, text);
                imgui.ImVec2 textSize = new imgui.ImVec2();
                ImGui.calcTextSize(textSize, text);
                float textWidth = textSize.x;
                float textHeight = ImGui.getTextLineHeight();
                imguiStyleOverlay(textX, textY, textWidth, textHeight, colour, text, segment);
            }
            if (!compact || ++lineIndex < values.size()) ImGui.newLine();
        }
    }

    private boolean isPreviewField(EventForm form, EffectParameterField field) {
        String type = codec.type(form.event);
        return (type.equals("TITLE")
                        && (field.name().equals("title") || field.name().equals("subtitle")))
                || (type.equals("HOLOGRAM") && field.name().equals("contents"))
                || (type.equals("MESSAGE") && field.name().equals("contents"))
                || (type.equals("TEXT_DISPLAY") && field.name().equals("text"))
                || (type.equals("TEXT_DISPLAY_EFFECT") && field.name().equals("text"));
    }

    private String obfuscate(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            result.append(Character.isWhitespace(character) ? character : '█');
        }
        return result.toString();
    }
    private static int imguiColor(int minecraftRgb) {
        int red = (minecraftRgb >> 16) & 0xFF;
        int green = (minecraftRgb >> 8) & 0xFF;
        int blue = minecraftRgb & 0xFF;
        return 0xFF000000 | red | (green << 8) | (blue << 16);
    }

    private static void imguiStyleOverlay(float x, float y, float width, float height, int colour, String text,
                                          EffectTextFormatter.PreviewSegment segment) {
        if (width <= 0.0f) return;
        imgui.ImDrawList drawList = ImGui.getWindowDrawList();
        if (segment.bold()) drawList.addText(x + 0.6f, y, colour, text);
        if (segment.strikethrough()) {
            drawList.addLine(x, y + height * 0.52f, x + width, y + height * 0.52f, colour, 1.0f);
        }
        if (segment.underlined()) {
            drawList.addLine(x, y + height - 1.0f, x + width, y + height - 1.0f, colour, 1.0f);
        }
    }

    private void renderNoteTypes(EventForm form, FieldState state) {
        for (String choice : state.definition.choices()) {
            JsonArray values = state.value.getAsJsonArray();
            boolean selected = values.asList().stream().anyMatch(item -> item.getAsString().equals(choice));
            ImBoolean enabled = new ImBoolean(selected);
            if (ImGui.checkbox(labels.choice(choice) + "##" + choice, enabled)) {
                JsonArray edited = new JsonArray();
                for (JsonElement item : values) if (!item.getAsString().equals(choice)) edited.add(item.deepCopy());
                if (enabled.get()) edited.add(choice);
                commitValue(form, state, edited);
            }
        }
        if (ImGui.button("清空类型（显示全部）")) commitValue(form, state, new JsonArray());
    }

    private void commitInput(EventForm form, FieldState state) {
        EffectParameterResult result = codec.parse(state.definition, state.input.get());
        changed = true;
        state.error = result.error();
        if (result.successful()) {
            writeParameter(form.event, state.definition.name(), result.value());
            state.value = result.value().deepCopy();
            state.committed = result.value().deepCopy();
            state.repair.set(result.value().toString());
        }
    }

    private void commitJson(EventForm form, FieldState state, String json) {
        changed = true;
        try {
            commitValue(form, state, JsonParser.parseString(json));
        } catch (com.google.gson.JsonParseException exception) {
            state.error = "JSON 格式错误：" + exception.getMessage();
        }
    }

    private void commitValue(EventForm form, FieldState state, JsonElement value) {
        changed = true;
        state.error = codec.validate(state.definition, value);
        state.value = value.deepCopy();
        if (state.error.isEmpty()) {
            writeParameter(form.event, state.definition.name(), value);
            state.committed = value.deepCopy();
            state.input.set(codec.input(state.definition, value));
            state.repair.set(value.toString());
        }
    }

    private void renderRawProperties(EventForm form) {
        if (!ImGui.collapsingHeader("完整参数 JSON（properties，保留扩展字段）")) return;
        if (form.rawProperties == null)
            form.rawProperties =
                    new ImString(
                            form.event.has("properties")
                                    ? form.event.get("properties").toString()
                                    : "{}",
                            4096);
        if (!form.rawPending)
            form.rawProperties.set(
                    form.event.has("properties") ? form.event.get("properties").toString() : "{}");
        if (ImGui.inputTextMultiline(
                "##properties-json",
                form.rawProperties,
                -1,
                160,
                ImGuiInputTextFlags.CallbackResize)) form.rawPending = true;
        if (form.rawPending) ImGui.textWrapped("JSON 草稿尚未应用；应用会替换完整参数，重新读取可放弃此草稿。未处理前不能保存。");
        if (ImGui.button("应用完整 JSON")) {
            try {
                JsonElement properties = JsonParser.parseString(form.rawProperties.get());
                JsonObject candidate = form.event.deepCopy();
                candidate.add("properties", properties);
                List<String> errors = codec.validateEvent(candidate);
                if (errors.isEmpty()) {
                    beforeMutation.run();
                    form.event.add("properties", properties.deepCopy());
                    form.fields.clear();
                    form.rawError = "";
                    form.rawPending = false;
                    changed = true;
                } else form.rawError = String.join("；", errors);
            } catch (com.google.gson.JsonParseException exception) {
                form.rawError = "JSON 格式错误：" + exception.getMessage();
            }
        }
        if (!form.rawError.isEmpty()) ImGui.textColored(0xFF7777FF, form.rawError);
        if (ImGui.button("重新读取已应用参数")) {
            form.rawProperties.set(
                    form.event.has("properties") ? form.event.get("properties").toString() : "{}");
            form.rawError = "";
            form.rawPending = false;
        }
    }

    private static final class EventForm {
        private final JsonObject event;
        private final List<FieldState> fields = new ArrayList<>();
        private ImString rawProperties;
        private String rawError = "";
        private boolean rawPending;

        private EventForm(JsonObject event) {
            this.event = event;
        }
    }

    private static final class FieldState {
        private final EffectParameterField definition;
        private final ImString input = new ImString(2048);
        private final ImString repair = new ImString(2048);
        private final List<ImString> rowTexts = new ArrayList<>();
        private final List<ImString> angleTexts = new ArrayList<>();
        private JsonElement value;
        private JsonElement committed;
        private String error = "";
        private final ImInt durationWhole = new ImInt();
        private final ImInt durationNumerator = new ImInt();
        private final ImInt durationDenominator = new ImInt(1);
        private boolean durationPartsInitialized;
        private boolean durationPreferredOnly;

        private FieldState(EffectParameterField definition) {
            this.definition = definition;
        }

        private void load(JsonElement actual, EffectParameterCodec codec) {
            value = actual == null ? null : actual.deepCopy();
            committed = value == null ? null : value.deepCopy();
            input.set(codec.input(definition, value));
            repair.set(value == null ? "" : value.toString());
            error = value == null ? "" : codec.validate(definition, value);
            durationPartsInitialized = false;
            rowTexts.clear();
            angleTexts.clear();
        }

        private ImString rowText(int index, String value) {
            while (rowTexts.size() <= index) rowTexts.add(new ImString(1024));
            ImString text = rowTexts.get(index);
            if (!text.get().equals(value)) text.set(value);
            return text;
        }

        private ImString angleText(int index, String value) {
            while (angleTexts.size() <= index) angleTexts.add(new ImString(128));
            ImString text = angleTexts.get(index);
            if (!text.get().equals(value) && !ImGui.isItemActive()) text.set(value);
            return text;
        }
    }
}
