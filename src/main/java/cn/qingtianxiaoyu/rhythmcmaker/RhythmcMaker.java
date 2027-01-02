package cn.qingtianxiaoyu.rhythmcmaker;

import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartManifest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RevisionStore;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.CanvasPicture;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.PictureTrack;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditingSnapshot;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteTargetIndex;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackPoints;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlayTest;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.TrackNoteFootprint;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.TrackEditorPackets;
import cn.qingtianxiaoyu.rhythmcmaker.chart.NoteChanges;
import com.google.gson.Gson;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartStorage;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldInterval;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldFillPlanner;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.HoldGroupRules;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.EditorBeat;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldRole;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteKind;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteTransformField;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TimeFade;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackLayout;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorTrackBuildPolicy;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteLayout;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import cn.qingtianxiaoyu.rhythmcmaker.chart.TrackPlayback;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackApproach;
import cn.qingtianxiaoyu.rhythmcmaker.chart.PlaybackScore;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.HoldPlaybackStateMachine;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PotionEffectClearPolicy;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PotionDurationAtSeek;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackFrameScheduler;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackDemandProfile;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackDiagnostics;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackProfile;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartInspection;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.CaptionFrames;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.TrackGuides;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNotePool;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.StageNoteFrame;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.DisplayPose;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PersistentEffectStateFold;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayBootstrap;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.TextDisplayEventFold;
import cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackHotbarLayout;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.EffectPayload;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.GlowColors;
import cn.qingtianxiaoyu.rhythmcmaker.common.effect.WeatherOptions;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartImportProgress;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryAck;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorDeletionNotice;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorHudNotice;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorStageView;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.StagePreviewDraft;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.EditorHudNotice.Kind;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryHandshake;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.ChartEntryPayload.Stage;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import cn.qingtianxiaoyu.rhythmcmaker.config.RhythmcMakerConfig;
import cn.qingtianxiaoyu.rhythmcmaker.scene.SceneEditStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneManifest;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneSettings;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneSettingSelection;
import cn.qingtianxiaoyu.rhythmcmaker.common.scene.ScenePackageStorage;
import cn.qingtianxiaoyu.rhythmcmaker.common.chart.RegionTool;
import cn.qingtianxiaoyu.rhythmcmaker.chart.RegionNotes;
import cn.qingtianxiaoyu.rhythmcmaker.scene.RegionBlocks;
import cn.qingtianxiaoyu.rhythmcmaker.chart.ChartStorage.ImportedScene;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FireworkExplosionComponent;
import net.minecraft.component.type.FireworksComponent;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.AffineTransformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.scoreboard.Team;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.state.property.Property;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectTextFormatter;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import net.minecraft.world.WorldProperties;
import net.minecraft.world.level.ServerWorldProperties;
import net.minecraft.world.rule.GameRules;
import net.casual.arcade.dimensions.ArcadeDimensions;
import net.casual.arcade.dimensions.level.CustomLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class RhythmcMaker implements ModInitializer {
    public static final String MOD_ID = "rhythmc_maker";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static final BlockPos CHARTER_SPAWN = new BlockPos(0, 65, 0);
    private static final BlockPos EDITOR_SPAWN = new BlockPos(0, 66, 0);
    public static final RegistryKey<World> CHARTER_DIMENSION = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(MOD_ID, "charter"));
    public static final Item START_CHART_ITEM = registerMenuItem("start_chart", "开始写谱");
    // Keep the old registry entry only so saved stacks still resolve after upgrading.
    private static final Item LEGACY_ABOUT_ITEM = registerMenuItem("awa", "关于");
    public static final Item ABOUT_ITEM = registerMenuItem("about", "关于");
    public static final Item SETTINGS_ITEM = registerMenuItem("settings", "设置");
    public static final Item MORE_SETTINGS_ITEM = registerMenuItem("more_settings", "更多选项");
    public static final Item SCENE_EDITOR_ITEM = registerMenuItem("scene_editor", "场景编辑器");
    /** The former fourth slot is empty, including for callers inspecting the retired item. */
    @Deprecated public static final Item NOTE_WORKSPACE_ITEM = Items.AIR;
    public static final Item WORKSHOP_ITEM = registerMenuItem("style_workshop", "外观工坊");
    public static final Item TRACK_EDITOR_ITEM = registerMenuItem("track_editor", "轨道编辑器");
    public static final Item EFFECT_TRACK_ITEM = registerMenuItem("effect_track", "特效编辑器");
    // Keep the old item ID readable in existing saves; it is no longer issued.
    public static final Item SAVE_SCENE_ITEM = registerMenuItem("save_scene", "保存场景");
    public static final Item SCENE_SETTINGS_ITEM = registerMenuItem("scene_settings", "场景设置");
    public static final int SCENE_SETTINGS_SLOT = 8;
    public static final Item CHART_MENU_ITEM = registerMenuItem("chart_menu", "谱面菜单");
    public static final Item MORE_OPTIONS_RETURN_ITEM = registerMenuItem("more_options_return", "返回");
    public static final Item PLAY_ITEM = registerMenuItem("play", "播放");
    public static final Item PLAYBACK_PAUSE_ITEM = registerMenuItem("playback_pause", "暂停");
    public static final Item PLAYBACK_FORWARD_ITEM = registerMenuItem("playback_forward", "快进 1 Beat");
    public static final Item PLAYBACK_REWIND_ITEM = registerMenuItem("playback_rewind", "快退 1 Beat");
    public static final Item REGION_EDITOR_ITEM = registerMenuItem("region_editor", "区域编辑器");
    public static final Item NOTE_EDIT_ITEM = registerMenuItem("note_edit", "修改音符");
    // Decode old player inventories without keeping a second, functional export entry.
    private static final Item LEGACY_EXPORT_ITEM = registerMenuItem("export", "导出（已移至谱面菜单）");
    public static final Item TAP_NOTE_ITEM = registerNoteItem("tap_note", "TAP \u97f3\u7b26");
    public static final Item LOOK_NOTE_ITEM = registerNoteItem("look_note", "LOOK \u97f3\u7b26");
    public static final Item HOLD_NOTE_ITEM = registerNoteItem("hold_note", "HOLD \u97f3\u7b26");
    public static final Item DODGE_NOTE_ITEM = registerNoteItem("dodge_note", "DODGE \u97f3\u7b26");
    public static final Item HOLD_GROUP_NOTE_ITEM = registerNoteItem("hold_group_note", "HOLD\u7ec4 \u97f3\u7b26");
    private static final Map<UUID, NoteSliderDrag> NOTE_SLIDER_DRAGS = new java.util.HashMap<>();
    private static final Map<UUID, String> ACTIVE_CHARTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_CHART_LANES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PENDING_PLAYER_SETUP = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingHoldGroup> PENDING_HOLD_GROUPS = new ConcurrentHashMap<>();
    private record StageReserve(ServerWorld world, String chartId, StageNotePool pool, PlaybackDemandProfile profile) {}
    private static final Map<UUID, StageReserve> STAGE_RESERVES = new java.util.HashMap<>();
    private static void releaseStageReserve(UUID owner) {
        var old = STAGE_RESERVES.remove(owner);
        if (old != null) old.pool.close();
    }
    private static final Map<UUID, PendingEditorEntry> PENDING_EDITOR_ENTRIES = new ConcurrentHashMap<>();
    private static final ChunkTicketType TRACK_PREVIEW_TICKET = new ChunkTicketType(60, ChunkTicketType.FOR_LOADING);
    private static final ChunkTicketType EDITOR_TRACK_SWITCH_TICKET = new ChunkTicketType(0, ChunkTicketType.FOR_LOADING | ChunkTicketType.FOR_SIMULATION);
    private static final Map<RegistryKey<World>, EditorTrackSwitch> TRACK_SWITCHES = new ConcurrentHashMap<>();
    private static final Map<String, Integer> TRACK_REVISIONS = new ConcurrentHashMap<>();
    private static final Set<String> TEMPO_SAVES = ConcurrentHashMap.newKeySet();
    private static final java.util.Set<String> TRACK_SAVES = new java.util.HashSet<>();
    private static final Set<RegistryKey<World>> TRACK_INITIALIZED = ConcurrentHashMap.newKeySet();
    private static final ChunkTicketType EDITOR_ENTRY_TICKET = new ChunkTicketType(0, ChunkTicketType.FOR_LOADING);
    private static final long EDITOR_ENTRY_TIMEOUT_NANOS = java.util.concurrent.TimeUnit.MINUTES.toNanos(3);
    private static final Set<UUID> DIMENSION_TRAVEL_READY = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> SELECTED_START_BEATS = new ConcurrentHashMap<>();
    private static final Map<UUID, TrackSnapUndo> TRACK_SNAP_UNDOS = new ConcurrentHashMap<>();
    private static final Set<UUID> TRACK_SNAP_UNDO_INVALIDATIONS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, TrackSnapTask> TRACK_SNAP_TASKS = new ConcurrentHashMap<>();
    private static final Map<UUID, TrackSnapUndoTask> TRACK_SNAP_UNDO_TASKS = new ConcurrentHashMap<>();
    private static final Map<UUID, PlaybackSession> PLAYBACK_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, ScrollJudgementSession> SCROLL_JUDGEMENT_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<PlaybackChunkTicketKey>> PLAYBACK_CHUNK_TICKETS_BY_PLAYER = new ConcurrentHashMap<>();
    private static final Map<PlaybackChunkTicketKey, Integer> PLAYBACK_CHUNK_TICKET_REFERENCES = new ConcurrentHashMap<>();
    /** Original player transform for the effect-editor preview. The player entity follows the
     * judgment line for chunk tracking while CameraMixin owns the rendered view. */
    private static final Map<UUID, EffectPreviewPlayerState> EFFECT_PREVIEW_PLAYERS = new ConcurrentHashMap<>();
    private static final Set<UUID> EDITOR_TRACK_ADJUSTMENTS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> EDITOR_TRACK_ADJUSTMENT_NOTICES = new ConcurrentHashMap<>();
    private static final Map<UUID, java.util.List<ItemStack>> SAVED_HOTBARS = new ConcurrentHashMap<>();
    private static final Map<UUID, java.util.List<ItemStack>> SAVED_PLAYBACK_HOTBARS = new ConcurrentHashMap<>();
    private static final Map<UUID, java.util.List<ItemStack>> SAVED_SCENE_INVENTORIES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_SCENE_EDITORS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SCENE_OPERATION_STATUS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SCENE_OPERATION_NOTICES = new ConcurrentHashMap<>();
    private static final Set<UUID> SCENE_CAPTURE_PENDING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, String> ACTIVE_SCENE_CHARTS = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<SceneCaptureTask> SCENE_CAPTURE_TASKS = new ConcurrentLinkedQueue<>();
    private static final Map<RegistryKey<World>, EditorAreaTask> EDITOR_AREA_TASKS = new ConcurrentHashMap<>();
    private static final Map<RegistryKey<World>, EditorTrackRebuildTask> EDITOR_TRACK_REBUILD_TASKS = new ConcurrentHashMap<>();
    private static final Map<SceneEditorAreaKey, SceneEditorAreaTask> SCENE_EDITOR_AREA_TASKS = new ConcurrentHashMap<>();
    private static final Map<String, Rhythmc2ImportTransaction> RHYTHMC2_IMPORTS = new ConcurrentHashMap<>();
    private record SceneRef(String chart, String scene) {}
    private static final Map<UUID, SceneRef> PENDING_SCENE_TELEPORTS = new ConcurrentHashMap<>();
    private static final Map<RegistryKey<World>, EditorNoteRefreshTask> EDITOR_NOTE_REFRESH_TASKS = new ConcurrentHashMap<>();
    private static final Set<NoteDisplayChunkCleanup> NOTE_DISPLAY_CHUNK_CLEANUP_TASKS = ConcurrentHashMap.newKeySet();
    private static final Map<RegistryKey<World>, ChartManifest> CHART_CACHE_BY_WORLD = new ConcurrentHashMap<>();
    private static final Map<String, CachedChartState> CHART_CACHE_BY_ID = new ConcurrentHashMap<>();
    private static final Gson CHART_SNAPSHOT_GSON = new Gson();
    private static final ExecutorService CHART_PERSISTENCE_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "rhythmc-maker-chart-persistence");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<String, SceneAddition> SCENE_ADDITIONS = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<SceneImportTask> SCENE_IMPORT_TASKS = new ConcurrentLinkedQueue<>();
    private static final Set<String> IMPORTING_CHARTS = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> CHART_IMPORT_FAILURES = new ConcurrentHashMap<>();
    private static final Map<String, String> CHART_IMPORT_WARNINGS = new ConcurrentHashMap<>();
    private static final Set<String> CANCELLED_IMPORTS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Map<Integer, BlockState>> DECORATION_TEMPLATES = Map.of(
        "start", loadDecorationTemplate("start"),
        "yellow", loadDecorationTemplate("yellow"),
        "green", loadDecorationTemplate("green")
    );
    private static final String HUB_MAP_MARKER = ".rhythmc_maker_hub_map_v1_installed";
    private static final String CHARTER_WORLD_MARKER = ".rhythmc_maker_charter_world_v1";

    private static final String[] HUB_MAP_REGIONS = {"r.-1.-1.mca", "r.-1.0.mca", "r.0.-1.mca", "r.0.0.mca"};
    private static final DateTimeFormatter LAST_EDITED_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int PLAYBACK_PLATFORM_X = 200;
    private static final int PLAYBACK_PLATFORM_Y = 65;
    private static final int PLAYBACK_PLATFORM_Z = SceneEditStorage.SCENE_CENTER_Z;
    private static final int PLAYBACK_CHUNK_LOAD_RADIUS = 2;
    private static final double TEXT_DISPLAY_CENTER_X = 200.5;
    private static final double TEXT_DISPLAY_CENTER_Y = 66.0;
    private static final double TEXT_DISPLAY_CENTER_Z = -1.5;
    private static final int SCENE_SIZE = SceneManifest.MAX_SIZE;
    private static final int SCENE_WORK_CENTER_Y = SceneEditStorage.SCENE_CENTER_Y;
    private static final int PLAYBACK_RENDER_LEAD_TICKS = 1;
    private static final int PLAYBACK_MAX_PRELOADS_PER_TICK = 64;
    private static final int PLAYBACK_MAX_EFFECTS_PER_TICK = 8192;
    private static final int PLAYBACK_MAX_NOTE_EVENTS_PER_TICK = 256;
    private static final int PLAYBACK_MAX_ACTIVE_DISPLAYS = 256;
    // The note always disappears at this fixed world-space line, independent of playerSpeed.
    // Remove on the judgment line so the model and hit sound stay synchronized.
    private static final int PLAYBACK_DISPLAY_UPDATE_INTERVAL_TICKS = 1;

    private static final int PLAYBACK_START_DELAY_TICKS = 0;
    private static final float EFFECT_PREVIEW_DISPLAY_VIEW_RANGE = 32.0f;
    private static final int SCENE_IMPORT_BLOCKS_PER_TICK = 4096;
    private static volatile RhythmcMakerConfig config = new RhythmcMakerConfig();
    private static volatile MinecraftServer activeServer;
    private static volatile MinecraftServer chartCacheServer;
    private static MinecraftServer stoppingServer;
    private static long lastAutosaveTick;

    private static void sendEditorFeedback(ServerPlayerEntity player, Text message) {
        String value = message.getString();
        if (value.contains("失败") || value.contains("无法") || value.contains("不能") || value.contains("没有")
                || value.contains("找不到") || value.contains("必须") || value.contains("取消")
                || value.contains("仍在") || value.contains("稍后") || value.contains("请先")) {
            player.sendMessage(message, false);
        }
    }

    @Override public void onInitialize() {
        cn.qingtianxiaoyu.rhythmcmaker.config.MakerPaths.root(); // migrate before any screen or integrated server opens
        Workshop.register();
        PayloadTypeRegistry.playC2S().register(EditorStageView.Request.ID, EditorStageView.Request.CODEC);
        PayloadTypeRegistry.playS2C().register(EditorStageView.State.ID, EditorStageView.State.CODEC);
        PayloadTypeRegistry.playS2C().register(EditorStageView.Origin.ID, EditorStageView.Origin.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(EditorStageView.Request.ID, (packet, context) ->
                context.server().execute(() -> switchEditorStageView(context.player(), packet)));
        PayloadTypeRegistry.playC2S().register(TrackEditorPackets.Request.ID, TrackEditorPackets.Request.CODEC);
        PayloadTypeRegistry.playS2C().register(TrackEditorPackets.State.ID, TrackEditorPackets.State.CODEC);
        PayloadTypeRegistry.playS2C()
                .register(TrackEditorPackets.Tempo.ID, TrackEditorPackets.Tempo.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TrackEditorPackets.Request.ID, (packet, context) ->
                context.server().execute(() -> handleTrackEditor(context.player(), packet)));
        Registry.register(Registries.TICKET_TYPE, Identifier.of(MOD_ID, "editor_track_switch"), EDITOR_TRACK_SWITCH_TICKET);
        Registry.register(Registries.TICKET_TYPE, Identifier.of(MOD_ID, "track_preview"), TRACK_PREVIEW_TICKET);
        PayloadTypeRegistry.playS2C().register(SceneSettings.Open.ID, SceneSettings.Open.CODEC);
        PayloadTypeRegistry.playS2C().register(SceneSettings.Result.ID, SceneSettings.Result.CODEC);
        PayloadTypeRegistry.playC2S().register(SceneSettings.Fetch.ID, SceneSettings.Fetch.CODEC);
        PayloadTypeRegistry.playC2S().register(SceneSettings.Update.ID, SceneSettings.Update.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SceneSettings.Fetch.ID, (packet, context) ->
                context.server().execute(() -> openSceneSettings(context.player(), context.server())));
        ServerPlayNetworking.registerGlobalReceiver(SceneSettings.Update.ID, (packet, context) ->
                context.server().execute(() -> updateSceneSettings(context.player(), context.server(), packet)));
        PayloadTypeRegistry.playS2C().register(ChartEntryPayload.ID, ChartEntryPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(EditorDeletionNotice.ID, EditorDeletionNotice.CODEC);
        PayloadTypeRegistry.playS2C().register(EditorHudNotice.ID, EditorHudNotice.CODEC);
        PayloadTypeRegistry.playC2S().register(ChartEntryAck.ID, ChartEntryAck.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ChartEntryAck.ID, (ack, context) -> context.server().execute(() -> acknowledgeEditorEntry(context.player(), ack)));
        Registry.register(Registries.TICKET_TYPE, Identifier.of(MOD_ID, "editor_entry"), EDITOR_ENTRY_TICKET);
        Registry.register(Registries.TICKET_TYPE, Identifier.of(MOD_ID, "editor_grid"), GridRebuild.LOAD);
        HubGuide.register();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            activeServer = server;
            chartCacheServer = server;
            stoppingServer = null;
            lastAutosaveTick = 0;
            config = RhythmcMakerConfig.load(server);
            Path root = server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize();
            installHubMap(root);
            BUILT_STYLES.clear();
            styleServer = isCharterSave(server) ? server : null;
            if (styleServer!=null) Personalization.load();
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (server==styleServer && !HubGuide.start(server.getOverworld()))
                LOGGER.warn("Maker stage footprint has custom blocks. Preserving the existing lobby.");
            LOGGER.info("Rhythmc maker dynamic chart dimensions are loaded on demand");
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            stoppingServer = server;
            HubGuide.stop();
            Workshop.stop(server);
            styleServer=null;
            REGIONS.keySet().forEach(RhythmcMaker::clearRegion);
            for (UUID id : List.copyOf(NOTE_SLIDER_DRAGS.keySet())) finishNoteSliderDrag(id);
            for (UUID id : List.copyOf(PENDING_HOLD_GROUPS.keySet())) cancelPendingHoldGroup(id);
            for (var player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                stopPlayback(server, player, false);
                queueSceneCaptureOnDisconnect(server, player);
            }
            // Integrated servers can stop before DISCONNECT, or after it but without another tick.
            // Finish both already queued and newly requested captures while chunks are still valid.
            processSceneEditorAreaTasks(server);
            processSceneCaptureTasks(server);
            while (!SCENE_IMPORT_TASKS.isEmpty()) processSceneImportTasks(server);
            if (!SCENE_ADDITIONS.isEmpty()) flushChartPersistence(server);
            while (!SCENE_ADDITIONS.isEmpty()) processSceneAdditions(server);
            processRhythmc2ImportTransactions(server);
            List.copyOf(PENDING_EDITOR_ENTRIES.values()).forEach(RhythmcMaker::finishEditorEntry);
            List.copyOf(STAGE_RESERVES.keySet()).forEach(RhythmcMaker::releaseStageReserve);
            PENDING_EDITOR_ENTRIES.clear();
            TRACK_SWITCHES.values().forEach(EditorTrackSwitch::release);
            TRACK_SWITCHES.clear();
            flushChartPersistence(server);
            for(var state:CHART_CACHE_BY_ID.values())endRevisions(state);
            RevisionStore.drain();
            for (UUID playerId : Set.copyOf(PLAYBACK_CHUNK_TICKETS_BY_PLAYER.keySet())) releasePlaybackChunkTickets(server, playerId);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(RhythmcMaker::releaseServerState);
        registerRegionTool();
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            if (!isEditorWorld(world)) return;
            ChunkPos chunkPos = chunk.getPos();
            // Chunk generation can complete on a worker executor. All observer, entity,
            // and world mutation calls below must run on the server thread.
            world.getServer().execute(() -> {
                if (!isEditorWorld(world)) return;
                cleanupStaleNoteDisplays(world, chunkPos);
                NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.add(new NoteDisplayChunkCleanup(world.getRegistryKey(), chunkPos, 2));
            });
        });
        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() == World.OVERWORLD && isCharterWorld(server, world)) {
                configureCharterWorld(server, world);
            }
            if (isEditorWorld(world)) configureEditorWorld(server, world);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server==styleServer) {
                Workshop.tick(server);
                HubGuide.tick(server.getOverworld());
            }
            updatePendingHoldGroups(server);
            for (UUID id : List.copyOf(NOTE_SLIDER_DRAGS.keySet())) {
                var drag = NOTE_SLIDER_DRAGS.get(id);
                var player = server.getPlayerManager().getPlayer(id);
                if (player == null || player.getEntityWorld() != drag.world()
                        || !drag.chart().id.equals(ACTIVE_CHARTS.get(id)) || !isNoteEditTool(player.getMainHandStack())) {
                    finishNoteSliderDrag(id);
                }
            }
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                Integer remaining = PENDING_PLAYER_SETUP.get(player.getUuid());
                if (remaining == null) continue;
                if (remaining > 1) {
                    PENDING_PLAYER_SETUP.put(player.getUuid(), remaining - 1);
                    continue;
                }
                ServerWorld world = (ServerWorld) player.getEntityWorld();
                if (world.getRegistryKey() == World.OVERWORLD && isCharterWorld(server, world)) {
                    prepareHubPlayer(server, player, world);
                    PENDING_PLAYER_SETUP.remove(player.getUuid());
                    DIMENSION_TRAVEL_READY.add(player.getUuid());
                } else if (isEditorWorld(world)) {
                    ServerWorld hub = server.getOverworld();
                    if (isCharterWorld(server, hub)) prepareHubPlayer(server, player, hub);
                    PENDING_PLAYER_SETUP.remove(player.getUuid());
                    DIMENSION_TRAVEL_READY.add(player.getUuid());
                } else {
                    PENDING_PLAYER_SETUP.remove(player.getUuid());
                    DIMENSION_TRAVEL_READY.add(player.getUuid());
                }
            }
            processSceneImportTasks(server);
            processSceneAdditions(server);
            processEditorAreaTasks(server);
            processEditorTrackRebuildTasks(server);
            processSceneEditorAreaTasks(server);
            processSceneCaptureTasks(server);
            processRhythmc2ImportTransactions(server);
            processEditorNoteRefreshTasks(server);
            processNoteDisplayChunkCleanupTasks(server);
            processTrackSwitches();
            processPendingEditorEntries(server);
            processTrackSnapTasks(server);
            for (UUID playerId : TRACK_SNAP_UNDO_INVALIDATIONS) {
                if (TRACK_SNAP_UNDO_INVALIDATIONS.remove(playerId)) sendEditorHud(server.getPlayerManager().getPlayer(playerId), Kind.UNDO_STATE, 0, "");
            }
            processTrackSnapUndoTasks(server);
            maintainPlaybackChunkTickets(server);
            processScrollJudgementSessions(server);
            processPlaybackSessions(server);
            long tick = server.getTicks();
            if(tick%100==0&&config.snapshotMinutes>0)for(String id:Set.copyOf(ACTIVE_CHARTS.values())){
                var state=CHART_CACHE_BY_ID.get(id);
                if(state!=null&&state.versions!=null&&state.revision!=state.versionRevision
                        &&System.nanoTime()-state.versionTime>=TimeUnit.MINUTES.toNanos(config.snapshotMinutes)
                        &&!TRACK_SAVES.contains(id)&&!hasChartSceneWork(id)&&!ACTIVE_SCENE_CHARTS.containsValue(id)
                        &&PENDING_HOLD_GROUPS.isEmpty()&&NOTE_SLIDER_DRAGS.isEmpty())checkpoint(state,"自动快照",false);
            }
            if (tick - lastAutosaveTick < ticksForSeconds(config.autosaveIntervalSeconds)) return;
            lastAutosaveTick = server.getTicks();
            synchronizeChartNoteDisplays(server);
            for (CachedChartState state : CHART_CACHE_BY_ID.values()) {
                if (state.dirty) queueChartSave(server, state);
            }
        });
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!(world instanceof ServerWorld serverWorld) || !isEditorWorld(world) || !(player instanceof ServerPlayerEntity serverPlayer)) return ActionResult.PASS;
            if (isNoteEditTool(serverPlayer.getStackInHand(hand))) return ActionResult.SUCCESS;
            if (isSceneOperationBusy(serverPlayer.getUuid())) return ActionResult.FAIL;
            if (rejectEditorTrackAdjustment(serverPlayer)) return ActionResult.FAIL;
            if (hasPlaybackSession(serverPlayer.getUuid())) return ActionResult.FAIL;
            BlockPos target = hitResult.getBlockPos().offset(hitResult.getSide());
            ChartManifest chart = loadActiveChart(serverPlayer, serverWorld.getServer());
            Integer activeScene = ACTIVE_SCENE_EDITORS.get(serverPlayer.getUuid());
            if (editingBlocks(serverPlayer.getUuid()) || SCENE_CAPTURE_PENDING.contains(serverPlayer.getUuid())) return ActionResult.FAIL;
            if (serverPlayer.getStackInHand(hand).isOf(REGION_EDITOR_ITEM)) return ActionResult.FAIL;
            if(activeScene!=null){
                if(chart==null||!chart.id.equals(ACTIVE_SCENE_CHARTS.get(serverPlayer.getUuid()))||!insideActiveScene(serverPlayer,target,activeScene,chart))return ActionResult.FAIL;
                observeScene(serverPlayer,serverWorld,chart,target);
                return ActionResult.PASS;
            }
            ItemStack stack = serverPlayer.getStackInHand(hand);
            ItemStack mainHandStack = serverPlayer.getMainHandStack();
            PendingHoldGroup pendingHold = PENDING_HOLD_GROUPS.get(serverPlayer.getUuid());
            if (pendingHold != null && (!mainHandStack.isOf(HOLD_GROUP_NOTE_ITEM)
                    || serverPlayer.getInventory().getSelectedSlot() != pendingHold.selectedSlot())) {
                cancelPendingHoldGroup(serverPlayer.getUuid());
            }
            if (hand == net.minecraft.util.Hand.MAIN_HAND && stack.isOf(HOLD_GROUP_NOTE_ITEM)) {
                return placeHoldGroupEndpoint(serverPlayer, serverWorld, hand, chart, target);
            }
            if (!isNoteItem(stack)) return ActionResult.FAIL;
            if (!isValidNotePosition(target, chart, serverWorld) || pastSong(chart,target.getZ())) return ActionResult.FAIL;
            int type = noteType(stack);
            if (!isAllowedNoteTypeAtHeight(target.getY(), type)) return ActionResult.FAIL;
            if (containsNote(chart, serverWorld, target)) return ActionResult.FAIL;
            serverWorld.setBlockState(target, blockStateForType(type));
            playNotePlacementFeedback(serverPlayer, serverWorld, hand, target, type);
            ChartManifest.Note note = new ChartManifest.Note();
            note.id = UUID.randomUUID().toString();
            note.type = type;
            note.trackId = activeNoteTrack(chart);
            note.x = target.getX();
            note.y = target.getY();
            note.z = target.getZ();
            note.beat = PlaybackCoordinates.editorBeatAtBlockZ(chart, target.getZ());
            note.time = ChartTiming.beatToSeconds(chart, note.beat);
            chart.notes.add(note);
            invalidateTrackSnapUndo(serverPlayer.getUuid());
            try { saveChart(serverWorld.getServer(), chart); } catch (IOException ignored) { }
            updateNoteWorldRepresentation(serverWorld, chart, note, note.x, note.y, note.z, note.type);
            noteChange(serverPlayer.getUuid(),chart,"放置 "+PlayTest.TYPES[type],List.of(),List.of(note));
            return ActionResult.SUCCESS;
        });
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!(world instanceof ServerWorld) || !isEditorWorld(world) || !(player instanceof ServerPlayerEntity serverPlayer)) {
                return ActionResult.PASS;
            }
            if (isNoteEditTool(serverPlayer.getStackInHand(hand))) return ActionResult.SUCCESS;
            if (isSceneOperationBusy(serverPlayer.getUuid())) return ActionResult.FAIL;
            return rejectEditorTrackAdjustment(serverPlayer)
                    ? ActionResult.FAIL
                    : ActionResult.PASS;
        });
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!isEditorWorld(world) || !(world instanceof ServerWorld serverWorld) || !(player instanceof ServerPlayerEntity serverPlayer)) return true;
            if (isSceneOperationBusy(serverPlayer.getUuid())) return false;
            if (rejectEditorTrackAdjustment(serverPlayer)) return false;
            ChartManifest chart = loadActiveChart(serverPlayer, serverWorld.getServer());
            Integer activeScene = ACTIVE_SCENE_EDITORS.get(serverPlayer.getUuid());
            if (serverPlayer.getMainHandStack().isOf(REGION_EDITOR_ITEM)) return false;
            if (editingBlocks(serverPlayer.getUuid()) || SCENE_CAPTURE_PENDING.contains(serverPlayer.getUuid()) || hasPlaybackSession(player.getUuid())) return false;
            if(activeScene!=null){
                if(chart==null||!chart.id.equals(ACTIVE_SCENE_CHARTS.get(serverPlayer.getUuid()))||!insideActiveScene(serverPlayer,pos,activeScene,chart))return false;
                observeScene(serverPlayer,serverWorld,chart,pos);return true;
            }
            if (chart == null) return false;
            if (!isNoteBlock(state.getBlock())) return false;
            return containsNote(chart, serverWorld, pos);
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerWorld serverWorld) || !isEditorWorld(world)
                    || !(player instanceof ServerPlayerEntity serverPlayer) || !isNoteBlock(state.getBlock())
                    || ACTIVE_SCENE_EDITORS.containsKey(player.getUuid())) return;
            ChartManifest chart = loadActiveChart(serverPlayer, serverWorld.getServer());
            int brokenType = noteTypeForBlockState(state);
            boolean exactNoteBlock = chart != null && chart.notes != null && chart.notes.stream()
                    .anyMatch(note -> onActiveTrack(chart, note) && NoteEditRules.hasBlockRepresentationAt(note, brokenType, pos.getX(), pos.getY(), pos.getZ()));
            if (exactNoteBlock) removeNote(chart, serverWorld, pos, brokenType, serverPlayer);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            Workshop.leave(player);
            finishNoteSliderDrag(player.getUuid());
            cancelPendingHoldGroup(player.getUuid());
            boolean returningFromChart = player.getEntityWorld() instanceof ServerWorld world && isEditorWorld(world);
            PENDING_PLAYER_SETUP.remove(player.getUuid());
            PendingEditorEntry pending = PENDING_EDITOR_ENTRIES.get(player.getUuid());
            if (pending != null) finishEditorEntry(pending);
            restoreSceneHotbar(player);
            clearRegion(player.getUuid());
            PENDING_SCENE_TELEPORTS.remove(player.getUuid());
            if (server != stoppingServer) queueSceneCaptureOnDisconnect(server, player);
            ACTIVE_SCENE_EDITORS.remove(player.getUuid());
            ACTIVE_SCENE_CHARTS.remove(player.getUuid());
            TRACK_SNAP_TASKS.remove(player.getUuid());
            TRACK_SNAP_UNDO_TASKS.remove(player.getUuid());
            SCENE_OPERATION_STATUS.remove(player.getUuid());
            DIMENSION_TRAVEL_READY.remove(player.getUuid());
            stopPlayback(server, player, false);
            releaseStageReserve(player.getUuid());
            releasePlaybackChunkTickets(server, player.getUuid());
            if (returningFromChart && isCharterWorld(server, server.getOverworld())) {
                player.teleport(server.getOverworld(), CHARTER_SPAWN.getX()+.5, CHARTER_SPAWN.getY(), CHARTER_SPAWN.getZ()+.5, Set.of(), 0.0f, 0.0f, false);
                setPlayerSpawn(player, server.getOverworld(), CHARTER_SPAWN);
            }
            if (server != stoppingServer) saveActiveChart(server, player);
            String leaving=ACTIVE_CHARTS.remove(player.getUuid());
            if(leaving!=null&&!ACTIVE_CHARTS.containsValue(leaving)&&server!=stoppingServer)
                endRevisions(CHART_CACHE_BY_ID.get(leaving));
            ACTIVE_CHART_LANES.remove(player.getUuid());
            TRACK_SNAP_UNDOS.remove(player.getUuid());
            SELECTED_START_BEATS.remove(player.getUuid());
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            if (removeRetiredExportItem(player.getInventory())) player.currentScreenHandler.sendContentUpdates();
            // The player is not yet registered in ChunkLevelManager during JOIN. Moving here
            // leaves its source chunk tracker absent and makes the next cross-dimension move fail.
            DIMENSION_TRAVEL_READY.remove(player.getUuid());
            PENDING_PLAYER_SETUP.put(player.getUuid(), 2);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_enter")
                .then(net.minecraft.server.command.CommandManager.argument("chartId", com.mojang.brigadier.arguments.StringArgumentType.word())
                .executes(context -> enterChartDimension(context.getSource(), com.mojang.brigadier.arguments.StringArgumentType.getString(context, "chartId")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("hub")
                .executes(context -> returnHub(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_beats")
                .then(net.minecraft.server.command.CommandManager.argument("delta", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-1, 1))
                .executes(context -> adjustBeats(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "delta")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_beats_set")
                .then(net.minecraft.server.command.CommandManager.argument("value", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 32))
                .executes(context -> setBeats(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "value")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_layout_set")
                .then(net.minecraft.server.command.CommandManager.argument("divisions", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 32))
                    .then(net.minecraft.server.command.CommandManager.argument("lanes", com.mojang.brigadier.arguments.IntegerArgumentType.integer(EditorTrackLayout.MIN_LANE_COUNT, EditorTrackLayout.MAX_LANE_COUNT))
                        .executes(context -> setEditorLayout(context.getSource(),
                            com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "divisions"),
                            com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "lanes")))
                        .then(net.minecraft.server.command.CommandManager.argument("height", com.mojang.brigadier.arguments.IntegerArgumentType.integer(3, 5))
                            .executes(context -> setEditorLayout(context.getSource(),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "divisions"),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "lanes"),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "height")))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_track_snap")
                .executes(context -> snapFractionalNotes(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_track_snap_undo")
                .executes(context -> undoFractionalNoteSnap(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_edit")
                .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .then(net.minecraft.server.command.CommandManager.argument("x", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-300000.0, 300000.0))
                        .then(net.minecraft.server.command.CommandManager.argument("y", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-2048.0, 2048.0))
                            .then(net.minecraft.server.command.CommandManager.argument("beat", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0, 1000000.0))
                                .executes(context -> editChartNote(context.getSource(),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"),
                                    com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "x"),
                                    com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "y"),
                                    com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "beat"))))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_timing")
                .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .then(net.minecraft.server.command.CommandManager.argument("beat", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0, 1000000.0))
                        .executes(context -> editChartNoteTiming(context.getSource(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"),
                            com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "beat"))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_fraction")
                .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .then(net.minecraft.server.command.CommandManager.argument("whole", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 1000000))
                        .then(net.minecraft.server.command.CommandManager.argument("numerator", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 999))
                            .then(net.minecraft.server.command.CommandManager.argument("denominator", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 1000))
                                .executes(context -> editChartNoteFraction(context.getSource(),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"),
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "whole"),
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "numerator"),
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "denominator"))))))));
            var coordinateTarget = net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word());
            for (cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteCoordinateField field : cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteCoordinateField.values()) {
                coordinateTarget.then(net.minecraft.server.command.CommandManager.literal(field.name().toLowerCase(java.util.Locale.ROOT))
                    .then(net.minecraft.server.command.CommandManager.argument("value", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-300000.0, 300000.0))
                        .executes(context -> editChartNoteCoordinate(context.getSource(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"), field,
                            com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "value")))));
            }
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_coordinate").then(coordinateTarget));
            var transformCommand = net.minecraft.server.command.CommandManager.literal("rhythmc_note_transform");
            var transformTarget = net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word());
            for (NoteTransformField field : NoteTransformField.values()) {
                transformTarget.then(net.minecraft.server.command.CommandManager.literal(field.name().toLowerCase(java.util.Locale.ROOT))
                    .then(net.minecraft.server.command.CommandManager.argument("value", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(field.minimum(), field.maximum()))
                        .executes(context -> editChartNoteTransform(context.getSource(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"), field,
                            com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "value")))));
            }
            dispatcher.register(transformCommand.then(transformTarget));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_entrance")
                    .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(net.minecraft.server.command.CommandManager.argument("delay", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0))
                            .then(net.minecraft.server.command.CommandManager.argument("disabled", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                                .executes(context -> editChartNoteEntrance(context.getSource().getPlayerOrThrow(),
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"),
                                        com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "delay"),
                                        com.mojang.brigadier.arguments.BoolArgumentType.getBool(context, "disabled")))))));

            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_drag_begin")
                    .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                            .executes(context -> beginNoteSliderDrag(context.getSource().getPlayerOrThrow(),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_drag_end")
                    .executes(context -> finishNoteSliderDrag(context.getSource().getPlayerOrThrow().getUuid())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_type")
                .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .then(net.minecraft.server.command.CommandManager.argument("type", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                        .executes(context -> changeChartNoteType(context.getSource(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId"),
                            com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "type"))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_note_delete")
                .then(net.minecraft.server.command.CommandManager.argument("noteId", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(context -> deleteChartNote(context.getSource(),
                        com.mojang.brigadier.arguments.StringArgumentType.getString(context, "noteId")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_hold_toggle")
                .executes(context -> toggleHoldGroupItem(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_start_beat")
                .then(net.minecraft.server.command.CommandManager.argument("delta", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-16, 16))
                .executes(context -> adjustStartBeat(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "delta")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_start_beat_set")
                .then(net.minecraft.server.command.CommandManager.argument("beat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .executes(context -> setStartBeat(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "beat")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_teleport_beat")
                .then(net.minecraft.server.command.CommandManager.argument("beat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .executes(context -> teleportToBeat(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "beat")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_start_chunk")
                .then(net.minecraft.server.command.CommandManager.argument("delta", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-16, 16))
                    .executes(context -> adjustStartBeat(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "delta")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_start_chunk_set")
                .then(net.minecraft.server.command.CommandManager.argument("chunk", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .executes(context -> setStartBeat(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "chunk")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_teleport_chunk")
                .then(net.minecraft.server.command.CommandManager.argument("chunk", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .executes(context -> teleportToBeat(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "chunk")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_teleport_time")
                 .then(net.minecraft.server.command.CommandManager.argument("seconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0))
                     .executes(context -> teleportToSongTime(context.getSource(), com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "seconds")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_teleport_playback_scene")
                 .executes(context -> teleportToPlaybackScene(context.getSource())));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_teleport_editor_platform")
                  .executes(context -> teleportToEditorPlatform(context.getSource())));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_scene_editor")
                 .then(net.minecraft.server.command.CommandManager.argument("index", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                     .executes(context -> teleportToSceneEditor(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "index")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_scene_reset")
                 .then(net.minecraft.server.command.CommandManager.argument("index", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                     .executes(context -> resetSceneEditorCommand(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "index")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_scene_delete")
                 .then(net.minecraft.server.command.CommandManager.argument("index", com.mojang.brigadier.arguments.IntegerArgumentType.integer(2, 4096))
                     .executes(context -> deleteSceneEditorCommand(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "index")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_scene_save")
                 .executes(context -> saveSceneEditorCommand(context.getSource())));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_more_options")
                 .executes(context -> openMoreOptions(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_more_return")
                .executes(context -> closeMoreOptions(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_offset")
                .then(net.minecraft.server.command.CommandManager.argument("milliseconds", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-60000, 60000))
                    .executes(context -> adjustOffset(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "milliseconds")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_stop_playback")
                 .executes(context -> stopPlaybackCommand(context.getSource())));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_playback_pause_toggle")
                 .executes(context -> togglePlaybackPause(context.getSource())));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_pause_playback_at")
                 .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                     .executes(context -> pausePlaybackAt(context.getSource(), com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_resume_playback_at")
                 .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                     .then(net.minecraft.server.command.CommandManager.argument("rate", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.01, 10.0))
                         .executes(context -> resumePlaybackAt(context.getSource(),
                                 com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds"),
                                 com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "rate"))))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_playback_seek")
                 .then(net.minecraft.server.command.CommandManager.argument("beats", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(-1.0, 1.0))
                     .executes(context -> seekPlaybackByBeat(context.getSource(),
                         com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "beats")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_sync_formal_playback")
                 .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                     .executes(context -> syncFormalPlayback(context.getSource(), com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_set_playback_time")
                 .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                     .executes(context -> setPlaybackTime(context.getSource(), com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds")))));
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_play")
                .executes(context -> togglePlayback(context.getSource()))
                .then(net.minecraft.server.command.CommandManager.argument("startBeat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .executes(context -> togglePlayback(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "startBeat")))
                    .then(net.minecraft.server.command.CommandManager.argument("mode", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(context -> togglePlayback(context.getSource(),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "startBeat"),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(context, "mode"))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_play_beat")
                .executes(context -> togglePlayback(context.getSource()))
                .then(net.minecraft.server.command.CommandManager.argument("startBeat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .executes(context -> togglePlayback(context.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "startBeat")))
                    .then(net.minecraft.server.command.CommandManager.argument("mode", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(context -> togglePlayback(context.getSource(),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "startBeat"),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(context, "mode")))
                        .then(net.minecraft.server.command.CommandManager.argument("rate", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.01, 10.0))
                            .executes(context -> togglePlayback(context.getSource(),
                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "startBeat"),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(context, "mode"),
                                com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "rate")))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_play_beat_sync")
                .then(net.minecraft.server.command.CommandManager.argument("startBeat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096))
                    .then(net.minecraft.server.command.CommandManager.argument("mode", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .then(net.minecraft.server.command.CommandManager.argument("rate", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.01, 10.0))
                            .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0))
                                .executes(context -> togglePlayback(context.getSource(),
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "startBeat"),
                                    com.mojang.brigadier.arguments.StringArgumentType.getString(context, "mode"),
                                    com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "rate"),
                                    com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds"))))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_prepare")
                .executes(context -> prepareEffectPreview(context.getSource(), false))
                .then(net.minecraft.server.command.CommandManager.literal("track")
                    .executes(context -> prepareEffectPreview(context.getSource(), true))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_close")
                .executes(context -> closeEffectPreview(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_pause")
                .executes(context -> pauseEffectPreview(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_resume")
                .executes(context -> resumeEffectPreview(context.getSource()))
                .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0))
                    .then(net.minecraft.server.command.CommandManager.argument("rate", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.01, 10.0))
                        .executes(context -> resumeEffectPreviewAt(context.getSource().getPlayerOrThrow(),
                            com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds"),
                            com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "rate"))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_seek")
                .then(net.minecraft.server.command.CommandManager.argument("beat", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0))
                    .executes(context -> seekEffectPreview(context.getSource(),
                        com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "beat")))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_play")
                .then(net.minecraft.server.command.CommandManager.argument("beat", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.0))
                    .executes(context -> playEffectPreview(context.getSource(),
                        com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "beat")))));
        });
    }

    private static MinecraftServer styleServer;
    private static boolean isCharterSave(MinecraftServer server) {
        Path root = server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize();
        return Files.exists(root.resolve(HUB_MAP_MARKER))
            || Files.exists(root.resolve(CHARTER_WORLD_MARKER))
            || Files.exists(root.resolve(".rhythmc_maker_charter_map_installed"));
    }
    private static boolean isCharterWorld(MinecraftServer server, ServerWorld world) {
        return world.getRegistryKey() == World.OVERWORLD && isCharterSave(server);
    }
    public static boolean isEditorWorld(World world) {
        if (ChartDimensionManager.isChartWorld(world.getRegistryKey()) || world.getRegistryKey().equals(CHARTER_DIMENSION)) return true;
        // Keep recognizing pre-fix dynamic worlds so reconnect logic can return players to the hub.
        return world instanceof CustomLevel
            && world.getRegistryKey().getValue().getNamespace().equals(MOD_ID)
            && ChartDimensionManager.isChartWorld(world.getRegistryKey());
    }
    private static void configureCharterWorld(MinecraftServer server, ServerWorld world) {
        ((ServerWorldProperties) world.getLevelProperties()).setGameMode(GameMode.CREATIVE);
        server.setDefaultGameMode(GameMode.CREATIVE);
        server.getPlayerManager().setCheatsAllowed(true);
        server.setDifficulty(Difficulty.PEACEFUL, true);
        world.getGameRules().setValue(GameRules.KEEP_INVENTORY, true, server);
        world.getGameRules().setValue(GameRules.RESPAWN_RADIUS, 0, server);
        world.setSpawnPoint(WorldProperties.SpawnPoint.create(world.getRegistryKey(), CHARTER_SPAWN, 0.0f, 0.0f));
        LOGGER.info("Configured Rhythmc maker hub at spawn {}", CHARTER_SPAWN);
    }
    private static void configureEditorWorld(MinecraftServer server, ServerWorld world) {
        server.setDifficulty(Difficulty.PEACEFUL, true);
        server.getPlayerManager().setCheatsAllowed(true);
        world.getGameRules().setValue(GameRules.KEEP_INVENTORY, true, server);
        world.getGameRules().setValue(GameRules.RESPAWN_RADIUS, 0, server);
        cleanupOrphanedPlaybackDisplays(world);
        world.getGameRules().setValue(GameRules.TNT_EXPLODES, false, server);
        world.getGameRules().setValue(GameRules.ADVANCE_TIME,
                cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTimePolicy.advancesNaturally(true), server);
        ((ServerWorldProperties) world.getLevelProperties()).setGameMode(GameMode.CREATIVE);
        world.setSpawnPoint(WorldProperties.SpawnPoint.create(world.getRegistryKey(), EDITOR_SPAWN, 0.0f, 0.0f));
    }
    private static void prepareHubPlayer(MinecraftServer server, ServerPlayerEntity player, ServerWorld hub) {
        configureCharterWorld(server, hub);
        player.getInventory().clear();
        player.changeGameMode(GameMode.CREATIVE);
        player.teleport(hub, 0.5, 65.0, 0.5, Set.of(), 0.0f, 0.0f, false);
        setPlayerSpawn(player, hub, CHARTER_SPAWN);
        giveCharterItems(player);
        LOGGER.info("Prepared hub player {} at {}", player.getName().getString(), player.getBlockPos());
    }
    private static void prepareEditorPlayer(MinecraftServer server, ServerPlayerEntity player, ServerWorld editor) {
        configureEditorWorld(server, editor);
        if (!player.teleport(editor, EDITOR_SPAWN.getX(), EDITOR_SPAWN.getY(), EDITOR_SPAWN.getZ(), Set.of(), 0.0f, 0.0f, false)) {
            throw new IllegalStateException("谱面维度传送未成功");
        }
        setEditorPlayerSpawn(player, editor);
        player.changeGameMode(GameMode.CREATIVE);
        giveEditorItems(player);
    }
    private static void setPlayerSpawn(ServerPlayerEntity player, ServerWorld world, BlockPos position) {
        WorldProperties.SpawnPoint spawn = WorldProperties.SpawnPoint.create(world.getRegistryKey(), position, 0.0f, 0.0f);
        player.setSpawnPoint(new ServerPlayerEntity.Respawn(spawn, true), false);
    }
    private static void setEditorPlayerSpawn(ServerPlayerEntity player, ServerWorld editor) {
        WorldProperties.SpawnPoint spawn = WorldProperties.SpawnPoint.create(editor.getRegistryKey(), EDITOR_SPAWN, 0.0f, 0.0f);
        player.setSpawnPoint(new ServerPlayerEntity.Respawn(spawn, true), false);
    }
    private static boolean removeRetiredExportItem(net.minecraft.inventory.Inventory inventory) {
        boolean removed = false;
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (inventory.getStack(slot).isOf(LEGACY_EXPORT_ITEM)) {
                inventory.setStack(slot, ItemStack.EMPTY);
                removed = true;
            }
        }
        return removed;
    }

    public static boolean inStyleHub(ServerPlayerEntity player) {
        return player != null && player.getEntityWorld() instanceof ServerWorld world
                && world.getServer().isOnThread() && isCharterWorld(world.getServer(),world)
                && !isEnteringChart(player.getUuid()) && !hasPlaybackSession(player.getUuid());
    }
    static void restoreHubItems(ServerPlayerEntity player) {
        player.getInventory().setStack(0, menuStack(START_CHART_ITEM));
        player.getInventory().setStack(4, menuStack(ABOUT_ITEM));
        player.getInventory().setStack(8, menuStack(SETTINGS_ITEM));
        player.currentScreenHandler.sendContentUpdates();
    }
    private static void giveCharterItems(ServerPlayerEntity player) {
        player.getInventory().clear();
        restoreHubItems(player);
    }
    private static void giveEditorItems(ServerPlayerEntity player) {
        player.getInventory().clear();
        player.getInventory().setStack(0, new ItemStack(LOOK_NOTE_ITEM));
        player.getInventory().setStack(1, new ItemStack(DODGE_NOTE_ITEM));
        player.getInventory().setStack(2, new ItemStack(HOLD_NOTE_ITEM));
        player.getInventory().setStack(3, new ItemStack(TAP_NOTE_ITEM));
        player.getInventory().setStack(PlaybackHotbarLayout.PLAY_SLOT, menuStack(PLAY_ITEM));
        player.getInventory().setStack(5, menuStack(NOTE_EDIT_ITEM));
        player.getInventory().setStack(6, menuStack(REGION_EDITOR_ITEM));
        player.getInventory().setStack(7, menuStack(MORE_SETTINGS_ITEM));
        player.getInventory().setStack(8, menuStack(CHART_MENU_ITEM));
        player.currentScreenHandler.sendContentUpdates();
    }
    private static int openMoreOptions(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        java.util.List<ItemStack> hotbar = new java.util.ArrayList<>(9);
        for (int slot = 0; slot < 9; slot++) hotbar.add(player.getInventory().getStack(slot).copy());
        SAVED_HOTBARS.put(player.getUuid(), hotbar);
        fillMoreOptionsHotbar(player.getInventory());
        player.currentScreenHandler.sendContentUpdates();
        return 1;
    }

    private static void fillMoreOptionsHotbar(net.minecraft.inventory.Inventory inventory) {
        inventory.clear();
        inventory.setStack(0, menuStack(SCENE_EDITOR_ITEM));
        inventory.setStack(1, menuStack(EFFECT_TRACK_ITEM));
        inventory.setStack(2, menuStack(TRACK_EDITOR_ITEM));

        inventory.setStack(7, menuStack(SETTINGS_ITEM));
        inventory.setStack(8, menuStack(MORE_OPTIONS_RETURN_ITEM));
    }
    private static int closeMoreOptions(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        java.util.List<ItemStack> hotbar = SAVED_HOTBARS.remove(player.getUuid());
        player.getInventory().clear();
        if (hotbar != null) for (int slot = 0; slot < Math.min(9, hotbar.size()); slot++) player.getInventory().setStack(slot, hotbar.get(slot));
        player.currentScreenHandler.sendContentUpdates();
        return 1;
    }
    public static boolean isEnteringChart(UUID playerId) {
        return PENDING_EDITOR_ENTRIES.containsKey(playerId);
    }

    private static int enterChartDimension(net.minecraft.server.command.ServerCommandSource source, String chartId) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (Workshop.editing(player)) {
            player.sendMessage(Text.literal("请先在外观工坊保存或放弃编辑"), false);
            return 0;
        }
        if (isEnteringChart(player.getUuid())) return 0;
        if (!DIMENSION_TRAVEL_READY.contains(player.getUuid())) {
            player.sendMessage(Text.literal("制谱器正在完成玩家初始化，请稍后重试"), false);
            return 0;
        }
        if (!ServerPlayNetworking.canSend(player, ChartEntryPayload.ID)) {
            player.sendMessage(Text.literal("请更新 RhythMC Maker 客户端以进入谱面"), false);
            return 0;
        }
        PendingEditorEntry entry = new PendingEditorEntry(player, chartId);
        PENDING_EDITOR_ENTRIES.put(player.getUuid(), entry);
        stopPlayback(source.getServer(), player, false);
        sendEntryProgress(entry, 0, "正在读取谱面");
        return 1;
    }

    private static void acknowledgeEditorEntry(ServerPlayerEntity player, ChartEntryAck ack) {
        PendingEditorEntry entry = PENDING_EDITOR_ENTRIES.get(player.getUuid());
        if (entry == null || entry.player != player || !entry.handshake.accepts(ack)) return;
        if (ack.ready()) entry.handshake.acknowledge();
        else entry.failure = ack.stage() == Stage.SONG
                ? "\u5ba2\u6237\u7aef\u65e0\u6cd5\u89e3\u7801\u6b4c\u66f2"
                : "\u5ba2\u6237\u7aef\u65e0\u6cd5\u8bfb\u53d6\u8c31\u9762";
    }

    /** World/session references only. Global preferences, preset files and recoverable
     * drafts have independent owners and must survive a change of integrated server. */
    private static void releaseServerState(MinecraftServer server) {
        if (server != activeServer) return;
        activeServer = null;
        chartCacheServer = null;
        stoppingServer = null;
        ACTIVE_CHARTS.clear(); ACTIVE_CHART_LANES.clear(); SELECTED_START_BEATS.clear();
        NOTE_SLIDER_DRAGS.clear(); PENDING_HOLD_GROUPS.clear();
        PENDING_PLAYER_SETUP.clear(); PENDING_EDITOR_ENTRIES.clear(); DIMENSION_TRAVEL_READY.clear();
        CHART_CACHE_BY_WORLD.clear(); CHART_CACHE_BY_ID.clear();
        TRACK_SWITCHES.clear(); TRACK_REVISIONS.clear(); TRACK_SAVES.clear();
        TEMPO_SAVES.clear(); RESTORING.clear(); TRACK_INITIALIZED.clear(); BUILT_STYLES.clear();
        TRACK_SNAP_UNDOS.clear(); TRACK_SNAP_UNDO_INVALIDATIONS.clear();
        TRACK_SNAP_TASKS.clear(); TRACK_SNAP_UNDO_TASKS.clear();
        PLAYBACK_SESSIONS.clear(); SCROLL_JUDGEMENT_SESSIONS.clear();
        STAGE_FOOTPRINTS.clear(); STAGE_RESERVES.clear(); EFFECT_PREVIEW_PLAYERS.clear();
        PLAYBACK_CHUNK_TICKETS_BY_PLAYER.clear(); PLAYBACK_CHUNK_TICKET_REFERENCES.clear();
        CaptionFrames.clear(); TrackGuides.clear(); PlaybackProfile.clear(); stageTitle = null;
        EDITOR_TRACK_ADJUSTMENTS.clear(); EDITOR_TRACK_ADJUSTMENT_NOTICES.clear();
        SAVED_HOTBARS.clear(); SAVED_PLAYBACK_HOTBARS.clear(); SAVED_SCENE_INVENTORIES.clear();
        REGIONS.clear(); REGION_SCENES.clear(); ACTIVE_SCENE_EDITORS.clear(); ACTIVE_SCENE_CHARTS.clear();
        SCENE_OPERATION_STATUS.clear(); SCENE_OPERATION_NOTICES.clear();
        SCENE_CAPTURE_TASKS.clear(); SCENE_CAPTURE_PENDING.clear(); PENDING_SCENE_TELEPORTS.clear();
        SCENE_EDITOR_AREA_TASKS.clear(); EDITOR_AREA_TASKS.clear(); EDITOR_TRACK_REBUILD_TASKS.clear();
        EDITOR_NOTE_REFRESH_TASKS.clear(); NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.clear();
        SCENE_IMPORT_TASKS.clear(); IMPORTING_CHARTS.clear(); CANCELLED_IMPORTS.clear();
        SCENE_ADDITIONS.clear();
        SceneEditStorage.releaseViews();
        CHART_IMPORT_FAILURES.clear(); CHART_IMPORT_WARNINGS.clear(); RHYTHMC2_IMPORTS.clear();
    }

    private static void cancelPlaybackSceneImports(PlaybackSession session) {
        SCENE_IMPORT_TASKS.removeIf(task -> session.sessionId.equals(task.playbackSessionId) && task.writeCursor == 0 && task.clearCursor == 0);
        finishChartSceneWork(session.chart.id);
    }
    private static void processSceneImportTasks(MinecraftServer server) {
        SceneImportTask task = SCENE_IMPORT_TASKS.peek();
        if (task == null) return;
        if (isChartImportCancelled(task.chart.id)) {
            SCENE_IMPORT_TASKS.poll();
            return;
        }
        try {
            if (!task.process(server, SCENE_IMPORT_BLOCKS_PER_TICK)) return;
            SCENE_IMPORT_TASKS.remove(task);
            if (task.playbackSessionId != null && task.sceneId != null) {
                PlaybackSession playback = PLAYBACK_SESSIONS.values().stream().filter(session -> session.sessionId.equals(task.playbackSessionId)).findFirst().orElse(null);
                if (playback != null && task.sceneId.equals(playback.activeSceneId)) {
                    playback.applySceneJudgePlane(task.sceneManifest, task.frameAnchor, task.frameColors);
                }
            }
            task.finished.accept(null);
            boolean remaining = SCENE_IMPORT_TASKS.stream().anyMatch(pending -> pending.chart.id.equals(task.chart.id));
            if (!remaining) {
                finishChartSceneWork(task.chart.id);
                LOGGER.info("Finished importing Rhythmc scenes for chart {}", task.chart.id);
            }
        } catch (IOException | RuntimeException exception) {
            SCENE_IMPORT_TASKS.remove(task);
            SCENE_IMPORT_TASKS.removeIf(pending -> pending.chart.id.equals(task.chart.id));
            finishChartSceneWork(task.chart.id);
            CHART_IMPORT_FAILURES.put(task.chart.id, exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage());
            task.finished.accept(exception);
            LOGGER.error("Failed to import Rhythmc scenes for chart {}", task.chart.id, exception);
        }
    }
    private static void processPendingEditorEntries(MinecraftServer server) {
        for (PendingEditorEntry entry : List.copyOf(PENDING_EDITOR_ENTRIES.values())) {
            if (server.getPlayerManager().getPlayer(entry.player.getUuid()) != entry.player) {
                finishEditorEntry(entry);
                continue;
            }
            try {
                if ((!entry.dimensionEntered && entry.origin != entry.player.getEntityWorld())
                        || (entry.dimensionEntered && entry.editor != entry.player.getEntityWorld()) || !entry.player.isAlive()) {
                    throw new IOException("玩家已离开预加载位置");
                }
                if (entry.failure != null) throw new IOException(entry.failure);
                if (System.nanoTime() - entry.lastProgressAt >= EDITOR_ENTRY_TIMEOUT_NANOS) throw new IOException("预加载超时");
                switch (entry.handshake.stage()) {
                    case CHART -> loadEntryChart(server, entry);
                    case TRACK -> loadEntryTrack(server, entry);
                    case SONG -> loadEntrySong(server, entry);
                    case CHUNKS -> loadEntryChunks(server, entry);
                    default -> throw new IllegalStateException("Unexpected editor entry stage");
                }
            } catch (IOException | RuntimeException exception) {
                if (entry.dimensionEntered && entry.origin instanceof ServerWorld origin) {
                    entry.player.teleport(origin, entry.originX, entry.originY, entry.originZ, Set.of(), entry.originYaw, entry.originPitch, false);
                }
                finishEditorEntry(entry);
                LOGGER.warn("Failed to enter RhythMC chart {}", entry.chartId, exception);
                String detail = exception instanceof IOException ? exception.getMessage() : "请查看服务端日志";
                if (detail == null || detail.length() > 256) detail = "请查看服务端日志";
                ServerPlayNetworking.send(entry.player, new ChartEntryPayload(entry.handshake.token(), Stage.FAILED, 0, detail, new byte[0], false));
                entry.player.sendMessage(Text.literal("进入谱面失败：" + detail), false);
            }
        }
    }

    private static void loadEntryChart(MinecraftServer server, PendingEditorEntry entry) throws IOException {
        if (entry.handshake.awaitingAck()) return;
        if (entry.chart == null) {
            if(RESTORING.contains(entry.chartId))throw new IOException("正在恢复工程快照，请稍后重试");
            entry.chart = cachedChart(server, entry.chartId);
            if (entry.chart == null) throw new IOException("找不到谱面");
            entry.chart.trackLength = calculateTrackLength(entry.chart);
            saveChart(server, entry.chart);
            String previousDimensionId = entry.chart.dimensionId;
            ChartDimensionManager.key(entry.chart);
            if (!entry.chart.dimensionId.equals(previousDimensionId)) saveChart(server, entry.chart);
            if (!entry.dimensionEntered) {
                entry.editor = ChartDimensionManager.getOrCreate(server, entry.chart);
                configureEditorWorld(server, entry.editor);
                if (!entry.player.teleport(entry.editor, EDITOR_SPAWN.getX(), EDITOR_SPAWN.getY(), EDITOR_SPAWN.getZ(), Set.of(), 0.0f, 0.0f, false)) {
                    throw new IOException("谱面维度传送未成功");
                }
                setEditorPlayerSpawn(entry.player, entry.editor);
                entry.dimensionEntered = true;
            }
            entry.transfer = CHART_SNAPSHOT_GSON.toJson(entry.chart).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (entry.transfer.length > ChartEntryPayload.MAX_TRANSFER_BYTES) throw new IOException("谱面超过 64 MiB 的传输上限");
        }
        if (entry.handshake.advance()) sendEntryProgress(entry, 0, "正在准备轨道");
        else if (entry.transfer != null) sendEntryBlocks(entry);
    }

    private static void loadEntryTrack(MinecraftServer server, PendingEditorEntry entry) throws IOException {
        ChartManifest chart = entry.chart;
        if (CHART_IMPORT_FAILURES.containsKey(chart.id)) throw new IOException("谱面场景初始化失败，请查看服务端日志");
        if (isChartImporting(chart.id)) return;
        if (entry.editor == null || !entry.dimensionEntered) throw new IOException("玩家尚未进入谱面维度");
        if (!entry.trackInitializationStarted) {
            var worldKey = entry.editor.getRegistryKey();
            CHART_CACHE_BY_WORLD.put(worldKey, chart);
            TrackStyle style=Personalization.current();
            boolean built=hasEditorTrack(chart);
            boolean restyle=BUILT_STYLES.get(worldKey)!=style;
            if (!EDITOR_TRACK_REBUILD_TASKS.containsKey(worldKey) && !EDITOR_AREA_TASKS.containsKey(worldKey)) {
                // A freshly loaded persistent dimension has no in-memory style identity. Check the
                // local build stamp and end wall before trusting the previous session's work.
                if (restyle && built && styleStamp(chart,style).equals(chart.editorTrackStyleStamp)
                        && entry.editor.getBlockState(new BlockPos(0,64,-3-chart.trackLength)).isOf(Blocks.RED_STAINED_GLASS)) {
                    BUILT_STYLES.put(worldKey,style);
                    restyle=false;
                }
                // A saved multi-track world still needs its active projection restored once.
                // Use the ordered pass for large footprints, skipping unchanged decoration.
                // Sparse charts retain the targeted recovery instead of loading the whole line.
                boolean reuse = built && !restyle;
                boolean recover = reuse && !TRACK_INITIALIZED.contains(worldKey)
                        && !TRACK_SWITCHES.containsKey(worldKey) && needsOrderedRecovery(chart);
                if (!reuse || recover) {
                    var task=new EditorTrackRebuildTask(worldKey,0,chart.editorTrackBuiltLength,chart.trackLength,
                            divisionsPerBeat(chart),laneCount(chart),chart.editorTrackBuiltLaneCount,
                            entry.player.getUuid(),chart.selectedStartBeat);
                    task.entering=true;
                    task.grid=new GridRebuild(chart,divisionsPerBeat(chart),reuse);
                    task.grid.prefetch(entry.editor,0,task.totalWork,true);
                    chart.editorTrackStyleStamp=null;
                    EDITOR_TRACK_REBUILD_TASKS.put(worldKey,task);
                }
            }
            if (!chart.playbackStageInitialized || restyle && openingSceneId(chart).isEmpty()) queueOpeningStage(server, chart);
            reserveEntryChunks(entry);
            startEntryAudio(server,entry);
            entry.trackInitializationStarted = true;
        }
        entry.handshake.advance();
        sendEntryProgress(entry, 0, "正在准备歌曲");
    }

    private static boolean needsOrderedRecovery(ChartManifest chart) {
        int active = activeNoteTrack(chart);
        var footprint = trackFootprint(chart);
        if (!footprint.hasOtherTrack(active)) return false;
        int occupied = footprint.chunks(active,active,true).size();
        return occupied > EditorTrackSwitch.WINDOW && occupied >= Math.ceilDiv(chart.trackLength,64);
    }

    private static void loadEntrySong(MinecraftServer server, PendingEditorEntry entry) throws IOException {
        if (entry.handshake.awaitingAck()) return;
        if (entry.handshake.advance()) {
            sendEntryProgress(entry, 0, "正在检查制谱器轨道与播放区");
            return;
        }
        if (!entry.audioRead.isDone()) return;
        if (entry.transfer == null) {
            try { entry.transfer = entry.audioRead.join(); }
            catch (java.util.concurrent.CompletionException failure) {
                throw new IOException("歌曲读取失败或文件不存在", failure.getCause());
            }
        }
        sendEntryBlocks(entry);
    }

    private static void startEntryAudio(MinecraftServer server, PendingEditorEntry entry) throws IOException {
        if (entry.chart.audioFile == null || entry.chart.audioFile.isBlank()) throw new IOException("谱面未配置歌曲");
        if (entry.audioRead == null) {
            Path path = ChartStorage.audioPath(server, entry.chart);
            Path root = ChartStorage.root(server);
            entry.audioRead = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    Path audio = path.toRealPath();
                    if (!audio.startsWith(root.toRealPath()) || !Files.isRegularFile(audio)) throw new IOException("歌曲文件无效");
                    try (InputStream stream = Files.newInputStream(audio)) {
                        byte[] data = stream.readNBytes(ChartEntryPayload.MAX_TRANSFER_BYTES + 1);
                        if (data.length == 0 || data.length > ChartEntryPayload.MAX_TRANSFER_BYTES) throw new IOException("歌曲为空或超过 64 MiB 的传输上限");
                        return data;
                    }
                } catch (IOException exception) {
                    throw new java.util.concurrent.CompletionException(exception);
                }
            });
        }
    }

    private static void sendEntryBlocks(PendingEditorEntry entry) {
        // Keep the existing packet limit, ordering and final ACK. Bound both bytes and tick time.
        long deadline=System.nanoTime()+3_000_000L;
        int remaining=entry.editor.getServer().isHost(entry.player.getPlayerConfigEntry())?16:4;
        do {sendEntryBlock(entry);}
        while (entry.transfer!=null && --remaining>0 && System.nanoTime()<deadline);
    }

    private static void sendEntryBlock(PendingEditorEntry entry) {
        int end = Math.min(entry.transfer.length, entry.offset + ChartEntryPayload.BLOCK_BYTES);
        boolean last = end == entry.transfer.length;
        Stage stage = entry.handshake.stage();
        int percent = (int) ((long) end * 90 / entry.transfer.length);
        ServerPlayNetworking.send(entry.player, new ChartEntryPayload(entry.handshake.token(), stage, stage.progress(percent),
                last ? (stage == Stage.SONG ? "正在解码歌曲" : "正在解析谱面") : "正在同步数据",
                java.util.Arrays.copyOfRange(entry.transfer, entry.offset, end), last));
        entry.lastProgressAt = System.nanoTime();
        entry.offset = last ? 0 : end;
        if (last) {
            entry.transfer = null;
            if (stage == Stage.CHART || stage == Stage.SONG) {
                entry.handshake.awaitAck();
                if (stage == Stage.SONG) entry.audioRead = null;
            }
        }
    }

    private static void reserveEntryChunks(PendingEditorEntry entry) {
        ServerWorld editor=entry.editor;
        int beat=Math.clamp(entry.chart.selectedStartBeat,1,Math.max(1,entry.chart.beatCount));
        Set<ChunkPos> chunks = new java.util.LinkedHashSet<>();
        addEntryChunkArea(chunks, new ChunkPos(EDITOR_SPAWN), 1);
        chunks.addAll(playbackChunks(editor));
        int z = (int) Math.floor(PlaybackCoordinates.editorWorldZAtBeat(entry.chart, beat - 1.0));
        addEntryChunkArea(chunks, new ChunkPos(0, Math.floorDiv(z, 16)), 1);
        for (ChunkPos pos : chunks) {
            editor.getChunkManager().addTicket(EDITOR_ENTRY_TICKET, pos, 0);
            entry.chunks.add(pos);
        }
    }

    private static void loadEntryChunks(MinecraftServer server, PendingEditorEntry entry) throws IOException {
        ServerWorld editor = entry.editor;
        int beat = Math.clamp(entry.chart.selectedStartBeat, 1, Math.max(1, entry.chart.beatCount));
        // Transfer and decode audio while the server builds. Do not enable editing until BOTH
        // the client ACK and all track / projection / chunk checks have completed.
        ChartManifest chart=entry.chart;
        var key = entry.editor.getRegistryKey();
        EditorAreaTask area = EDITOR_AREA_TASKS.get(key);
        if (area != null) {
            sendEntryProgress(entry, area.cursor * 60 / Math.max(1, area.totalBeats), "正在生成轨道");
            return;
        }
        EditorTrackRebuildTask rebuild = EDITOR_TRACK_REBUILD_TASKS.get(key);
        if (rebuild != null) {
            int completed = Math.min(rebuild.newLength, rebuild.cursor)
                    + Math.max(0, Math.min(rebuild.oldLength - rebuild.newLength, rebuild.clearCursor - rebuild.newLength));
            sendEntryProgress(entry, completed * 60 / Math.max(1, rebuild.totalWork), "正在生成轨道与音符");
            return;
        }
        EditorNoteRefreshTask refresh = EDITOR_NOTE_REFRESH_TASKS.get(key);
        if (refresh != null) {
            sendEntryProgress(entry, 60 + refresh.cursor * 5 / Math.max(1, refresh.notes.size()), "正在载入音符");
            return;
        }
        if (!hasEditorTrack(chart)) throw new IOException("制谱器轨道未能完整生成");
        var switching = TRACK_SWITCHES.get(key);
        if (switching != null) {
            if (switching.blocked) throw new IOException("轨道方块恢复失败，请重新载入世界");
            sendEntryProgress(entry, 65 + switching.progress() / 10, "正在预加载分轨音符与区块 " + switching.progress() + "%");
            return;
        }
        if (TRACK_INITIALIZED.add(key)) {
            if (chart.tracks.size() > 1) HoldGroupModel.getInstance().reconcile(chart);
            var footprint = trackFootprint(chart);
            int active = activeNoteTrack(chart);
            if (footprint.hasOtherTrack(active)) {
                TRACK_SWITCHES.put(key, new EditorTrackSwitch(entry.editor, chart, active, active, footprint, true));
                sendEntryProgress(entry, 65, "正在预加载分轨音符与区块");
                return;
            }
        }
        int ready = 0;
        for (ChunkPos pos : entry.chunks) if (editor.getChunkManager().getWorldChunk(pos.x, pos.z) != null) ready++;
        if (ready != entry.chunks.size()) {
            sendEntryProgress(entry, 75 + ready * 10 / entry.chunks.size(), "区块 " + ready + "/" + entry.chunks.size());
            return;
        }
        if (isChartImporting(entry.chartId)) return;
        if (CHART_IMPORT_FAILURES.containsKey(entry.chartId)) throw new IOException("播放区初始化失败，请查看服务端日志");
        if (entry.notePool == null) {
            entry.demand = PlaybackDemandProfile.from(entry.chart);
            entry.notePool = new StageNotePool(entry.demand.maxVisibleNotes());
        }
        boolean warm = entry.notePool.warmStep(() -> {
            var display = new PlaybackBlockDisplayEntity(editor);
            display.setNoGravity(true); display.setInvulnerable(true);
            parkStageNote(display);
            return editor.spawnEntity(display) ? display : null;
        });
        sendEntryProgress(entry, 85 + 15 * entry.notePool.size() / Math.max(1, entry.notePool.target()),
                "音符实体 " + entry.notePool.size() + "/" + entry.notePool.target());
        if (!warm) return;
        String validationError = validateEditorEntry(server, entry.player, entry.chart, editor);
        if (validationError != null) throw new IOException("进入谱面制谱维度已取消：" + validationError);
        markSelectedStartBeat(editor, entry.chart, beat);
        prepareEditorPlayer(server, entry.player, editor);
        ACTIVE_CHARTS.put(entry.player.getUuid(), entry.chartId);
        beginRevisions(server,entry.player,entry.chartId);
        ACTIVE_CHART_LANES.put(entry.player.getUuid(), laneCount(entry.chart));
        SELECTED_START_BEATS.put(entry.player.getUuid(), beat);
        entry.handshake.advance();
        ServerPlayNetworking.send(entry.player, new ChartEntryPayload(entry.handshake.token(), Stage.COMPLETE, 100, "谱面已就绪", new byte[0], false));
        sendTrackState(entry.player, entry.chart, 100, "", true);
        releaseStageReserve(entry.player.getUuid());
        STAGE_RESERVES.put(entry.player.getUuid(), new StageReserve(editor, entry.chartId, entry.notePool, entry.demand));
        entry.notePool = null; // ownership transfers only for a completed entry
        finishEditorEntry(entry);
    }

    private static void addEntryChunkArea(Set<ChunkPos> chunks, ChunkPos center, int radius) {
        for (int x = center.x - radius; x <= center.x + radius; x++) {
            for (int z = center.z - radius; z <= center.z + radius; z++) chunks.add(new ChunkPos(x, z));
        }
    }

    private static void sendEntryProgress(PendingEditorEntry entry, int stepPercent, String detail) {
        Stage stage = entry.handshake.stage();
        int percent = stage.progress(stepPercent);
        if (entry.reportedStage == stage && entry.reportedPercent == percent && detail.equals(entry.reportedDetail)) return;
        if (entry.reportedStage != stage || percent > entry.reportedPercent || !detail.equals(entry.reportedDetail)) {
            entry.lastProgressAt = System.nanoTime();
        }
        entry.reportedStage = stage;
        entry.reportedPercent = percent;
        entry.reportedDetail = detail;
        ServerPlayNetworking.send(entry.player, new ChartEntryPayload(entry.handshake.token(), stage, percent, detail, new byte[0], false));
    }

    private static void finishEditorEntry(PendingEditorEntry entry) {
        PENDING_EDITOR_ENTRIES.remove(entry.player.getUuid(), entry);
        if (entry.notePool != null) { entry.notePool.close(); entry.notePool = null; }
        releaseEntryChunks(entry);
    }

    private static void releaseEntryChunks(PendingEditorEntry entry) {
        for (ChunkPos pos : entry.chunks) {
            if (PENDING_EDITOR_ENTRIES.values().stream().noneMatch(other -> other != entry && other.editor == entry.editor && other.chunks.contains(pos))) {
                entry.editor.getChunkManager().removeTicket(EDITOR_ENTRY_TICKET, pos, 0);
            }
        }
        entry.chunks.clear();
    }

    private static final class PendingEditorEntry {
        private final ChartEntryHandshake handshake = new ChartEntryHandshake();
        private final ServerPlayerEntity player;
        private final World origin;
        private final double originX;
        private final double originY;
        private final double originZ;
        private final float originYaw;
        private final float originPitch;
        private final String chartId;
        private final Set<ChunkPos> chunks = new java.util.HashSet<>();
        private ChartManifest chart;
        private ServerWorld editor;
        private byte[] transfer;
        private int offset;
        private java.util.concurrent.CompletableFuture<byte[]> audioRead;
        private long lastProgressAt = System.nanoTime();
        private Stage reportedStage;
        private int reportedPercent;
        private String reportedDetail;
        private String failure;
        private boolean dimensionEntered;
        private StageNotePool notePool;
        private PlaybackDemandProfile demand;
        private boolean trackInitializationStarted;

        private PendingEditorEntry(ServerPlayerEntity player, String chartId) {
            this.player = player;
            this.origin = player.getEntityWorld();
            this.originX = player.getX();
            this.originY = player.getY();
            this.originZ = player.getZ();
            this.originYaw = player.getYaw();
            this.originPitch = player.getPitch();
            this.chartId = chartId;
        }
    }

    private static String validateEditorEntry(MinecraftServer server, ServerPlayerEntity player, ChartManifest chart, ServerWorld editor) {
        if (!DIMENSION_TRAVEL_READY.contains(player.getUuid())) return "玩家区块追踪尚未就绪";
        if (editor == null || !ChartDimensionManager.isChartWorld(editor.getRegistryKey())) return "目标不是已注册的谱面动态维度";
        try {
            if (!editor.getRegistryKey().equals(ChartDimensionManager.key(chart))) return "谱面与目标动态维度不一致";
        } catch (IOException exception) {
            return "谱面没有有效的动态维度绑定";
        }
        try {
            editor.getChunk(EDITOR_SPAWN.getX() >> 4, EDITOR_SPAWN.getZ() >> 4);
            return null;
        } catch (RuntimeException exception) {
            LOGGER.error("Rhythmc maker chart dimension {} failed beat preflight", chart.dimensionId, exception);
            return "目标槽位出生区块无法加载";
        }
    }

    private static void verifyStaticEditorPool(MinecraftServer server) {
        ChartDimensionManager.preloadCharts(server);
    }
    private static int returnHub(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (Workshop.editing(player)) return 0;
        cancelPendingHoldGroup(player.getUuid());
        ServerWorld hub = source.getServer().getOverworld();
        if (!isCharterWorld(source.getServer(), hub)) { player.sendMessage(Text.literal("当前存档没有制谱器大厅"), false); return 0; }
        stopPlayback(source.getServer(), player, false);
        String chartId = ACTIVE_CHARTS.get(player.getUuid());
        if (chartId != null) {
            try {
                ChartManifest chart = cachedChart(source.getServer(), chartId);
                if (chart != null) {
                    if(java.util.Collections.frequency(ACTIVE_CHARTS.values(),chartId)==1)
                        endRevisions(CHART_CACHE_BY_ID.get(chartId));
                    chart.lastEdited = LocalDateTime.now().format(LAST_EDITED_FORMAT);
                    saveChart(source.getServer(), chart);
                    queueChartSave(source.getServer(), CHART_CACHE_BY_ID.get(chart.id));
                }
            } catch (IOException exception) {
                LOGGER.warn("Failed to record chart return time for {}", chartId, exception);
            }
        }
        releaseStageReserve(player.getUuid());
        clearRegion(player.getUuid());
        invalidateTrackSnapUndo(player.getUuid());
        ACTIVE_CHARTS.remove(player.getUuid());
        ACTIVE_CHART_LANES.remove(player.getUuid());
        SELECTED_START_BEATS.remove(player.getUuid());
        prepareHubPlayer(source.getServer(), player, hub);
        return 1;
    }
    private static int adjustOffset(net.minecraft.server.command.ServerCommandSource source, int milliseconds) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        chart.offsetMillis = Math.max(-60000L, Math.min(60000L, milliseconds));
        try {
            saveMetadataOnly(source.getServer(), chart);
            refreshNoteDisplays(world, chart);
        } catch (IOException ignored) {
            return 0;
        }
        sendEditorFeedback(player, Text.literal("谱面偏移值：" + chart.offsetMillis + " ms"));
        return 1;
    }
    private static int adjustBeats(net.minecraft.server.command.ServerCommandSource source, int delta) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) return 0;
        return updateDivisionsPerBeat(source, chart, divisionsPerBeat(chart) + delta);
    }
    private static int setBeats(net.minecraft.server.command.ServerCommandSource source, int target) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) return 0;
        return updateDivisionsPerBeat(source, chart, target);
    }
    private static int updateDivisionsPerBeat(net.minecraft.server.command.ServerCommandSource source, ChartManifest chart, int target) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return updateEditorLayout(source, chart, target, laneCount(chart));
    }

    private static int setEditorLayout(net.minecraft.server.command.ServerCommandSource source, int divisions, int lanes) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) return 0;
        return updateEditorLayout(source, chart, divisions, lanes);
    }

    private static int updateEditorLayout(net.minecraft.server.command.ServerCommandSource source, ChartManifest chart, int targetDivisions, int targetLaneCount) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return updateEditorLayout(source, chart, targetDivisions, targetLaneCount, EditorTrackLayout.of(chart).trackHeight());
    }

    private static int setEditorLayout(net.minecraft.server.command.ServerCommandSource source, int divisions, int lanes, int height) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ChartManifest chart = loadActiveChart(source.getPlayerOrThrow(), source.getServer());
        return chart == null ? 0 : updateEditorLayout(source, chart, divisions, lanes, height);
    }

    private static int updateEditorLayout(net.minecraft.server.command.ServerCommandSource source, ChartManifest chart, int targetDivisions, int targetLaneCount, int targetHeight) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (rejectEditorTrackAdjustment(player)) return 0;
        targetDivisions = EditorTrackLayout.boundedDivisionsPerBeat(targetDivisions);
        if (!EditorTrackLayout.isSupportedLaneCount(targetLaneCount)) {
            sendEditorFeedback(player, Text.literal("轨道宽度必须是 1 至 " + EditorTrackLayout.MAX_LANE_COUNT + " 的奇数"));
            return 0;
        }

        if (!EditorTrackLayout.isSupportedHeight(targetHeight)) return 0;
        EditorTrackLayout previousLayout = EditorTrackLayout.of(chart);
        EditorTrackLayout targetLayout = EditorTrackLayout.of(targetLaneCount, targetDivisions, targetHeight);
        if (targetHeight < previousLayout.trackHeight() && targetLayout.hasNotesAbove(chart)) {
            sendEditorFeedback(player, Text.literal("无法降低轨道：请先移动或删除超高音符"));
            return 0;
        }
        int previousDivisions = divisionsPerBeat(chart);
        int previousLaneCount = laneCount(chart);
        int previousTrackLength = Math.max(chart.trackLength, calculateTrackLength(chart));
        boolean gridOnly = targetDivisions != previousDivisions && targetLaneCount == previousLaneCount
                && targetHeight == previousLayout.trackHeight();
        boolean reusable = gridOnly && hasEditorTrack(chart) && chart.trackLength == previousTrackLength;
        if (targetDivisions == previousDivisions && targetLaneCount == previousLaneCount && targetHeight == previousLayout.trackHeight()) {
            sendEditorFeedback(player, Text.literal("制谱器轨道已是 " + targetLaneCount + " × " + targetDivisions));
            return 1;
        }
        if (targetLaneCount < previousLaneCount && hasNotesOutsideLaneRange(chart, targetLaneCount)) {
            sendEditorFeedback(player, Text.literal("无法缩窄轨道：请先移动或删除外侧轨道上的音符"));
            return 0;
        }

        int previousBeat = currentBeat(player, chart, previousDivisions);
        Map<String, BlockPos> oldNotePositions = captureNotePositions(chart);
        java.util.List<ChartManifest.Note> originalNotes = copyNotes(chart.notes);
        ServerWorld editor = null;
        try { editor = source.getServer().getWorld(ChartDimensionManager.key(chart)); } catch (IOException ignored) { }
        try {
            if (editor != null) {
                if (EDITOR_TRACK_REBUILD_TASKS.containsKey(editor.getRegistryKey())) {
                    sendEditorFeedback(player, Text.literal("制谱器轨道正在生成，请等待当前任务完成"));
                    return 0;
                }
                EDITOR_TRACK_ADJUSTMENTS.add(player.getUuid());
                EDITOR_AREA_TASKS.remove(editor.getRegistryKey());
                EDITOR_NOTE_REFRESH_TASKS.remove(editor.getRegistryKey());
            }
            targetLayout.applyTo(chart);
            ACTIVE_CHART_LANES.put(player.getUuid(), targetLaneCount);
            repositionNotes(chart);
            HoldGroupModel.getInstance().reconcile(chart);
            chart.trackLength = calculateTrackLength(chart);
            saveChart(source.getServer(), chart);
            invalidateTrackSnapUndo(player.getUuid());
            if (editor != null) CHART_CACHE_BY_WORLD.put(editor.getRegistryKey(), chart);
            if (openingSceneId(chart).isEmpty() && (targetLaneCount != previousLaneCount || targetHeight != previousLayout.trackHeight())) {
                queueOpeningStage(source.getServer(),chart);
            }
            if (editor != null) {
                EditorTrackRebuildTask rebuildTask = new EditorTrackRebuildTask(editor.getRegistryKey(), 0, previousTrackLength, chart.trackLength, targetDivisions, targetLaneCount, previousLaneCount, player.getUuid(), previousBeat);
                var occupied = cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.blockPositions(chart.notes, activeNoteTrack(chart));
                rebuildTask.obsoleteBlocks = oldNotePositions.values().stream()
                        .filter(pos -> !occupied.contains(new cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.BlockPosition(
                                pos.getX(), pos.getY(), pos.getZ())))
                        .sorted(java.util.Comparator.comparingInt(BlockPos::getZ).reversed()).toList();
                if (gridOnly) {
                    rebuildTask.grid = new GridRebuild(chart, previousDivisions, reusable
                            && BUILT_STYLES.get(editor.getRegistryKey()) == Personalization.current());
                }
                EDITOR_TRACK_REBUILD_TASKS.put(editor.getRegistryKey(), rebuildTask);
            }
            if (editor == null) {
                sendEditorFeedback(player, Text.literal("制谱器轨道已更新为 " + laneCount(chart) + " × " + divisionsPerBeat(chart)));
            }
            return 1;
        } catch (IOException exception) {
            EDITOR_TRACK_ADJUSTMENTS.remove(player.getUuid());
            EDITOR_TRACK_ADJUSTMENT_NOTICES.remove(player.getUuid());
            previousLayout.applyTo(chart);
            chart.notes = originalNotes;
            ACTIVE_CHART_LANES.put(player.getUuid(), previousLaneCount);
            repositionNotes(chart);
            chart.trackLength = calculateTrackLength(chart);
            if (editor != null) {
                restoreEditorTrackFoundation(editor, 0, chart.trackLength, previousLaneCount);
                extendEditorArea(editor, 0, chart.trackLength, previousDivisions, previousLaneCount);
                refreshNoteDisplays(editor, chart);
            }
            sendEditorFeedback(player, Text.literal("制谱器轨道更新失败，已恢复原布局"));
            return 0;
        }
    }

    private static int snapFractionalNotes(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        if (hasPlaybackSession(player.getUuid()) || isSceneOperationBusy(player.getUuid()) || rejectEditorTrackAdjustment(player)) return 0;
        java.util.List<ChartManifest.Note> original = copyNotes(chart.notes);
        if (original.isEmpty()) {
            sendEditorFeedback(player, Text.literal("没有需要吸附的音符"));
            return 1;
        }
        TrackSnapTask task = new TrackSnapTask(player, chart, world, original);
        checkpoint(CHART_CACHE_BY_ID.get(chart.id),"全谱吸附前",false);
        TRACK_SNAP_TASKS.put(player.getUuid(), task);
        beginSceneOperation(player.getUuid(), "正在吸附音符");
        sendEditorHud(player, Kind.SNAP, 0, "0 / " + task.total + " 个音符");
        return 1;
    }

    private static boolean isTrackSnapBusy(UUID playerId) {
        return playerId != null && TRACK_SNAP_TASKS.containsKey(playerId);
    }
    private static void processTrackSnapTasks(MinecraftServer server) {
        long tick = server.getTicks();
        for (var entry : TRACK_SNAP_TASKS.entrySet()) {
            UUID playerId = entry.getKey();
            TrackSnapTask task = entry.getValue();
            int budget = 32;
            while (budget-- > 0 && task.cursor < task.total) {
                ChartManifest.Note note = task.original.get(task.cursor);
                int index = task.cursor++;
                if (note == null || note.visualOnly) continue;
                boolean fractional = hasFraction(note.z);
                double targetZ = cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteSnapModel.getInstance().targetZ(task.chart, note);
                TrackSnapKey key = new TrackSnapKey(note.x, note.y, targetZ, note.type, note.trackId,
                        note.holdGroup < 0 ? "" : note.id);
                if (task.retainedKeys.contains(key)) {
                    task.removed.add(new TrackSnapRemovedNote(index, copyNote(note)));
                    continue;
                }
                ChartManifest.Note retained = copyNote(note);
                if (Math.abs(targetZ - note.z) > 1.0e-6) {
                    task.changed.add(new TrackSnapChangedNote(retained.id, retained.z, retained.beat, retained.time));
                    retained.z = targetZ;
                    retained.beat = PlaybackCoordinates.editorBeatAtBlockZ(task.chart, targetZ);
                    retained.time = ChartTiming.beatToSeconds(task.chart, retained.beat);
                    retained.editorBeat = null;
                }
                task.retained.add(retained);
                task.retainedKeys.add(key);
            }
            if (task.lastProgressTick < 0 || tick - task.lastProgressTick >= 20L || task.cursor >= task.total) {
                task.lastProgressTick = tick;
                int percent = task.total == 0 ? 99 : Math.min(99, task.cursor * 100 / task.total);
                sendEditorHud(server.getPlayerManager().getPlayer(playerId), Kind.SNAP, percent, task.cursor + " / " + task.total + " 个音符");
            }
            if (task.cursor >= task.total) finishTrackSnapTask(server, playerId, task);
        }
    }

    private static void finishTrackSnapTask(MinecraftServer server, UUID playerId, TrackSnapTask task) {
        if (!TRACK_SNAP_TASKS.remove(playerId, task)) return;
        try {
            if (task.changed.isEmpty() && task.removed.isEmpty()) {
                finishTrackOperation(server, playerId, Kind.SNAP, true, "没有需要吸附的音符");
                return;
            }
            task.chart.notes = task.retained;
            HoldGroupModel.getInstance().reconcile(task.chart);
            updateChartTotalBeats(task.chart);
            saveChartSynchronously(server, task.chart);
            Set<String> snappedNoteIds = new java.util.HashSet<>();
            for (ChartManifest.Note note : task.retained) {
                if (note != null && note.id != null && !note.id.isBlank()) snappedNoteIds.add(note.id);
            }
            TRACK_SNAP_UNDOS.put(playerId, new TrackSnapUndo(task.chart.id, task.original, snappedNoteIds));
            refreshNoteDisplays(task.world, task.chart);
            noteLog(playerId,task.chart).recordSnap(task.original,task.chart.notes,CHART_CACHE_BY_ID.get(task.chart.id).revision);
            finishTrackOperation(server, playerId, Kind.SNAP, true, "修改 " + task.changed.size() + " 个，移除重复 " + task.removed.size() + " 个");
        } catch (IOException | RuntimeException exception) {
            task.chart.notes = task.original;
            finishTrackOperation(server, playerId, Kind.SNAP, false, "吸附未完成，请查看日志");
            LOGGER.warn("Failed to persist fractional note snap for chart {}", task.chart.id, exception);
        }
    }

    private static int undoFractionalNoteSnap(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        TrackSnapUndo undo = TRACK_SNAP_UNDOS.get(player.getUuid());
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (undo == null || chart == null || !undo.chartId.equals(chart.id) || !(player.getEntityWorld() instanceof ServerWorld world)) {
            sendEditorFeedback(player, Text.literal("没有可撤销的轨道吸附"));
            return 0;
        }
        if (hasPlaybackSession(player.getUuid()) || isSceneOperationBusy(player.getUuid()) || !isEditorWorld(world)) return 0;
        TrackSnapUndoTask task = new TrackSnapUndoTask(chart, world, undo, copyNotes(chart.notes));
        TRACK_SNAP_UNDO_TASKS.put(player.getUuid(), task);
        beginSceneOperation(player.getUuid(), "正在撤销吸附");
        sendEditorHud(player, Kind.UNDO, 0, "0 / " + task.total + " 个音符");
        return 1;
    }
    private static void processTrackSnapUndoTasks(MinecraftServer server) {
        for (var entry : TRACK_SNAP_UNDO_TASKS.entrySet()) {
            UUID playerId = entry.getKey();
            TrackSnapUndoTask task = entry.getValue();
            int end = Math.min(task.total, task.cursor + 32);
            int originalCount = task.undo.originalNotes.size();
            while (task.cursor < end) {
                int index = task.cursor++;
                if (index < originalCount) task.restored.add(copyNote(task.undo.originalNotes.get(index)));
                else {
                    ChartManifest.Note note = task.current.get(index - originalCount);
                    if (note.id == null || note.id.isBlank() || !task.undo.snappedNoteIds.contains(note.id)) task.restored.add(copyNote(note));
                }
            }
            long tick = server.getTicks();
            if (task.lastProgressTick < 0 || tick - task.lastProgressTick >= 20L || task.cursor >= task.total) {
                task.lastProgressTick = tick;
                int percent = task.total == 0 ? 99 : Math.min(99, task.cursor * 100 / task.total);
                sendEditorHud(server.getPlayerManager().getPlayer(playerId), Kind.UNDO, percent, task.cursor + " / " + task.total + " 个音符");
            }
            if (task.cursor >= task.total) finishTrackSnapUndoTask(server, playerId, task);
        }
    }

    private static void finishTrackSnapUndoTask(MinecraftServer server, UUID playerId, TrackSnapUndoTask task) {
        if (!TRACK_SNAP_UNDO_TASKS.remove(playerId, task)) return;
        try {
            clearCurrentNoteBlocks(task.world, task.chart);
            task.chart.notes = task.restored;
            updateChartTotalBeats(task.chart);
            saveChartSynchronously(server, task.chart);
            TRACK_SNAP_UNDOS.remove(playerId);
            refreshNoteDisplays(task.world, task.chart);
            noteLog(playerId,task.chart).snappedBack(CHART_CACHE_BY_ID.get(task.chart.id).revision);
            finishTrackOperation(server, playerId, Kind.UNDO, true, "已恢复吸附前的音符");
        } catch (IOException | RuntimeException exception) {
            finishTrackOperation(server, playerId, Kind.UNDO, false, "撤销未完成，请查看日志");
            LOGGER.warn("Failed to undo fractional note snap for chart {}", task.chart.id, exception);
        }
    }

    private static void finishTrackOperation(MinecraftServer server, UUID playerId, Kind kind, boolean success, String detail) {
        completeSceneOperation(playerId, detail);
        sendEditorHud(server.getPlayerManager().getPlayer(playerId), kind, success ? 100 : -1, detail);
    }

    private static void sendEditorHud(ServerPlayerEntity player, Kind kind, int percent, String detail) {
        if (player != null && ServerPlayNetworking.canSend(player, EditorHudNotice.ID)) {
            ServerPlayNetworking.send(player, new EditorHudNotice(kind, percent, detail, canUndoTrackSnap(player.getUuid())));
        }
    }

    private static java.util.List<ChartManifest.Note> copyNotes(java.util.List<ChartManifest.Note> notes) {
        java.util.List<ChartManifest.Note> result = new java.util.ArrayList<>();
        if (notes != null) for (ChartManifest.Note note : notes) if (note != null) result.add(copyNote(note));
        return result;
    }
    private static ChartManifest.Note copyNote(ChartManifest.Note source) {
        return cn.qingtianxiaoyu.rhythmcmaker.chart.NoteChanges.copy(source);
    }

    private static boolean saveActiveChart(MinecraftServer server, ServerPlayerEntity player) {
        String id = ACTIVE_CHARTS.get(player.getUuid());
        if (id == null) return false;
        CachedChartState state = CHART_CACHE_BY_ID.get(id);
        if (state == null) {
            try { state = cacheChart(server, ChartStorage.find(server, id)); } catch (IOException ignored) { return false; }
        }
        return state != null && queueChartSave(server, state);
    }
    private static void saveChartSynchronously(MinecraftServer server, ChartManifest chart) throws IOException {
        CachedChartState state = cacheChart(server, chart);
        if (state == null) throw new IOException("谱面缓存无效");
        long revision;
        synchronized (state) {
            revision = ++state.revision;
            state.dirty = true;
            state.beginSave(revision);
        }
        try {
            state.writer(server).save(revision, chart);
        } catch (IOException | RuntimeException failure) {
            state.finishSave(revision, failure);
            throw failure;
        }
        if (state.finishSave(revision, null)) queueChartSave(server, state);
    }
    private static void saveChart(MinecraftServer server, ChartManifest chart) throws IOException {
        CachedChartState state = cacheChart(server, chart);
        if (state == null) throw new IOException("谱面缓存无效");
        synchronized (state) {
            state.revision++;
            state.dirty = true;
        }
    }
    public static void updateAuthoring(MinecraftServer server, UUID owner, String id, cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring data) throws IOException {
        if(!server.isOnThread() || id==null || !id.equals(ACTIVE_CHARTS.get(owner)))throw new IOException("当前谱面已切换");
        if(TEMPO_SAVES.contains(id))throw new IOException("请等待 BPM 更新完成");
        var current=cachedChart(server,id);
        if(current==null||current.partialSnapshot)throw new IOException("谱面尚未就绪");
        current.authoring=cn.qingtianxiaoyu.rhythmcmaker.chart.Authoring.copy(data);
        saveMetadataOnly(server,current);
    }

    // Only call for edits that leave the active chart's notes and timing intact.
    // Unknown writes must still invalidate history through RegionNotes.plan().
    private static void saveMetadataOnly(MinecraftServer server, ChartManifest chart) throws IOException {
        var state = cacheChart(server, chart);
        if (state == null || state.chart != chart) throw new IOException("谱面已切换");
        long before = state.revision;
        saveChart(server, chart);
        advanceMetadataHistory(chart, before, state.revision);
    }

    private static CompletableFuture<Void> persistMetadataOnly(MinecraftServer server, ChartManifest chart) throws IOException {
        saveMetadataOnly(server, chart);
        var state = CHART_CACHE_BY_ID.get(chart.id);
        queueChartSave(server, state);
        synchronized (state) { return state.saveCompletion; }
    }

    private static void advanceMetadataHistory(ChartManifest chart,long before,long after){
        if(after!=before+1)return;
        String prefix=chart.id+"/track/";
        for(var session:REGIONS.values())for(var e:session.tracks.entrySet()){
            if(e.getKey().startsWith(prefix))e.getValue().advanceUnchanged(before,after);
        }
    }
    public static CompletableFuture<Void> flushEditor(MinecraftServer server,UUID owner,String chartId){
        var player=server.getPlayerManager().getPlayer(owner);
        if(player==null||chartId==null||!chartId.equals(activeChart(player)))return CompletableFuture.failedFuture(new IOException("谱面已切换"));
        var state=CHART_CACHE_BY_ID.get(chartId);
        if(state==null||state.chart.partialSnapshot||TEMPO_SAVES.contains(chartId))return CompletableFuture.failedFuture(new IOException("谱面未就绪"));
        queueChartSave(server,state);
        synchronized(state){return state.saveCompletion;}
    }
    public static void saveCurrentChart(MinecraftServer server, ServerPlayerEntity player) { saveActiveChart(server, player); }
    public static void updateChart(MinecraftServer server, ChartManifest chart) throws IOException {
        CachedChartState state = cacheChart(server, chart);
        if (state == null) throw new IOException("谱面缓存无效");
        synchronized (state) {
            state.chart = chart;
            state.revision++;
            state.dirty = true;
        }
        queueChartSave(server, state);
    }
    public static java.util.concurrent.CompletableFuture<Void> updateChartAndWaitForPersistence(MinecraftServer server, ChartManifest chart) throws IOException {
        updateChart(server, chart);
        CachedChartState state = CHART_CACHE_BY_ID.get(chart.id);
        synchronized (state) { return state.saveCompletion; }
    }

    public static java.util.concurrent.CompletableFuture<Void> updateChartMetadataAndWaitForPersistence(MinecraftServer server, ChartManifest metadata) throws IOException {
        if (TEMPO_SAVES.contains(metadata.id)) throw new IOException("全谱 BPM 正在更新");
        ChartManifest current = cachedChart(server, metadata.id);
        if (current == null) throw new IOException("谱面不存在：" + metadata.id);
        // Both forms expose BPM read-only. Apply just the editable fields to the
        // complete active chart and use one queue for notes, effects and metadata.
        metadata.bpm = current.bpm;
        metadata.bpms = current.bpms;
        ChartStorage.applyMetadata(metadata, current);
        return persistMetadataOnly(server, current);
    }

    public static String activeChart(ServerPlayerEntity player) { return ACTIVE_CHARTS.get(player.getUuid()); }
    public static boolean canUndoTrackSnap(UUID playerId) { return playerId != null && TRACK_SNAP_UNDOS.containsKey(playerId); }
    public static void saveEffectEditor(MinecraftServer server, ServerPlayerEntity player,
                                       java.util.List<com.google.gson.JsonObject> effects,
                                       cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout layout) throws IOException {
        saveEffectEditorAndWaitForPersistence(server, player, effects, layout);
    }

    public static CompletableFuture<Void> saveEffectEditorAndWaitForPersistence(
            MinecraftServer server, ServerPlayerEntity player, List<JsonObject> effects,
            cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectEditorLayout layout) throws IOException {
        ChartManifest current = cachedChart(server, activeChart(player));
        if (current == null) throw new IOException("活动谱面已关闭");
        if (TEMPO_SAVES.contains(current.id)) throw new IOException("全谱 BPM 正在更新");
        current.effects = effects;
        current.effectEditorLayout = layout;
        return persistMetadataOnly(server, current);
    }
    public static void invalidateChart(String chartId) {
        if (chartId == null || chartId.isBlank()) return;
        TRACK_REVISIONS.remove(chartId);
        CHART_CACHE_BY_WORLD.forEach((key, chart) -> { if (chartId.equals(chart.id)) TRACK_INITIALIZED.remove(key); });
        STAGE_FOOTPRINTS.remove(chartId);
        CHART_CACHE_BY_ID.remove(chartId);
        CHART_CACHE_BY_WORLD.entrySet().removeIf(entry -> entry.getValue() != null && chartId.equals(entry.getValue().id));
    }

    public static boolean isChartImporting(String chartId) {
        return chartId != null && (IMPORTING_CHARTS.contains(chartId)||RESTORING.contains(chartId));
    }

    public static String chartSceneImportFailure(String chartId) {
        return chartId == null ? null : CHART_IMPORT_FAILURES.get(chartId);
    }
    public static String consumeChartImportWarning(String chartId) {
        return chartId == null ? null : CHART_IMPORT_WARNINGS.remove(chartId);
    }

    public static void clearChartSceneImportFailure(String chartId) {
        if (chartId != null) CHART_IMPORT_FAILURES.remove(chartId);
    }

    public static ChartImportProgress chartSceneImportProgress(String chartId) {
        if (chartId == null) return null;
        long importedCompleted = 0L;
        long importedTotal = 0L;
        for (SceneImportTask task : SCENE_IMPORT_TASKS) {
            if (!chartId.equals(task.chart.id)) continue;
            importedCompleted += task.writeCursor;
            importedTotal += Math.max(1, task.blockCount);
        }
        if (importedTotal > 0L) {
            return new ChartImportProgress(chartId, ChartImportProgress.Stage.IMPORTING_SCENES,
                    boundedInt(importedCompleted), boundedInt(importedTotal));
        }
        long generatedCompleted = 0L;
        long generatedTotal = 0L;
        for (SceneEditorAreaTask task : SCENE_EDITOR_AREA_TASKS.values()) {
            if (!chartId.equals(task.chartId)) continue;
            generatedCompleted += task.area.completed();
            generatedTotal += task.area.volume();
        }
        if (generatedTotal > 0L) {
            return new ChartImportProgress(chartId, ChartImportProgress.Stage.INITIALIZING_SCENES,
                    boundedInt(generatedCompleted), boundedInt(generatedTotal));
        }
        long capturedCompleted = 0L;
        long capturedTotal = 0L;
        for (SceneCaptureTask task : SCENE_CAPTURE_TASKS) {
            if (!chartId.equals(task.chartId)) continue;
            capturedCompleted += task.progressCompleted();
            capturedTotal += task.progressTotal();
        }
        if (capturedTotal > 0L) {
            return new ChartImportProgress(chartId, ChartImportProgress.Stage.SAVING_SCENES,
                    boundedInt(capturedCompleted), boundedInt(capturedTotal));
        }
        return IMPORTING_CHARTS.contains(chartId)
                ? ChartImportProgress.percent(chartId, ChartImportProgress.Stage.SAVING_SCENES, 99)
                : null;
    }

    private static int boundedInt(long value) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
    }

    public static boolean isEditorTrackAdjustmentPending(UUID playerId) {
        return EDITOR_TRACK_ADJUSTMENTS.contains(playerId);
    }

    public static boolean updateEffectEditorDivisions(ServerPlayerEntity player, int divisions) throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        ChartManifest chart = cachedChart(player.getEntityWorld().getServer(), activeChart(player));
        return chart != null && updateEditorLayout(player.getCommandSource(), chart, divisions, laneCount(chart)) == 1;
    }
    private static boolean rejectEditorTrackAdjustment(ServerPlayerEntity player) {
        if (isEnteringChart(player.getUuid()) || trackSwitchBusy(player)) return true;
        if (!EDITOR_TRACK_ADJUSTMENTS.contains(player.getUuid())) return false;
        long tick = activeServer == null ? Long.MAX_VALUE : activeServer.getTicks();
        long previousNotice = EDITOR_TRACK_ADJUSTMENT_NOTICES.getOrDefault(player.getUuid(), Long.MIN_VALUE);
        if (previousNotice == Long.MIN_VALUE || tick - previousNotice >= 20L) {
            sendEditorFeedback(player, Text.literal("正在调整制谱器轨道中，请等待调整完成"));
            EDITOR_TRACK_ADJUSTMENT_NOTICES.put(player.getUuid(), tick);
        }
        return true;
    }
    private static ChartManifest loadActiveChart(ServerPlayerEntity player, MinecraftServer server) {
        String id = ACTIVE_CHARTS.get(player.getUuid());
        if (id == null) return null;
        CachedChartState cached = CHART_CACHE_BY_ID.get(id);
        if (cached != null) return cached.chart;
        try { return cachedChart(server, id); } catch (IOException ignored) { return null; }
    }
    private static int editChartNote(net.minecraft.server.command.ServerCommandSource source, String noteId,
                                     double x, double y, double beat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        List<ChartManifest.Note> previous = editedNoteSnapshot(chart, note);
        if (!cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel.getInstance().setPosition(chart, note, x, y, beat)) return 0;
        return finishNoteEdit(player, world, chart, note, previous);
    }

    private static int editChartNoteCoordinate(net.minecraft.server.command.ServerCommandSource source, String noteId,
                                               cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteCoordinateField field, double value)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ChartManifest chart = loadActiveChart(source.getPlayerOrThrow(), source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        double x = field == cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteCoordinateField.X ? value : note.x;
        double y = field == cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteCoordinateField.Y ? value : NoteEditRules.editorRelativeY(note.y, note.type);
        return editChartNote(source, noteId, x, y, note.beat);
    }

    private static int editChartNoteEntrance(ServerPlayerEntity player, String noteId, double delay, boolean disabled) {
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack()) || rejectEditorTrackAdjustment(player) || isSceneOperationBusy(player.getUuid())
                || !Double.isFinite(delay) || delay < 0) return 0;
        var server = world.getServer();
        var chart = loadActiveChart(player, server);
        if (chart == null || !chart.dimensionId.equals(world.getRegistryKey().getValue().getPath())) return 0;
        var note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null || note.visualOnly) return 0;
        if (note.animationDelayBeats == delay && note.animationDisabled == disabled) return 1;
        var before = copyNote(note);
        note.animationDelayBeats = delay;
        note.animationDisabled = disabled;
        invalidateTrackSnapUndo(player.getUuid());
        try { updateChart(server, chart); }
        catch (IOException failure) { LOGGER.warn("Could not persist note entrance", failure); return 0; }
        recordNoteEdit(player.getUuid(), chart, note, "修改音符入场", List.of(before), List.of(note));
        sendEditorFeedback(player, Text.literal("音符入场设置已更新"));
        return 1;
    }

    private record NoteSliderDrag(ServerWorld world, ChartManifest chart, String noteId,
                                  List<ChartManifest.Note> before) {}

    private static void recordNoteEdit(UUID owner, ChartManifest chart, ChartManifest.Note note, String label,
                                       List<ChartManifest.Note> before, List<ChartManifest.Note> after) {
        var drag = NOTE_SLIDER_DRAGS.get(owner);
        if (drag == null || drag.chart() != chart || !drag.noteId().equals(note.id))
            noteChange(owner, chart, label, before, after);
    }

    private static int beginNoteSliderDrag(ServerPlayerEntity player, String noteId) {
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack()) || isSceneOperationBusy(player.getUuid())
                || rejectEditorTrackAdjustment(player)) return 0;
        ChartManifest chart = loadActiveChart(player, world.getServer());
        if (chart == null || chart.notes == null) return 0;
        var note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (!cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel.getInstance().canEdit(chart, note)) return 0;
        var drag = NOTE_SLIDER_DRAGS.get(player.getUuid());
        if (drag != null && drag.world() == world && drag.chart() == chart && drag.noteId().equals(noteId)) return 1;
        finishNoteSliderDrag(player.getUuid());
        NOTE_SLIDER_DRAGS.put(player.getUuid(), new NoteSliderDrag(world, chart, noteId, editedNoteSnapshot(chart, note)));
        updateNoteWorldRepresentation(world, chart, note, note);
        return 1;
    }

    private static int finishNoteSliderDrag(UUID playerId) {
        NoteSliderDrag drag = NOTE_SLIDER_DRAGS.remove(playerId);
        if (drag == null) return 0;
        var note = drag.chart().notes.stream().filter(candidate -> candidate != null && drag.noteId().equals(candidate.id)).findFirst().orElse(null);
        if (note != null) {
            updateNoteWorldRepresentation(drag.world(), drag.chart(), note, note);
            if (drag.chart().id.equals(ACTIVE_CHARTS.get(playerId)) && onActiveTrack(drag.chart(), note))
                noteChange(playerId, drag.chart(), "拖动音符参数", drag.before(), editedNoteSnapshot(drag.chart(), note));
        }
        return 1;
    }

    private static List<ChartManifest.Note> editedNoteSnapshot(ChartManifest chart, ChartManifest.Note note) {
        return (note.holdGroup < 0 ? List.of(note) : HoldGroupRules.members(chart, note.trackId, note.holdGroup))
                .stream().map(RhythmcMaker::copyNote).toList();
    }

    private static int finishNoteEdit(ServerPlayerEntity player, ServerWorld world, ChartManifest chart,
                                      ChartManifest.Note note, List<ChartManifest.Note> previous) {
        List<ChartManifest.Note> current = note.holdGroup < 0 ? List.of(note)
                : HoldGroupRules.members(chart, note.trackId, note.holdGroup);
        for (ChartManifest.Note old : previous) {
            if (current.stream().noneMatch(candidate -> candidate.id.equals(old.id))) removeStoredNote(world, chart, old);
        }
        for (ChartManifest.Note updated : current) {
            ChartManifest.Note old = previous.stream().filter(candidate -> candidate.id.equals(updated.id)).findFirst().orElse(updated);
            updateNoteWorldRepresentation(world, chart, updated, old);
        }
        invalidateTrackSnapUndo(player.getUuid());
        updateChartTotalBeats(chart);
        CachedChartState state = cacheChart(world.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(world.getServer(), state);
        recordNoteEdit(player.getUuid(), chart, note, "修改音符", previous, current);
        sendEditorFeedback(player, Text.literal("音符已更新"));
        return 1;
    }

    private static int changeChartNoteType(net.minecraft.server.command.ServerCommandSource source, String noteId, int type)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null || (type < 0 || type > 3)) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null || note.type == type || note.holdGroup >= 0) return 0;
        var before = copyNote(note);
        int oldType = note.type;
        double oldX = note.x;
        double oldY = note.y;
        double oldZ = note.z;
        if (!cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel.getInstance().setType(chart, note, type)) return 0;
        updateNoteWorldRepresentation(world, chart, note, oldX, oldY, oldZ, oldType);
        invalidateTrackSnapUndo(player.getUuid());
        CachedChartState state = cacheChart(source.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(source.getServer(), state);
        recordNoteEdit(player.getUuid(), chart, note, "修改音符类型", List.of(before), List.of(note));
        sendEditorFeedback(player, Text.literal("音符类型已改为 " + noteTypeName(type)));
        return 1;
    }

    private static int editChartNoteTiming(net.minecraft.server.command.ServerCommandSource source, String noteId, double beat)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Double.isFinite(beat) || beat < 0.0 || beat > EditorBeat.MAX_WHOLE) return 0;
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        return note == null ? 0 : editChartNote(source, noteId, note.x, NoteEditRules.editorRelativeY(note.y, note.type), beat);
    }

    private static int editChartNoteFraction(net.minecraft.server.command.ServerCommandSource source, String noteId,
                                               int whole, int numerator, int denominator)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        List<ChartManifest.Note> previous = editedNoteSnapshot(chart, note);
        if (!cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel.getInstance().setBeat(chart, note, new EditorBeat(whole, numerator, denominator))) return 0;
        return finishNoteEdit(player, world, chart, note, previous);
    }

    private static int editChartNoteTransform(net.minecraft.server.command.ServerCommandSource source, String noteId,
                                                NoteTransformField field, double value)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> onActiveTrack(chart, candidate) && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        List<ChartManifest.Note> previous = editedNoteSnapshot(chart, note);
        if (!cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditingModel.getInstance().setTransform(chart, note, field, value)) return 0;
        return finishNoteEdit(player, world, chart, note, previous);
    }

    private static int deleteChartNote(net.minecraft.server.command.ServerCommandSource source, String noteId)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note selected = chart.notes.stream().filter(note -> onActiveTrack(chart, note) && noteId.equals(note.id)).findFirst().orElse(null);
        if (selected == null) return 0;
        int removedGroup = selected.holdGroup;
        List<ChartManifest.Note> removed = selected.holdGroup < 0
                ? List.of(selected) : HoldGroupRules.members(chart, selected.trackId, selected.holdGroup);
        if (removedGroup >= 0) clearEditorHoldDisplays(world, chart.id, selected.trackId, removedGroup);
        for (ChartManifest.Note note : removed) removeStoredNote(world, chart, note);
        chart.notes.removeAll(removed);
        forgetDeletedHoldHead(chart, removed);
        CachedChartState state = cacheChart(source.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(source.getServer(), state);
        updateChartTotalBeats(chart);
        noteChange(player.getUuid(),chart,removed.size()>1?"删除 HOLD 组":"删除音符",removed,List.of());
        return removed.size();
    }

    private static int toggleHoldGroupItem(net.minecraft.server.command.ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        if (PENDING_HOLD_GROUPS.containsKey(player.getUuid())) {
            cancelPendingHoldGroup(player.getUuid());
            return 1;
        }
        int slot = player.getInventory().getSelectedSlot();
        ItemStack held = player.getInventory().getStack(slot);
        if (held.isOf(HOLD_NOTE_ITEM)) player.getInventory().setStack(slot, new ItemStack(HOLD_GROUP_NOTE_ITEM));
        else if (held.isOf(HOLD_GROUP_NOTE_ITEM)) player.getInventory().setStack(slot, new ItemStack(HOLD_NOTE_ITEM));
        else return 0;
        player.currentScreenHandler.sendContentUpdates();
        return 1;
    }

    private static ActionResult placeHoldGroupEndpoint(ServerPlayerEntity player, ServerWorld world,
                                                       net.minecraft.util.Hand hand, ChartManifest chart, BlockPos target) {
        if (chart == null || !isValidNotePosition(target, chart, world) || pastSong(chart,target.getZ()) || target.getY() != 65
                || containsNote(chart, world, target)) return ActionResult.FAIL;
        if (player.getInventory().getStack(player.getInventory().getSelectedSlot()).isOf(HOLD_GROUP_NOTE_ITEM) == false) {
            return ActionResult.FAIL;
        }
        double beat = PlaybackCoordinates.editorBeatAtBlockZ(chart, target.getZ());
        int trackId = activeNoteTrack(chart);
        PendingHoldGroup pending = PENDING_HOLD_GROUPS.get(player.getUuid());
        if (pending != null && pending.chart().id.equals(chart.id) && !chart.notes.contains(pending.head())) {
            PENDING_HOLD_GROUPS.remove(player.getUuid(), pending);
            pending = null;
        }
        if (pending != null) {
            if (!pending.chart().id.equals(chart.id) || pending.world() != world
                    || pending.selectedSlot() != player.getInventory().getSelectedSlot()) {
                cancelPendingHoldGroup(player.getUuid());
                return ActionResult.FAIL;
            }
            if (!HoldGroupRules.canAppend(pending.head(), trackId, beat)) {
                sendEditorFeedback(
                        player,
                        Text.literal(
                                "\u5c3e\u97f3\u7b26\u5fc5\u987b\u4f4d\u4e8e\u540c\u8f68\u9053\u4e14"
                                    + " Beat \u665a\u4e8e\u5934\u97f3\u7b26"));
                return ActionResult.FAIL;
            }
        }
        ChartManifest.Note note = new ChartManifest.Note();
        note.id = UUID.randomUUID().toString();
        note.type = 2;
        note.trackId = trackId;
        note.x = target.getX();
        note.y = target.getY();
        note.z = target.getZ();
        note.beat = beat;
        note.time = ChartTiming.beatToSeconds(chart, beat);
        BlockState previousState = world.getBlockState(target);
        world.setBlockState(target, Blocks.DIAMOND_BLOCK.getDefaultState());
        playNotePlacementFeedback(player, world, hand, target, 4);
        chart.notes.add(note);
        if (pending == null) {
            PENDING_HOLD_GROUPS.put(player.getUuid(), new PendingHoldGroup(chart, world, note,
                    player.getInventory().getSelectedSlot(), previousState));
            sendEditorFeedback(player, Text.literal("\u8bf7\u653e\u7f6e\u5c3e\u97f3\u7b26"));
        } else {
            int groupId = HoldGroupRules.nextGroupId(chart);
            pending.head().holdGroup = groupId;
            pending.head().holdRole = HoldRole.HEAD;
            note.holdGroup = groupId;
            note.holdRole = HoldRole.TAIL;
            updateNoteWorldRepresentation(world, chart, pending.head(), pending.head().x, pending.head().y, pending.head().z, pending.head().type);
            updateNoteWorldRepresentation(world, chart, note, note.x, note.y, note.z, note.type);
            PENDING_HOLD_GROUPS.remove(player.getUuid(), pending);
            player.getInventory().setStack(pending.selectedSlot(), new ItemStack(HOLD_NOTE_ITEM));
            player.currentScreenHandler.sendContentUpdates();
            sendEditorFeedback(player, Text.literal("Hold \u97f3\u7b26\u7ec4\u5df2\u521b\u5efa"));
            rebuildEditorHoldDisplays(world, chart, trackId, groupId);
        }
        invalidateTrackSnapUndo(player.getUuid());
        updateNoteWorldRepresentation(world, chart, note, note.x, note.y, note.z, note.type);
        CachedChartState state = cacheChart(world.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(world.getServer(), state);
        if(pending!=null)noteChange(player.getUuid(),chart,"放置 HOLD 组",List.of(),HoldGroupRules.members(chart,trackId,note.holdGroup));
        return ActionResult.SUCCESS;
    }

    private static int activeNoteTrack(ChartManifest chart) { return ChartTrackRules.active(chart); }

    private static boolean onActiveTrack(ChartManifest chart, ChartManifest.Note note) {
        return note != null && note.trackId == activeNoteTrack(chart);
    }

    private static boolean trackSwitchBusy(ServerPlayerEntity player) {
        String id = activeChart(player);
        return id != null && TEMPO_SAVES.contains(id)
                || player.getEntityWorld() instanceof ServerWorld world
                        && (TRACK_SWITCHES.containsKey(world.getRegistryKey())
                                || tempoRebuilding(world));
    }

    private static boolean tempoRebuilding(ServerWorld world) {
        var task = EDITOR_TRACK_REBUILD_TASKS.get(world.getRegistryKey());
        return task != null && task.oldTempoBlocks != null;
    }

    public static boolean isSwitchingEditorTrack(ServerPlayerEntity player) { return trackSwitchBusy(player); }

    private static void handleTrackEditor(ServerPlayerEntity player, TrackEditorPackets.Request request) {
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || isEnteringChart(player.getUuid())) return;
        ChartManifest chart = loadActiveChart(player, world.getServer());
        if (chart == null || !chart.dimensionId.equals(world.getRegistryKey().getValue().getPath())) return;
        int revision = TRACK_REVISIONS.getOrDefault(chart.id, 0);
        boolean divisions = request.action() == TrackEditorPackets.Action.DIVISIONS;
        boolean geometryChange =
                divisions
                        || request.action() == TrackEditorPackets.Action.SELECT
                        || request.action() == TrackEditorPackets.Action.TEMPO;
        if (request.action() == TrackEditorPackets.Action.FETCH) {
            var task = TRACK_SWITCHES.get(world.getRegistryKey());
            sendTrackState(player, chart, task == null ? 100 : task.blocked ? -1 : task.progress(), task != null && task.blocked ? "轨道恢复失败；已锁定编辑，请重新载入世界" : "", true);
            return;
        }
        if (!chart.id.equals(request.chart()) || request.revision() != revision || TRACK_SAVES.contains(chart.id) || TRACK_SWITCHES.containsKey(world.getRegistryKey())
                || hasPendingEditorTrackDisplayWork(world.getRegistryKey()) || EDITOR_AREA_TASKS.containsKey(world.getRegistryKey())
                || EDITOR_TRACK_REBUILD_TASKS.containsKey(world.getRegistryKey()) || isChartImporting(chart.id)
                || world.getPlayers().stream().anyMatch(other -> trackEditBlockedByPlayback(other, geometryChange)
                        || isEnteringChart(other.getUuid()) || ACTIVE_SCENE_EDITORS.containsKey(other.getUuid()) || isEditorOperationBusy(other.getUuid()))) {
            var switching = TRACK_SWITCHES.get(world.getRegistryKey());
            sendTrackState(player, chart, switching != null && !switching.blocked ? switching.progress() : -1,
                    switching != null && switching.blocked ? "轨道恢复失败；已锁定编辑，请重新载入世界" : "轨道状态已变化或正在执行其他操作，请重试", true);
            return;
        }
        try {
            if (request.action() == TrackEditorPackets.Action.TEMPO) {
                if (!ServerPlayNetworking.canSend(player, TrackEditorPackets.Tempo.ID)
                        || request.track() != activeNoteTrack(chart)
                        || request.document().length() > TrackEditorPackets.MAX_DOCUMENT)
                    throw new IllegalArgumentException("BPM 编辑请求已失效");
                startTempoEdit(player, world, chart, request.document());
                return;
            }
            if (divisions) {
                if (request.track() < 1 || request.track() > 32) throw new IllegalArgumentException("每 Beat 分数须为 1–32");
                closeIdleTrackPreviews(world);
                if (updateEffectEditorDivisions(player, request.track())) sendTrackState(world, chart, 100, "", false);
                else sendTrackState(player, chart, -1, "每 Beat 分数未更新，请稍后重试", false);
                return;
            }
            var track = ChartTrackRules.find(chart, request.track());
            if (track == null && request.action() != TrackEditorPackets.Action.CREATE) throw new IllegalArgumentException("轨道不存在");
            switch (request.action()) {
                case SELECT -> {
                    if (track.id == activeNoteTrack(chart)) { sendTrackState(player, chart, 100, "", true); return; }
                    closeIdleTrackPreviews(world);
                    for (var other : world.getPlayers()) {
                        finishNoteSliderDrag(other.getUuid());
                        cancelPendingHoldGroup(other.getUuid());
                        invalidateTrackSnapUndo(other.getUuid());
                    }
                    var footprint = trackFootprint(chart);
                    var task = new EditorTrackSwitch(world, chart, activeNoteTrack(chart), track.id, footprint, false);
                    TRACK_SWITCHES.put(world.getRegistryKey(), task);
                    sendTrackState(world, chart, 0, "正在切换至 " + ChartTrackRules.label(track), false);
                    return;
                }
                case CREATE, COPY, COPY_NOTES -> {
                    var sourceTrack = request.action() == TrackEditorPackets.Action.CREATE ? null : track;
                    if (chart.tracks.size() >= 64) throw new IllegalArgumentException("最多管理 64 条轨道");
                    int next = chart.tracks.stream().filter(java.util.Objects::nonNull).mapToInt(value -> value.id).max().orElse(0);
                    int id = Math.max(chart.editorNextTrackId, Math.addExact(next, 1));
                    var created = sourceTrack == null ? new ChartManifest.Track(id) : ChartTrackRules.copy(sourceTrack);
                    created.id = id;
                    if (sourceTrack == null) created.unitSpeedInGaps = true;
                    if (sourceTrack != null) {
                        String name = ChartTrackRules.label(sourceTrack);
                        created.name = name.substring(0, Math.min(44, name.length())) + " 副本";
                    }
                    var nextId = Math.addExact(id, 1);
                    var tracks = new java.util.ArrayList<>(chart.tracks);
                    tracks.add(created);
                    trackDocument(tracks);
                    if (request.action() == TrackEditorPackets.Action.COPY_NOTES) {
                        var copies = new java.util.ArrayList<ChartManifest.Note>();
                        var pendingHeads = PENDING_HOLD_GROUPS.values().stream().map(PendingHoldGroup::head).collect(java.util.stream.Collectors.toSet());
                        for (var old : chart.notes) if (old != null && old.trackId == track.id && !pendingHeads.contains(old)) {
                            var copy = copyNote(old); copy.id = UUID.randomUUID().toString(); copy.trackId = id; copies.add(copy);
                        }
                        chart.notes.addAll(copies);
                    }
                    chart.tracks = tracks;
                    chart.editorNextTrackId = nextId;
                }
                case DELETE -> {
                    if (track.id == 0 || chart.tracks.size() <= 1) throw new IllegalArgumentException("默认轨道不能删除");
                    if (track.id == activeNoteTrack(chart)) throw new IllegalArgumentException("请先切到其他轨道再删除当前轨道");
                    if (ChartTrackRules.referenced(chart.effects, track.id)) throw new IllegalArgumentException("有特效引用此轨道，请先解除引用");
                    var tracks = new java.util.ArrayList<>(chart.tracks);
                    tracks.remove(track);
                    chart.tracks = tracks;
                    chart.notes.removeIf(note -> note != null && note.trackId == track.id);
                    updateChartTotalBeats(chart);
                }
                case UPDATE -> {
                    var json = com.google.gson.JsonParser.parseString(request.document());
                    var changes = json.isJsonArray() ? CHART_SNAPSHOT_GSON.fromJson(json, ChartManifest.Track[].class)
                            : new ChartManifest.Track[]{CHART_SNAPSHOT_GSON.fromJson(json, ChartManifest.Track.class)};
                    if (changes.length == 0 || changes.length > chart.tracks.size()) throw new IllegalArgumentException("轨道草稿无效");
                    var tracks = new java.util.ArrayList<>(chart.tracks);
                    var ids = new java.util.HashSet<Integer>();
                    for (var changed : changes) {
                        if (!json.isJsonArray()) changed.id = track.id;
                        var original = ChartTrackRules.find(chart, changed.id);
                        if (original == null || !ids.add(changed.id)) throw new IllegalArgumentException("轨道草稿已失效");
                        ChartTrackRules.validate(changed, original);
                        changed.unitSpeedInGaps |=
                                original.unitSpeedInGaps
                                        || cn.qingtianxiaoyu.rhythmcmaker.chart.playback
                                                .EditorSpeedCoverage.changed(
                                                original.speedEvents, changed.speedEvents);
                        tracks.set(tracks.indexOf(original), changed);
                    }
                    trackDocument(tracks);
                    var previousTracks = chart.tracks;
                    var previousSpeed = chart.speedEvents;
                    chart.tracks = tracks;
                    if (ids.contains(0)) chart.speedEvents = ChartTrackRules.find(chart, 0).speedEvents.stream().map(event ->
                            new ChartManifest.SpeedEvent(event.startBeat, event.endBeat, event.startValue, event.endValue, event.easingType))
                            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
                    var server = world.getServer();
                    TRACK_SAVES.add(chart.id);
                    try {
                        persistMetadataOnly(server, chart).whenComplete((unused, failure) -> server.execute(() -> {
                            TRACK_SAVES.remove(chart.id);
                            if (failure == null) {
                                TRACK_REVISIONS.merge(chart.id, 1, Integer::sum);
                                for (var other : world.getPlayers()) invalidateTrackSnapUndo(other.getUuid());
                                sendTrackState(world, chart, 100, "轨道草稿已保存", true);
                            } else {
                                chart.tracks = previousTracks;
                                chart.speedEvents = previousSpeed;
                                try { saveMetadataOnly(server, chart); } catch (IOException error) {
                                                                    LOGGER.warn(
                                                                            "Could not mark chart"
                                                                                + " for retry",
                                                                            error); }
                                if (player.getEntityWorld() == world) sendTrackState(player, chart, -1, "轨道保存失败，草稿已保留，可重试", true);
                            }
                        }));
                    } catch (IOException | RuntimeException failure) {
                        TRACK_SAVES.remove(chart.id);
                        chart.tracks = previousTracks;
                        chart.speedEvents = previousSpeed;
                        throw failure;
                    }
                    return;
                }
                default -> { return; }
            }
            TRACK_REVISIONS.merge(chart.id, 1, Integer::sum);
            for (var other : world.getPlayers()) invalidateTrackSnapUndo(other.getUuid());
            if (request.action() == TrackEditorPackets.Action.CREATE || request.action() == TrackEditorPackets.Action.COPY)
                persistMetadataOnly(world.getServer(), chart);
            else updateChart(world.getServer(), chart);
            sendTrackState(world, chart, 100, "轨道已更新", true);
        } catch (IOException | RuntimeException | com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
            String reason = failure instanceof IllegalArgumentException && failure.getMessage() != null
                    ? failure.getMessage() : "轨道操作失败，请查看服务端日志";
            sendTrackState(player, chart, -1, reason.length() <= 256 ? reason : "轨道操作失败", true);
        }
    }

    private static void startTempoEdit(
            ServerPlayerEntity player,
            ServerWorld world,
            ChartManifest chart,
            String document) {
        var state = CHART_CACHE_BY_ID.get(chart.id);
        if (state == null
                || world.getPlayers().stream()
                        .anyMatch(
                                p ->
                                        NOTE_SLIDER_DRAGS.containsKey(p.getUuid())
                                                || PENDING_HOLD_GROUPS.containsKey(p.getUuid())))
            throw new IllegalArgumentException("请在谱面保存和音符编辑完成后再修改 BPM");
        final long revision;
        final ChartManifest isolated;
        synchronized (state) {
            if (state.saving || state.chart != chart)
                throw new IllegalArgumentException("谱面正在保存，请稍后修改 BPM");
            revision = state.revision;
            isolated =
                    cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft.liveSnapshot(chart);
        }
        closeIdleTrackPreviews(world);
        var server = world.getServer();
        checkpoint(state,"修改 BPM 前",false);
        TEMPO_SAVES.add(chart.id);
        TRACK_SAVES.add(chart.id);
        sendTrackState(world, chart, 0, "正在重算全谱 BPM", false);
        java.util.concurrent.CompletableFuture.supplyAsync(
                        () ->
                                document.startsWith("[")
                                  ? cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit.replace(isolated,
                                        java.util.Arrays.asList(CHART_SNAPSHOT_GSON.fromJson(document,ChartManifest.BpmEvent[].class)))
                                  : cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit.plan(isolated,
                                        CHART_SNAPSHOT_GSON.fromJson(document,cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit.Edit.class)))
                .whenComplete(
                        (next, error) ->
                                server.execute(
                                        () -> {
                                            try {
                                                if (error != null) {
                                                    Throwable cause =
                                                            error.getCause() == null
                                                                    ? error
                                                                    : error.getCause();
                                                    throw new IllegalArgumentException(
                                                            cause.getMessage() == null
                                                                    ? "BPM 修改失败"
                                                                    : cause.getMessage());
                                                }
                                                if (state.chart != chart
                                                        || state.revision != revision
                                                        || player.getEntityWorld() != world
                                                        || server.getPlayerManager()
                                                                        .getPlayer(player.getUuid())
                                                                != player)
                                                    throw new IllegalArgumentException(
                                                            "谱面或会话已变化，未应用 BPM 修改");
                                                trackDocument(next.tracks);
                                                int oldLength = chart.trackLength;
                                                var movedBlocks =
                                                        new java.util.ArrayList<
                                                                ChartManifest.Note>();
                                                boolean movedNotes = false;
                                                for (int i = 0; i < chart.notes.size(); i++) {
                                                    var n = chart.notes.get(i);
                                                    if (n == null
                                                            || n.trackId != activeNoteTrack(chart)
                                                            || n.z == next.notes.get(i).z) continue;
                                                    movedNotes = true;
                                                    if (!NoteEditRules.usesDisplayEntity(n))
                                                        movedBlocks.add(n);
                                                }
                                                final boolean rebuild =
                                                        movedNotes || oldLength != next.trackLength;
                                                updateChartAndWaitForPersistence(server, next)
                                                        .whenComplete(
                                                                (ok, failure) ->
                                                                        server.execute(
                                                                                () -> {
                                                                                    TRACK_SAVES
                                                                                            .remove(
                                                                                                    chart.id);
                                                                                    TEMPO_SAVES
                                                                                            .remove(
                                                                                                    chart.id);
                                                                                    if (failure
                                                                                            != null) {
                                                                                        boolean
                                                                                                reverted =
                                                                                                        false;
                                                                                        synchronized (
                                                                                                state) {
                                                                                            if (state.chart
                                                                                                            == next
                                                                                                    && state.revision
                                                                                                            == revision
                                                                                                                    + 1) {
                                                                                                state.chart =
                                                                                                        chart;
                                                                                                state.noteTargetIndex =
                                                                                                        null;
                                                                                                state.trackFootprint =
                                                                                                        null;
                                                                                                state.dirty =
                                                                                                        true;
                                                                                                reverted =
                                                                                                        true;
                                                                                            }
                                                                                        }
                                                                                        queueChartSave(
                                                                                                server,
                                                                                                state);
                                                                                        if (reverted
                                                                                                || state.chart
                                                                                                        != next) {
                                                                                            sendTrackState(
                                                                                                    world,
                                                                                                    state.chart,
                                                                                                    -1,
                                                                                                    reverted
                                                                                                            ? "BPM 写盘失败，已保留原谱"
                                                                                                            : "谱面已变化，请刷新",
                                                                                                    true);
                                                                                            return;
                                                                                        }
                                                                                    }

                                                                                    CHART_CACHE_BY_WORLD
                                                                                            .put(
                                                                                                    world
                                                                                                            .getRegistryKey(),
                                                                                                    next);
                                                                                    TRACK_REVISIONS
                                                                                            .merge(
                                                                                                    next.id,
                                                                                                    1,
                                                                                                    Integer
                                                                                                            ::sum);
                                                                                    for (var other : world.getPlayers()) {
                                                                                        invalidateTrackSnapUndo(other.getUuid());
                                                                                        SELECTED_START_BEATS.put(other.getUuid(),next.selectedStartBeat);
                                                                                    }
                                                                                    if (rebuild) {
                                                                                        var task =
                                                                                                new EditorTrackRebuildTask(
                                                                                                        world
                                                                                                                .getRegistryKey(),
                                                                                                        0,
                                                                                                        oldLength,
                                                                                                        next.trackLength,
                                                                                                        divisionsPerBeat(
                                                                                                                next),
                                                                                                        laneCount(
                                                                                                                next),
                                                                                                        laneCount(
                                                                                                                chart),
                                                                                                        player
                                                                                                                .getUuid(),
                                                                                                        next.selectedStartBeat);
                                                                                        task.oldTempoBlocks =
                                                                                                movedBlocks;
                                                                                        EDITOR_TRACK_REBUILD_TASKS
                                                                                                .put(
                                                                                                        world
                                                                                                                .getRegistryKey(),
                                                                                                        task);
                                                                                    }
                                                                                    sendTrackState(
                                                                                            world,
                                                                                            next,
                                                                                            failure
                                                                                                            == null
                                                                                                    ? 100
                                                                                                    : -1,
                                                                                            failure
                                                                                                            == null
                                                                                                    ? "全谱 BPM"
                                                                                                          + " 已保存"
                                                                                                    : "未能写盘，已保留最新内存改动并重试",
                                                                                            true);
                                                                                }));
                                            } catch (IOException | RuntimeException failure) {
                                                TRACK_SAVES.remove(chart.id);
                                                TEMPO_SAVES.remove(chart.id);
                                                if (next != null
                                                        && state.chart == next
                                                        && state.revision <= revision + 1) {
                                                    synchronized (state) {
                                                        state.chart = chart;
                                                        state.noteTargetIndex = null;
                                                        state.trackFootprint = null;
                                                        state.dirty = true;
                                                    }
                                                    queueChartSave(server, state);
                                                }
                                                String message = failure.getMessage();
                                                sendTrackState(
                                                        world,
                                                        state.chart,
                                                        -1,
                                                        message == null || message.length() > 250
                                                                ? "BPM 修改失败"
                                                                : message,
                                                        true);
                                            }
                                        }));
    }

    private static String trackDocument(List<ChartManifest.Track> tracks) {
        String document = CHART_SNAPSHOT_GSON.toJson(tracks);
        if (document.length() > TrackEditorPackets.MAX_DOCUMENT) throw new IllegalArgumentException("轨道事件数据过大");
        return document;
    }

    private static void sendTrackState(ServerPlayerEntity player, ChartManifest chart, int progress, String message, boolean full) {
        if (!ServerPlayNetworking.canSend(player, TrackEditorPackets.State.ID)) return;
        String data = "";
        if (full) {
            try { data = trackDocument(chart.tracks); }
            catch (IllegalArgumentException oversized) { progress = -1; message = oversized.getMessage(); }
        }
        if (full && ServerPlayNetworking.canSend(player, TrackEditorPackets.Tempo.ID)) {
            String points = "";
            try {
                var bpms =
                        cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTempoEdit.points(chart);
                if (bpms.size() <= 2048) {
                    String json = CHART_SNAPSHOT_GSON.toJson(bpms);
                    if (json.length() <= TrackEditorPackets.MAX_DOCUMENT) points = json;
                }
            } catch (IllegalArgumentException ignored) {
            }
            ServerPlayNetworking.send(
                    player,
                    new TrackEditorPackets.Tempo(
                            chart.id,
                            TRACK_REVISIONS.getOrDefault(chart.id, 0),
                            points,
                            chart.bpm,
                            chart.editorBpmAtStart,
                            chart.totalBeats,
                            chart.beatCount,
                            chart.trackLength,
                            chart.selectedStartBeat));
        }
        ServerPlayNetworking.send(player, new TrackEditorPackets.State(chart.id, TRACK_REVISIONS.getOrDefault(chart.id, 0),
                activeNoteTrack(chart), progress, trackSwitchBusy(player), message, data, divisionsPerBeat(chart),
                player.getEntityWorld() instanceof ServerWorld world && EDITOR_TRACK_REBUILD_TASKS.containsKey(world.getRegistryKey())));
    }

    private static void sendTrackState(ServerWorld world, ChartManifest chart, int progress, String message, boolean full) {
        for (var player : world.getPlayers()) sendTrackState(player, chart, progress, message, full);
    }

    private static TrackNoteFootprint trackFootprint(ChartManifest chart) {
        var state = CHART_CACHE_BY_ID.get(chart.id);
        if (state == null) return new TrackNoteFootprint(chart);
        synchronized (state) {
            if (state.trackFootprint == null || state.footprintRevision != state.revision || state.footprintChart != chart) {
                state.footprintChart = chart;
                state.footprintRevision = state.revision;
                state.trackFootprint = new TrackNoteFootprint(chart);
            }
            return state.trackFootprint;
        }
    }

    private record NoteProjection(long revision, NoteChanges.Plan plan, TrackNoteFootprint after,
                                  java.util.function.Consumer<Boolean> completed) {}

    // Display entities may be centred on chunk borders or displaced from their saved position.
    // Sweep once by exact note identity, independent of spatial queries, before publishing the edit.
    private static void discardRemovedNoteDisplays(EditorTrackSwitch task) {
        var plan=task.edit.plan;
        var removed=new java.util.HashSet<String>();
        for(var id:plan.before().keySet())
            if(!plan.after().containsKey(id))removed.add(noteTag(task.chart.id,id));
        if(removed.isEmpty())return;
        for(var display:task.world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().stream().anyMatch(removed::contains)))display.discard();
    }

    private static void finishNoteProjection(EditorTrackSwitch task) throws IOException {
        var job=task.edit; var chart=task.chart; var server=task.world.getServer();
        var state=CHART_CACHE_BY_ID.get(chart.id);
        if (!task.rollback) {
            if (state.revision!=job.revision) throw new IllegalStateException("谱面在修改期间已变化");
            discardRemovedNoteDisplays(task);
            synchronized(state){ job.plan.apply(chart); state.noteTargetIndex=null; state.trackFootprint=null; updateChartTotalBeats(chart); }
            for(var p:task.world.getPlayers()) invalidateTrackSnapUndo(p.getUuid());
            try {
                saveChart(server,chart);
                job.completed.accept(true);
            } catch (IOException | RuntimeException failure) {
                synchronized(state){ NoteChanges.reverse(job.plan).apply(chart); state.noteTargetIndex=null; state.trackFootprint=null; updateChartTotalBeats(chart); }
                throw failure;
            }
        } else job.completed.accept(false);
        task.release(); TRACK_SWITCHES.remove(task.world.getRegistryKey(),task);
        sendTrackState(task.world,chart,task.rollback?-1:100,task.rollback?"音符更新已撤回":"",false);
    }

    private static final class EditorTrackSwitch {
        final ServerWorld world;
        final ChartManifest chart;
        final int from, to;
        final TrackNoteFootprint footprint;
        final List<TrackNoteFootprint.ChunkCell> chunks;
        final boolean initial;
        static final int WINDOW = 24;
        final Map<TrackNoteFootprint.ChunkCell, ChunkPos> pending = new java.util.LinkedHashMap<>();
        List<ChartManifest.Note> clear = List.of(), place = List.of();
        int issued, completed, cursor, lastPercent = -1;
        TrackNoteFootprint.ChunkCell current;
        boolean rollback, blocked;
        long lastAdvance = System.nanoTime();

        EditorTrackSwitch(ServerWorld world, ChartManifest chart, int from, int to, TrackNoteFootprint footprint, boolean initial) {
            this(world,chart,from,to,footprint,initial,null,footprint.chunks(from,to,initial));
        }
        final NoteProjection edit;
        EditorTrackSwitch(ServerWorld world, ChartManifest chart, int from, int to, TrackNoteFootprint footprint, boolean initial,
                          NoteProjection edit,List<TrackNoteFootprint.ChunkCell> chunks) {
            this.world = world; this.chart = chart; this.from = from; this.to = to; this.footprint = footprint; this.initial = initial;
            this.edit=edit; this.chunks=chunks;
        }

        int progress() { return Math.min(99, 100 * completed / Math.max(1, chunks.size())); }
        int target() { return rollback ? from : to; }
        void release() {
            for (var pos : pending.values()) world.getChunkManager().removeTicket(EDITOR_TRACK_SWITCH_TICKET, pos, 2);
            pending.clear();
        }

        boolean advance() {
            int budget = 1024;
            long deadline = System.nanoTime() + 4_000_000L;
            while (issued < chunks.size() && pending.size() < WINDOW) {
                var cell = chunks.get(issued++);
                var pos = new ChunkPos(cell.x(), cell.z());
                pending.put(cell, pos);
                world.getChunkManager().addTicket(EDITOR_TRACK_SWITCH_TICKET, pos, 2);
            }
            while (completed < chunks.size() && budget > 0 && System.nanoTime() < deadline) {
                if (current == null) {
                    for (var item : pending.entrySet()) {
                        var pos = item.getValue();
                        if (world.getChunkManager().getWorldChunk(pos.x, pos.z) != null && world.isChunkLoaded(pos.toLong())) {
                            current = item.getKey();
                            break;
                        }
                    }
                    if (current == null) return false;
                    var cell = current;
                    var key = pending.get(cell);
                    if (initial) clear = footprint.recoveryNotes(cell);
                    else if (!rollback) clear = footprint.notes(from, cell);
                    else {
                        clear = new java.util.ArrayList<>(footprint.notes(from, cell));
                        clear.addAll((edit==null?footprint:edit.after).notes(to, cell));
                    }
                    place = (edit!=null && !rollback?edit.after:footprint).notes(target(), cell);
                    String notePrefix = "rhythmc_note:" + chart.id + ":", holdPrefix = "rhythmc_hold_fill:" + chart.id + ":";
                    var bounds = new net.minecraft.util.math.Box(key.getStartX(), world.getBottomY(), key.getStartZ(),
                            key.getEndX() + 1, world.getTopYInclusive() + 1, key.getEndZ() + 1).expand(.001);
                    for (var display : world.getEntitiesByClass(DisplayEntity.BlockDisplayEntity.class, bounds,
                            entity -> entity.getChunkPos().equals(key)
                            && entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(notePrefix) || tag.startsWith(holdPrefix)))) {
                        display.discard();
                    }
                }
                while (cursor < clear.size() + place.size() && budget-- > 0 && System.nanoTime() < deadline) {
                    boolean removing = cursor < clear.size();
                    var note = removing ? clear.get(cursor) : place.get(cursor - clear.size());
                    var pos = BlockPos.ofFloored(note.x, note.y, note.z);
                    if (removing) {
                        boolean ownedBlock = edit == null ? !NoteEditRules.requiresDisplayEntity(note.x, note.y, note.z) : !NoteEditRules.usesDisplayEntity(note);
                        if (ownedBlock && noteTypeForBlockState(world.getBlockState(pos)) == note.type && !world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2)) {
                            throw new IllegalStateException("无法清除旧轨方块 " + pos);
                        }
                    } else {
                        updateNoteWorldRepresentation(world, chart, note, note);
                        if (!NoteEditRules.usesDisplayEntity(note) && world.getBlockState(pos).isAir()) {
                            throw new IllegalStateException("无法放置轨道方块 " + pos);
                        }
                    }
                    cursor++;
                    lastAdvance = System.nanoTime();
                }
                if (cursor < clear.size() + place.size()) return false;
                world.getChunkManager().removeTicket(EDITOR_TRACK_SWITCH_TICKET, pending.remove(current), 2);
                completed++; cursor = 0; current = null; lastAdvance = System.nanoTime();
            }
            return completed == chunks.size();
        }
    }

    private static void processTrackSwitches() {
        for (var entry : List.copyOf(TRACK_SWITCHES.entrySet())) {
            var task = entry.getValue();
            if (task.blocked) continue;
            try {
                if (!task.advance()) {
                    if (System.nanoTime() - task.lastAdvance > java.util.concurrent.TimeUnit.SECONDS.toNanos(20)) throw new IllegalStateException("等待音符区块超时");
                    int progress = task.progress();
                    if (!task.initial && progress != task.lastPercent) {
                        task.lastPercent = progress;
                        if(task.edit==null || task.rollback)
                            sendTrackState(task.world, task.chart, progress, task.rollback ? "正在恢复原轨道" : "正在替换音符方块", false);
                    }
                    continue;
                }
                if (task.edit!=null) { finishNoteProjection(task); continue; }
                task.chart.editorActiveTrack = task.target();
                if (!task.initial && !task.rollback) {
                    // A selection changes neither the definitions nor the cached note index.
                    // Let periodic persistence snapshot the chart off the switch completion path.
                    saveMetadataOnly(task.world.getServer(), task.chart);
                    var cached = CHART_CACHE_BY_ID.get(task.chart.id);
                    if (cached != null) synchronized (cached) {
                        cached.trackFootprint = task.footprint;
                        cached.footprintRevision = cached.revision;
                        cached.footprintChart = task.chart;
                    }
                }
                task.release();
                TRACK_SWITCHES.remove(entry.getKey(), task);
                if (!task.initial) sendTrackState(task.world, task.chart, task.rollback ? -1 : 100,
                        task.rollback ? "切换失败，已恢复原轨道" : "已切换至 " + ChartTrackRules.label(ChartTrackRules.find(task.chart, task.target())), false);
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Track block update failed for chart {}", task.chart.id, failure);
                task.release();
                task.chart.editorActiveTrack = task.from;
                if (task.rollback || task.initial) {
                    task.blocked = true;
                    sendTrackState(task.world, task.chart, -1, "轨道恢复失败；已锁定编辑，请重新载入世界", true);
                } else {
                    task.rollback = true;
                    task.issued = 0; task.completed = 0; task.cursor = 0; task.current = null; task.lastAdvance = System.nanoTime();
                    sendTrackState(task.world, task.chart, 0, "正在恢复原轨道", false);
                }
            }
        }
    }

    private static void playNotePlacementFeedback(ServerPlayerEntity player, ServerWorld world,
                                                  net.minecraft.util.Hand hand, BlockPos position, int noteType) {
        net.minecraft.sound.SoundEvent sound = switch (noteType) {
            case 0 -> Blocks.TNT.getDefaultState().getSoundGroup().getPlaceSound();
            case 1 -> Blocks.OBSERVER.getDefaultState().getSoundGroup().getPlaceSound();
            case 2 -> Blocks.DIAMOND_BLOCK.getDefaultState().getSoundGroup().getPlaceSound();
            case 3 -> Blocks.REDSTONE_BLOCK.getDefaultState().getSoundGroup().getPlaceSound();
            default -> net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_PLING.value();
        };
        player.swingHand(hand);
        world.playSound(null, position, sound, net.minecraft.sound.SoundCategory.BLOCKS, 1.0f, 1.0f);
    }

    private static void updatePendingHoldGroups(MinecraftServer server) {
        for (Map.Entry<UUID, PendingHoldGroup> entry : List.copyOf(PENDING_HOLD_GROUPS.entrySet())) {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            PendingHoldGroup pending = entry.getValue();
            if (player == null || player.getEntityWorld() != pending.world()
                    || !pending.chart().id.equals(ACTIVE_CHARTS.get(entry.getKey()))
                    || player.getInventory().getSelectedSlot() != pending.selectedSlot()
                    || !player.getInventory().getStack(pending.selectedSlot()).isOf(HOLD_GROUP_NOTE_ITEM)) {
                cancelPendingHoldGroup(entry.getKey());
            }
        }
    }

    // Deleting a head invalidates only that pair. Q and changing tools still cancel group mode.
    private static void forgetDeletedHoldHead(ChartManifest chart, List<ChartManifest.Note> removed) {
        if (removed.isEmpty() || PENDING_HOLD_GROUPS.isEmpty()) return;
        PENDING_HOLD_GROUPS.entrySet().removeIf(entry ->
                entry.getValue().chart() == chart && removed.contains(entry.getValue().head()));
    }

    private static void cancelPendingHoldGroup(UUID playerId) {
        PendingHoldGroup pending = PENDING_HOLD_GROUPS.remove(playerId);
        if (pending == null) return;
        removeStoredNote(pending.world(), pending.chart(), pending.head());
        pending.chart().notes.remove(pending.head());
        BlockPos headPosition = BlockPos.ofFloored(pending.head().x, pending.head().y, pending.head().z);
        if (pending.world().getBlockState(headPosition).isOf(Blocks.AIR)
                || noteTypeForBlockState(pending.world().getBlockState(headPosition)) == pending.head().type) {
            pending.world().setBlockState(headPosition, pending.previousState(), 3);
        }
        ServerPlayerEntity player = pending.world().getServer().getPlayerManager().getPlayer(playerId);
        if (player != null && player.getInventory().getStack(pending.selectedSlot()).isOf(HOLD_GROUP_NOTE_ITEM)) {
            player.getInventory().setStack(pending.selectedSlot(), new ItemStack(HOLD_NOTE_ITEM));
            player.currentScreenHandler.sendContentUpdates();
        }
        CachedChartState state = cacheChart(pending.world().getServer(), pending.chart());
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(pending.world().getServer(), state);
    }

    private static void removeStoredNote(ServerWorld world, ChartManifest chart, ChartManifest.Note note) {
        updateCachedNoteTarget(chart, note, null);
        removeNoteDisplay(world, noteTag(chart.id, note.id));
        if (!onActiveTrack(chart, note) || NoteEditRules.requiresDisplayEntity(note.x, note.y, note.z)) return;
        BlockPos position = BlockPos.ofFloored(note.x, note.y, note.z);
        boolean shared = chart.notes.stream().anyMatch(candidate -> onActiveTrack(chart, candidate) && candidate != note && isBlockNoteAt(candidate, position));
        if (!shared && noteTypeForBlockState(world.getBlockState(position)) == note.type) {
            world.setBlockState(position, Blocks.AIR.getDefaultState(), 3);
        }
    }

    private record PendingHoldGroup(ChartManifest chart, ServerWorld world, ChartManifest.Note head, int selectedSlot,
                                    BlockState previousState) {}

    private static int trackLength(MinecraftServer server, String id) {
        ChartManifest chart = CHART_CACHE_BY_ID.containsKey(id) ? CHART_CACHE_BY_ID.get(id).chart : null;
        if (chart == null) try { chart = cachedChart(server, id); } catch (IOException ignored) { }
        return chart == null ? 4 : calculateTrackLength(chart);
    }
    private static int chartBeats(MinecraftServer server, String id) {
        ChartManifest chart = CHART_CACHE_BY_ID.containsKey(id) ? CHART_CACHE_BY_ID.get(id).chart : null;
        if (chart == null) try { chart = cachedChart(server, id); } catch (IOException ignored) { }
        return chart == null ? 4 : divisionsPerBeat(chart);
    }

    private static CachedChartState cacheChart(MinecraftServer server, ChartManifest chart) {
        if (chart == null || chart.partialSnapshot || chart.id == null || chart.id.isBlank()) return null;
        if (server != chartCacheServer) return null;
        CachedChartState state = CHART_CACHE_BY_ID.computeIfAbsent(chart.id, ignored -> new CachedChartState(chart));
        synchronized (state) {
            if (!hasChartContent(state.chart) && hasChartContent(chart)) state.chart = chart;
            state.ensureNoteTargetIndex();
        }
        return state;
    }

    private static boolean hasChartContent(ChartManifest chart) {
        return chart != null && ((chart.tracks != null && !chart.tracks.isEmpty())
                || (chart.notes != null && !chart.notes.isEmpty())
                || (chart.effects != null && !chart.effects.isEmpty()));
    }

    private static final Set<String> RESTORING=ConcurrentHashMap.newKeySet();
    private static void beginRevisions(MinecraftServer server,ServerPlayerEntity player,String id){
        var state=CHART_CACHE_BY_ID.get(id);
        if(state==null||state.versions!=null)return;
        try{
            var store=new RevisionStore(ChartStorage.chartDirectoryPath(server,id));
            state.versions=store;state.versionRevision=state.revision;state.versionTime=System.nanoTime();
            RevisionStore.async(store::enter).whenCompleteAsync((crash,error)->{
                if(state.versions!=store||!id.equals(activeChart(player)))return;
                if(error!=null)player.sendMessage(Text.literal("无法启用自动快照，请检查存档目录。"),false);
                else if(crash)player.sendMessage(Text.literal("上次编辑未正常结束，可在「谱面菜单 → 工程管理 → 工程快照」恢复副本。"),false);
            },server);
        }catch(IOException e){LOGGER.warn("Cannot open Maker snapshots",e);}
    }
    private static CompletableFuture<RevisionStore.Entry> checkpoint(CachedChartState state,String label,boolean manual){
        if(state==null||state.versions==null)return CompletableFuture.completedFuture(null);
        var store=state.versions;long revision=state.revision;
        var chart=copyChart(state.chart);
        var policy=RevisionStore.Policy.of(config);
        state.versionTime=System.nanoTime();
        return RevisionStore.async(()->store.capture(chart,label,manual,policy)).whenComplete((done,failure)->{
            if(failure!=null)LOGGER.warn("Cannot save Maker snapshot",failure);
            else if(state.versions==store)state.versionRevision=revision;
        });
    }
    private static void endRevisions(CachedChartState state){
        if(state==null||state.versions==null)return;
        var store=state.versions;
        var last=state.revision==state.versionRevision?CompletableFuture.completedFuture(null):checkpoint(state,"退出编辑",false);
        state.versions=null;
        RevisionStore.async(()->{if(!last.isCompletedExceptionally())store.close();return null;})
                .exceptionally(f->{LOGGER.warn("Cannot close Maker snapshots",f);return null;});
    }
    public enum VersionAction{LIST,CREATE,PIN,UNPIN,COPY,RESTORE}
    public static CompletableFuture<RevisionStore.Listing> versions(MinecraftServer server,UUID owner,String id,
            VersionAction action,String value) throws Exception{
        if(!server.isOnThread())throw new IllegalStateException("server thread");
        var player=server.getPlayerManager().getPlayer(owner);
        var state=CHART_CACHE_BY_ID.get(id);
        if(player==null||!id.equals(activeChart(player))||state==null||state.versions==null||RESTORING.contains(id))
            throw new IOException("工程已切换或快照目录不可用");
        var store=state.versions;
        if(action==VersionAction.RESTORE||action==VersionAction.CREATE){
            requireFreeSceneEditor(id);
            if(isEditorOperationBusy(owner)||PENDING_HOLD_GROUPS.containsKey(owner)||TRACK_SAVES.contains(id)
                 ||NOTE_SLIDER_DRAGS.containsKey(owner)||trackSwitchBusy(player)||hasPlaybackSession(owner))
                throw new IOException("请先结束编辑、播放与后台操作");
        }
        if(action==VersionAction.CREATE)
            return checkpoint(state,value,true).thenCompose(v->RevisionStore.async(store::list));
        if(action==VersionAction.RESTORE){
            if(state.saving||java.util.Collections.frequency(ACTIVE_CHARTS.values(),id)!=1)
                throw new IOException("请等待保存完成，或让其他玩家离开当前谱面");
            var policy=RevisionStore.Policy.of(config);
            if(returnHub(player.getCommandSource())!=1)throw new IOException("无法安全返回大厅");
            RESTORING.add(id);
            return state.saveCompletion.thenCompose(v->RevisionStore.async(()->{
                store.restore(value,policy);
                return store.list();
            })).whenCompleteAsync((result,error)->{
                RESTORING.remove(id);
                if(error==null)invalidateChart(id);
                if(server.getPlayerManager().getPlayer(owner)!=player)return;
                player.sendMessage(Text.literal(error==null?"已恢复工程，原进度已保存为「恢复前」快照。":"无法恢复，请检查快照或选择「恢复为副本」。"),false);
            },server);
        }
        return RevisionStore.async(()->{
            if(action==VersionAction.COPY)store.copy(value);
            if(action==VersionAction.PIN||action==VersionAction.UNPIN)store.pin(value,action==VersionAction.PIN);
            return store.list();
        });
    }

    public static ChartManifest activeChartSnapshot(MinecraftServer server, String chartId) {
        if (server != chartCacheServer || chartId == null) return null;
        CachedChartState state = CHART_CACHE_BY_ID.get(chartId);
        if (state == null) return null;
        synchronized (state) { return copyChart(state.chart); }
    }

    public static ChartStorage.MenuData activeChartMenuData(MinecraftServer server, String chartId) {
        CachedChartState state = CHART_CACHE_BY_ID.get(chartId);
        if (state == null || chartCacheServer != server) return null;
        synchronized (state) { return ChartStorage.menuData(state.chart); }
    }

    /** Compatibility for callers that need an actual list of editor note positions. */
    public static ChartManifest activeChartMenuSnapshot(MinecraftServer server, String chartId) {
        if (server != chartCacheServer || chartId == null) return null;
        CachedChartState state = CHART_CACHE_BY_ID.get(chartId);
        if (state == null) return null;
        synchronized (state) {
            ChartManifest source = state.chart;
            ChartManifest snapshot = ChartStorage.menuData(source).chart();
            if (source.notes != null) {
                snapshot.notes = new java.util.ArrayList<>(source.notes.size());
                for (ChartManifest.Note note : source.notes) {
                    if (note == null) { snapshot.notes.add(null); continue; }
                    ChartManifest.Note noteSnapshot = new ChartManifest.Note();
                    noteSnapshot.type = note.type; noteSnapshot.x = note.x; noteSnapshot.y = note.y;
                    noteSnapshot.z = note.z; noteSnapshot.visualOnly = note.visualOnly;
                    snapshot.notes.add(noteSnapshot);
                }
            }
            return snapshot;
        }
    }

    public static NoteEditingSnapshot.Target activeChartNoteEditingSnapshot(MinecraftServer server, String chartId,
                                                                             String noteId, int x, int y, int z) throws IOException {
        if (server != chartCacheServer || chartId == null) return null;
        CachedChartState state = CHART_CACHE_BY_ID.get(chartId);
        if (state == null) {
            ChartManifest chart = ChartStorage.find(server, chartId);
            state = chart == null ? null : cacheChart(server, chart);
        }
        if (state == null) return null;
        synchronized (state) {
            state.ensureNoteTargetIndex();
            ChartManifest.Note selected = state.noteTargetIndex.find(activeNoteTrack(state.chart), noteId, x, y, z);
            if (selected == null) return null;
            ChartManifest snapshot = ChartStorage.noteEditingSnapshot(state.chart, selected);
            ChartManifest.Note selectedSnapshot = snapshot.notes.stream()
                    .filter(candidate -> selected.id.equals(candidate.id))
                    .findFirst().orElse(null);
            return selectedSnapshot == null ? null : new NoteEditingSnapshot.Target(snapshot, selectedSnapshot);
        }
    }

    private static ChartManifest cachedChart(MinecraftServer server, String chartId) throws IOException {
        if (server != chartCacheServer || chartId == null || chartId.isBlank()) return null;
        CachedChartState cached = CHART_CACHE_BY_ID.get(chartId);
        if (cached != null && hasChartContent(cached.chart)) return cached.chart;
        ChartManifest chart = ChartStorage.find(server, chartId);
        if (chart == null) return cached == null ? null : cached.chart;
        CachedChartState state = cacheChart(server, chart);
        if (state == null) return null;
        synchronized (state) {
            if (!state.dirty && hasChartContent(chart)) state.chart = chart;
            return state.chart;
        }
    }

    private static boolean queueChartSave(MinecraftServer server, CachedChartState state) {
        final long revision;
        final ChartManifest snapshot;
        final ChartStorage.Writer writer;
        synchronized (state) {
            if (!state.dirty || state.saving) return false;
            writer = state.writer(server);
            revision = state.revision;
            snapshot = copyChart(state.chart);
            state.beginSave(revision);
        }
        CHART_PERSISTENCE_EXECUTOR.submit(() -> {
            try {
                writer.save(revision, snapshot);
            } catch (IOException | RuntimeException failure) {
                state.finishSave(revision, failure);
                LOGGER.warn("Failed to persist chart {}", snapshot.id, failure);
                return;
            }
            if (state.finishSave(revision, null)) server.execute(() -> {
                if (chartCacheServer == server && CHART_CACHE_BY_ID.get(snapshot.id) == state)
                    queueChartSave(server, state);
                else state.saveCompletion.completeExceptionally(new IOException("谱面已关闭，无法保存后续修改"));
            });
        });
        return true;
    }

    private static ChartManifest copyChart(ChartManifest chart) {
        return cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft.snapshot(chart);
    }

    private static void flushChartPersistence(MinecraftServer server) {
        synchronizeChartNoteDisplays(server);
        for (CachedChartState state : CHART_CACHE_BY_ID.values()) {
            if (state.dirty) queueChartSave(server, state);
        }
        try {
            CHART_PERSISTENCE_EXECUTOR.submit(() -> { }).get(30L, TimeUnit.SECONDS);
        } catch (Exception exception) {
            LOGGER.error("Timed out while flushing chart persistence", exception);
        }
        // The server is stopping: a follow-up posted to its normal tick queue
        // may never run. Persist any newer revision before releasing the world.
        for (CachedChartState state : CHART_CACHE_BY_ID.values()) {
            if (!state.dirty) continue;
            try {
                saveChartSynchronously(server, state.chart);
            } catch (IOException | RuntimeException exception) {
                LOGGER.error("Failed to flush chart {}", state.chart.id, exception);
            }
        }
    }

    private static void synchronizeChartNoteDisplays(MinecraftServer server) {
        for (ServerWorld world : server.getWorlds()) {
            ChartManifest worldChart = chartForWorld(world);
            if (worldChart == null || worldChart.id == null) continue;
            CachedChartState state = CHART_CACHE_BY_ID.get(worldChart.id);
            if (state != null) synchronizeChartNoteDisplays(world, state);
        }
    }

    private static void synchronizeChartNoteDisplays(ServerWorld world, CachedChartState state) {
        ChartManifest chart;
        synchronized (state) { chart = state.chart; }
        // A tempo edit changes every note's beat axis; never import stale display positions while
        // its projection is pending.
        if (chart == null
                || chart.id == null
                || chart.notes == null
                || chart.notes.isEmpty()
                || TEMPO_SAVES.contains(chart.id)
                || tempoRebuilding(world)
                || TRACK_SWITCHES.containsKey(world.getRegistryKey())) return;
        java.util.Map<String, ChartManifest.Note> notesById = new java.util.HashMap<>();
        for (ChartManifest.Note note : chart.notes) if (onActiveTrack(chart, note) && note.id != null && !note.id.isBlank()) notesById.put(note.id, note);
        boolean changed = false;
        String prefix = "rhythmc_note:" + chart.id + ":";
        if (!isEditorWorld(world)) return;
        ChartManifest worldChart = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
        if (worldChart != null && !chart.id.equals(worldChart.id)) return;
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix)))) {
            String noteId = display.getCommandTags().stream().filter(tag -> tag.startsWith(prefix)).findFirst()
                    .map(tag -> tag.substring(prefix.length())).orElse("");
            ChartManifest.Note note = notesById.get(noteId);
            if (note == null || note.visualOnly || !NoteEditRules.usesDisplayEntity(note)) continue;
            double x = NoteEditRules.editorNoteCoordinate(display.getX());
            double y = NoteEditRules.editorNoteCoordinate(display.getY());
            double z = NoteEditRules.editorNoteCoordinate(display.getZ());
            int type = noteTypeForBlockState(display.getBlockState());
            if (type < 0 || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) continue;
            if (Math.abs(note.x - x) > 1.0e-7 || Math.abs(note.y - y) > 1.0e-7
                    || Math.abs(note.z - z) > 1.0e-7 || note.type != type) {
                if (Math.abs(note.z - z) > 1.0e-7) {
                    note.beat = PlaybackCoordinates.editorBeatAtBlockZ(chart, z);
                    note.time = ChartTiming.beatToSeconds(chart, note.beat);
                    note.editorBeat = null;
                }
                note.x = x;
                note.y = y;
                note.z = z;
                note.type = type;
                changed = true;
            }
        }
        for (ChartManifest.Note note : chart.notes) {
            if (!onActiveTrack(chart, note) || NoteEditRules.usesDisplayEntity(note)) continue;
            BlockPos pos = BlockPos.ofFloored(note.x, note.y, note.z);
            if (!world.isChunkLoaded(pos)) continue;
            int type = noteTypeForBlockState(world.getBlockState(pos));
            if (type >= 0 && note.type != type) {
                note.type = type;
                changed = true;
            }
        }
        if (changed) {
            for (var entry : ACTIVE_CHARTS.entrySet()) if (chart.id.equals(entry.getValue())) invalidateTrackSnapUndo(entry.getKey());
            synchronized (state) {
                state.revision++;
                state.dirty = true;
            }
        }
    }

    private static int noteTypeForBlockState(BlockState state) {
        if (state == null) return -1;
        if (state.isOf(Blocks.OBSERVER)) return 1;
        if (state.isOf(Blocks.DIAMOND_BLOCK)) return 2;
        if (state.isOf(Blocks.REDSTONE_BLOCK)) return 3;
        if (state.isOf(Blocks.TNT)) return 0;
        return -1;
    }

    private static final class CachedChartState {
        private ChartManifest chart;
        private long revision;
        private volatile boolean dirty;
        private boolean saving;
        private long writingRevision = -1;
        private volatile RevisionStore versions;
        private volatile long versionRevision;
        private long versionTime;
        private ChartStorage.Writer writer;
        private NoteTargetIndex noteTargetIndex;
        private TrackNoteFootprint trackFootprint;
        private ChartManifest footprintChart;
        private long footprintRevision;
        private long noteDisplayTagRevision = -1;
        private final Map<Integer, Set<String>> noteDisplayTagIndexes = new java.util.HashMap<>();
        private ChartManifest noteTargetIndexChart;
        private int noteTargetIndexSize = -1;
        private java.util.concurrent.CompletableFuture<Void> saveCompletion = java.util.concurrent.CompletableFuture.completedFuture(null);
        private CachedChartState(ChartManifest chart) {
            this.chart = chart;
        }

        /** Read-only snapshots do not need a world path. Bind once on the
         * server thread, before dispatching any I/O to the writer queue. */
        private ChartStorage.Writer writer(MinecraftServer server) {
            if (writer == null) writer = ChartStorage.writer(server, chart.id);
            return writer;
        }

        private void beginSave(long revision) {
            writingRevision = revision;
            saving = true;
            if (saveCompletion.isDone()) saveCompletion = new CompletableFuture<>();
        }

        /** Return true only when another server-thread snapshot is required. */
        private boolean finishSave(long written, Throwable failure) {
            CompletableFuture<Void> result;
            synchronized (this) {
                if (!saving || writingRevision != written) return false;
                saving = false;
                if (failure == null && revision != written && dirty) return true;
                dirty = failure != null;
                result = saveCompletion;
                // Detach the completed request before running any user callbacks.
                saveCompletion = failure == null ? CompletableFuture.completedFuture(null)
                        : CompletableFuture.failedFuture(failure);
            }
            if (failure == null) result.complete(null);
            else result.completeExceptionally(failure);
            return false;
        }

        private void ensureNoteTargetIndex() {
            int noteCount = chart == null || chart.notes == null ? 0 : chart.notes.size();
            if (noteTargetIndex != null && noteTargetIndexChart == chart && noteTargetIndexSize == noteCount) return;
            noteTargetIndex = NoteTargetIndex.build(chart);
            noteTargetIndexChart = chart;
            noteTargetIndexSize = noteCount;
        }

        private void updateNoteTarget(ChartManifest.Note previous, ChartManifest.Note current) {
            ensureNoteTargetIndex();
            if (previous != null) noteTargetIndex.remove(previous);
            if (current != null) noteTargetIndex.add(chart, current);
            noteTargetIndexSize = chart == null || chart.notes == null ? 0 : chart.notes.size();
        }
    }
    private static int calculateTrackLength(ChartManifest chart) {
        double beats = cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.extent(chart);
        chart.totalBeats = beats;
        chart.beatCount = Math.max(1, (int) Math.ceil(beats));
        return Math.max(8, chart.beatCount * divisionsPerBeat(chart));
    }

    private static void updateChartTotalBeats(ChartManifest chart) {
        chart.totalBeats = cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.extent(chart);
    }

    private static int divisionsPerBeat(ChartManifest chart) {
        int value = chart.divisionsPerBeat > 0 ? chart.divisionsPerBeat : chart.beatsPerMeasure;
        return Math.max(1, Math.min(32, value > 0 ? value : config.defaultDivisionsPerBeat));
    }
    private static int laneCount(ChartManifest chart) {
        return chart == null ? EditorTrackLayout.DEFAULT_LANE_COUNT : EditorTrackLayout.supportedLaneCount(chart.laneCount);
    }
    private static int laneMinX(ChartManifest chart) { return -(laneCount(chart) / 2); }
    private static int laneMaxX(ChartManifest chart) { return laneCount(chart) / 2; }
    private static int laneWallLeftX(ChartManifest chart) { return laneMinX(chart) - 1; }
    private static int laneWallRightX(ChartManifest chart) { return laneMaxX(chart) + 1; }
    private static boolean hasNotesOutsideLaneRange(ChartManifest chart, int targetLaneCount) {
        int minX = -(targetLaneCount / 2);
        int maxX = targetLaneCount / 2;
        return chart.notes != null && chart.notes.stream().anyMatch(note -> note != null && (note.x < minX || note.x > maxX));
    }
    private static int currentBeat(ServerPlayerEntity player, ChartManifest chart, int divisions) {
        double progress = Math.max(0.0, -player.getZ() - 3.0);
        return Math.max(1, Math.min(Math.max(1, chart.beatCount), (int) Math.floor(progress / Math.max(1, divisions)) + 1));
    }
    public static RhythmcMakerConfig currentConfig() { return config; }
    /** An asynchronous distance change and a client setting edit may arrive
     * together. Apply each to the latest committed copy, never a stale screen. */
    public static synchronized void editConfig(MinecraftServer server,
                                              java.util.function.Consumer<RhythmcMakerConfig> change) throws IOException {
        var next = config.copy();
        change.accept(next);
        updateConfig(server, next);
    }
    public static synchronized void updateConfig(MinecraftServer server, RhythmcMakerConfig updated) throws IOException {
        if (server == null || server != activeServer) throw new IOException("世界已关闭");
        updated.save(server);
        config = updated;
    }
    public static int defaultDivisionsPerBeat() {
        return config.defaultDivisionsPerBeat;
    }
    private static long ticksForSeconds(double seconds) {
        return Math.max(1L, Math.min(1728000L, Math.round(seconds * 20.0)));
    }
    private static int selectedStartBeat(ServerPlayerEntity player, ChartManifest chart) {
        int maximum = Math.max(1, chart.beatCount);
        int selected = SELECTED_START_BEATS.getOrDefault(player.getUuid(), chart.selectedStartBeat);
        selected = Math.max(1, Math.min(maximum, selected));
        SELECTED_START_BEATS.put(player.getUuid(), selected);
        return selected;
    }
    private static int adjustStartBeat(net.minecraft.server.command.ServerCommandSource source, int delta) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return adjustStartBeat(source.getServer(), source.getPlayerOrThrow(), delta);
    }
    public static int adjustStartBeatFromClient(MinecraftServer server, UUID playerId, int delta) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null) return 0;
        return adjustStartBeat(server, player, delta);
    }
    private static int adjustStartBeat(MinecraftServer server, ServerPlayerEntity player, int delta) {
        if (hasPlaybackSession(player.getUuid())) return 0;
        ChartManifest chart = loadActiveChart(player, server);
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        int previous = selectedStartBeat(player, chart);
        int selected = Math.max(1, Math.min(Math.max(1, chart.beatCount), previous + delta));
        if (selected == previous) return 1;
        SELECTED_START_BEATS.put(player.getUuid(), selected);
        chart.selectedStartBeat = selected;
        chart.preciseStartBeat = null;
        try { saveMetadataOnly(server, chart); } catch (IOException ignored) { return 0; }
        restoreSelectedStartBeat(world, chart, previous);
        markSelectedStartBeat(world, chart, selected);
        sendEditorHud(player, Kind.START_BEAT, 100, "Beat " + selected);
        sendEditorFeedback(player, Text.literal("播放起始 Beat：" + selected));
        return 1;
    }
    private static int setStartBeat(net.minecraft.server.command.ServerCommandSource source, int requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (hasPlaybackSession(player.getUuid())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        int maximum = Math.max(1, chart.beatCount);
        if (requestedBeat > maximum) {
            sendEditorFeedback(player, Text.literal("谱面没有这么长awa~"));
            return 0;
        }
        int previous = selectedStartBeat(player, chart);
        if (requestedBeat == previous && chart.preciseStartBeat==null) return 1;
        int selectedBeat = Math.max(1, Math.min(maximum, requestedBeat));
        SELECTED_START_BEATS.put(player.getUuid(), selectedBeat);
        chart.selectedStartBeat = selectedBeat;
        chart.preciseStartBeat = null;
        try { saveMetadataOnly(source.getServer(), chart); } catch (IOException ignored) { return 0; }
        restoreSelectedStartBeat(world, chart, previous);
        markSelectedStartBeat(world, chart, selectedBeat);
        sendEditorHud(player, Kind.START_BEAT, 100, "Beat " + selectedBeat);
        sendEditorFeedback(player, Text.literal("播放起始 Beat：" + selectedBeat));
        return 1;
    }
    private static int teleportToBeat(net.minecraft.server.command.ServerCommandSource source, int requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        if (requestedBeat > Math.max(1, chart.beatCount)) {
            sendEditorFeedback(player, Text.literal("谱面没有这么长awa~"));
            return 0;
        }
        double targetZ = PlaybackCoordinates.editorWorldZAtBeat(chart, requestedBeat - 1.0);
        player.teleport(world, player.getX(), player.getY(), targetZ, Set.of(), player.getYaw(), player.getPitch(), false);
        sendEditorFeedback(player, Text.literal("已传送至 Beat " + requestedBeat));
        return 1;
    }
    private static int teleportToSongTime(net.minecraft.server.command.ServerCommandSource source, double requestedSeconds) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        double totalSeconds = totalChartSeconds(chart);
        if (!Double.isFinite(requestedSeconds) || requestedSeconds > totalSeconds) {
            sendEditorFeedback(player, Text.literal("谱面没有这么长awa~"));
            return 0;
        }
        double targetZ = PlaybackCoordinates.editorWorldZAtBeat(chart, PlaybackCoordinates.beatAtSongTime(chart, ChartTiming.prepare(chart),requestedSeconds));
        player.teleport(world, player.getX(), player.getY(), targetZ, Set.of(), player.getYaw(), player.getPitch(), false);
        sendEditorFeedback(player, Text.literal("已传送至 " + String.format(Locale.ROOT, "%.2f", requestedSeconds) + " 秒"));
        return 1;
    }
    private static int teleportToPlaybackScene(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (hasPlaybackSession(player.getUuid())) {
            sendEditorFeedback(player, Text.literal("播放中不能使用快捷传送"));
            return 0;
        }
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || loadActiveChart(player, source.getServer()) == null) {
            sendEditorFeedback(player, Text.literal("当前不在制谱器谱面世界"));
            return 0;
        }
        player.teleport(world, PLAYBACK_PLATFORM_X + 0.5, PLAYBACK_PLATFORM_Y + 1.0, PLAYBACK_PLATFORM_Z + 0.5, Set.of(), 180.0f, 0.0f, false);
        sendEditorFeedback(player, Text.literal("已传送到播放场景"));
        return 1;
    }
    private static int teleportToEditorPlatform(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (hasPlaybackSession(player.getUuid())) {
            sendEditorFeedback(player, Text.literal("播放中不能使用快捷传送"));
            return 0;
        }
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || loadActiveChart(player, source.getServer()) == null) {
            sendEditorFeedback(player, Text.literal("当前不在制谱器谱面世界"));
            return 0;
        }
        player.teleport(world, 0.5, 66.0, 0.5, Set.of(), 0.0f, 0.0f, false);
        sendEditorFeedback(player, Text.literal("已传送到制谱器平台"));
        return 1;
    }
    private static int teleportToSceneEditor(net.minecraft.server.command.ServerCommandSource source, int index) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) { sendEditorFeedback(player, Text.literal("当前没有活动谱面")); return 0; }
        try {
            if (SCENE_ADDITIONS.containsKey(chart.id)) throw new IOException("场景正在搭建，请稍候");
            SceneEditStorage.Scene scene = SceneEditStorage.list(source.getServer(), chart.id).stream().filter(value -> value.index == index).findFirst().orElse(null);
            if (scene == null) { sendEditorFeedback(player, Text.literal("场景不存在")); return 0; }
            SceneEditorAreaTask pendingTask = SCENE_EDITOR_AREA_TASKS.get(new SceneEditorAreaKey(world.getRegistryKey(), scene.x));
            if (pendingTask != null || SCENE_CAPTURE_TASKS.stream().anyMatch(task ->
                    task.reset && task.chartId.equals(chart.id) && task.sceneId.equals(scene.sceneId))) {
                PENDING_SCENE_TELEPORTS.put(player.getUuid(), new SceneRef(chart.id, scene.sceneId));
                sendEditorFeedback(player, Text.literal("场景平台正在生成，请稍候…"));
                return 1;
            }
            if (SCENE_CAPTURE_TASKS.stream().anyMatch(task -> task.chartId.equals(chart.id)
                    && task.sceneId.equals(scene.sceneId))) {
                sendEditorFeedback(player, Text.literal("场景正在保存，请稍候"));
                return 0;
            }
            enterSceneEditor(player, world, chart.id, scene);
            return 1;
        } catch (IOException exception) {
            sendEditorFeedback(player, Text.literal("读取场景失败：" + exception.getMessage()));
            return 0;
        }
    }
    private static void enterSceneEditor(ServerPlayerEntity player, ServerWorld world, String chartId,
                                         SceneEditStorage.Scene scene) {
        saveSceneHotbar(player);
        REGION_SCENES.put(player.getUuid(),scene);
        ACTIVE_SCENE_EDITORS.put(player.getUuid(), scene.index);
        ACTIVE_SCENE_CHARTS.put(player.getUuid(), chartId);
        teleportToSceneSpawn(player, world, scene);
        player.getInventory().setStack(0, menuStack(REGION_EDITOR_ITEM));
        player.getInventory().setStack(SCENE_SETTINGS_SLOT, menuStack(SCENE_SETTINGS_ITEM));
        player.currentScreenHandler.sendContentUpdates();
        sendEditorFeedback(player, Text.literal("已进入 " + scene.displayName + " 搭建场地，请使用快捷栏第 9 格的场景设置"));
    }

    private static void teleportToSceneSpawn(ServerPlayerEntity player, ServerWorld world, SceneEditStorage.Scene scene) {
        SceneManifest.Stage stage = scene.stage == null
                ? cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStageCoordinates.makerDefaults() : scene.stage;
        double[] spawn = SceneEditStorage.stageSpawnWorld(scene);
        double x = spawn[0];
        double y = spawn[1];
        double z = spawn[2];
        player.teleport(world, x, y, z, Set.of(), (float) stage.spawn().yaw(), 0.0f, false);
    }
    public static java.util.List<SceneEditStorage.Scene> sceneEditors(MinecraftServer server, String chartId) throws IOException {
        if (SCENE_ADDITIONS.containsKey(chartId)) throw new IOException("场景正在搭建，请稍候");
        for (var task : SCENE_EDITOR_AREA_TASKS.values()) {
            if (chartId.equals(task.chartId)) throw new IOException("场景正在重置或生成，请完成后再打开场景编辑菜单");
        }
        return SceneEditStorage.list(server, chartId);
    }
    public static SceneEditStorage.Scene createSceneEditor(MinecraftServer server, String chartId) throws IOException {
        return createSceneEditor(server, chartId, null);
    }
    public static SceneEditStorage.Scene createSceneEditor(MinecraftServer server, String chartId, String iconId) throws IOException {
        return createSceneEditor(server, chartId, iconId, null);
    }
    public static SceneEditStorage.Scene createSceneEditor(MinecraftServer server, String chartId, String iconId, UUID operationPlayerId) throws IOException {
        return createSceneEditor(server, chartId, null, iconId, operationPlayerId);
    }
    public static SceneEditStorage.Scene createSceneEditor(MinecraftServer server, String chartId,
                                                           SceneEditStorage.Scene template, String iconId,
                                                           UUID operationPlayerId) throws IOException {
        ChartManifest chart = cachedChart(server, chartId);
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chartId);
        if (chart == null) throw new IOException("当前谱面不存在");
        if (SCENE_ADDITIONS.containsKey(chartId)) throw new IOException("场景正在搭建，请稍候");
        SceneEditStorage.Scene scene = new SceneEditStorage.Scene(scenes.size() + 1);
        scene.x = SceneEditStorage.reserveWorkspace(SceneEditStorage.sceneRoot(server, chartId), scenes);
        scene.displayName = template == null || template.displayName == null || template.displayName.isBlank()
                ? SceneEditStorage.nextDefaultName(scenes) : template.displayName.trim();
        if (scene.displayName.length() > 64) throw new IOException("场景显示名不能超过 64 字");
        scene.name = scene.sceneId;
        String requestedIcon = template != null && template.icon != null && !template.icon.isBlank()
                ? template.icon.trim() : iconId;
        if (requestedIcon != null && requestedIcon.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) scene.icon = requestedIcon;
        if (template != null) {
            scene.sizeWidth = Math.max(1, Math.min(SCENE_SIZE, template.sizeWidth));
            scene.sizeHeight = Math.max(1, Math.min(SCENE_SIZE, template.sizeHeight));
            scene.sizeLength = Math.max(1, Math.min(SCENE_SIZE, template.sizeLength));
            scene.stage = template.stage == null
                    ? cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStageCoordinates.makerDefaults() : template.stage;
            scene.colors = template.colors == null ? SceneManifest.Colors.defaults() : template.colors;
            scene.author = template.author == null ? "" : template.author.trim();
            scene.description = template.description == null ? "" : template.description;
            scene.contributors = new java.util.ArrayList<>(template.contributors == null
                    ? java.util.List.of() : template.contributors);
            scene.playerVisible = template.playerVisible;
            scene.derivedFromName = template.derivedFromName;
            if (scene.author.length() > 64 || scene.description.length() > 2048) {
                throw new IOException("场景作者或描述超过长度限制");
            }
        }
        for (var existing : scenes) if (existing.displayName.equals(scene.displayName))
            throw new IOException("场景显示名称重复，请先重命名");
        ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
        if (operationPlayerId != null) beginSceneOperation(operationPlayerId, "场景正在生成或重置中，期间请勿进行其他操作");
        try {
            // Verify the footprint and save a complete RMA before adding a visible binding.
            generateNewScene(world, chart, scene);
            if (chart.arenaBindings == null) chart.arenaBindings = new java.util.LinkedHashMap<>();
            chart.arenaBindings.put(scene.displayName, scene.sceneId);
            chart.editorTrackBuiltLength = 0;
            chart.editorTrackBuiltLaneCount = 0;
            chart.editorTrackBuiltDivisionsPerBeat = 0;
            chart.editorTrackBuiltHeight = 0;
            updateChart(server, chart);
            completeSceneOperation(operationPlayerId, "生成成功");
            return SceneEditStorage.list(server, chartId).stream()
                    .filter(value -> value.sceneId.equals(scene.sceneId)).findFirst().orElseThrow();
        } catch (IOException | RuntimeException exception) {
            completeSceneOperation(operationPlayerId, "生成场景失败：" + exception.getMessage());
            throw exception;
        }
    }
    private static String stableSceneName(String songTitle, String displayName) {
        return sceneNamePart(songTitle) + "-" + sceneNamePart(displayName);
    }
    private static String sceneNamePart(String value) {
        String normalized = value == null ? "" : value.trim().replaceAll("[^a-zA-Z0-9._-]+", "_");
        return normalized.isBlank() ? "scene" : normalized;
    }
    private static void canonicalizeSceneReferences(ChartManifest chart) throws IOException {
        if (chart.arenaBindings == null) chart.arenaBindings = new java.util.LinkedHashMap<>();
        if (chart.initialArena != null && !chart.initialArena.isBlank()) {
            String resolved = chart.arenaBindings.get(chart.initialArena);
            if (isSceneId(resolved)) chart.initialArena = resolved;
            else if (!isSceneId(chart.initialArena)) throw new IOException("初始场景必须引用稳定场景 ID：" + chart.initialArena);
        }
        for (JsonObject effect : chart.effects == null ? java.util.List.<JsonObject>of() : chart.effects) {
            if (effect == null) continue;
            String type = effect.has("eventType") ? effect.get("eventType").getAsString() : effect.has("effectType") ? effect.get("effectType").getAsString() : "";
            if (!type.equalsIgnoreCase("ARENA") && !type.equalsIgnoreCase("CHANGE_ARENA")) continue;
            JsonObject properties = effect.has("properties") && effect.get("properties").isJsonObject() ? effect.getAsJsonObject("properties") : effect;
            if (!properties.has("arena") || !properties.get("arena").isJsonPrimitive()) continue;
            String arena = properties.get("arena").getAsString();
            String resolved = chart.arenaBindings.get(arena);
            if (isSceneId(resolved)) properties.addProperty("arena", resolved);
            else if (!isSceneId(arena)) throw new IOException("场景特效必须引用稳定场景 ID，未找到唯一映射：" + arena);
            properties.remove("arenaPath");
        }
    }
    private static boolean isSceneId(String value) {
        return value != null && value.matches("arena_[0-7][0-9abcdefghjkmnpqrstvwxyz]{25}");
    }
    public static void saveSceneEditor(MinecraftServer server, String chartId, SceneEditStorage.Scene scene) throws IOException {
        if (SCENE_ADDITIONS.containsKey(chartId)) throw new IOException("场景正在搭建，请稍候");
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chartId);
        SceneEditStorage.Scene current = scenes.stream().filter(value -> value.sceneId.equals(scene.sceneId)).findFirst()
                .orElseThrow(() -> new IOException("场景不存在，请刷新后重试"));
        String previousDisplayName = current.displayName;
        current.updateMetadataFrom(scene);
        SceneEditStorage.save(server, chartId, scenes);
        ChartManifest chart = cachedChart(server, chartId);
        if (chart != null) {
            if (chart.arenaBindings == null) chart.arenaBindings = new java.util.LinkedHashMap<>();
            if (previousDisplayName != null) chart.arenaBindings.remove(previousDisplayName, current.sceneId);
            if (current.displayName != null && !current.displayName.isBlank()) chart.arenaBindings.put(current.displayName, current.sceneId);
            canonicalizeSceneReferences(chart);
            saveChart(server, chart);
        }
    }
    public static CompletableFuture<Void> setInitialSceneFromClient(MinecraftServer server, String chartId, String sceneId,
                                                                   boolean enabled) throws IOException {
        ChartManifest chart = cachedChart(server, chartId);
        if (chart == null) throw new IOException("当前谱面不存在");
        if (isChartImporting(chart.id) || PLAYBACK_SESSIONS.values().stream().anyMatch(session -> chart.id.equals(session.chart.id)))
            throw new IOException("播放区忙碌，请结束播放或等场景同步完成");
        String previous = chart.initialArena == null ? "" : chart.initialArena;
        if (enabled ? !previous.isBlank() : !sceneId.equals(previous)) throw new IOException("初始场景设置已变化，请刷新后重试");
        String target = enabled ? sceneId : "";
        SceneImportTask task = stageTask(server, chart, target, null);
        CompletableFuture<Void> completion = new CompletableFuture<>();
        task.finished = failure -> {
            if (failure == null) {
                chart.initialArena = target;
                try {
                    saveChartSynchronously(server, chart);
                    completion.complete(null);
                } catch (IOException | RuntimeException exception) {
                    chart.initialArena = previous;
                    recoverOpeningStage(server, chart, exception);
                    completion.completeExceptionally(exception);
                }
                return;
            }
            chart.initialArena = previous;
            try {
                saveChartSynchronously(server, chart);
                SceneImportTask restore = stageTask(server, chart, previous, null);
                restore.finished = restoreFailure -> {
                    if (restoreFailure != null) LOGGER.error("Failed to restore previous playback stage", restoreFailure);
                };
                queueStageTask(restore);
            } catch (IOException | RuntimeException restoreFailure) {
                failure.addSuppressed(restoreFailure);
            }
            completion.completeExceptionally(failure);
        };
        queueStageTask(task);
        return completion;
    }

    public static String installImportedScenes(MinecraftServer server, ChartManifest chart, java.util.List<ImportedScene> imported) throws IOException {
        CHART_IMPORT_FAILURES.remove(chart.id);
        java.util.List<ImportedScene> complete = imported == null ? java.util.List.of() : imported.stream().filter(RhythmcMaker::isCompleteImportedScene).toList();
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chart.id);
        java.util.List<cn.qingtianxiaoyu.rhythmcmaker.common.importing.ImportedSceneSelection.Candidate> candidates = new java.util.ArrayList<>();
        for (ImportedScene source : complete) candidates.add(importedSceneCandidate(source));
        var selection = cn.qingtianxiaoyu.rhythmcmaker.common.importing.ImportedSceneSelection.select(chart.initialArena, candidates);
        String requested = chart.initialArena;
        chart.initialArena = "";
        java.util.List<String> installed = new java.util.ArrayList<>();
        Set<String> newlyInstalled = new java.util.HashSet<>();
        java.util.Map<String, String> remappedIds = new java.util.HashMap<>();
        for (ImportedScene source : complete) {
            var candidate = candidates.get(installed.size());
            String sourceId = candidate.stableId();
            var existing = scenes.stream().filter(value -> value.sceneId.equals(sourceId)).findFirst().orElse(null);
            if (existing == null) {
                String importedId = SceneEditStorage.importPackage(server, chart.id, source.rma()).id();
                scenes = SceneEditStorage.list(server, chart.id);
                existing = scenes.stream().filter(value -> value.sceneId.equals(importedId)).findFirst().orElseThrow();
                newlyInstalled.add(importedId);
            }
            String id = existing.sceneId;
            String displayName = existing.displayName;
            remappedIds.put(sourceId, id);
            installed.add(id);
            chart.arenaBindings.put(displayName, id);
            if (candidate.displayName() != null && !candidate.displayName().isBlank()) chart.arenaBindings.put(candidate.displayName(), id);
        }
        if (selection.initialIndex() >= 0) chart.initialArena = installed.get(selection.initialIndex());
        else if (chart.initialArena == null || chart.initialArena.isBlank()) chart.initialArena = requested;
        for (JsonObject effect : chart.effects) {
            if (effect == null || !"ARENA".equalsIgnoreCase(effectType(effect))
                    && !"CHANGE_ARENA".equalsIgnoreCase(effectType(effect))) continue;
            JsonObject properties = effectProperties(effect);
            if (!properties.has("arena") || !properties.get("arena").isJsonPrimitive()) continue;
            String oldId = properties.get("arena").getAsString();
            if (remappedIds.containsKey(oldId)) properties.addProperty("arena", remappedIds.get(oldId));
        }
        ensureReferencedScenes(server, chart, ChartStorage.referencedSceneNames(chart));
        for (var scene : SceneEditStorage.list(server, chart.id)) {
            if (!newlyInstalled.contains(scene.sceneId)) continue;
            Path file = SceneEditStorage.schematicPath(server, chart.id, scene.sceneId);
            SCENE_IMPORT_TASKS.offer(new SceneImportTask(chart, file, scene.x, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z, null, scene.sceneId));
            IMPORTING_CHARTS.add(chart.id);
        }
        String warning = selection.initialIndex() < 0 && requested != null && !requested.isBlank()
                ? "未找到初始场景「" + requested + "」，播放区已使用默认场景" : "";
        if (!warning.isBlank()) CHART_IMPORT_WARNINGS.put(chart.id, warning);
        return warning;
    }

    public static CompletableFuture<ChartManifest> beginRhythmc2SceneImport(MinecraftServer server, ChartManifest chart) {
        CompletableFuture<ChartManifest> completion = new CompletableFuture<>();
        if (chart == null || CANCELLED_IMPORTS.contains(chart.id)) {
            completion.completeExceptionally(new IOException("导入已取消"));
            return completion;
        }
        CHART_IMPORT_FAILURES.remove(chart.id);
        CustomLevel createdLevel = null;
        try {
            RegistryKey<World> dimensionKey = ChartDimensionManager.key(chart);
            boolean existed = server.getWorld(dimensionKey) != null;
            ensureReferencedScenes(server, chart, ChartStorage.referencedSceneNames(chart));
            ServerWorld world = server.getWorld(dimensionKey);
            if (world == null) throw new IOException("场景初始化阶段：谱面维度不可用");
            if (!existed && world instanceof CustomLevel customLevel) createdLevel = customLevel;
            java.util.Set<Integer> sceneIndexes = Set.of();
            RHYTHMC2_IMPORTS.put(chart.id, new Rhythmc2ImportTransaction(chart, completion, createdLevel, sceneIndexes,
                    System.nanoTime() + TimeUnit.MINUTES.toNanos(1)));
        } catch (Throwable exception) {
            rollbackRhythmc2Import(server, chart, createdLevel, "场景初始化", exception);
            completion.completeExceptionally(importFailure("场景初始化", exception));
        }
        return completion;
    }

    private static void processRhythmc2ImportTransactions(MinecraftServer server) {
        for (var entry : RHYTHMC2_IMPORTS.entrySet()) {
            Rhythmc2ImportTransaction transaction = entry.getValue();
            if (CANCELLED_IMPORTS.contains(transaction.chart.id)) {
                RHYTHMC2_IMPORTS.remove(entry.getKey(), transaction);
                continue;
            }
            if (transaction.completion.isDone()) { RHYTHMC2_IMPORTS.remove(entry.getKey(), transaction); continue; }
            try {
                if (System.nanoTime() >= transaction.deadlineNanos) {
                    RHYTHMC2_IMPORTS.remove(entry.getKey(), transaction);
                    rollbackRhythmc2Import(server, transaction.chart, transaction.createdLevel, "场景生成超时", new IOException("默认场景生成超过 1 分钟"));
                    transaction.completion.completeExceptionally(importFailure("场景生成超时", new IOException("默认场景生成超过 1 分钟")));
                    continue;
                }
                boolean scenesSaved = transaction.sceneIndexes.stream().allMatch(index -> {
                    try { return Files.isRegularFile(SceneEditStorage.schematicPath(server, transaction.chart.id, index)); }
                    catch (IOException exception) { return false; }
                });
                String failure = CHART_IMPORT_FAILURES.get(transaction.chart.id);
                if (failure != null) throw new IOException(failure);
                boolean sceneWorkPending = hasChartSceneWork(transaction.chart.id);
                if (scenesSaved && !sceneWorkPending) {
                    transaction.chart.playbackStageInitialized = true;
                    ChartStorage.update(server, transaction.chart);
                    RHYTHMC2_IMPORTS.remove(entry.getKey(), transaction);
                    transaction.completion.complete(transaction.chart);
                }
            } catch (Throwable exception) {
                RHYTHMC2_IMPORTS.remove(entry.getKey(), transaction);
                rollbackRhythmc2Import(server, transaction.chart, transaction.createdLevel, "场景结构保存", exception);
                transaction.completion.completeExceptionally(importFailure("场景结构保存", exception));
            }
        }
    }

    private static IOException importFailure(String stage, Throwable failure) {
        String reason = failure == null ? "未知错误" : failure.getMessage();
        if (reason == null || reason.isBlank()) reason = failure == null ? "未知错误" : failure.getClass().getSimpleName();
        return new IOException("2.0 导入失败｜阶段：" + stage + "｜原因：" + reason + "｜已回滚", failure);
    }

    private static void rollbackRhythmc2Import(MinecraftServer server, ChartManifest chart, CustomLevel createdLevel, String stage, Throwable failure) {
        if (chart == null) return;
        CHART_IMPORT_FAILURES.remove(chart.id);
        cancelChartImportTasks(chart.id);

        try { ChartStorage.delete(server, chart); }
        catch (IOException cleanupFailure) { if (failure != null) failure.addSuppressed(cleanupFailure); LOGGER.error("2.0 import rollback failed at {} for chart {}", stage, chart.id, cleanupFailure); }
        if (createdLevel != null) {
            try { if (!ArcadeDimensions.delete(server, createdLevel)) LOGGER.warn("2.0 import dimension cleanup was rejected for chart {}", chart.id); }
            catch (RuntimeException cleanupFailure) { if (failure != null) failure.addSuppressed(cleanupFailure); LOGGER.error("2.0 import dimension rollback failed for chart {}", chart.id, cleanupFailure); }
        }
        LOGGER.error("2.0 import failed at {} for chart {}; transaction rolled back", stage, chart.id, failure);
    }

    private static void cancelChartImportTasks(String chartId) {
        if (chartId == null || chartId.isBlank()) return;
        SCENE_IMPORT_TASKS.removeIf(task -> chartId.equals(task.chart.id));
        SCENE_EDITOR_AREA_TASKS.entrySet().removeIf(entry -> chartId.equals(entry.getValue().chartId));
        SCENE_CAPTURE_TASKS.removeIf(task -> chartId.equals(task.chartId));
        IMPORTING_CHARTS.remove(chartId);
    }

    public static void cancelChartImport(MinecraftServer server, String chartId) {
        if (chartId == null || chartId.isBlank()) return;
        CANCELLED_IMPORTS.add(chartId);
        RHYTHMC2_IMPORTS.remove(chartId);
        CHART_IMPORT_FAILURES.remove(chartId);
        cancelChartImportTasks(chartId);
    }

    public static boolean isChartImportCancelled(String chartId) {
        return chartId != null && CANCELLED_IMPORTS.contains(chartId);
    }

    public static void ensureReferencedScenes(MinecraftServer server, ChartManifest chart, java.util.List<String> arenaNames) throws IOException {
        String opening = chart.initialArena == null ? "" : chart.initialArena.trim();
        var names = new java.util.LinkedHashSet<String>();
        if (!opening.isBlank()) names.add(opening);
        if (arenaNames != null) names.addAll(arenaNames);
        var scenes = SceneEditStorage.list(server, chart.id);
        ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
        for (String name : names) {
            if (name == null || name.isBlank()) continue;
            String mappedId = chart.arenaBindings.getOrDefault(name, name);
            var scene = scenes.stream().filter(value -> mappedId.equals(value.sceneId)
                    || !isSceneId(name) && name.equals(value.displayName)).findFirst().orElse(null);
            if (scene == null) {
                scene = new SceneEditStorage.Scene(scenes.size() + 1);
                scene.displayName = isSceneId(name) ? SceneEditStorage.nextDefaultName(scenes) : name;
                scenes.add(scene);
                generateNewScene(world, chart, scene);
            }
            chart.arenaBindings.put(name, scene.sceneId);
            if (!isSceneId(name)) chart.arenaBindings.put(scene.displayName, scene.sceneId);
        }
        chart.initialArena = chart.arenaBindings.getOrDefault(opening, "");
        canonicalizeSceneReferences(chart);
        saveChartSynchronously(server, chart);
        queueOpeningStage(server, chart);
    }

    private static boolean isCompleteImportedScene(ImportedScene scene) {
        return scene != null && scene.isAvailable();
    }
    private static cn.qingtianxiaoyu.rhythmcmaker.common.importing.ImportedSceneSelection.Candidate importedSceneCandidate(
            ImportedScene scene) throws IOException {
        var manifest = ScenePackageStorage.read(scene.rma()).manifest();
        return new cn.qingtianxiaoyu.rhythmcmaker.common.importing.ImportedSceneSelection.Candidate(manifest.id(), manifest.name());
    }

    private static BlockState parseImportedState(String id) {
        try {
            int bracket = id.indexOf('[');
            String blockId = bracket < 0 ? id : id.substring(0, bracket);
            BlockState state = Registries.BLOCK.get(Identifier.of(blockId)).getDefaultState();
            if (bracket < 0 || !id.endsWith("]")) return state;
            String properties = id.substring(bracket + 1, id.length() - 1);
            for (String entry : properties.split(",")) {
                String[] pair = entry.split("=", 2);
                if (pair.length != 2) continue;
                net.minecraft.state.property.Property<?> property = state.getBlock().getStateManager().getProperty(pair[0]);
                if (property != null) state = setImportedProperty(state, property, pair[1]);
            }
            return state;
        } catch (RuntimeException exception) { return Blocks.AIR.getDefaultState(); }
    }
    private static <T extends Comparable<T>> BlockState setImportedProperty(BlockState state, net.minecraft.state.property.Property<T> property, String value) {
        return property.parse(value).map(parsed -> state.with(property, parsed)).orElse(state);
    }
    private static String openingSceneId(ChartManifest chart) {
        return isSceneId(chart.initialArena) ? chart.initialArena : "";
    }

    private static SceneImportTask stageTask(MinecraftServer server, ChartManifest chart, String sceneId, UUID sessionId) throws IOException {
        if (!sceneId.isEmpty() && !isSceneId(sceneId)) throw new IOException("场景 ID 无效");
        Path file = sceneId.isEmpty() ? null : SceneEditStorage.schematicPath(server, chart.id, sceneId);
        return new SceneImportTask(chart, file, PLAYBACK_PLATFORM_X, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z, sessionId, sceneId);
    }

    public static void queueOpeningStage(MinecraftServer server, ChartManifest chart) throws IOException {
        if (SCENE_IMPORT_TASKS.stream().anyMatch(task -> task.chart.id.equals(chart.id) && task.openingStage)) return;
        var task = stageTask(server, chart, openingSceneId(chart), null);
        task.finished = failure -> {
            chart.playbackStageInitialized = failure == null;
            try { updateChart(server, chart); }
            catch (IOException exception) { LOGGER.error("Failed to persist opening-stage state", exception); }
        };
        task.openingStage = true;
        queueStageTask(task);
    }

    private static void queueStageTask(SceneImportTask task) {
        SCENE_IMPORT_TASKS.add(task);
        IMPORTING_CHARTS.add(task.chart.id);
    }

    private static boolean hasChartSceneWork(String chartId) {
        return SCENE_ADDITIONS.containsKey(chartId)
                || SCENE_IMPORT_TASKS.stream().anyMatch(task -> chartId.equals(task.chart.id))
                || SCENE_EDITOR_AREA_TASKS.values().stream().anyMatch(task -> chartId.equals(task.chartId))
                || SCENE_CAPTURE_TASKS.stream().anyMatch(task -> chartId.equals(task.chartId));
    }

    private static void finishChartSceneWork(String chartId) {
        if (!hasChartSceneWork(chartId)) IMPORTING_CHARTS.remove(chartId);
    }

    private static void recoverOpeningStage(MinecraftServer server, ChartManifest chart, Exception failure) {
        try { queueOpeningStage(server, chart); }
        catch (IOException | RuntimeException exception) { failure.addSuppressed(exception); chart.playbackStageInitialized = false; }
    }

    private record StageVolume(int x, int y, int z, int width, int height, int length) {
        boolean contains(int px, int py, int pz) {
            return px >= x && px < x + width && py >= y && py < y + height && pz >= z && pz < z + length;
        }
        int total() { return width * height * length; }
        int atX(int index) { return x + index % width; }
        int atY(int index) { return y + index / (width * length); }
        int atZ(int index) { return z + (index / width) % length; }
    }
    // Keep the applied footprint independently of the editable RMA (which may be saved at a smaller size).
    private static final Map<String, StageVolume> STAGE_FOOTPRINTS = new java.util.HashMap<>();

    private static SceneManifest.Colors playbackFrameColors(SceneManifest manifest,
            cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure structure) {
        var colors = manifest.colors();
        if (!validSceneFrameBlock(colors.border())) {
            colors = new SceneManifest.Colors(SceneManifest.Colors.defaults().border(), colors.frames(), colors.frameBlocks());
        }
        return colors.frameBlocks().isEmpty() ? structure.captureFrameBlocks(colors) : colors;
    }

    private static final class SceneImportTask {
        private final ChartManifest chart;
        private final Path file;
        private final int centerX, centerY, centerZ;
        private final UUID playbackSessionId;
        private final String sceneId;
        private boolean openingStage;
        private ServerWorld world;
        private StageVolume target, previous;
        private SceneManifest sceneManifest;
        private SceneManifest.Anchor frameAnchor;
        private SceneManifest.Colors frameColors;
        private BlockState[] palette;
        private cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure structure;
        private int clearCursor;
        private volatile int writeCursor, blockCount;
        private java.util.function.Consumer<Exception> finished = failure -> {};

        private SceneImportTask(ChartManifest chart, Path file, int centerX, int centerY, int centerZ,
                                UUID playbackSessionId, String sceneId) {
            this.chart = chart;
            this.file = file;
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.playbackSessionId = playbackSessionId;
            this.sceneId = sceneId;
            this.openingStage = centerX == PLAYBACK_PLATFORM_X && playbackSessionId == null;
        }

        private boolean process(MinecraftServer server, int budget) throws IOException {
            if (target == null) load(server);
            if (world == null) {
                world = ChartDimensionManager.getOrCreate(server, chart);
                if (target.y < world.getBottomY() || target.y + target.height - 1 > world.getTopYInclusive()) {
                    throw new IOException("场景超出维度高度范围");
                }
                if (centerX == PLAYBACK_PLATFORM_X) previous = previousStage(server, chart);
            }
            if (previous == null && blockCount == 0) {
                if (centerX == PLAYBACK_PLATFORM_X) STAGE_FOOTPRINTS.put(chart.id, target);
                return true;
            }
            BlockPos.Mutable pos = new BlockPos.Mutable();
            while (previous != null && clearCursor < previous.total() && budget > 0) {
                int index = clearCursor++;
                int x = previous.atX(index), y = previous.atY(index), z = previous.atZ(index);
                if (!target.contains(x, y, z)) setDifferent(pos.set(x, y, z), Blocks.AIR.getDefaultState());
                budget--;
            }
            while (writeCursor < target.total() && budget > 0) {
                int index = writeCursor++;
                setDifferent(pos.set(target.atX(index), target.atY(index), target.atZ(index)), palette[structure.paletteIndex(index)]);
                budget--;
            }
            if (writeCursor < target.total()) return false;
            if (centerX == PLAYBACK_PLATFORM_X) STAGE_FOOTPRINTS.put(chart.id, target);
            return true;
        }

        private void setDifferent(BlockPos pos, BlockState desired) throws IOException {
            BlockState current = world.getBlockState(pos);
            if (!current.equals(desired) && !(current.isAir() && desired.isAir()) && !world.setBlockState(pos, desired, 2)) {
                throw new IOException("无法更新场景方块：" + pos.toShortString());
            }
        }

        private void load(MinecraftServer server) throws IOException {
            SceneManifest.Anchor anchor;
            if (file == null) {
                var defaults = playbackPlatform(chart);
                structure = defaults.structure();
                anchor = defaults.anchor();
                if (playbackSessionId != null) frameColors = defaultFrameColors(chart);
            } else {
                sceneManifest = SceneEditStorage.manifest(server, chart.id, sceneId);
                byte[] data = Files.readAllBytes(file);
                if (!ScenePackageStorage.sha256(data).equals(sceneManifest.structureHash()))
                    throw new IOException("场景结构已变化，请重新加载");
                structure = cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.read(data);
                anchor = sceneManifest.anchor();
                if (playbackSessionId != null) frameColors = playbackFrameColors(sceneManifest, structure);
            }
            frameAnchor = anchor;
            var size = structure.size();
            target = new StageVolume(centerX - anchor.x(), centerY - anchor.y(), centerZ - anchor.z(),
                    size.width(), size.height(), size.length());
            palette = structure.palette().stream().map(RhythmcMaker::parseImportedState).toArray(BlockState[]::new);
            // The write cursor advances over all cells. Use that same unit for progress.
            // Reuse the validated immutable structure instead of copying a 256 cubed integer array.
            for (int i = 0; i < target.total(); i++) {
                if (!palette[structure.paletteIndex(i)].isAir()) { blockCount = target.total(); break; }
            }
        }
    }

    private static StageVolume previousStage(MinecraftServer server, ChartManifest chart) throws IOException {
        StageVolume known = STAGE_FOOTPRINTS.get(chart.id);
        if (known != null) return known;
        if (chart.playbackStageInitialized && !openingSceneId(chart).isEmpty()
                && SceneEditStorage.hasPackage(server, chart.id, openingSceneId(chart))) {
            var manifest = SceneEditStorage.manifest(server, chart.id, chart.initialArena);
            return new StageVolume(PLAYBACK_PLATFORM_X - manifest.anchor().x(), PLAYBACK_PLATFORM_Y - manifest.anchor().y(),
                    PLAYBACK_PLATFORM_Z - manifest.anchor().z(), manifest.size().width(), manifest.size().height(), manifest.size().length());
        }
        return new StageVolume(PLAYBACK_PLATFORM_X - EditorTrackLayout.MAX_LANE_COUNT / 2 - 1,
                PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z - 2, EditorTrackLayout.MAX_LANE_COUNT + 2, EditorTrackLayout.MAX_HEIGHT + 2, 5);
    }
    private static int resetSceneEditorCommand(net.minecraft.server.command.ServerCommandSource source, int index) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) { sendEditorFeedback(player, Text.literal("当前没有活动谱面")); return 0; }
        resetSceneEditor(source.getServer(), chart, index, player.getUuid());
        source.sendFeedback(() -> Text.literal("场景重置任务已开始，完成后才能继续编辑"), false);
        return 1;
    }
    private static int deleteSceneEditorCommand(net.minecraft.server.command.ServerCommandSource source, int index) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) { sendEditorFeedback(player, Text.literal("当前没有活动谱面")); return 0; }
        try { deleteSceneEditorFromClient(source.getServer(), chart.id, index); }
        catch (IOException exception) { sendEditorFeedback(player, Text.literal(exception.getMessage())); return 0; }
        if (ServerPlayNetworking.canSend(player, EditorDeletionNotice.ID)) {
            ServerPlayNetworking.send(player, new EditorDeletionNotice(EditorDeletionNotice.Target.SCENE, 1));
        } else {
            source.sendFeedback(() -> Text.literal("场景已删除，列表已更新"), false);
        }
        return 1;
    }
    private static int saveSceneEditorCommand(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return saveActiveScene(source.getPlayerOrThrow(), source.getServer());
    }

    private static int saveActiveScene(ServerPlayerEntity player, MinecraftServer server) {
        if (isEnteringChart(player.getUuid())) return 0;
        Integer index = ACTIVE_SCENE_EDITORS.get(player.getUuid());
        if (index == null) { sendEditorFeedback(player, Text.literal("当前不在场景搭建模式")); return 0; }
        if (editingBlocks(player.getUuid())) { sendEditorFeedback(player,Text.literal("请等待区域编辑完成")); return 0; }
        if (SCENE_CAPTURE_PENDING.contains(player.getUuid())) { sendEditorFeedback(player, Text.literal("场景正在保存，请稍候")); return 0; }
        String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
        ChartManifest chart;
        try { chart = chartId == null ? null : cachedChart(server, chartId); }
        catch (IOException exception) { chart = null; }
        if (chart == null) {
            ACTIVE_SCENE_EDITORS.remove(player.getUuid());
            ACTIVE_SCENE_CHARTS.remove(player.getUuid());
            restoreSceneHotbar(player);
            sendEditorFeedback(player, Text.literal("当前没有活动谱面"));
            return 0;
        }
        try {
            java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chart.id);
            SceneEditStorage.Scene scene = scenes.stream().filter(value -> value.index == index).findFirst().orElse(null);
            if (scene == null) {
                ACTIVE_SCENE_EDITORS.remove(player.getUuid());
                ACTIVE_SCENE_CHARTS.remove(player.getUuid());
                restoreSceneHotbar(player);
                sendEditorFeedback(player, Text.literal("场景不存在"));
                return 0;
            }
            if (!(player.getEntityWorld() instanceof ServerWorld world)
                    || !world.getRegistryKey().equals(ChartDimensionManager.key(chart))) return 0;
            queueSceneCapture(world, chart.id, scene, player.getUuid(), true);
            return 1;
        } catch (IOException exception) {
            sendEditorFeedback(player, Text.literal("保存场景失败：" + exception.getMessage()));
            return 0;
        }
    }

    private static void openSceneSettings(ServerPlayerEntity player, MinecraftServer server) {
        Integer index = ACTIVE_SCENE_EDITORS.get(player.getUuid());
        String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
        if (index == null || chartId == null || !(player.getEntityWorld() instanceof ServerWorld world)) return;
        try {
            ChartManifest chart = cachedChart(server, chartId);
            if (chart == null || !world.getRegistryKey().equals(ChartDimensionManager.key(chart))) return;
            SceneEditStorage.Scene scene = SceneEditStorage.list(server, chart.id).stream()
                    .filter(value -> value.index == index).findFirst().orElse(null);
            if (scene != null && ServerPlayNetworking.canSend(player, SceneSettings.Open.ID)) {
                ServerPlayNetworking.send(player, new SceneSettings.Open(scene.sceneId, scene.x,
                        new SceneSettings(scene.stage, scene.colors)));
            }
        } catch (IOException exception) {
            sendEditorFeedback(player, Text.literal("读取场景设置失败：" + exception.getMessage()));
        }
    }

    private static void updateSceneSettings(ServerPlayerEntity player, MinecraftServer server,
                                            SceneSettings.Update request) {
        boolean accepted = false;
        String message = "设置已保存";
        SceneSettings result = request.settings();
        try {
            Integer index = ACTIVE_SCENE_EDITORS.get(player.getUuid());
            String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
            ChartManifest chart = chartId == null ? null : cachedChart(server, chartId);
            if (index == null || chart == null || !(player.getEntityWorld() instanceof ServerWorld world)
                    || !world.getRegistryKey().equals(ChartDimensionManager.key(chart))) {
                throw new IOException("当前不在该场景的搭建维度");
            }
            if (isEnteringChart(player.getUuid()) || isEditorOperationBusy(player.getUuid())) {
                throw new IOException("场景正在处理其他操作，请稍候");
            }
            List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chart.id);
            SceneEditStorage.Scene scene = scenes.stream().filter(value -> value.index == index
                    && value.sceneId.equals(request.sceneId())).findFirst()
                    .orElseThrow(() -> new IOException("场景设置已失效"));
            SceneSettings settings = request.settings();
            if (!SceneSettingSelection.isValidStage(settings.stage())) {
                throw new IOException("开局站位或判定面超出允许范围");
            }
            if (!validSceneFrameBlock(settings.colors().border())
                    || !settings.colors().frames().keySet().containsAll(SceneManifest.COLOR_NAMES)
                    || !settings.colors().frames().values().stream().allMatch(RhythmcMaker::validSceneFrameBlock)) {
                throw new IOException("判定框用了不存在的方块");
            }
            scene.stage = settings.stage();
            var previousColors = scene.colors;
            var frames = new java.util.LinkedHashMap<>(previousColors.frames());
            settings.colors().frames().forEach((name, id) -> {
                if (!id.equals(previousColors.resolve(name))) frames.put(name, id);
            });
            if (frames.size() > 32) throw new IOException("判定框调色板最多支持 32 个自定义条目");
            scene.colors = new SceneManifest.Colors(settings.colors().border(), frames, previousColors.frameBlocks());
            SceneEditStorage.save(server, chart.id, scenes);
            accepted = true;
        } catch (IOException | RuntimeException exception) {
            message = exception.getMessage() == null ? "场景设置保存失败" : exception.getMessage();
        }
        if (ServerPlayNetworking.canSend(player, SceneSettings.Result.ID)) {
            ServerPlayNetworking.send(player, new SceneSettings.Result(request.sceneId(), accepted, message, result));
        }
    }

    private static boolean validSceneFrameBlock(String id) {
        Identifier key = Identifier.tryParse(id);
        return key != null && Registries.BLOCK.getOptionalValue(key)
                .filter(block -> !block.getDefaultState().isAir()).isPresent();
    }

    private static void saveSceneHotbar(ServerPlayerEntity player) {
        SAVED_SCENE_INVENTORIES.computeIfAbsent(player.getUuid(), ignored -> {
            java.util.List<ItemStack> hotbar = new java.util.ArrayList<>(9);
            for (int slot = 0; slot < 9; slot++) hotbar.add(player.getInventory().getStack(slot).copy());
            return hotbar;
        });
        for (int slot = 0; slot < 9; slot++) player.getInventory().setStack(slot, ItemStack.EMPTY);
    }
    private static void restoreSceneHotbar(ServerPlayerEntity player) {
        java.util.List<ItemStack> hotbar = SAVED_SCENE_INVENTORIES.remove(player.getUuid());
        if (hotbar == null) return;
        for (int slot = 0; slot < Math.min(9, hotbar.size()); slot++) player.getInventory().setStack(slot, hotbar.get(slot).copy());
        player.currentScreenHandler.sendContentUpdates();
    }

    private static void queueSceneCapture(ServerWorld world, String chartId, SceneEditStorage.Scene scene,
                                          UUID playerId, boolean returnToEditor) {
        if (playerId != null && !SCENE_CAPTURE_PENDING.add(playerId)) return;
        SCENE_CAPTURE_TASKS.offer(new SceneCaptureTask(world, chartId, scene, playerId, returnToEditor));
    }
    public static void resetSceneEditor(MinecraftServer server, ChartManifest chart, int index) {
        resetSceneEditor(server, chart, index, null);
    }
    public static void resetSceneEditor(MinecraftServer server, ChartManifest chart, int index, UUID operationPlayerId) {
        try {
            SceneEditStorage.Scene scene = SceneEditStorage.list(server, chart.id).stream().filter(value -> value.index == index).findFirst().orElse(null);
            if (scene == null) {
                if (operationPlayerId != null) completeSceneOperation(operationPlayerId, "重置场景失败：场景不存在");
                return;
            }
            if (isChartImporting(chart.id) || SCENE_CAPTURE_TASKS.stream().anyMatch(capture ->
                    chart.id.equals(capture.chartId) && scene.sceneId.equals(capture.sceneId))) {
                completeSceneOperation(operationPlayerId, "场景正在同步，请稍后重试");
                return;
            }
            ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
            // Keep the last good RMA and its ID until the replacement has been validated.
            if (operationPlayerId != null) beginSceneOperation(operationPlayerId, "场景正在生成或重置中，期间请勿进行其他操作");
            SCENE_EDITOR_AREA_TASKS.put(new SceneEditorAreaKey(world.getRegistryKey(), scene.x),
                    new SceneEditorAreaTask(scene, laneCount(chart), chart.id, operationPlayerId));
            IMPORTING_CHARTS.add(chart.id);
        } catch (IOException exception) {
            if (operationPlayerId != null) completeSceneOperation(operationPlayerId, "重置场景失败：" + exception.getMessage());
            LOGGER.warn("Failed to reset scene editor {}", index, exception);
        }
    }

    public static boolean isSceneOperationBusy(UUID playerId) {
        return playerId != null && SCENE_OPERATION_STATUS.containsKey(playerId);
    }

    public record EditorOperationProgress(String label, int completed, int total) {
        public int percent() {
            return total <= 0 ? 0 : (int) Math.max(0L, Math.min(99L, (long) completed * 100L / total));
        }
    }

    public static boolean isEditorOperationBusy(UUID playerId) {
        if (playerId == null) return false;
        String chartId = ACTIVE_CHARTS.get(playerId);
        if (chartId != null && TEMPO_SAVES.contains(chartId)) return true;
        if (SCENE_OPERATION_STATUS.containsKey(playerId) || EDITOR_TRACK_ADJUSTMENTS.contains(playerId)
                || TRACK_SNAP_TASKS.containsKey(playerId) || TRACK_SNAP_UNDO_TASKS.containsKey(playerId)
                || SCENE_CAPTURE_PENDING.contains(playerId)) return true;
        for (SceneEditorAreaTask task : SCENE_EDITOR_AREA_TASKS.values()) {
            if (playerId.equals(task.operationPlayerId)) return true;
        }
        for (EditorAreaTask task : EDITOR_AREA_TASKS.values()) {
            if (playerId.equals(task.operationPlayerId)) return true;
        }
        return false;
    }

    public static EditorOperationProgress editorOperationProgress(UUID playerId) {
        if (playerId == null) return null;
        for (EditorTrackRebuildTask rebuild : EDITOR_TRACK_REBUILD_TASKS.values()) {
            if (!playerId.equals(rebuild.playerId)) continue;
            int completed = Math.min(rebuild.newLength, rebuild.cursor)
                    + Math.max(0, Math.min(rebuild.oldLength - rebuild.newLength, rebuild.clearCursor - rebuild.newLength));
            var refresh = EDITOR_NOTE_REFRESH_TASKS.get(rebuild.worldKey);
            if (rebuild.displaysScheduled) {
                return new EditorOperationProgress("正在同步轨道音符",
                        refresh == null ? 99 : EditorTrackBuildPolicy.displayRefreshProgress(refresh.cursor, refresh.notes.size()), 100);
            }
            return new EditorOperationProgress("正在调整制谱器轨道",
                    EditorTrackBuildPolicy.rebuildProgress(completed, rebuild.totalWork), 100);
        }
        for (EditorAreaTask editorArea : EDITOR_AREA_TASKS.values()) {
            if (playerId.equals(editorArea.operationPlayerId)) {
                return new EditorOperationProgress("正在生成制谱器轨道", editorArea.cursor, editorArea.totalBeats);
            }
        }
        TrackSnapTask snap = TRACK_SNAP_TASKS.get(playerId);
        if (snap != null) return new EditorOperationProgress("正在吸附音符", snap.cursor, Math.max(1, snap.total));
        TrackSnapUndoTask undo = TRACK_SNAP_UNDO_TASKS.get(playerId);
        if (undo != null) return new EditorOperationProgress("正在撤销吸附", undo.cursor, Math.max(1, undo.total));
        for (SceneCaptureTask capture : SCENE_CAPTURE_TASKS) {
            if (playerId.equals(capture.playerId) || playerId.equals(capture.operationPlayerId)) {
                return new EditorOperationProgress("正在保存场景", capture.progressCompleted(), capture.progressTotal());
            }
        }
        for (SceneEditorAreaTask sceneArea : SCENE_EDITOR_AREA_TASKS.values()) {
            if (playerId.equals(sceneArea.operationPlayerId)) {
                return new EditorOperationProgress("正在生成场景", sceneArea.area.completed(), sceneArea.area.volume());
            }
        }
        String status = SCENE_OPERATION_STATUS.get(playerId);
        if (status != null) {
            int percent = operationPercent(status);
            return new EditorOperationProgress(status.replaceFirst("：.*$", ""), percent, 100);
        }
        if (SCENE_CAPTURE_PENDING.contains(playerId)) return new EditorOperationProgress("正在保存场景", 0, 1);
        return null;
    }

    private static int operationPercent(String status) {
        int percentIndex = status.indexOf('%');
        if (percentIndex < 1) return 0;
        int start = percentIndex - 1;
        while (start > 0 && Character.isDigit(status.charAt(start - 1))) start--;
        try { return Math.max(0, Math.min(100, Integer.parseInt(status.substring(start, percentIndex)))); }
        catch (NumberFormatException ignored) { return 0; }
    }

    public static String sceneOperationStatus(UUID playerId) {
        return playerId == null ? null : SCENE_OPERATION_STATUS.get(playerId);
    }

    public static String consumeSceneOperationNotice(UUID playerId) {
        return playerId == null ? null : SCENE_OPERATION_NOTICES.remove(playerId);
    }

    private static void invalidateTrackSnapUndo(UUID playerId) {
        if (playerId != null && TRACK_SNAP_UNDOS.remove(playerId) != null) TRACK_SNAP_UNDO_INVALIDATIONS.add(playerId);
    }

    private static void beginSceneOperation(UUID playerId, String status) {
        SCENE_OPERATION_NOTICES.remove(playerId);
        SCENE_OPERATION_STATUS.put(playerId, status);
    }
    private static void completeSceneOperation(UUID playerId, String message) {
        if (playerId == null) return;
        SCENE_OPERATION_STATUS.remove(playerId);
        SCENE_OPERATION_NOTICES.put(playerId, message);
    }
    public static String sceneDeletionRestriction(ChartManifest chart, SceneEditStorage.Scene scene) {
        var reasons = new java.util.ArrayList<String>();
        if (scene.sceneId.equals(chart.initialArena) || scene.displayName.equals(chart.initialArena)
                || chart.arenaBindings != null && chart.initialArena != null && scene.sceneId.equals(chart.arenaBindings.get(chart.initialArena)))
            reasons.add("谱面的初始场景");
        for (com.google.gson.JsonObject effect : chart.effects) {
            if (effect == null) continue;
            String effectType = effect.has("effectType") ? effect.get("effectType").getAsString()
                    : effect.has("eventType") ? effect.get("eventType").getAsString() : "";
            if (!effectType.equalsIgnoreCase("ARENA") && !effectType.equalsIgnoreCase("CHANGE_ARENA")) continue;
            com.google.gson.JsonObject properties = effect.has("properties") && effect.get("properties").isJsonObject()
                    ? effect.getAsJsonObject("properties") : effect;
            if (!properties.has("arena") || !properties.get("arena").isJsonPrimitive()) continue;
            String arena = properties.get("arena").getAsString();
            if (scene.sceneId.equals(arena) || scene.displayName.equals(arena)
                    || (chart.arenaBindings != null && scene.sceneId.equals(chart.arenaBindings.get(arena)))) {
                reasons.add(effectType.toUpperCase(java.util.Locale.ROOT) + " 特效（拍点 " + effectDouble(effect, "beat", 0) + "）");
            }
        }
        return reasons.isEmpty() ? null : "不能删除「" + scene.displayName + "」：仍被 " + String.join("、", reasons) + " 引用";
    }
    private static void requireFreeSceneEditor(String chartId) throws IOException {
        if (isChartImporting(chartId) || hasChartSceneWork(chartId) || ACTIVE_SCENE_CHARTS.containsValue(chartId)
                || PLAYBACK_SESSIONS.values().stream().anyMatch(session -> chartId.equals(session.chart.id)))
            throw new IOException("场景仍在编辑、播放或同步，请结束后重试");
    }

    public static CompletableFuture<String> addSceneEditor(MinecraftServer server, String chartId,
                                                            Path source, String copyId) throws IOException {
        ChartManifest chart = cachedChart(server, chartId);
        if (chart == null || server == stoppingServer) throw new IOException("当前谱面不可用");
        requireFreeSceneEditor(chartId);
        if ((source == null) == (copyId == null)) throw new IOException("请选择一个场景");
        var scenes = SceneEditStorage.list(server, chartId);
        SceneManifest original = null;
        if (copyId != null) {
            var scene = scenes.stream().filter(value -> copyId.equals(value.sceneId)).findFirst()
                    .orElseThrow(() -> new IOException("要复制的场景不存在"));
            if (!scene.saved || scene.draftRecoveryRequired) throw new IOException("请先完成场景保存或草稿恢复");
            source = SceneEditStorage.packagePath(server, chartId, copyId);
            original = scene.manifest;
        }
        Path root = SceneEditStorage.sceneRoot(server, chartId);
        int center = SceneEditStorage.reserveWorkspace(root, scenes);
        var task = new SceneAddition(ChartDimensionManager.getOrCreate(server, chart), chart,
                root, center, source, original, scenes, CHART_PERSISTENCE_EXECUTOR, RhythmcMaker::parseImportedState);
        SCENE_ADDITIONS.put(chartId, task);
        IMPORTING_CHARTS.add(chartId);
        return task.result;
    }

    private static void processSceneAdditions(MinecraftServer server) {
        for (var task : SCENE_ADDITIONS.values()) {
            if (!task.step(server == stoppingServer)) continue;
            SCENE_ADDITIONS.remove(task.chart.id, task);
            finishChartSceneWork(task.chart.id);
            task.complete();
        }
    }

    public static CompletableFuture<String> deleteSceneWithRevision(MinecraftServer server,String id,int index,String expectedId) throws IOException {
        if(!server.isOnThread())throw new IOException("请在服务器线程删除场景");
        var state=CHART_CACHE_BY_ID.get(id);
        if(state==null||state.versions==null||RESTORING.contains(id))throw new IOException("工程或快照目录不可用");
        requireFreeSceneEditor(id);
        long revision=state.revision;
        var current=state.versions;
        return checkpoint(state,"删除场景前",true).thenApplyAsync(entry->{
            try{
                if(entry==null||state!=CHART_CACHE_BY_ID.get(id)||state.revision!=revision||state.versions!=current)
                    throw new IOException("工程已变化，请刷新后再删除");
                deleteSceneEditorFromClient(server,id,index,expectedId);
                return "场景已删除，删除前版本可恢复为副本";
            }catch(IOException ex){throw new java.util.concurrent.CompletionException(ex);}
        },server);
    }

    public static void deleteSceneEditorFromClient(MinecraftServer server, String chartId, int index) throws IOException {
        deleteSceneEditorFromClient(server, chartId, index, null);
    }

    public static void deleteSceneEditorFromClient(MinecraftServer server, String chartId, int index,
                                                   String expectedId) throws IOException {
        ChartManifest chart = cachedChart(server, chartId);
        if (chart == null) throw new IOException("当前谱面不存在");
        requireFreeSceneEditor(chartId);
        var scenes = SceneEditStorage.list(server, chartId);
        var target = scenes.stream().filter(scene -> scene.index == index).findFirst().orElse(null);
        if (target == null || expectedId != null && !expectedId.equals(target.sceneId))
            throw new IOException("场景列表已变化，未删除，请刷新后重试");
        String restriction = sceneDeletionRestriction(chart, target);
        if (restriction != null) throw new IOException(restriction);
        ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
        // Menu numbering still compacts. World positions stay fixed, including unsaved blocks and block entities.
        SceneEditStorage.reserveWorkspace(SceneEditStorage.sceneRoot(server, chartId), scenes);
        SceneEditStorage.deleteSceneFiles(server, chartId, target);
        if (chart.arenaBindings != null) chart.arenaBindings.values().removeIf(target.sceneId::equals);
        updateChart(server, chart);
        clearSceneEditorArea(world, target);
    }

    private static double totalChartSeconds(ChartManifest chart) {
        if (chart.durationSeconds > 0.0 && Double.isFinite(chart.durationSeconds)) return chart.durationSeconds;
        if (chart.totalBeats > 0.0 && chart.bpm > 0.0) return cn.qingtianxiaoyu.rhythmcmaker.chart.ChartTiming.beatToSeconds(chart, chart.totalBeats);
        return Math.max(1, chart.beatCount) * 60.0 / Math.max(1.0, chart.bpm);
    }
    private static void restoreSelectedStartBeat(ServerWorld world, ChartManifest chart, int selectedBeat) {
        clearSelectedStartBeatColumn(world, chart, selectedBeat);
    }
    private static void markSelectedStartBeat(ServerWorld world, ChartManifest chart, int selectedBeat) {
        paintStartBeatColumn(world,chart,selectedBeat,true);
    }
    private static void clearSelectedStartBeatColumn(ServerWorld world, ChartManifest chart, int selectedBeat) {
        paintStartBeatColumn(world,chart,selectedBeat,false);
    }
    private static void paintStartBeatColumn(ServerWorld world,ChartManifest chart,int beat,boolean selected){
        int z=(int)Math.floor(PlaybackCoordinates.editorWorldZAtBeat(chart,Math.max(0,beat-1.0)));
        var key=new TrackStyle.Key(new TrackStyle.Size(laneCount(chart),editorTrackHeight(world)),TrackStyle.Part.BEAT);
        var sample=Personalization.current().get(key);
        int left=laneWallLeftX(chart);
        for(int i=0;i<key.count();i++){
            if(!key.frameCell(i))continue;
            BlockPos pos=new BlockPos(left+i%key.w(),64+i/key.w(),z);
            var actual=world.getBlockState(pos);
            var marker=sample.marker(i);
            var desired=selected?marker:sample.blocks().get(i);
            if(actual!=desired && (selected || actual==marker) && !isNoteBlock(actual.getBlock()))
                world.setBlockState(pos,desired,net.minecraft.block.Block.NOTIFY_LISTENERS|net.minecraft.block.Block.FORCE_STATE);
        }
    }
    private static cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.Cropped defaultStage(int laneCount) {
        return basePlatform(laneCount,3);
    }
    private static cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.Cropped basePlatform(int laneCount,int height) {
        int lanes = laneCount / 2;
        int wall = lanes + 1;
        int width = 2 * wall + 1;
        int[] blocks = new int[width * (height+2) * 5];
        for (int y = 0; y < height+2; y++) for (int z = -2; z <= 2; z++) for (int x = -wall; x <= wall; x++) {
            boolean side = Math.abs(x) == wall;
            int state;
            if (y == 0) state = z == -2 ? 4 : x == 0 && z == 0 ? 2 : 1;
            else if (y == height+1) state = z == -2 ? 4 : z != 2 && !side ? 3 : 0;
            else if (z == -2) state = side ? 4 : 0;
            else state = z == 2 || side ? (y == height ? 3 : 1) : 0;
            blocks[(y * 5 + z + 2) * width + x + wall] = state;
        }
        var size = new SceneManifest.Size(width, height+2, 5);
        var structure = new cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure(size,
                java.util.List.of("minecraft:air", "minecraft:white_concrete", "minecraft:verdant_froglight",
                        "minecraft:white_stained_glass", "minecraft:cyan_concrete"), blocks);
        return new cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.Cropped(structure, new SceneManifest.Anchor(wall, 0, 2),
                cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStageCoordinates.makerDefaults(), SceneManifest.Colors.defaults());
    }
    private static void generateNewScene(ServerWorld world, ChartManifest chart, SceneEditStorage.Scene scene) throws IOException {
        var defaults = defaultStage(laneCount(chart));
        var structure = defaults.structure();
        var size = structure.size();
        var pos = new BlockPos.Mutable();
        int[] blocks = structure.blocks();
        var palette = structure.palette().stream().map(RhythmcMaker::parseImportedState).toList();
        var changes = new java.util.LinkedHashMap<BlockPos, BlockState>();
        // Validate the template footprint before writing; a new slot never clears existing blocks.
        for (int i = 0; i < blocks.length; i++) {
            BlockState desired = palette.get(blocks[i]);
            pos.set(scene.x - defaults.anchor().x() + i % size.width(),
                    SCENE_WORK_CENTER_Y - defaults.anchor().y() + i / (size.width() * size.length()),
                    -defaults.anchor().z() + (i / size.width()) % size.length());
            BlockState current = world.getBlockState(pos);
            if (current.equals(desired) || (current.isAir() && desired.isAir())) continue;
            if (!current.isAir()) throw new IOException("场景位置已有方块，未覆盖原有搭建");
            changes.put(pos.toImmutable(), desired);
        }
        SceneEditStorage.saveGeneratedScene(world.getServer(), chart.id, scene, defaults);
        changes.forEach((target, desired) -> world.setBlockState(target, desired, 2));
    }

    private static void buildSceneEditorStructure(ServerWorld world, int centerX, int laneCount) {
        var defaults = defaultStage(laneCount);
        var structure = defaults.structure();
        var size = structure.size();
        var pos = new BlockPos.Mutable();
        int[] blocks = structure.blocks();
        var palette = structure.palette().stream().map(RhythmcMaker::parseImportedState).toList();
        for (int i = 0; i < blocks.length; i++) {
            BlockState state = palette.get(blocks[i]);
            if (state.isAir()) continue;
            world.setBlockState(pos.set(centerX - defaults.anchor().x() + i % size.width(),
                    SCENE_WORK_CENTER_Y + i / (size.width() * size.length()),
                    -defaults.anchor().z() + (i / size.width()) % size.length()), state, 3);
        }
    }
    private static void clearSceneEditorArea(ServerWorld world, SceneEditStorage.Scene scene) {
        clearSceneEditorArea(world, scene.x, SCENE_SIZE, SCENE_SIZE, SCENE_SIZE);
    }

    private static void clearSceneEditorArea(ServerWorld world, int centerX, int width, int height, int length) {
        new SceneArea(centerX, SCENE_WORK_CENTER_Y, width, height, length, false).step(world, true);
    }

    static void preloadSceneColumn(ServerWorld world, ChunkPos pos) {
        world.getChunkManager().addTicket(TRACK_PREVIEW_TICKET, pos, 0);
    }
    private static void processSceneEditorAreaTasks(MinecraftServer server) {
        for (var iterator = SCENE_EDITOR_AREA_TASKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            SceneEditorAreaTask task = entry.getValue();
            ServerWorld world = server.getWorld(entry.getKey().worldKey());
            if (world == null || isChartImportCancelled(task.chartId)) {
                completeSceneOperation(task.operationPlayerId, "场景生成失败：已取消或目标维度不可用");
                iterator.remove();
                finishChartSceneWork(task.chartId);
                continue;
            }
            if (!task.area.step(world, server == stoppingServer)) continue;
            buildSceneEditorStructure(world, task.scene.x, task.laneCount);
            iterator.remove();
            // A reset is complete only when capture + the verified atomic RMA replacement finish.
            SceneCaptureTask capture = new SceneCaptureTask(world, task.chartId, task.scene, null, false);
            capture.reset = true;
            capture.operationPlayerId = task.operationPlayerId;
            SCENE_CAPTURE_TASKS.offer(capture);
        }
    }

    private static void finishReset(MinecraftServer server, SceneCaptureTask task, Exception failure) {
        completeSceneOperation(task.operationPlayerId, failure == null ? "重置成功" : "重置失败：" + failure.getMessage());
        SceneRef target = new SceneRef(task.chartId, task.sceneId);
        for (var pending : PENDING_SCENE_TELEPORTS.entrySet()) {
            if (!target.equals(pending.getValue()) || !PENDING_SCENE_TELEPORTS.remove(pending.getKey(), target)) continue;
            if (failure != null || server == stoppingServer || !task.chartId.equals(ACTIVE_CHARTS.get(pending.getKey()))) continue;
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(pending.getKey());
            if (player == null || player.getEntityWorld() != task.world) continue;
            try {
                var scene = SceneEditStorage.list(server, task.chartId).stream()
                        .filter(value -> task.sceneId.equals(value.sceneId)).findFirst().orElse(null);
                if (scene != null) enterSceneEditor(player, task.world, task.chartId, scene);
            } catch (IOException exception) {
                sendEditorFeedback(player, Text.literal("进入场景失败：" + exception.getMessage()));
            }
        }
    }

    private static int sceneMinX(SceneEditStorage.Scene scene) { return scene.x - SCENE_SIZE / 2; }
    private static int sceneMaxX(SceneEditStorage.Scene scene) { return scene.x + SCENE_SIZE / 2 - 1; }
    private static int sceneMinY(SceneEditStorage.Scene scene) { return SCENE_WORK_CENTER_Y - SCENE_SIZE / 2; }
    private static int sceneMaxY(SceneEditStorage.Scene scene) { return sceneMinY(scene) + SCENE_SIZE - 1; }
    private static int sceneMinZ(SceneEditStorage.Scene scene) { return -SCENE_SIZE / 2; }
    private static int sceneMaxZ(SceneEditStorage.Scene scene) { return sceneMinZ(scene) + SCENE_SIZE - 1; }
    private static void processSceneCaptureTasks(MinecraftServer server) {
        int pendingTasks = SCENE_CAPTURE_TASKS.size();
        for (int index = 0; index < pendingTasks; index++) {
            SceneCaptureTask task = SCENE_CAPTURE_TASKS.poll();
            if (task == null) break;
            try {
                if (task.world.getServer() != server || isChartImportCancelled(task.chartId)) {
                    throw new IOException("场景所在世界已关闭或操作已取消");
                }
                if (!task.process(server == stoppingServer)) {
                    SCENE_CAPTURE_TASKS.offer(task);
                    continue;
                }
                // writeCaptureAsync already publishes a fully verified package. Re-saving the list here
                // also committed unrelated restored drafts and re-inflated every scene twice.
                ChartManifest chart = cachedChart(server, task.chartId);
                if (chart != null && task.sceneId.equals(chart.initialArena)) {
                    chart.playbackStageInitialized = false;
                    saveChart(server, chart);
                    if (server != stoppingServer) {
                        try { queueOpeningStage(server, chart); }
                        catch (IOException | RuntimeException exception) { LOGGER.error("Failed to queue saved opening scene", exception); }
                    }
                }
                finishChartSceneWork(task.chartId);
                finishSceneCapture(server, task, null);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Failed to capture scene {} for chart {}", task.sceneIndex, task.chartId, exception);
                finishChartSceneWork(task.chartId);
                finishSceneCapture(server, task, exception);
            }
        }
    }
    private static void finishSceneCapture(MinecraftServer server, SceneCaptureTask task, Exception failure) {
        if (task.reset) finishReset(server, task, failure);
        if (task.playerId == null) return;
        SCENE_CAPTURE_PENDING.remove(task.playerId);
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(task.playerId);
        if (player == null) return;
        if (failure == null) {
            ACTIVE_SCENE_EDITORS.remove(task.playerId);
            ACTIVE_SCENE_CHARTS.remove(task.playerId);
            REGION_SCENES.remove(task.playerId);
            restoreSceneHotbar(player);
            if (task.returnToEditor && server != stoppingServer) {
                player.teleport(task.world, EDITOR_SPAWN.getX(), EDITOR_SPAWN.getY(), EDITOR_SPAWN.getZ(), Set.of(), 0.0f, 0.0f, false);
            }
            sendEditorFeedback(player, Text.literal(task.returnToEditor ? "场景结构已保存，已返回制谱器轨道" : "场景结构已保存"));
        } else {
            sendEditorFeedback(player, Text.literal("场景结构保存失败：" + failure.getMessage()));
        }
    }
    private static void queueSceneCaptureOnDisconnect(MinecraftServer server, ServerPlayerEntity player) {
        Integer sceneIndex = ACTIVE_SCENE_EDITORS.get(player.getUuid());
        String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
        if (sceneIndex == null || chartId == null || SCENE_CAPTURE_PENDING.contains(player.getUuid()) || !(player.getEntityWorld() instanceof ServerWorld)) return;
        try {
            ChartManifest chart = cachedChart(server, chartId);
            if (chart == null) return;
            SceneEditStorage.Scene scene = SceneEditStorage.list(server, chart.id).stream().filter(value -> value.index == sceneIndex).findFirst().orElse(null);
            if (scene == null || SCENE_CAPTURE_TASKS.stream().anyMatch(task ->
                    task.chartId.equals(chart.id) && task.sceneId.equals(scene.sceneId))) return;
            ServerWorld world = server.getWorld(ChartDimensionManager.key(chart));
            if (world != null && !SCENE_EDITOR_AREA_TASKS.containsKey(new SceneEditorAreaKey(world.getRegistryKey(), scene.x)))
                queueSceneCapture(world, chart.id, scene, null, false);
        } catch (IOException exception) {
            LOGGER.warn("Failed to queue scene save on disconnect", exception);
        }
    }
    private static String blockStateId(BlockState state) {
        StringBuilder value = new StringBuilder(Registries.BLOCK.getId(state.getBlock()).toString());
        java.util.Collection<Property<?>> properties = state.getProperties();
        if (!properties.isEmpty()) {
            value.append('[');
            int index = 0;
            for (Property<?> property : properties) {
                if (index++ > 0) value.append(',');
                appendBlockStateProperty(value, state, property);
            }
            value.append(']');
        }
        return value.toString();
    }
    private static <T extends Comparable<T>> void appendBlockStateProperty(StringBuilder target, BlockState state, Property<T> property) {
        target.append(property.getName()).append('=').append(property.name(state.get(property)));
    }
    private static void writeSchematicVarInt(ByteArrayOutputStream output, int value) {
        while ((value & ~0x7F) != 0) {
            output.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        output.write(value);
    }
    private static final Map<UUID,RegionSession> REGIONS = new ConcurrentHashMap<>();
    private static final Map<UUID,SceneEditStorage.Scene> REGION_SCENES = new ConcurrentHashMap<>();
    private static final class RegionSession {
        RegionNotes notes=new RegionNotes();
        final Map<String,RegionNotes> tracks=new java.util.HashMap<>();
        final Map<BlockPos,BlockState> nativeBefore=new java.util.LinkedHashMap<>();
        RegionTool.Bounds nativeBounds;
        ServerWorld nativeWorld;
        int remaining;
        boolean undo;
        String travelScope;
        java.util.function.Consumer<String> done;
        long action;
        RegionTool.Command request;
        java.util.function.Consumer<RegionTool.Feedback> reply;
        void flushNative(){
            if(nativeWorld==null)return;
            blocks.recordVanilla(nativeWorld,nativeBounds,nativeBefore);
            nativeBefore.clear();nativeWorld=null;
        }
        void switchTo(String next){
            if(scope.equals(next))return;
            flushNative();
            if(!scope.isEmpty()&&!scope.substring(0,scope.indexOf('/')).equals(next.substring(0,next.indexOf('/'))))tracks.clear();
            scope=next;blocks.resetHistory();
            notes=tracks.computeIfAbsent(scope,k->new RegionNotes());
        }
        final RegionTool.Parts incoming=new RegionTool.Parts();
        final RegionBlocks blocks=new RegionBlocks();
        final Map<String,RegionNotes.Clip> presets=new java.util.LinkedHashMap<>();
        String scope="";
        long serial,readSerial;int ticks;boolean preview;
    }
    private static RegionNotes noteLog(UUID owner,ChartManifest c){
        var session=REGIONS.computeIfAbsent(owner,k->new RegionSession());
        session.switchTo(c.id+"/track/"+activeNoteTrack(c));
        return session.notes;
    }
    private static void noteChange(UUID owner,ChartManifest c,String label,List<ChartManifest.Note> before,List<ChartManifest.Note> after){
        var state=CHART_CACHE_BY_ID.get(c.id);
        if(state==null||PENDING_HOLD_GROUPS.containsKey(owner)&&after.stream().anyMatch(n->n==PENDING_HOLD_GROUPS.get(owner).head()))return;
        noteLog(owner,c).record(label,before,after,state.revision);
    }
    private static void observeScene(ServerPlayerEntity player,ServerWorld world,ChartManifest chart,BlockPos target){
        UUID id=player.getUuid();var sc=REGION_SCENES.get(id);
        if(sc==null)return;
        var session=REGIONS.computeIfAbsent(id,k->new RegionSession());
        session.switchTo(chart.id+"/scene/"+sc.index);
        session.nativeBounds=new RegionTool.Bounds(new RegionTool.Point(sceneMinX(sc),sceneMinY(sc),sceneMinZ(sc)),
                new RegionTool.Point(sceneMaxX(sc),sceneMaxY(sc),sceneMaxZ(sc)),0,0,-1,session.scope);
        session.nativeWorld=world;
        for(var p:BlockPos.iterate(target.add(-1,-1,-1),target.add(1,1,1)))
            if(session.nativeBounds.inside(p.getX(),p.getY(),p.getZ()))session.nativeBefore.putIfAbsent(p.toImmutable(),world.getBlockState(p));
    }
    public static CompletableFuture<ChartInspection.Report> inspect(MinecraftServer server,String id) throws IOException{
        if(!server.isOnThread())throw new IllegalStateException("server thread");
        var state=CHART_CACHE_BY_ID.get(id);if(state==null)throw new IOException("谱面已关闭");
        var c=copyChart(state.chart);var folder=ChartStorage.chartDirectoryPath(server,id);
        int track=activeNoteTrack(c);
        return CompletableFuture.supplyAsync(()->ChartInspection.inspect(c,folder,track));
    }
    public static void removeDuplicates(MinecraftServer server,UUID owner,String chartId,int track,int count,
            java.util.function.Consumer<String> reply){
        if(!server.isOnThread())throw new IllegalStateException("server thread");
        var player=server.getPlayerManager().getPlayer(owner);var state=CHART_CACHE_BY_ID.get(chartId);
        if(player==null||state==null||!chartId.equals(activeChart(player))||state.versions==null
                ||!(player.getEntityWorld() instanceof ServerWorld world)||activeNoteTrack(state.chart)!=track||
                !isEditorWorld(world)||isEditorOperationBusy(owner)||ACTIVE_SCENE_EDITORS.containsKey(owner)||trackSwitchBusy(player)
                ||hasPlaybackSession(owner)||isChartImporting(chartId)||TRACK_SAVES.contains(chartId)||PENDING_HOLD_GROUPS.containsKey(owner)
                ||NOTE_SLIDER_DRAGS.containsKey(owner)||hasPendingEditorTrackDisplayWork(world.getRegistryKey())){
            reply.accept("当前谱面或轨道已变化，请重新检查");return;
        }
        var chart=state.chart;long revision=state.revision;
        var removed=ChartInspection.duplicates(chart,track);
        if(removed.isEmpty()||removed.size()!=count){reply.accept("重复项已变化，请重新检查");return;}
        checkpoint(state,"清理重复音符前",true).whenCompleteAsync((entry,error)->{
            if(error!=null||entry==null){reply.accept("未能创建快照，未移除音符");return;}
            if(server.getPlayerManager().getPlayer(owner)!=player||player.getEntityWorld()!=world||state!=CHART_CACHE_BY_ID.get(chartId)
                    ||chart!=state.chart||!chartId.equals(activeChart(player))||revision!=state.revision||trackSwitchBusy(player)
                    ||isEditorOperationBusy(owner)||TRACK_SAVES.contains(chartId)||hasPlaybackSession(owner)||ACTIVE_SCENE_EDITORS.containsKey(owner)
                    ||PENDING_HOLD_GROUPS.containsKey(owner)||NOTE_SLIDER_DRAGS.containsKey(owner)||hasPendingEditorTrackDisplayWork(world.getRegistryKey())){
                reply.accept("工程在确认期间有变动，未移除音符");return;
            }
            var plan=new cn.qingtianxiaoyu.rhythmcmaker.chart.NoteChanges.Plan(removed,Map.of());
            var staged=new ChartManifest();staged.notes=chart.notes;plan.apply(staged);
            var job=new NoteProjection(revision,plan,new TrackNoteFootprint(staged),success->{
                if(success)noteLog(owner,chart).record("清理完全重复音符",removed.values(),List.of(),state.revision);
                reply.accept(success?"已移除 "+removed.size()+" 个重复音符，可撤销":"轨道刷新失败，已恢复");
            });
            var changed=new ChartManifest();changed.notes=new java.util.ArrayList<>(removed.values());
            TRACK_SWITCHES.put(world.getRegistryKey(),new EditorTrackSwitch(world,chart,track,track,trackFootprint(chart),false,job,
                    new TrackNoteFootprint(changed).chunks(track,track,false)));
            sendTrackState(world,chart,0,"",false);
        },server);
    }
    public record HistoryView(String scope,List<RegionNotes.Row> entries){}
    public static HistoryView history(MinecraftServer server,UUID id){
        if(!server.isOnThread())throw new IllegalStateException("server thread");
        var player=server.getPlayerManager().getPlayer(id);
        var c=player==null?null:loadActiveChart(player,server);
        if(c==null)return new HistoryView("",List.of());
        var sc=ACTIVE_SCENE_EDITORS.get(id);
        var session=REGIONS.computeIfAbsent(id,k->new RegionSession());
        String key=c.id+(sc==null?"/track/"+activeNoteTrack(c):"/scene/"+sc);
        if(session.blocks.busy()&&!key.equals(session.scope))return new HistoryView("",List.of());
        session.switchTo(key);session.flushNative();
        return new HistoryView(key,sc==null?session.notes.rows():session.blocks.rows());
    }
    public static void moveHistory(MinecraftServer server,UUID owner,boolean undo,int steps,HistoryView expected,java.util.function.Consumer<String> callback){
        if(!server.isOnThread())throw new IllegalStateException("server thread");
        var state=history(server,owner);var player=server.getPlayerManager().getPlayer(owner);
        if(state.scope.isBlank()||player==null||expected!=null&&!expected.equals(state)){callback.accept("编辑环境已变化，请刷新历史");return;}
        var session=REGIONS.get(owner);
        if(session.request!=null||session.remaining>0||steps<1||steps>200){callback.accept("请等待上一次操作完成");return;}
        if(state.entries.stream().filter(e->e.undone()!=undo).count()<steps){callback.accept(undo?"没有可撤销的操作":"没有可重做的操作");return;}
        session.remaining=steps;session.undo=undo;session.done=callback;session.travelScope=state.scope;
        nextHistory(player,session);
    }
    private static void nextHistory(ServerPlayerEntity player,RegionSession s){
        var settings=new RegionTool.Settings();
        settings.op=s.undo?RegionTool.Op.UNDO:RegionTool.Op.REDO;
        var req=new RegionTool.Command(--s.action,s.travelScope,false,RegionTool.JSON.toJson(settings));
        s.request=req;
        s.reply=answer->{
            s.request=null;s.reply=null;
            if(!answer.applied||--s.remaining==0){
                var done=s.done;s.done=null;s.remaining=0;done.accept(answer.applied?(s.undo?"已撤销":"已重做"):answer.message);
            }
        };
        handleRegion(player,req);
    }
    private static void clearRegion(UUID id) {
        var session=REGIONS.remove(id);
        if(session!=null)session.blocks.cancel();
        REGION_SCENES.remove(id);
    }
    private static boolean editingBlocks(UUID id){
        var session=REGIONS.get(id);return session!=null && session.blocks.busy();
    }
    private static void registerRegionTool(){
        PayloadTypeRegistry.playC2S().register(RegionTool.Command.ID,RegionTool.Command.CODEC);
        PayloadTypeRegistry.playS2C().register(RegionTool.Reply.ID,RegionTool.Reply.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RegionTool.Command.ID,(packet,context)->
            context.server().execute(()->handleRegion(context.player(),packet)));
        ServerTickEvents.END_SERVER_TICK.register(server->REGIONS.forEach((id,session)->{
            session.flushNative();
            if(!session.blocks.busy()){
                if(session.remaining>0&&session.request==null){
                    var target=server.getPlayerManager().getPlayer(id);
                    if(target!=null&&!trackSwitchBusy(target))nextHistory(target,session);
                }
                return;
            }
            var player=server.getPlayerManager().getPlayer(id);
            var scene=REGION_SCENES.get(id);
            if(player==null || scene==null || !Integer.valueOf(scene.index).equals(ACTIVE_SCENE_EDITORS.get(id))
                || !session.scope.equals(ACTIVE_SCENE_CHARTS.get(id)+"/scene/"+scene.index)
                || hasPlaybackSession(id) || isEditorOperationBusy(id) || !isEditorWorld(player.getEntityWorld()))session.blocks.cancel();
            else {
                session.blocks.tick();
                if(session.blocks.busy() && ++session.ticks%10==0 && ServerPlayNetworking.canSend(player,RegionTool.Reply.ID)){
                    var progress=new RegionTool.Feedback();progress.progress=true;progress.message=session.blocks.progress();
                    ServerPlayNetworking.send(player,new RegionTool.Reply(session.serial,RegionTool.JSON.toJson(progress)));
                }
            }
        }));
    }
    private static void regionReply(ServerPlayerEntity player,RegionTool.Command request,RegionTool.Feedback feedback){
        var session=REGIONS.get(player.getUuid());
        if(session!=null&&session.request==request&&session.reply!=null){session.reply.accept(feedback);return;}
        if(ServerPlayNetworking.canSend(player,RegionTool.Reply.ID))
            RegionTool.Parts.send(RegionTool.JSON.toJson(feedback),90000,
                    part->ServerPlayNetworking.send(player,new RegionTool.Reply(request.serial(),part)));
    }
    private static void handleRegion(ServerPlayerEntity player,RegionTool.Command req){
        handleRegion(player,req,null);
    }
    private static void handleRegion(ServerPlayerEntity player,RegionTool.Command req,Object preset){
        var f=new RegionTool.Feedback();
        try {
            UUID id=player.getUuid();
            if(!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world))return;
            var session=REGIONS.computeIfAbsent(id,k->new RegionSession());
            String json=session.incoming.read(req.serial(),req.json());
            if(json==null)return;
            var s=RegionTool.JSON.fromJson(json,RegionTool.Settings.class);s.check();
            RegionTool.require(s.op!=RegionTool.Op.STACK && s.op!=RegionTool.Op.GENERATE && s.op!=RegionTool.Op.REGENERATE,"操作已移除");
            if(session.request!=req&&!player.getMainHandStack().isOf(REGION_EDITOR_ITEM) && s.op!=RegionTool.Op.INFO){
                f.message="请手持区域编辑器";regionReply(player,req,f);return;
            }
            var server=world.getServer();var chart=loadActiveChart(player,server);
            RegionTool.require(chart!=null && world.getRegistryKey().getValue().getPath().equals(chart.dimensionId)
                    && !isEnteringChart(id) && !hasPlaybackSession(id) && !trackSwitchBusy(player)
                    && !isEditorOperationBusy(id) && !isChartImporting(chart.id) && !TRACK_SAVES.contains(chart.id)
                    && !EDITOR_TRACK_REBUILD_TASKS.containsKey(world.getRegistryKey()),"编辑器忙，请稍后重试");
            var sceneId=ACTIVE_SCENE_EDITORS.get(id);
            int track=activeNoteTrack(chart);
            String scope=chart.id+(sceneId==null?"/track/"+track:"/scene/"+sceneId);
            if(sceneId!=null){
                var sc=REGION_SCENES.get(id);
                RegionTool.require(sc!=null && sc.index==sceneId && chart.id.equals(ACTIVE_SCENE_CHARTS.get(id)),"场景已切换");
                f.bounds=new RegionTool.Bounds(new RegionTool.Point(sceneMinX(sc),sceneMinY(sc),sceneMinZ(sc)),
                    new RegionTool.Point(sceneMaxX(sc),sceneMaxY(sc),sceneMaxZ(sc)),0,0,-1,scope);
            }else{
                int length=Math.max(8,Math.max(1,(int)Math.ceil(cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.extent(chart)))*divisionsPerBeat(chart));
                f.bounds=new RegionTool.Bounds(new RegionTool.Point(laneMinX(chart),65,-2-length),
                    new RegionTool.Point(laneMaxX(chart),EditorTrackLayout.of(chart).maximumWorldY(),-3),
                    divisionsPerBeat(chart),cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart),track,scope);
            }
            if(s.op==RegionTool.Op.INFO){regionReply(player,req,f);return;}
            RegionTool.require(req.scope().equals(scope),"编辑环境已变化，请重新选区");
            if(!session.scope.equals(scope)){
                RegionTool.require(!session.blocks.busy(),"正在处理场景");
                session.switchTo(scope);
            }
            session.flushNative();
            session.readSerial=req.serial();
            if(s.op==RegionTool.Op.CANCEL){
                session.serial=req.serial();session.preview=false;
                session.blocks.requestCancel(answer->regionReply(player,req,answer));return;
            }
            if(sceneId!=null && session.blocks.busy() && session.preview)session.blocks.cancel();
            RegionTool.require(!session.blocks.busy(),"正在处理场景，请等待或取消操作");
            if(s.op==RegionTool.Op.CATALOG){
                RegionTool.require(sceneId!=null && req.preview(),"请在场景编辑中浏览建筑");
                if(s.group.equals("presets")){
                    RegionPresetStore.catalog(id,s.galleryPage,s.filter,CHART_PERSISTENCE_EXECUTOR).whenComplete((gallery,error)->server.execute(()->{
                        if(REGIONS.get(id)!=session || session.readSerial!=req.serial() || server.getPlayerManager().getPlayer(id)!=player)return;
                        if(error!=null)f.message="无法读取建筑预设";else f.gallery=gallery;
                        regionReply(player,req,f);
                    }));
                    return;
                }
            }
            if(s.op==RegionTool.Op.LOAD){
                if(preset==null){
                    RegionPresetStore.read(id,s.name,sceneId!=null,CHART_PERSISTENCE_EXECUTOR).whenComplete((value,error)->server.execute(()->{
                        if(REGIONS.get(id)!=session || session.readSerial!=req.serial() || server.getPlayerManager().getPlayer(id)!=player)return;
                        if(error!=null || value==null){f.message="找不到预设或数据无效";regionReply(player,req,f);return;}
                        handleRegion(player,req,value);
                    }));
                    return;
                }
                if(sceneId!=null)session.blocks.restore(s.name,(RegionBlocks.Structure)preset);
                else {session.presets.clear();session.presets.put(s.name,(RegionNotes.Clip)preset);}
            }
            java.util.function.Consumer<RegionTool.Feedback> complete=answer->{
                if(s.op==RegionTool.Op.STORE && answer.applied){
                    Object data=sceneId!=null?session.blocks.snapshot(s.name):session.presets.get(s.name);
                    RegionPresetStore.store(id,s.name,data,CHART_PERSISTENCE_EXECUTOR).whenComplete((unused,error)->server.execute(()->{
                        answer.applied=error==null;
                        answer.message=error==null?"已保存预设 · "+s.name:"预设保存失败，请检查可用空间与大小";
                        if(server.getPlayerManager().getPlayer(id)==player)regionReply(player,req,answer);
                    }));
                }else regionReply(player,req,answer);
            };
            if(sceneId!=null){
                session.blocks.start(world,f.bounds,s,req.preview(),f,complete);session.serial=req.serial();session.preview=req.preview();return;
            }
            RegionTool.require(!hasPendingEditorTrackDisplayWork(world.getRegistryKey()) &&
                world.getPlayers().stream().noneMatch(p->trackEditBlockedByPlayback(p,true) || isEditorOperationBusy(p.getUuid())
                || NOTE_SLIDER_DRAGS.containsKey(p.getUuid()) || PENDING_HOLD_GROUPS.containsKey(p.getUuid())),"请等待轨道更新或完成 HOLD 组");
            var state=cacheChart(server,chart);
            if(s.op==RegionTool.Op.DELETE){
                if(!req.preview())RegionTool.require(s.deleteRevision==state.revision,"谱面已变化，请重新确认删除");
                f.deleteRevision=state.revision;
            }
            var plan=session.notes.plan(chart,f.bounds,s,f,state.revision,req.preview(),session.presets);
            if(s.op==RegionTool.Op.CAPTURE){
                f.message="已读取 "+f.selected+" 个音符";
            }else if(RegionTool.generation(s.op)){
                boolean blocked=req.preview() && (f.changed==0 || f.out+f.clash>0 && !s.skip);
                f.message=(blocked?"无法应用":(req.preview()?"预计生成 ":"已生成 ")+f.changed+" 个音符")
                        +(f.replaced>0?" · 替换 "+f.replaced:"")+(f.skipped>0?" · 跳过 "+f.skipped:"")
                        +(f.out>0?" · 越界 "+f.out:"")+(f.clash>0?" · 撞位 "+f.clash:"");
            }else if(s.op==RegionTool.Op.SELECT || s.op==RegionTool.Op.COPY){
                f.message=(req.preview()?"预览":s.op==RegionTool.Op.COPY?"已复制":"已选中")+" "+f.selected+" 个音符";
            }else{
                f.message=(req.preview()?"预览":s.op.label+"完成")+" · "+f.changed+" 个音符"
                        +(f.out>0?" · 越界 "+f.out:"")+(f.clash>0?" · 撞位 "+f.clash:"");
            }
            if(req.preview() || plan==null){f.applied=!req.preview();complete.accept(f);return;}
            if(s.op==RegionTool.Op.DELETE||f.replaced>0||f.changed>=128)checkpoint(state,"区域"+s.op.label+"前",false);
            var staged=new ChartManifest();staged.notes=chart.notes;plan.apply(staged);
            f.selected=RegionNotes.countSelected(staged,f.bounds,s);
            var changes=new ChartManifest();changes.notes=new java.util.ArrayList<>(plan.before().values());
            changes.notes.addAll(plan.after().values());
            var job=new NoteProjection(state.revision,plan,new TrackNoteFootprint(staged),success->{
                if(success){session.notes.accepted(s,plan,state.revision);f.applied=true;}
                else f.message="修改未完成，已恢复原轨道";
                if(server.getPlayerManager().getPlayer(id)==player)regionReply(player,req,f);
            });
            var task=new EditorTrackSwitch(world,chart,track,track,trackFootprint(chart),false,job,
                    new TrackNoteFootprint(changes).chunks(track,track,false));
            TRACK_SWITCHES.put(world.getRegistryKey(),task);
            sendTrackState(world,chart,0,"",false);
        }catch(RuntimeException error){
            f.message=error instanceof IllegalArgumentException && error.getMessage()!=null?error.getMessage():"区域参数无效，请重新选区";
            regionReply(player,req,f);
        }
    }
    // The editor already owns its exact slot. Opening every RMA, including preview and
    // structure data, for every click in either editor used to dominate block interactions.
    private static boolean insideActiveScene(ServerPlayerEntity player, BlockPos pos, int index, ChartManifest chart) {
        var scene = REGION_SCENES.get(player.getUuid());
        return scene != null && scene.index == index
                && player.getEntityWorld().getRegistryKey().getValue().getPath().equals(chart.dimensionId)
                && pos.getX() >= sceneMinX(scene) && pos.getX() <= sceneMaxX(scene)
                && pos.getY() >= sceneMinY(scene) && pos.getY() <= sceneMaxY(scene)
                && pos.getZ() >= sceneMinZ(scene) && pos.getZ() <= sceneMaxZ(scene);
    }

    private static int stopPlaybackCommand(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!hasPlaybackSession(player.getUuid())) return 0;
        stopPlayback(source.getServer(), player, true);
        return 1;
    }
    private static int syncFormalPlayback(net.minecraft.server.command.ServerCommandSource source, double songSeconds) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        PlaybackSession session = PLAYBACK_SESSIONS.get(player.getUuid());
        if (!Double.isFinite(songSeconds)) return 0;
        if(cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion.sample(player.getUuid(),activeChart(player))!=null)return 1;
        if (session != null && session.formal) {
            double target = Math.clamp(songSeconds, 0.0, session.endSeconds);
            if (session.runtime.reconcile(target, System.nanoTime())) session.rebuildAtSongTime(player, target);
        } else {
            ScrollJudgementSession scroll = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
            if (scroll == null || scroll.world != player.getEntityWorld()) return 0;
            double target = Math.clamp(songSeconds, 0.0, scroll.endSeconds);
            if (scroll.runtime.reconcile(target, System.nanoTime())) scroll.runtime.resetEvents(target);
        }
        return 1;
    }
    private static int setPlaybackTime(net.minecraft.server.command.ServerCommandSource source, double songSeconds)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!Double.isFinite(songSeconds)) return 0;
        long now = System.nanoTime();
        PlaybackSession formal = PLAYBACK_SESSIONS.get(player.getUuid());
        if (formal != null && formal.formal) {
            double target = Math.clamp(songSeconds, 0.0, formal.endSeconds);
            formal.runtime.rebase(target, now);
            formal.rebuildAtSongTime(player, target);
            return 1;
        }
        ScrollJudgementSession scroll = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (scroll == null || scroll.effectPreview || scroll.world != player.getEntityWorld()) return 0;
        double target = Math.clamp(songSeconds, 0.0, scroll.endSeconds);
        scroll.runtime.rebase(target, now);
        scroll.runtime.resetEvents(target);
        scroll.currentBeat = scroll.score.beatAt(target);
        return 1;
    }

    private static int pausePlaybackAt(net.minecraft.server.command.ServerCommandSource source, double songSeconds)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!Double.isFinite(songSeconds)) return 0;
        long now = System.nanoTime();
        PlaybackSession formal = PLAYBACK_SESSIONS.get(player.getUuid());
        if (formal != null && formal.formal) {
            double target = Math.clamp(songSeconds, 0.0, formal.endSeconds);
            formal.runtime.pause(now);
            formal.runtime.rebase(target, now);
            formal.currentPlaybackBeat = formal.score.beatAt(target);
            sendPlaybackHud(player, true);
            return 1;
        }
        ScrollJudgementSession scroll = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (scroll == null || scroll.effectPreview || scroll.world != player.getEntityWorld()) return 0;
        double target = Math.clamp(songSeconds, 0.0, scroll.endSeconds);
        scroll.runtime.pause(now);
        scroll.runtime.rebase(target, now);
        scroll.currentBeat = scroll.score.beatAt(target);
        sendPlaybackHud(player, true);
        return 1;
    }

    private static int resumePlaybackAt(net.minecraft.server.command.ServerCommandSource source,
                                        double songSeconds, double rate)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!Double.isFinite(songSeconds) || !Double.isFinite(rate) || rate <= 0.0) return 0;
        long now = System.nanoTime();
        PlaybackSession formal = PLAYBACK_SESSIONS.get(player.getUuid());
        if (formal != null && formal.formal) {
            double target = Math.clamp(songSeconds, 0.0, formal.endSeconds);
            if (!formal.runtime.resumeAt(target, now, rate)) return 0;
            formal.currentPlaybackBeat = formal.score.beatAt(target);
            sendPlaybackHud(player, false);
            return 1;
        }
        ScrollJudgementSession scroll = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (scroll == null || scroll.effectPreview || scroll.world != player.getEntityWorld()) return 0;
        double target = Math.clamp(songSeconds, 0.0, scroll.endSeconds);
        if (!scroll.runtime.resumeAt(target, now, rate)) return 0;
        scroll.currentBeat = scroll.score.beatAt(target);
        sendPlaybackHud(player, false);
        return 1;
    }

    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException { return togglePlayback(source, -1, "formal"); }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source, int requestedStartBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException { return togglePlayback(source, requestedStartBeat, "formal"); }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source, int requestedStartBeat, String requestedMode) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return togglePlayback(source, requestedStartBeat, requestedMode, playbackPitchRate());
    }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source, int requestedStartBeat, String requestedMode, double rate) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return togglePlayback(source, requestedStartBeat, requestedMode, rate, Double.NaN);
    }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source, int requestedStartBeat, String requestedMode, double rate, double audibleSongSeconds) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Double.isFinite(rate) || rate <= 0 || (!Double.isNaN(audibleSongSeconds) && (!Double.isFinite(audibleSongSeconds) || audibleSongSeconds < 0))) return 0;
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (trackSwitchBusy(player) || isEnteringChart(player.getUuid())) return 0;
        if (ACTIVE_SCENE_EDITORS.containsKey(player.getUuid())) {
            sendEditorFeedback(player, Text.literal("场景搭建期间不能播放谱面"));
            return 0;
        }
        if (hasPlaybackSession(player.getUuid())) {
            stopPlayback(source.getServer(), player, true);
            return 1;
        }
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || chart.bpm <= 0) return 0;
        if (isChartImporting(chart.id)) {
            sendEditorFeedback(player, Text.literal("播放区正在同步，请稍后播放"));
            return 0;
        }
        double returnX = player.getX(), returnY = player.getY(), returnZ = player.getZ();
        float returnYaw = player.getYaw(), returnPitch = player.getPitch();
        cleanupPlaybackDisplayEntities(world, player.getUuid(), chart.id);
        boolean scroll = "scroll".equalsIgnoreCase(requestedMode);
        boolean trackOnly = "track".equalsIgnoreCase(requestedMode);
        if (!scroll && PLAYBACK_SESSIONS.values().stream().anyMatch(session -> session.world == world && (trackOnly || session.trackOnly || session.editorReturnPreview != null))) {
            sendEditorFeedback(player, Text.literal("当前播放场地正在试听其他轨道或谱面"));
            return 0;
        }
        int selectedTrack = activeNoteTrack(chart);
        try {
        int startBeatIndex = requestedStartBeat > 0 ? Math.max(1, Math.min(Math.max(1, chart.beatCount), requestedStartBeat)) : selectedStartBeat(player, chart);
        double startBeat = requestedStartBeat>0?PlaybackCoordinates.beatAtIndex(startBeatIndex):chart.playbackStart(startBeatIndex);
        double startSeconds = PlaybackCoordinates.songTimeAtBeat(chart, ChartTiming.prepare(chart), startBeat);
        long startNanos = System.nanoTime() + PLAYBACK_START_DELAY_TICKS * 50_000_000L;
        if (Double.isFinite(audibleSongSeconds)) {
            startSeconds = audibleSongSeconds;
            startNanos = System.nanoTime();
        }
        if (scroll) {
            SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), new ScrollJudgementSession(world, chart, player, startSeconds, startNanos, rate));
        } else {
            acquirePlaybackChunkTickets(player.getUuid(), world);
            ensurePlaybackChunksLoaded(world);
            player.teleport(world, PLAYBACK_PLATFORM_X + 0.5, PLAYBACK_PLATFORM_Y + 1.0, PLAYBACK_PLATFORM_Z + 0.5, Set.of(), 180.0f, 0.0f, false);
            java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalEffects = new java.util.ArrayList<>();
            for (net.minecraft.entity.effect.StatusEffectInstance effect : player.getStatusEffects()) {
                originalEffects.add(new net.minecraft.entity.effect.StatusEffectInstance(effect));
            }
            PlaybackSession session = new PlaybackSession(player.getUuid(), world, returnX, returnY, returnZ, returnYaw, returnPitch, chart, startSeconds, startNanos, trackOnly ? "track" : "formal", rate, originalEffects);
            PLAYBACK_SESSIONS.put(player.getUuid(), session);
            TrackGuides.open(player.getUuid(), false);
            session.rebuildPersistentEffectState(player, Math.nextDown(startSeconds));
            session.runtime.resetEventsAfterEffectState(Math.nextDown(startSeconds));
            session.teleportToOpeningStage(player);
        }
        installPlaybackHotbar(player);
        sendPlaybackHud(player, false);
        String speed = java.math.BigDecimal.valueOf(rate).stripTrailingZeros().toPlainString();
        var track = ChartTrackRules.find(chart, selectedTrack);
        String trackLabel = trackOnly && track != null ? ChartTrackRules.label(track) + " · " : "";
        sendEditorHud(player, trackOnly ? Kind.TRACK_PLAYBACK : scroll ? Kind.SCROLL_PLAYBACK : Kind.FORMAL_PLAYBACK,
                100, trackLabel + "Beat " + startBeatIndex + " · " + speed + "×");
        return 1;
        } catch (RuntimeException failure) {
            if (hasPlaybackSession(player.getUuid())) {
                stopPlayback(source.getServer(), player, true);
            } else {
                SCROLL_JUDGEMENT_SESSIONS.remove(player.getUuid());
                if (!scroll) player.teleport(world, returnX, returnY, returnZ, Set.of(), returnYaw, returnPitch, false);
                releasePlaybackChunkTickets(source.getServer(), player.getUuid());
            }
            throw failure;
        }
    }
    private static boolean trackEditBlockedByPlayback(ServerPlayerEntity player, boolean geometryChange) {
        UUID id = player.getUuid();
        if (PLAYBACK_SESSIONS.containsKey(id)) return true;
        var preview = SCROLL_JUDGEMENT_SESSIONS.get(id);
        return preview != null && (!preview.trackPreview || geometryChange && preview.runtime.isRunning());
    }

    private static void closeIdleTrackPreviews(ServerWorld world) {
        for (var player : List.copyOf(world.getPlayers())) {
            if (hasTrackPreview(player)) stopPlayback(world.getServer(), player, false);
        }
    }

    private static boolean hasTrackPreview(ServerPlayerEntity player) {
        var session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        return session != null && session.trackPreview;
    }

    private static PlaybackSession editorStageSession(ServerPlayerEntity player) {
        var session = PLAYBACK_SESSIONS.get(player.getUuid());
        return session != null && session.editorReturnPreview != null ? session : null;
    }

    private static void stageViewReply(ServerPlayerEntity player, String chart, int serial, boolean active, String error) {
        if (ServerPlayNetworking.canSend(player, EditorStageView.State.ID))
            ServerPlayNetworking.send(player, new EditorStageView.State(chart, serial, active, error.length() <= 256 ? error : "播放区域预览失败"));
    }

    private static void switchEditorStageView(ServerPlayerEntity player, EditorStageView.Request request) {
        UUID id = player.getUuid();
        var stage = editorStageSession(player);
        var scroll = stage == null ? SCROLL_JUDGEMENT_SESSIONS.get(id) : stage.editorReturnPreview;
        String error = "";
        try {
            if (!(player.getEntityWorld() instanceof ServerWorld world) || !ChartDimensionManager.isChartWorld(world.getRegistryKey())
                    || !request.chart().equals(activeChart(player)) || scroll == null || !scroll.effectPreview || scroll.world != world
                    || scroll.trackPreview != request.track() || !request.chart().equals(scroll.chart.id))
                throw new IllegalArgumentException("当前编辑器预览已关闭或谱面已变化");
            if (!Double.isFinite(request.beat()) || !Double.isFinite(request.rate()) || request.rate() < .01 || request.rate() > 10)
                throw new IllegalArgumentException("预览拍点或播放速度无效");
            double beat = Math.clamp(request.beat(), 0, Math.max(0, scroll.chart.totalBeats));
            if (!request.stage()) {
                if (stage != null) {
                    stopPlayback(world.getServer(), player, false);
                    returnToEditorView(player, scroll, beat, request.running(), request.rate());
                }
            } else {
                if (TRACK_SAVES.contains(request.chart()) || TRACK_SWITCHES.containsKey(world.getRegistryKey())
                        || EDITOR_TRACK_REBUILD_TASKS.containsKey(world.getRegistryKey()) || isEnteringChart(id) || isEditorOperationBusy(id)
                        || (stage == null && isChartImporting(request.chart()))
                        || PLAYBACK_SESSIONS.values().stream().anyMatch(other -> other.world == world && !other.ownerId.equals(id)))
                    throw new IllegalArgumentException("播放场地正在使用或重建，请稍后切换");
                if (request.track() && request.revision() != TRACK_REVISIONS.getOrDefault(request.chart(), 0))
                    throw new IllegalArgumentException("轨道已变化，等同步后再预览");
                var source = cachedChart(world.getServer(), request.chart());
                if (source == null) throw new IllegalArgumentException("谱面不存在");
                if (stage != null) {
                    stage.refreshEditorDraft(player, StagePreviewDraft.refresh(source, request.track(), request.draft()), request.track());
                } else {
                    var preview = StagePreviewDraft.prepare(source, request.track(), request.draft());
                    try {
                        var original = EFFECT_PREVIEW_PLAYERS.computeIfAbsent(id, k -> new EffectPreviewPlayerState(world, player));
                        var potions = player.getStatusEffects().stream().map(net.minecraft.entity.effect.StatusEffectInstance::new).toList();
                        acquirePlaybackChunkTickets(id, world);
                        var next = new PlaybackSession(id, world, original.returnX, original.returnY, original.returnZ,
                                original.returnYaw, original.returnPitch, preview, 0, System.nanoTime(), "formal", request.rate(), potions);
                        next.editorReturnPreview = scroll;
                        next.editorViewSerial = request.serial();
                        SCROLL_JUDGEMENT_SESSIONS.remove(id);
                        PLAYBACK_SESSIONS.put(id, next);
                        TrackGuides.open(id, true);
                        player.changeGameMode(GameMode.SPECTATOR);
                        next.teleportToOpeningStage(player);
                        next.seekEditorStage(player, beat);
                        if (request.running()) next.resumeEditorStage(player, next.score.secondsAt(beat), request.rate());
                    } catch (RuntimeException failure) {
                        if (editorStageSession(player) != null) stopPlayback(world.getServer(), player, false);
                        returnToEditorView(player, scroll, beat, request.running(), request.rate());
                        throw failure;
                    }
                }
            }
        } catch (IOException | RuntimeException failure) {
            error = failure instanceof IllegalArgumentException && failure.getMessage() != null ? failure.getMessage() : "播放区域预览失败，未保存或覆盖草稿";
            if (!(failure instanceof IllegalArgumentException)) LOGGER.warn("Could not change editor stage view", failure);
        }
        var remaining = editorStageSession(player);
        if (remaining != null && remaining.chart.id.equals(request.chart())) remaining.editorViewSerial = request.serial();
        stageViewReply(player, request.chart(), request.serial(), remaining != null, error);
        if (remaining != null) {
            remaining.sentEditorOrigin = null;
            remaining.syncEditorOrigin(player);
        }
    }

    private static void returnToEditorView(ServerPlayerEntity player, ScrollJudgementSession scroll, double beat, boolean running, double rate) {
        SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), scroll);
        var anchor = EFFECT_PREVIEW_PLAYERS.computeIfAbsent(player.getUuid(), k -> new EffectPreviewPlayerState(scroll.world, player));
        anchor.anchorEnabled = true;
        scroll.seekToBeat(beat, player);
        if (running) scroll.runtime.resumeAt(scroll.score.secondsAt(beat), System.nanoTime(), rate);
    }

    private static int prepareEffectPreview(net.minecraft.server.command.ServerCommandSource source, boolean trackPreview) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || chart.bpm <= 0) return 0;
        if (editorStageSession(player) != null) return 1;
        if (trackPreview && (rejectEditorTrackAdjustment(player) || EDITOR_TRACK_REBUILD_TASKS.containsKey(world.getRegistryKey()))) return 0;
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || session.trackPreview != trackPreview
                || session.world != world || !chart.id.equals(session.chart.id)) {
            stopPlayback(source.getServer(), player, false);
            session = new ScrollJudgementSession(world, chart, player, true, trackPreview);
            SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), session);
        }
        // Unlike effect preview's original lazy anchor, the track editor also needs chunks for a paused scrub.
        if (trackPreview) {
            EffectPreviewPlayerState state = EFFECT_PREVIEW_PLAYERS.computeIfAbsent(player.getUuid(),
                    ignored -> new EffectPreviewPlayerState(world, player));
            state.anchorEnabled = true;
        } else ensureEffectPreviewPlayer(player, world, chart, 0.0);
        return 1;
    }
    private static int playEffectPreview(net.minecraft.server.command.ServerCommandSource source, double requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || chart.bpm <= 0) return 0;
        double beat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), requestedBeat));
        double rate = playbackPitchRate();
        var stage = editorStageSession(player);
        if (stage != null) {
            stage.seekEditorStage(player, beat);
            stage.resumeEditorStage(player, stage.score.secondsAt(beat), rate);
            return 1;
        }
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || session.world != world || !chart.id.equals(session.chart.id)) {
            stopPlayback(source.getServer(), player, false);
            session = new ScrollJudgementSession(world, chart, player, true);
            SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), session);
        }
        session.start(session.score.secondsAt(beat), System.nanoTime(), rate, player);
        activateEffectPreviewPlayer(player, world, chart, beat);
        return 1;
    }
    private static int seekEffectPreview(net.minecraft.server.command.ServerCommandSource source, double requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        var stage = editorStageSession(player);
        if (stage != null && stage.world == player.getEntityWorld() && Double.isFinite(requestedBeat)) {
            // Commands can arrive in bursts after a slow server frame. Only publish
            // the last cursor position before this tick's visibility pass.
            stage.pendingEditorBeat=Math.clamp(requestedBeat,0,Math.max(0,stage.chart.totalBeats));
            return 1;
        }
        if (session == null || !session.effectPreview || !(player.getEntityWorld() instanceof ServerWorld world)
                || session.world != world) return 0;
        double beat = Math.max(0.0, Math.min(Math.max(0.0, session.chart.totalBeats), requestedBeat));
        session.seekToBeat(beat, player);
        ensureEffectPreviewPlayer(player, world, session.chart, beat);
        return 1;
    }
    private static int pauseEffectPreview(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        return pauseEffectPreview(player);
    }
    private static int resumeEffectPreview(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        return resumeEffectPreview(player);
    }
    public static int pauseEffectPreviewFromClient(MinecraftServer server, UUID playerId) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        return player == null ? 0 : pauseEffectPreview(player);
    }
    public static int resumeEffectPreviewFromClient(MinecraftServer server, UUID playerId) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        return player == null ? 0 : resumeEffectPreview(player);
    }
    private static int pauseEffectPreview(ServerPlayerEntity player) {
        var stage = editorStageSession(player);
        if (stage != null) { stage.lastStageSample=stage.runtime.pause(System.nanoTime()); return 1; }
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || session.world != player.getEntityWorld()) return 0;
        session.pause(System.nanoTime());
        return 1;
    }
    private static int resumeEffectPreview(ServerPlayerEntity player) {
        var stage = editorStageSession(player);
        if (stage != null) {
            stage.flushEditorSeek(player);
            return stage.resumeEditorStage(player,stage.runtime.currentSeconds(System.nanoTime()),playbackPitchRate())?1:0;
        }
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || session.world != player.getEntityWorld()) return 0;
        session.resume(System.nanoTime());
        return 1;
    }
    private static int resumeEffectPreviewAt(ServerPlayerEntity player, double seconds, double rate) {
        var stage = editorStageSession(player);
        if (stage != null && stage.world == player.getEntityWorld() && Double.isFinite(seconds) && Double.isFinite(rate) && rate >= .01 && rate <= 10) {
            return stage.resumeEditorStage(player, seconds, rate) ? 1 : 0;
        }
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || session.world != player.getEntityWorld()
                || !Double.isFinite(seconds) || !Double.isFinite(rate)) return 0;
        double target = Math.min(seconds, session.endSeconds);
        if (!session.runtime.resumeAt(target, System.nanoTime(), rate)) return 0;
        session.currentBeat = session.score.beatAt(target);
        activateEffectPreviewPlayer(player, session.world, session.chart, session.currentBeat);
        return 1;
    }
    private static int closeEffectPreview(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        var session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if ((session == null || !session.effectPreview) && editorStageSession(player) == null) return 0;
        stopPlayback(source.getServer(), player, false);
        return 1;
    }
    private static void ensureEffectPreviewPlayer(ServerPlayerEntity player, ServerWorld world, ChartManifest chart, double beat) {
        UUID playerId = player.getUuid();
        EffectPreviewPlayerState state = EFFECT_PREVIEW_PLAYERS.get(playerId);
        if (state == null || state.world != world) {
            state = new EffectPreviewPlayerState(world, player);
            EFFECT_PREVIEW_PLAYERS.put(playerId, state);
        }
        if (!state.anchorEnabled) return;
        double targetX = laneWallRightX(chart) + 0.5;
        double targetY = 72.0;
        double targetZ = PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        var chunk = new ChunkPos(BlockPos.ofFloored(targetX, targetY, targetZ));
        if (hasTrackPreview(player)) {
            long tick = world.getServer().getTicks();
            if (!chunk.equals(state.ticketCenter) || tick - state.ticketTick >= 40) {
                state.ticketCenter = chunk;
                state.ticketTick = tick;
                for (int dz = -2; dz <= 2; dz++) {
                    world.getChunkManager().addTicket(TRACK_PREVIEW_TICKET, new ChunkPos(chunk.x, chunk.z + dz), 0);
                }
            }
            if (world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null) return;
        } else ensurePlaybackChunkLoaded(world, chunk);
        if (state.matchesPreviewPosition(player, targetX, targetY, targetZ)) return;
        if (player.getGameMode() != GameMode.SPECTATOR) player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, targetX, targetY, targetZ, Set.of(), -90.0f, 90.0f, false);
        state.lastPreviewX = targetX;
        state.lastPreviewY = targetY;
        state.lastPreviewZ = targetZ;
    }
    private static void activateEffectPreviewPlayer(ServerPlayerEntity player, ServerWorld world, ChartManifest chart, double beat) {
        UUID playerId = player.getUuid();
        EffectPreviewPlayerState state = EFFECT_PREVIEW_PLAYERS.get(playerId);
        if (state == null || state.world != world) {
            state = new EffectPreviewPlayerState(world, player);
            EFFECT_PREVIEW_PLAYERS.put(playerId, state);
        }
        state.anchorEnabled = true;
        ensureEffectPreviewPlayer(player, world, chart, beat);
    }
    private static void restoreEffectPreviewPlayer(ServerPlayerEntity player) {
        EffectPreviewPlayerState state = EFFECT_PREVIEW_PLAYERS.remove(player.getUuid());
        if (state == null) return;
        if (hasTrackPreview(player) && Double.isNaN(state.lastPreviewX)) return;
        if (!(player.getEntityWorld() instanceof ServerWorld world) || world != state.world) {
            if (editorStageSession(player) == null) player.teleport(state.world, state.returnX, state.returnY, state.returnZ, Set.of(), state.returnYaw, state.returnPitch, false);
            player.changeGameMode(state.returnMode);
            return;
        }
        player.teleport(world, state.returnX, state.returnY, state.returnZ, Set.of(), state.returnYaw, state.returnPitch, false);
        player.changeGameMode(state.returnMode);
    }
    public static void ensureEffectPreviewDisplayRange(DisplayEntity display) {
        if (display == null || !display.getCommandTags().stream().anyMatch(RhythmcMaker::isEffectPreviewDisplay)) return;
        float viewRange = display.getCommandTags().stream().anyMatch(tag -> tag.startsWith("rhythmc_effect:"))
                ? 128.0f : EFFECT_PREVIEW_DISPLAY_VIEW_RANGE;
        if (display.getViewRange() != viewRange) display.setViewRange(viewRange);
    }
    // Extended distances need up to two more rows in front of the stage.
    private static final Map<Integer, List<ChunkPos>> PLAYBACK_CHUNK_AREAS = new java.util.HashMap<>();
    private static List<ChunkPos> playbackChunks(ServerWorld world) {
        int distance = PlaybackScore.clampDistance(config.noteAppearDistance);
        for (var session : PLAYBACK_SESSIONS.values())
            if (session.world == world) distance = Math.max(distance, session.score.appearDistance());
        int zMin = Math.min(Math.floorDiv(PLAYBACK_PLATFORM_Z, 16) - PLAYBACK_CHUNK_LOAD_RADIUS,
                Math.floorDiv((int)Math.floor(TEXT_DISPLAY_CENTER_Z - distance), 16));
        return PLAYBACK_CHUNK_AREAS.computeIfAbsent(zMin, first -> {
            int x = Math.floorDiv(PLAYBACK_PLATFORM_X, 16);
            int z = Math.floorDiv(PLAYBACK_PLATFORM_Z, 16);
            var area = new java.util.ArrayList<ChunkPos>();
            for (int cx = x - PLAYBACK_CHUNK_LOAD_RADIUS; cx <= x + PLAYBACK_CHUNK_LOAD_RADIUS; cx++)
                for (int cz = first; cz <= z + PLAYBACK_CHUNK_LOAD_RADIUS; cz++) area.add(new ChunkPos(cx, cz));
            return List.copyOf(area);
        });
    }
    private static void ensurePlaybackChunksLoaded(ServerWorld world) {
        for (var pos : playbackChunks(world)) ensurePlaybackChunkLoaded(world, pos);
    }
    private static void maintainPlaybackChunkTickets(MinecraftServer server) {
        Set<UUID> chartDimensionPlayers = new java.util.HashSet<>();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) continue;
            chartDimensionPlayers.add(player.getUuid());
            acquirePlaybackChunkTickets(player.getUuid(), world);
            ensurePlaybackChunksLoaded(world);
        }
        STAGE_RESERVES.entrySet().removeIf(entry -> {
            var player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player != null && player.getEntityWorld() == entry.getValue().world) return false;
            entry.getValue().pool.close(); return true;
        });
        for (UUID playerId : Set.copyOf(PLAYBACK_CHUNK_TICKETS_BY_PLAYER.keySet())) {
            if (!chartDimensionPlayers.contains(playerId)) releasePlaybackChunkTickets(server, playerId);
        }
    }
    private static void acquirePlaybackChunkTickets(UUID playerId, ServerWorld world) {
        var area = playbackChunks(world);
        var current = PLAYBACK_CHUNK_TICKETS_BY_PLAYER.get(playerId);
        if (current != null && current.size() == area.size()
                && current.iterator().next().worldKey().equals(world.getRegistryKey())) return;
        releasePlaybackChunkTickets(world.getServer(), playerId);
        Set<PlaybackChunkTicketKey> tickets = new java.util.HashSet<>();
        for (var pos : area) {
            var key = new PlaybackChunkTicketKey(world.getRegistryKey(), pos.toLong());
            tickets.add(key);
            int references = PLAYBACK_CHUNK_TICKET_REFERENCES.merge(key, 1, Integer::sum);
            if (references == 1) world.getChunkManager().addTicket(ChunkTicketType.PLAYER_LOADING, pos, 0);
        }
        PLAYBACK_CHUNK_TICKETS_BY_PLAYER.put(playerId, tickets);
    }
    private static void releasePlaybackChunkTickets(MinecraftServer server, UUID playerId) {
        Set<PlaybackChunkTicketKey> tickets = PLAYBACK_CHUNK_TICKETS_BY_PLAYER.remove(playerId);
        if (tickets == null) return;
        for (PlaybackChunkTicketKey key : tickets) {
            int references = PLAYBACK_CHUNK_TICKET_REFERENCES.getOrDefault(key, 0);
            if (references <= 1) {
                PLAYBACK_CHUNK_TICKET_REFERENCES.remove(key);
                ServerWorld world = server.getWorld(key.worldKey());
                if (world != null) world.getChunkManager().removeTicket(ChunkTicketType.PLAYER_LOADING,
                        new ChunkPos(key.packedChunkPos()), 0);
            } else {
                PLAYBACK_CHUNK_TICKET_REFERENCES.put(key, references - 1);
            }
        }
    }
    private static void ensurePlaybackChunkLoaded(ServerWorld world, ChunkPos chunkPos) {
        BlockPos probe = new BlockPos(chunkPos.getStartX(), PLAYBACK_PLATFORM_Y, chunkPos.getStartZ());
        if (world.isChunkLoaded(probe)) return;
        world.getChunk(chunkPos.x, chunkPos.z);
    }
    private static void cleanupPlaybackDisplayEntities(ServerWorld world, UUID playerId, String chartId) {
        String playerTag = "rhythmc_preview:" + playerId;
        String effectTag = "rhythmc_effect:" + playerId + ":" + chartId;
        String legacyEffectTag = "rhythmc_effect:" + chartId;
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY, entity -> entity.getCommandTags().contains(playerTag))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
        for (DisplayEntity.TextDisplayEntity display : world.getEntitiesByType(EntityType.TEXT_DISPLAY,
                entity -> entity.getCommandTags().contains(effectTag) || entity.getCommandTags().contains(legacyEffectTag))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }
    private static boolean isEffectPreviewDisplay(String tag) {
        return tag.equals("rhythmc_preview")
                || tag.startsWith("rhythmc_preview:")
                || tag.startsWith("rhythmc_note:")
                || tag.startsWith("rhythmc_effect:");
    }
    private static void processPlaybackSessions(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            PlaybackSession session = PLAYBACK_SESSIONS.get(player.getUuid());
            if (session == null) continue;
            if (player.getEntityWorld() != session.world) {
                stopPlayback(server, player, false);
                continue;
            }
            try {
            session.flushEditorSeek(player);
            long nowNanos = System.nanoTime();
            if(session.trial!=null){
                var link=session.trial;
                if(link.closed || CHART_IMPORT_FAILURES.containsKey(link.chart)){
                    link.error="测试已停止或场景加载失败";
                    stopPlayback(server,player,true);continue;
                }
                link.center=session.judgeCenter;
                if(!link.ready){
                    if(isChartImporting(link.chart))continue;
                    link.ready=true;
                }
                if(!link.playing && session.trialPrimed)continue;
                session.runtime.rebase(link.seconds,nowNanos);
                session.trialPrimed=true;
            }
            if (!session.runtime.hasStarted(nowNanos)) continue;
            if(session.trial==null&&session.runtime.isRunning()){
                var sample=cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion.sample(player.getUuid(),session.chart.id);
                if(sample!=null){
                    if(session.window==sample.region()&&session.pass!=sample.cycle()){
                        session.loopReset=true;
                        try{
                            double edge=sample.region().from();
                            session.rebuildAtSongTime(player,Math.nextDown(edge));
                            session.runtime.resetEvents(edge);
                        }finally{session.loopReset=false;}
                    }
                    session.window=sample.region();session.pass=sample.cycle();
                    session.runtime.rebase(sample.seconds(),nowNanos);
                }else session.window=null;
            }
            // Scrubbing a frozen stage samples visuals, without consuming or sounding due notes.
            boolean frozenPreview = session.editorReturnPreview != null && !session.runtime.isRunning();
            var runtimeStep = frozenPreview ? null : session.runtime.advance(
                    nowNanos, PLAYBACK_MAX_EFFECTS_PER_TICK, PLAYBACK_MAX_NOTE_EVENTS_PER_TICK);
            double songTime = frozenPreview ? session.lastStageSample : runtimeStep.sourceSeconds();
            double displaySongTime = frozenPreview ? songTime : runtimeStep.displaySeconds();
            boolean updateDisplayPositions = session.shouldUpdateDisplayPositions(server.getTicks());
            session.playedTapSoundThisTick = false;
            session.playedLookSoundThisTick = false;
            session.currentPlaybackBeat = session.score.beatAt(songTime);
            if (session.editorReturnPreview != null) {
                session.syncEditorOrigin(player);
                session.lastStageSample = songTime;
                session.expireStagePotions(player,songTime);
            }
            session.emitWeatherParticles(player);
            if (session.formal && !frozenPreview) {
                PlaybackFrameScheduler.Frame frame = runtimeStep.frame();
                for (int effectIndex : frame.effectIndexes()) {
                    playTrackEffectSafely(session, player, session.effects.get(effectIndex), songTime, effectIndex);
                }
                for (int noteIndex : frame.noteIndexes()) {
                    ChartManifest.Note note = session.notes.get(noteIndex);
                    if (session.trial==null && session.hitNotes.add(note.id) && !session.isGroupedHoldNote(note)) {
                        playHitSound(session, player, note);
                    }
                }
            }
            if(session.editorReturnPreview!=null)session.syncStageMask(songTime);
            session.updateTimeEffect(player, session.currentPlaybackBeat);
            if (session.formal) {
                try {
                    session.updateTextDisplays(songTime, displaySongTime, updateDisplayPositions);
                } catch (RuntimeException exception) {
                        LOGGER.error(
                                "Failed to update formal-playback text displays; clearing affected"
                                    + " displays",
                                exception);
                    session.clearTextDisplays();
                }
            } else {
                session.updateTextDisplays(songTime, displaySongTime, updateDisplayPositions);
            }
            if (session.formal) {
                // Match the target pose to the interpolation horizon. A frozen preview has no lead.
                displaySongTime = frozenPreview ? songTime : session.runtime.displaySeconds(nowNanos, session.noteHorizon());
                session.frameBeat = session.score.beatAt(displaySongTime);
                var path = TrackGuides.requestedPath(session.ownerId);
                if(path!=null)path.samplePath(session.notes,session.score,session.judgeCenter,session.currentPlaybackBeat,config.pathBeats);
                var guides = TrackGuides.requested(session.ownerId);
                if (guides != null) {
                    double nextBeat = session.runtime.isRunning()
                            ? session.score.beatAt(session.runtime.currentSeconds(nowNanos + 50_000_000L))
                            : session.currentPlaybackBeat;
                    guides.sample(session.chart, session.score, session.judgeCenter,
                            session.trackOnly ? session.playbackTrackId : -1, session.currentPlaybackBeat, nextBeat, nowNanos);
                }
                session.frameTracks.clear();
                session.sourceTrackPositions.clear(); session.visualTrackPositions.clear();
                session.advanceHoldPlayback(session.currentPlaybackBeat, player);
                double lastBeat = session.approach.lastBeat(session.score, session.currentPlaybackBeat, session.editorReturnPreview != null);
                session.updateHoldDisplays(player, songTime, displaySongTime, updateDisplayPositions, lastBeat);
                for (var iterator = session.displays.entrySet().iterator(); iterator.hasNext();) {
                    var entry = iterator.next();
                    ChartManifest.Note note = session.notesById.get(entry.getKey());
                    DisplayEntity.BlockDisplayEntity display = entry.getValue();
                    if (note == null) { display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED); iterator.remove(); continue; }
                    if (session.shouldHide(note)) { session.recycle(display); iterator.remove(); continue; }
                    double relativeDistance = session.relativeDistance(note, false);
                    if (!session.visible(note, songTime, relativeDistance)) {
                        session.recycle(display); iterator.remove(); continue;
                    }
                    if (updateDisplayPositions) {
                        session.applyNotePose(display, note, displaySongTime, session.relativeDistance(note, true), false);
                    }
                }
                session.restoreVisibleNotes(songTime, lastBeat);
                session.lastVisibilityBeat = session.currentPlaybackBeat;
            }
            int visible=session.displays.size();
            if(!session.holdDisplays.isEmpty())for(var list:session.holdDisplays.values())visible+=list.size();
            session.profile.sample(session.currentPlaybackBeat,songTime,nowNanos,session.runtime.isRunning(),visible,
                    session.textDisplays.size(),session.notePool.size()+session.textDisplayPool.size(),session.diagnostics);
            if (session.trial==null && songTime >= session.endSeconds) {
                if (session.editorReturnPreview == null) stopPlayback(server, player, session.formal);
                else if (session.runtime.isRunning()) session.runtime.seekPaused(session.endSeconds);
            }
                    } catch (RuntimeException exception) {
                LOGGER.error("Playback session failed for {}", player.getUuid(), exception);
                stopPlayback(server, player, session.formal);
            }
        }
    }
    private static void processScrollJudgementSessions(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
            if (session == null) continue;
            if (player.getEntityWorld() != session.world) {
                stopPlayback(server, player, false);
                continue;
            }
            if (session.effectPreview) {
                // Keep the real entity on the judgment line so vanilla chunk tracking follows it.
                // Rendering still uses the independent virtual Camera state on the client.
                ensureEffectPreviewPlayer(player, session.world, session.chart, session.currentBeat);
            }
            long nowNanos = System.nanoTime();
            if (!session.runtime.isRunning() || !session.runtime.hasStarted(nowNanos)) continue;
            var sample=cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion.sample(player.getUuid(),session.chart.id);
            if(sample!=null){
                if(session.window==sample.region()&&session.pass!=sample.cycle())session.runtime.resetEvents(sample.region().from());
                session.window=sample.region();session.pass=sample.cycle();
                session.runtime.rebase(sample.seconds(),nowNanos);
            }else session.window=null;
            var runtimeStep = session.runtime.advance(
                    nowNanos, PLAYBACK_MAX_PRELOADS_PER_TICK, PLAYBACK_MAX_PRELOADS_PER_TICK);
            double songTime = runtimeStep.sourceSeconds();
            session.currentBeat = session.score.beatAt(songTime);
            if (session.effectPreview) ensureEffectPreviewPlayer(player, session.world, session.chart, session.currentBeat);
            session.playedTapSoundThisTick = false;
            session.playedLookSoundThisTick = false;
            int processed = 0;
            PlaybackFrameScheduler.Frame frame = runtimeStep.frame();
            for (int noteIndex : frame.noteIndexes()) {
                if (processed++ >= PLAYBACK_MAX_PRELOADS_PER_TICK) break;
                ChartManifest.Note note = session.notes.get(noteIndex);
                Boolean holdStart = session.holdBoundaries.get(note);
                if (holdStart != null) playHoldBoundarySound(session.world, player, holdStart);
                else playHitSound(session, player, note);
            }
            if (songTime >= session.endSeconds) {
                if (session.effectPreview) {
                    // A finished editor preview remains open. Keep the stopped session and
                    // the player anchor at the final judgment-line position until close.
                    session.currentBeat = session.score.beatAt(session.endSeconds);
                    ensureEffectPreviewPlayer(player, session.world, session.chart, session.currentBeat);
                    session.runtime.seekPaused(session.endSeconds);
                } else {
                    stopPlayback(server, player, false);
                }
            }
        }
    }
    private static double playbackPitchRate() {
        return config.playbackPitchPercent / 100.0;
    }
    private static void playHitSound(PlaybackSession session, ServerPlayerEntity player, ChartManifest.Note note) {
        if (note.type == 3) return;
        net.minecraft.sound.SoundEvent sound;
        float pitch;
        if (note.type == 2) {
            if (session.playedLookSoundThisTick) return;
            session.playedLookSoundThisTick = true;
            sound = net.minecraft.sound.SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON;
            pitch = 1.0f;
        } else {
            if (session.playedTapSoundThisTick) return;
            session.playedTapSoundThisTick = true;
            // RhythMC 3.0 uses the configurable note-box sound for TAP and LOOK.
            for (var layer : Personalization.layers()) {
                session.world.playSound(null, player.getX(), player.getY(), player.getZ(), layer,
                        net.minecraft.sound.SoundCategory.PLAYERS,
                        (float)Math.clamp(config.noteJudgementVolumeMultiplier,0.1,5.0),Personalization.pitch());
            }
            return;
        }
        session.world.playSound(null, player.getX(), player.getY(), player.getZ(), sound,
            net.minecraft.sound.SoundCategory.PLAYERS, (float) Math.max(0.1, Math.min(5.0, config.noteJudgementVolumeMultiplier)), pitch);
    }
    private static void playHoldBoundarySound(ServerWorld world, ServerPlayerEntity player, boolean start) {
        var sound = start ? net.minecraft.sound.SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON
                : net.minecraft.sound.SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_OFF;
        world.playSound(null, player.getX(), player.getY(), player.getZ(), sound,
                net.minecraft.sound.SoundCategory.PLAYERS,
                (float) Math.max(0.1, Math.min(5.0, config.noteJudgementVolumeMultiplier)), 1.0f);
    }
    private static void playHitSound(ScrollJudgementSession session, ServerPlayerEntity player, ChartManifest.Note note) {
        if (note.type == 3) return;
        net.minecraft.sound.SoundEvent sound;
        float pitch;
        if (note.type == 2) {
            if (session.playedLookSoundThisTick) return;
            session.playedLookSoundThisTick = true;
            sound = net.minecraft.sound.SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON;
            pitch = 1.0f;
        } else {
            if (session.playedTapSoundThisTick) return;
            session.playedTapSoundThisTick = true;
            for (var layer : Personalization.layers()) {
                session.world.playSound(null, player.getX(), player.getY(), player.getZ(), layer,
                        net.minecraft.sound.SoundCategory.PLAYERS,
                        (float)Math.clamp(config.noteJudgementVolumeMultiplier,0.1,5.0),Personalization.pitch());
            }
            return;
        }
        session.world.playSound(null, player.getX(), player.getY(), player.getZ(), sound,
            net.minecraft.sound.SoundCategory.PLAYERS, (float) Math.max(0.1, Math.min(5.0, config.noteJudgementVolumeMultiplier)), pitch);
    }
    private static void playTrackEffect(PlaybackSession session, ServerPlayerEntity player, JsonObject effect, double songTime, int effectIndex) {
        if (effect == null) return;
        String type = effectType(effect);
        String text = effectString(effect, "text", effectString(effect, "content", ""));
        int color = effectColor(effect);
        float scale = effectFloat(effect, "scale", 1.8f);
        int count = Math.max(1, Math.min(64, effectInt(effect, "count", 12)));
        double x = effectDouble(effect, "x", PLAYBACK_PLATFORM_X + 0.5);
        double y = effectDouble(effect, "y", PLAYBACK_PLATFORM_Y + 1.5);
        double z = effectDouble(effect, "z", PLAYBACK_PLATFORM_Z + 0.5);
        switch (type) {
            case "GLOW_COLOR" -> session.applyGlowColor(effect);
            case "JUDGE_FRAME_COLOR" -> session.applyJudgeFrameColor(effect);
            case "HIDE_NOTES" -> {
                session.updateHiddenNotes(effect);
                session.applyVisualState();
            }
            case "TITLE" -> session.applyTitleAt(player, effect, songTime);
            case "MESSAGE" -> sendMessageEffect(player, effect, text);
            case "TEXT_DISPLAY", "TEXT_DISPLAY_EFFECT", "TEXT_DISPLAY_SYNC_TRACK", "TEXT_DISPLAY_DESYNC_TRACK", "TEXT_DISPLAY_REMOVE", "HOLOGRAM", "REMOVE_HOLOGRAM" -> session.applyTextEffect(effect, false, session.effectSeconds(effect), songTime, TextDisplayBootstrap.id(effect, effectIndex));
            case "TIME" -> session.applyTime(player, effect);
            case "WEATHER" -> session.applyWeather(effect);
            case "EFFECT" -> session.applyPotionProxy(player, effect, songTime);
            case "CLEAR_EFFECT" -> session.clearPotionEffect(player, effect);
            case "ARENA", "CHANGE_ARENA" -> session.applyArena(effect);
            case "FIREWORK" -> session.launchFireworks(effect);
            default ->
                    LOGGER.warn(
                            "Ignoring unsupported RhythMC effect '{}' instead of substituting a"
                                + " particle placeholder",
                            type);
        }
    }
    private static void playTrackEffectSafely(PlaybackSession session, ServerPlayerEntity player, JsonObject effect, double songTime, int effectIndex) {
        try {
            playTrackEffect(session, player, effect, songTime, effectIndex);
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to apply formal-playback effect: type={}, beat={}",
                    effectType(effect), effectDouble(effect, "beat", -1.0), exception);
        }
    }

    private static void sendMessageEffect(ServerPlayerEntity player, JsonObject effect, String fallbackText) {
        JsonElement contents = effectValue(effect, "contents");
        if (contents != null && contents.isJsonArray()) {
            for (JsonElement value : contents.getAsJsonArray()) {
                if (value.isJsonPrimitive()) {
                    String message = value.getAsString();
                    if (!message.isBlank()) player.sendMessage(EffectTextFormatter.getInstance().text(message, 0xFFFFFF), false);
                }
            }
            return;
        }
        if (!fallbackText.isBlank()) player.sendMessage(EffectTextFormatter.getInstance().text(fallbackText, 0xFFFFFF), false);
    }

    private static String effectType(JsonObject effect) {
        return effectString(effect, "effectType", effectString(effect, "eventType", effectString(effect, "type", "PARTICLE"))).trim().toUpperCase(java.util.Locale.ROOT);
    }
    private static String effectString(JsonObject effect, String key, String fallback) {
        return EffectPayload.string(effect, key, fallback);
    }
        private static double effectDouble(JsonObject effect, String key, double fallback) {
            return EffectPayload.doubleValue(effect, key, fallback);
        }
    private static long effectLong(JsonObject effect, String key, long fallback) {
        JsonElement value = effectValue(effect, key);
        if (value == null || value.isJsonNull()) return fallback;
        try { return value.getAsLong(); } catch (RuntimeException ignored) { return fallback; }
    }
    private static int parseEffectColor(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank()) return 0xB77BFF;
        return switch (normalized.toUpperCase(java.util.Locale.ROOT)) {
            case "RED" -> 0xFF0000; case "GREEN" -> 0x00FF00; case "BLUE" -> 0x0000FF; case "YELLOW" -> 0xFFFF00;
            case "WHITE" -> 0xFFFFFF; case "BLACK" -> 0x000000; case "PURPLE" -> 0x800080; case "CYAN" -> 0x00FFFF;
            case "ORANGE" -> 0xFFA500;
            default -> parseColorNumber(normalized, 0xB77BFF);
        };
    }
    private static int effectColor(JsonObject effect) {
        com.google.gson.JsonElement raw = EffectPayload.value(effect, "color");
        if (raw == null) return 0xB77BFF;
        if (raw.isJsonArray()) return colorArray(raw.getAsJsonArray(), 0xB77BFF, false);
        if (!raw.isJsonPrimitive()) return 0xB77BFF;
        try {
            if (raw.getAsJsonPrimitive().isNumber()) return raw.getAsInt();
            String value = raw.getAsString().trim();
            if (value.isBlank()) return 0xB77BFF;
            return switch (value.toUpperCase(java.util.Locale.ROOT)) {
                case "RED" -> 0xFF0000;
                case "GREEN" -> 0x00FF00;
                case "BLUE" -> 0x0000FF;
                case "YELLOW" -> 0xFFFF00;
                case "WHITE" -> 0xFFFFFF;
                case "BLACK" -> 0x000000;
                case "PURPLE" -> 0x800080;
                case "CYAN" -> 0x00FFFF;
                case "ORANGE" -> 0xFFA500;
                case "DARK_RED" -> 0xAA0000;
                case "DARK_GREEN" -> 0x00AA00;
                case "DARK_BLUE" -> 0x0000AA;
                case "DARK_AQUA" -> 0x00AAAA;
                case "DARK_PURPLE" -> 0xAA00AA;
                case "GOLD" -> 0xFFAA00;
                case "GRAY" -> 0xAAAAAA;
                case "DARK_GRAY" -> 0x555555;
                case "LIGHT_PURPLE" -> 0xFF55FF;
                case "AQUA" -> 0x55FFFF;
                default -> parseColorNumber(value, 0xB77BFF);
            };
        } catch (RuntimeException ignored) {
            return 0xB77BFF;
        }
    }
    private static int textDisplayColor(JsonObject effect) {
        return EffectPayload.value(effect, "color") == null ? 0xFFFFFF : effectColor(effect);
    }
    private static int parseColorNumber(String value, int fallback) {
        try { return Integer.decode(value) & 0xFFFFFF; } catch (RuntimeException ignored) { return fallback; }
    }
    private static int colorArray(com.google.gson.JsonArray array, int fallback, boolean withAlpha) {
        if (array == null || array.size() < 3) return fallback;
        try {
            int red = Math.max(0, Math.min(255, array.get(0).getAsInt()));
            int green = Math.max(0, Math.min(255, array.get(1).getAsInt()));
            int blue = Math.max(0, Math.min(255, array.get(2).getAsInt()));
            int alpha = array.size() > 3 ? Math.max(0, Math.min(255, array.get(3).getAsInt())) : 255;
            return withAlpha ? alpha << 24 | red << 16 | green << 8 | blue : red << 16 | green << 8 | blue;
        } catch (RuntimeException ignored) { return fallback; }
    }
    private static double[] effectVector(JsonObject effect, String key, double[] fallback) {
        return EffectPayload.vector(effect, key, fallback);
    }
    private static int effectInt(JsonObject effect, String key, int fallback) {
        return EffectPayload.integer(effect, key, fallback);
    }
    private static float effectFloat(JsonObject effect, String key, float fallback) {
        return EffectPayload.floatValue(effect, key, fallback);
    }
    private static boolean effectBoolean(JsonObject effect, String key, boolean fallback) {
        return EffectPayload.booleanValue(effect, key, fallback);
    }
    private static JsonObject effectProperties(JsonObject effect) {
        JsonObject properties = EffectPayload.properties(effect);
        return properties == null ? new JsonObject() : properties;
    }
    private static JsonElement effectValue(JsonObject effect, String key) {
        return EffectPayload.value(effect, key);
    }
    private static double[] relativeTextDisplayPosition(JsonObject effect, String key) {
        return effectVector(effect, key, new double[]{effectDouble(effect, "x", 0.0), effectDouble(effect, "y", 1.5), effectDouble(effect, "z", 0.0)});
    }
    private static void setTextDisplayTransform(SceneManifest.Point center, PlaybackTextDisplayEntity display, double[] position, double[] rotation, double[] scale) {
        display.pose(center,position[0],position[1],position[2],rotation[0],rotation[1],rotation[2],scale[0],scale[1],scale[2]);
    }
    private static void setTextDisplayShadow(DisplayEntity.TextDisplayEntity display, boolean shadowed) {
        byte flags = display.getDisplayFlags();
        display.setDisplayFlags(shadowed ? (byte) (flags | 1) : (byte) (flags & ~1));
    }
    private static byte textDisplayOpacity(JsonObject effect, String key, int fallback) {
        return (byte) Math.max(0, Math.min(255, effectInt(effect, key, fallback)));
    }
    private static int textDisplayBackground(JsonObject effect) {
        JsonElement background = effectValue(effect, "background");
        if (background != null && background.isJsonArray()) return colorArray(background.getAsJsonArray(), 0x40000000, true);
        if (background != null && background.isJsonPrimitive()) {
            try { return background.getAsInt(); } catch (RuntimeException ignored) { }
        }
        JsonElement color = effectValue(effect, "color");
        if (color != null && color.isJsonArray() && color.getAsJsonArray().size() >= 3) {
            int red = Math.max(0, Math.min(255, color.getAsJsonArray().get(0).getAsInt()));
            int green = Math.max(0, Math.min(255, color.getAsJsonArray().get(1).getAsInt()));
            int blue = Math.max(0, Math.min(255, color.getAsJsonArray().get(2).getAsInt()));
            int alpha = color.getAsJsonArray().size() > 3 ? Math.max(0, Math.min(255, color.getAsJsonArray().get(3).getAsInt())) : 255;
            return alpha << 24 | red << 16 | green << 8 | blue;
        }
        return 0;
    }
    private static Text coloredText(String value, int fallbackColor) {
        return EffectTextFormatter.getInstance().text(value, fallbackColor);
    }
    private static net.minecraft.util.Identifier potionIdentifier(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (normalized.contains(":")) {
            String namespace = normalized.substring(0, normalized.indexOf(':'));
            String path = normalized.substring(normalized.indexOf(':') + 1);
            normalized = path;
            if (namespace.equals("minecraft")) return net.minecraft.util.Identifier.of(namespace, normalized);
        }
        String numeric = cn.qingtianxiaoyu.rhythmcmaker.common.effect.parameter.PotionIds.path(normalized);
        return net.minecraft.util.Identifier.of("minecraft", switch (numeric) {
            case "jump", "jumpboost", "jump_boost" -> "jump_boost";
            case "slow", "slowness" -> "slowness";
            case "nightvision", "night_vision" -> "night_vision";
            case "invis", "invisible", "invisibility" -> "invisibility";
            case "blind" -> "blindness"; case "dark" -> "darkness"; case "levitate" -> "levitation";
            case "regen" -> "regeneration"; default -> numeric;
        });
    }
    private static int potionDurationTicks(JsonObject effect, double playbackRate) {
        int durationTicks = effectInt(effect, "durationTicks", Integer.MIN_VALUE);
        if (durationTicks != Integer.MIN_VALUE) {
            return scaledPotionDurationTicks(durationTicks, playbackRate);
        }
        JsonElement durationMillis = effectValue(effect, "durationMillis");
        if (durationMillis != null) {
            return scaledPotionDurationTicks(millisecondsToPotionTicks(durationMillis.getAsDouble()), playbackRate);
        }
        JsonElement duration = effectValue(effect, "duration");
        if (duration != null) {
            return scaledPotionDurationTicks(millisecondsToPotionTicks(duration.getAsDouble()), playbackRate);
        }
        return scaledPotionDurationTicks(100, playbackRate);
    }
    private static int millisecondsToPotionTicks(double durationMillis) {
        double ticks = Math.ceil(Math.max(0.0, durationMillis) / 50.0);
        return (int) Math.min(Integer.MAX_VALUE, ticks);
    }
    private static int scaledPotionDurationTicks(int durationTicks, double playbackRate) {
        long scaled = (long) Math.ceil(Math.max(1L, durationTicks) / playbackRate);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, scaled));
    }
    private static void broadcastWorldTime(ServerWorld world, long timeOfDay, boolean advanceTime) {
        var packet = new net.minecraft.network.packet.s2c.play.WorldTimeUpdateS2CPacket(world.getTime(), timeOfDay, advanceTime);
        for (ServerPlayerEntity player : world.getPlayers()) player.networkHandler.sendPacket(packet);
    }
    private static void setWorldWeather(ServerWorld world, int clearDuration, int weatherDuration, boolean raining, boolean thunder) {
        world.setWeather(clearDuration, weatherDuration, raining, thunder);
        for (ServerPlayerEntity player : world.getPlayers()) {
            player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket(
                    raining ? net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket.RAIN_STARTED
                            : net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket.RAIN_STOPPED, 0.0F));
            player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket(
                    net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket.RAIN_GRADIENT_CHANGED, raining ? 1.0F : 0.0F));
            player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket(
                    net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket.THUNDER_GRADIENT_CHANGED, thunder ? 1.0F : 0.0F));
        }
    }
    /** Local playtest requests are marshalled onto the integrated server thread. */
    public static boolean locatePlayTestNote(MinecraftServer server, UUID owner, String chartId, PlayTest.Hit hit) {
        if(!server.isOnThread())throw new IllegalStateException("server thread required");
        var player=server.getPlayerManager().getPlayer(owner);
        if(player==null || !server.isHost(player.getPlayerConfigEntry()) || !chartId.equals(ACTIVE_CHARTS.get(owner))
                || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || hasPlaybackSession(owner) || ACTIVE_SCENE_EDITORS.containsKey(owner) || trackSwitchBusy(player))return false;
        var chart=loadActiveChart(player,server);
        if(chart==null || activeNoteTrack(chart)!=hit.track())return false;
        for(var note:chart.notes)if(hit.matches(note)){
            double x=player.getX(), y=player.getY();
            double z=PlaybackCoordinates.editorWorldZAtBeat(chart,note.beat)+3.5;
            double dx=note.x+.5-x, dy=note.y+.5-player.getEyeY();
            float yaw=(float)Math.toDegrees(Math.atan2(-dx,-3.5));
            float pitch=(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,3.5)));
            return player.teleport(world,x,y,z,Set.of(),yaw,pitch,false);
        }
        return false;
    }

    public static void beginPlayTest(MinecraftServer server, UUID owner, PlayTest.Link link) {
        if (!server.isOnThread()) throw new IllegalStateException("server thread required");
        var player=server.getPlayerManager().getPlayer(owner);
        if(link.closed)return;
        if(player==null || !server.isHost(player.getPlayerConfigEntry()) || !link.chart.equals(ACTIVE_CHARTS.get(owner))
                || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || ACTIVE_SCENE_EDITORS.containsKey(owner) || isEditorOperationBusy(owner) || isEnteringChart(owner)
                || trackSwitchBusy(player) || hasPlaybackSession(owner) || isChartImporting(link.chart)
                || PLAYBACK_SESSIONS.values().stream().anyMatch(other->other.world==world)){
            link.error="当前编辑或播放任务尚未结束";return;
        }
        var chart=loadActiveChart(player,server);
        var state=CHART_CACHE_BY_ID.get(link.chart);
        if(chart==null || !chart.id.equals(link.chart) || state==null){
            link.error="无法读取当前谱面";return;
        }
        synchronized(state){
            if(state.dirty||state.saving){
                if(!state.saving)queueChartSave(server,state);
                state.saveCompletion.whenCompleteAsync((unused,failure)->{
                    if(failure!=null)link.error="无法保存当前谱面";
                    else beginPlayTest(server,owner,link);
                },server);
                return;
            }
        }
        try{
            acquirePlaybackChunkTickets(owner,world);
            ensurePlaybackChunksLoaded(world);
            var effects=player.getStatusEffects().stream().map(net.minecraft.entity.effect.StatusEffectInstance::new).toList();
            var session=new PlaybackSession(owner,world,player.getX(),player.getY(),player.getZ(),player.getYaw(),
                    player.getPitch(),chart,link.start,System.nanoTime(),"formal",link.setup.rate(),effects,link);
            PLAYBACK_SESSIONS.put(owner,session);
            session.savedSlot=player.getInventory().getSelectedSlot();
            session.wasFlying=player.getAbilities().flying;
            session.couldFly=player.getAbilities().allowFlying;
            player.getAbilities().flying=false;
            player.getAbilities().allowFlying=false;
            player.sendAbilitiesUpdate();
            installPlaybackHotbar(player);
            var inv=player.getInventory();
            for(int i=0;i<9;i++)inv.setStack(i,ItemStack.EMPTY);
            var retry=new ItemStack(Items.CLOCK);
            var exit=new ItemStack(Items.BARRIER);
            retry.set(DataComponentTypes.CUSTOM_NAME,Text.literal("重开").formatted(Formatting.GOLD));
            exit.set(DataComponentTypes.CUSTOM_NAME,Text.literal("退出").formatted(Formatting.RED));
            inv.setStack(4,retry);inv.setStack(8,exit);inv.setSelectedSlot(0);
            player.currentScreenHandler.sendContentUpdates();
            session.teleportToOpeningStage(player);
            session.rebuildPersistentEffectState(player,Math.nextDown(link.start));
            session.runtime.resetEventsAfterEffectState(Math.nextDown(link.start));
            if(link.setup.basic() && !openingSceneId(chart).isEmpty()){
                session.sceneChanged=true;
                queueStageTask(stageTask(server,chart,"",session.sessionId));
            }
        }catch(Exception failure){
            link.error="实机测试初始化失败";
            LOGGER.warn("Play test setup failed",failure);
            endPlayTest(server,owner,link);
        }
    }

    public static void endPlayTest(MinecraftServer server,UUID owner,PlayTest.Link link){
        if(!server.isOnThread())throw new IllegalStateException("server thread required");
        var session=PLAYBACK_SESSIONS.get(owner);
        var player=server.getPlayerManager().getPlayer(owner);
        if(session!=null && session.trial==link && player!=null)stopPlayback(server,player,true);
        link.closed=true;
    }

    private static void installPlaybackHotbar(ServerPlayerEntity player) {
        SAVED_PLAYBACK_HOTBARS.putIfAbsent(player.getUuid(), PlaybackHotbarLayout.snapshot(java.util.stream.IntStream.range(0, 9)
                .mapToObj(slot -> player.getInventory().getStack(slot).copy()).toList()));
        for (int slot = 0; slot < 9; slot++) player.getInventory().setStack(slot, ItemStack.EMPTY);
        player.getInventory().setStack(PlaybackHotbarLayout.PAUSE_SLOT, menuStack(PLAYBACK_PAUSE_ITEM));
        player.getInventory().setStack(PlaybackHotbarLayout.FORWARD_SLOT, menuStack(PLAYBACK_FORWARD_ITEM));
        player.getInventory().setStack(PlaybackHotbarLayout.REWIND_SLOT, menuStack(PLAYBACK_REWIND_ITEM));
        player.getInventory().setStack(PlaybackHotbarLayout.PLAY_SLOT, menuStack(PLAY_ITEM));
        player.currentScreenHandler.sendContentUpdates();
    }

    private static void restorePlaybackHotbar(ServerPlayerEntity player) {
        java.util.List<ItemStack> saved = SAVED_PLAYBACK_HOTBARS.remove(player.getUuid());
        if (saved == null) return;
        for (int slot = 0; slot < Math.min(9, saved.size()); slot++) player.getInventory().setStack(slot, saved.get(slot));
        player.currentScreenHandler.sendContentUpdates();
    }

    private static void sendPlaybackHud(ServerPlayerEntity player, boolean paused) {
        sendEditorFeedback(player, Text.literal(paused ? "播放：暂停" : "播放：回播放"));
    }

    private static int togglePlaybackPause(net.minecraft.server.command.ServerCommandSource source)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        PlaybackSession formal = PLAYBACK_SESSIONS.get(player.getUuid());
        cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime runtime = formal == null ? null : formal.runtime;
        ScrollJudgementSession scroll = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (runtime == null && scroll != null && !scroll.effectPreview) runtime = scroll.runtime;
        if (runtime == null) return 0;
        if (runtime.isRunning()) {
            runtime.pause(System.nanoTime());
            sendPlaybackHud(player, true);
        } else if (runtime.isPaused()) {
            runtime.resume(System.nanoTime());
            sendPlaybackHud(player, false);
        } else return 0;
        return 1;
    }

    private static int seekPlaybackByBeat(net.minecraft.server.command.ServerCommandSource source, double delta)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Double.isFinite(delta) || Math.abs(delta) != 1.0) return 0;
        ServerPlayerEntity player = source.getPlayerOrThrow();
        PlaybackSession formal = PLAYBACK_SESSIONS.get(player.getUuid());
        if (formal != null) {
            boolean paused = formal.runtime.isPaused();
            long now = System.nanoTime();
            double targetBeat = Math.clamp(formal.score.beatAt(formal.runtime.currentSeconds(now)) + delta,
                    0.0, formal.score.beatAt(formal.endSeconds));
            double target = formal.score.secondsAt(targetBeat);
            if (paused) formal.runtime.seekPaused(target); else formal.runtime.rebase(target, now);
            formal.rebuildAtSongTime(player, target);
            sendPlaybackHud(player, paused);
            return 1;
        }
        ScrollJudgementSession scroll = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (scroll == null || scroll.effectPreview) return 0;
        boolean paused = scroll.runtime.isPaused();
        scroll.seekByBeat(delta);
        sendPlaybackHud(player, paused);
        return 1;
    }
    private static void stopPlayback(MinecraftServer server, ServerPlayerEntity player, boolean returnPlayer) {
        restorePlaybackHotbar(player);
        restoreEffectPreviewPlayer(player);
        ScrollJudgementSession scrollSession = SCROLL_JUDGEMENT_SESSIONS.remove(player.getUuid());
        if (scrollSession != null) {
            cleanupPlaybackDisplayEntities(scrollSession.world, player.getUuid(), scrollSession.chart.id);
            return;
        }
        PlaybackSession session = PLAYBACK_SESSIONS.remove(player.getUuid());
        TrackGuides.close(player.getUuid());
        if (session == null) return;
        if(session.trial!=null){
            session.trial.closed=true;
            player.getInventory().setSelectedSlot(session.savedSlot);
            player.getAbilities().allowFlying=session.couldFly;
            player.getAbilities().flying=session.wasFlying;
            player.sendAbilitiesUpdate();
        }
        session.cancelHoldPlayback();
        cancelPlaybackSceneImports(session);
        try {
            if(session.editorReturnPreview!=null)stageTitle=null;
            session.clearEditorFireworks();
            session.resetClientTime(player);
            session.resetWorldTime(player);
            session.resetWorldWeather();
            session.clearGlowTeam();
            for (var display : session.displays.values()) session.recycle(display);
            session.clearHoldDisplays();
            if (session.borrowedReserve) session.notePool.trim(); else session.notePool.close();
            cleanupPlaybackDisplayEntities(session.world, player.getUuid(), session.chart.id);
            session.clearTextDisplays();
            session.displays.clear();
            session.clearHiddenNoteFilter();
            String tag = "rhythmc_preview:" + player.getUuid();
            for (DisplayEntity.BlockDisplayEntity display : session.world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                    entity -> entity.getCommandTags().contains(tag))) {
                display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            }
        } catch (RuntimeException exception) {
            LOGGER.error("Failed to clean playback displays for {}", player.getUuid(), exception);
        } finally {
            if (session.formal) {
                session.resetChartPotionEffects(player);
                player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.ClearTitleS2CPacket(true));
            }
            if (session.formal && session.sceneChanged) {
                restoreInitialPlaybackScene(server, session);
            } else if (session.formal) {
                session.judgeFrameColor = SceneManifest.DEFAULT_FRAME_COLOR;
                try { session.applyCurrentJudgeFrameColor(); }
                catch (RuntimeException exception) { LOGGER.warn("Failed to restore judge frame for chart {}", session.chart.id, exception); }
            }
            if (session.editorReturnPreview != null) stageViewReply(player, session.chart.id, session.editorViewSerial, false, "播放区域预览已结束");
            if (returnPlayer && session.formal && session.editorReturnPreview == null) {
                try {
                    player.teleport(session.world, session.returnX, session.returnY, session.returnZ, Set.of(), session.returnYaw, session.returnPitch, false);
                    if(session.trial==null)sendEditorFeedback(player, Text.literal("播放结束"));
                } catch (RuntimeException exception) {
                    LOGGER.error("Failed to return player {} after playback", player.getUuid(), exception);
                }
            }
        }
    }
    private static void restoreInitialPlaybackScene(MinecraftServer server, PlaybackSession session) {
        try {
            if (session.editorReturnPreview == null) queueOpeningStage(server, session.chart);
            else {
                // The ordinary opening-stage callback persists its chart. Never publish a preview snapshot.
                var original = cachedChart(server, session.chart.id);
                if (original != null) queueStageTask(stageTask(server, original, openingSceneId(original), null));
            }
        }
        catch (IOException | RuntimeException exception) {
            LOGGER.warn("Failed to restore opening stage for chart {}", session.chart.id, exception);
        }
    }
    private static boolean hasPlaybackSession(UUID playerId) {
        return PLAYBACK_SESSIONS.containsKey(playerId) || SCROLL_JUDGEMENT_SESSIONS.containsKey(playerId);
    }
    private record PlaybackChunkTicketKey(RegistryKey<World> worldKey, long packedChunkPos) { }
    private static final class EffectPreviewPlayerState {
        private final ServerWorld world;
        private final double returnX, returnY, returnZ;
        private final float returnYaw, returnPitch;
        private boolean anchorEnabled;
        private ChunkPos ticketCenter;
        private long ticketTick;
        private double lastPreviewX = Double.NaN;
        private double lastPreviewY = Double.NaN;
        private double lastPreviewZ = Double.NaN;

        private final GameMode returnMode;
        private EffectPreviewPlayerState(ServerWorld world, ServerPlayerEntity player) {
            this.world = world;
            returnX = player.getX(); returnY = player.getY(); returnZ = player.getZ();
            returnYaw = player.getYaw(); returnPitch = player.getPitch(); returnMode = player.getGameMode();
        }

        private boolean matchesPreviewPosition(ServerPlayerEntity player, double x, double y, double z) {
            return player.getEntityWorld() == world
                    && player.getGameMode() == GameMode.SPECTATOR
                    && Math.abs(player.getX() - x) < 0.001
                    && Math.abs(player.getY() - y) < 0.001
                    && Math.abs(player.getZ() - z) < 0.001
                    && Math.abs(lastPreviewX - x) < 0.001
                    && Math.abs(lastPreviewY - y) < 0.001
                    && Math.abs(lastPreviewZ - z) < 0.001;
        }
    }
    private static final class ScrollJudgementSession {
        private cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion window;
        private long pass;
        private final ServerWorld world;
        private final ChartManifest chart;
        private final PlaybackScore score;
        private cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime runtime;
        private final java.util.List<ChartManifest.Note> notes;
        private final java.util.List<Double> noteTimes;
        private final Map<ChartManifest.Note, Boolean> holdBoundaries = new java.util.IdentityHashMap<>();
        private final double endSeconds;
        private final boolean effectPreview, trackPreview;
        private double currentBeat;
        private boolean playedTapSoundThisTick;
        private boolean playedLookSoundThisTick;

        private ScrollJudgementSession(ServerWorld world, ChartManifest chart, ServerPlayerEntity owner, double startSeconds, long startNanos, double rate) {
            this(world, chart, owner, false);
            start(startSeconds, startNanos, rate, owner);
        }

        private ScrollJudgementSession(ServerWorld world, ChartManifest chart, ServerPlayerEntity owner) {
            this(world, chart, owner, false);
        }

        private ScrollJudgementSession(ServerWorld world, ChartManifest chart, ServerPlayerEntity owner, boolean effectPreview) {
            this(world, chart, owner, effectPreview, false);
        }

        private ScrollJudgementSession(ServerWorld world, ChartManifest chart, ServerPlayerEntity owner, boolean effectPreview, boolean trackPreview) {
            this.world = world;
            this.chart = chart;
            this.score = new PlaybackScore(chart, config.playerSpeed, config.noteAppearDistance);
            this.notes = cn.qingtianxiaoyu.rhythmcmaker.chart.playback.ScrollJudgementNotes.schedule(chart,
                    effectPreview && !trackPreview, holdBoundaries);
            this.noteTimes = new java.util.ArrayList<>(notes.size());
            for (ChartManifest.Note note : notes) noteTimes.add(score.secondsAt(note.beat));
            this.endSeconds = Math.max(chart.durationSeconds, noteTimes.isEmpty() ? 0.0 : noteTimes.getLast()) + 0.1;
            this.runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.stopped(
                    0.0, 1.0, java.util.List.of(), noteTimes, 0);
            this.effectPreview = effectPreview;
            this.trackPreview = trackPreview;
            this.currentBeat = 0.0;
        }

        private void start(double startSeconds, long startNanos, double rate, ServerPlayerEntity player) {
            this.runtime.start(startSeconds, startNanos, rate);
            this.currentBeat = score.beatAt(startSeconds);
            if (effectPreview) ensureEffectPreviewPlayer(player, world, chart, currentBeat);
            this.playedTapSoundThisTick = false;
            this.playedLookSoundThisTick = false;
        }

        private void seekToBeat(double beat, ServerPlayerEntity player) {
            this.currentBeat = beat;
            double targetSeconds = score.secondsAt(beat);
            runtime.seekPaused(targetSeconds);
            if (effectPreview) ensureEffectPreviewPlayer(player, world, chart, beat);
        }

        private void pause(long nowNanos) {
            if (!runtime.isRunning()) return;
            double songTime = runtime.pause(nowNanos);
            currentBeat = score.beatAt(songTime);
        }

        private void resume(long nowNanos) {
            runtime.resume(nowNanos);
        }

        private void seekByBeat(double delta) {
            long now = System.nanoTime();
            boolean wasRunning = runtime.isRunning();
            double targetBeat = Math.clamp(score.beatAt(runtime.currentSeconds(now)) + delta, 0.0, score.beatAt(endSeconds));
            double targetSeconds = score.secondsAt(targetBeat);
            if (wasRunning) runtime.rebase(targetSeconds, now);
            else runtime.seekPaused(targetSeconds);
            currentBeat = targetBeat;
            runtime.resetEvents(Math.nextDown(targetSeconds));
        }

    }
    private static void cleanupOrphanedPlaybackDisplays(ServerWorld world) {
        // Identity membership is constant-time even when a dense animation is live.
        Set<DisplayEntity> active=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (var session : PLAYBACK_SESSIONS.values()) {
            if (session.world != world) continue;
            active.addAll(session.displays.values());
            for (var path : session.holdDisplays.values()) active.addAll(path);
            active.addAll(session.textDisplays.values());
            active.addAll(session.textDisplayPool);
        }
        for (var display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().contains("rhythmc_preview"))) {
            if (!active.contains(display)) display.discard();
        }
        for (var display : world.getEntitiesByType(EntityType.TEXT_DISPLAY, entity -> {
            for (var tag : entity.getCommandTags()) if (tag.startsWith("rhythmc_effect:")) return true;
            return false;
        })) {
            if (!active.contains(display)) display.discard();
        }
    }
    private static void parkStageNote(DisplayEntity.BlockDisplayEntity display) {
        display.setBlockState(Blocks.AIR.getDefaultState());
        display.setGlowing(false); display.setInvisible(true);
        display.setTeleportDuration(0); display.setInterpolationDuration(0);
        display.setPosition(PLAYBACK_PLATFORM_X + .5, PLAYBACK_PLATFORM_Y - 4, PLAYBACK_PLATFORM_Z + .5);
    }
    private static final class PlaybackTextDisplayEntity extends DisplayEntity.TextDisplayEntity {
        private int resetTick;
        private int releasedTick;
        private String captionToken;
        private boolean spawned;

        // As in Reborn's GpTextDisplay, keep all pieces of a picture at one lighting
        // origin. Individual positions live in their transforms, including during interpolation.
        private boolean picture;
        private void pose(SceneManifest.Point center, double x,double y,double z,double rx,double ry,double rz,
                          double sx,double sy,double sz) {
            var shift=new Vector3f();
            if (picture) {
                setPosition(center.x(),center.y()+1.5,center.z());
                shift.set((float)x,(float)(y-1.5),(float)z);
            } else setPosition(center.x()+x,center.y()+y,center.z()+z);
            setTransformation(new AffineTransformation(shift,
                    new Quaternionf().rotationXYZ((float)Math.toRadians(rx),(float)Math.toRadians(ry),(float)Math.toRadians(rz)),
                    new Vector3f((float)sx,(float)sy,(float)sz),new Quaternionf()));
            // A small AABB at the common origin could cull a visible off-centre plane.
            float bounds=picture?0:(float)Math.clamp(2*Math.max(Math.abs(sx),Math.max(Math.abs(sy),Math.abs(sz))),.1,64);
            setDisplayWidth(bounds);
            setDisplayHeight(bounds);
        }

        private PlaybackTextDisplayEntity(ServerWorld world) {
            super(EntityType.TEXT_DISPLAY, world);
            // Vanilla starts with translucent black. Send transparent data in the spawn snapshot.
            setBackground(0);
        }

        @Override
        public boolean shouldSave() {
            return false;
        }
    }

    private static final class PlaybackBlockDisplayEntity extends DisplayEntity.BlockDisplayEntity {
        private cn.qingtianxiaoyu.rhythmcmaker.chart.NotePlaybackPose lastPose;
        private PlaybackBlockDisplayEntity(ServerWorld world) {
            super(EntityType.BLOCK_DISPLAY, world);
        }

        @Override
        public boolean shouldSave() {
            return false;
        }
    }

    /** Immutable integrated-client HUD sample. Fade time uses the playhead, never the GUI tick counter. */
    public record StageTitle(UUID owner,Text title,Text subtitle,double start,int fadeIn,int stay,int fadeOut){}
    public static String stageCaptionId(int entityId){return CaptionFrames.stageId(entityId);}
    private static volatile StageTitle stageTitle;
    public static StageTitle stageTitle(UUID player){
        var value=stageTitle;
        return value!=null && value.owner().equals(player)?value:null;
    }
    private static final class PlaybackSession {
        private cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackRegion window;
        private boolean loopReset;
        private long pass;
        private final PlayTest.Link trial;
        private int savedSlot;
        private boolean wasFlying,couldFly,trialPrimed;
        private ScrollJudgementSession editorReturnPreview;
        private int editorViewSerial;
        private SceneManifest.Point sentEditorOrigin;
        private void syncEditorOrigin(ServerPlayerEntity player) {
            if (editorReturnPreview == null || editorReturnPreview.trackPreview || judgeCenter.equals(sentEditorOrigin)
                    || !ServerPlayNetworking.canSend(player, EditorStageView.Origin.ID)) return;
            ServerPlayNetworking.send(player, new EditorStageView.Origin(editorViewSerial,
                    judgeCenter.x(), judgeCenter.y(), judgeCenter.z()));
            sentEditorOrigin = judgeCenter;
        }
        private double editorStartEdge = Double.NaN;
        private double lastStageSample;
        private final NavigableMap<Double,JsonObject> stageMasks=new TreeMap<>();
        private JsonObject activeMask;
        private final Map<String,Double> potionEnds=new HashMap<>();
        private void expireStagePotions(ServerPlayerEntity player,double seconds){
            if(potionEnds.isEmpty())return;
            for(String id:List.copyOf(potionEnds.keySet()))
                if(potionEnds.get(id)<=seconds)clearPotionEffectValue(player,id);
        }
        private int noteHorizon(){
            return editorReturnPreview==null?StageNoteFrame.MOVEMENT_TICKS:runtime.isPaused()?0:1;
        }
        private JsonObject maskAt(double seconds) {
            var entry = stageMasks.floorEntry(seconds + 1e-8);
            if (entry != null) return entry.getValue();
            // A stationary track may already be in view during positive audio offset.
            // Only a mask at beat zero defines the opening visibility, never a later cue.
            var first = stageMasks.firstEntry();
            return first != null && first.getKey() == score.secondsAt(0) ? first.getValue() : null;
        }
        private void syncStageMask(double seconds){
            var mask=maskAt(seconds);
            if(mask==activeMask)return;
            clearHiddenNoteFilter();
            if(mask!=null)updateHiddenNotes(mask);
            activeMask=mask;
            applyVisualState();
        }

        private double pendingEditorBeat=Double.NaN;
        private void flushEditorSeek(ServerPlayerEntity player){
            if(Double.isFinite(pendingEditorBeat))seekEditorStage(player,pendingEditorBeat);
        }
        private boolean resumeEditorStage(ServerPlayerEntity player, double seconds, double rate) {
            flushEditorSeek(player);
            if (!runtime.isPaused()) return false;
            double target = Math.clamp(seconds, 0, endSeconds);
            if (Math.abs(lastStageSample - target) >= .15 || target<lastStageSample-1e-6) {
                rebuildAtSongTime(player, target);
                editorStartEdge = target;
            }
            if (!runtime.resumeAt(target, System.nanoTime(), rate)) return false;
            if (Double.isFinite(editorStartEdge)) {
                int index = java.util.Collections.binarySearch(effectTimes, editorStartEdge);
                if (index >= 0) {
                    while (index > 0 && effectTimes.get(index - 1) == editorStartEdge) index--;
                    for (; index < effectTimes.size() && effectTimes.get(index) == editorStartEdge; index++) {
                        if (cn.qingtianxiaoyu.rhythmcmaker.client.playback.PersistentEffectStateFold.seekDisposition(effectTypes.get(index))
                                == cn.qingtianxiaoyu.rhythmcmaker.client.playback.PersistentEffectStateFold.SeekDisposition.SKIP_HISTORY)
                            playTrackEffectSafely(this, player, effects.get(index), target, index);
                    }
                }
                editorStartEdge = Double.NaN;
            }
            return true;
        }

        private void seekEditorStage(ServerPlayerEntity player, double beat) {
            pendingEditorBeat=Double.NaN;
            double seconds = Math.min(score.secondsAt(beat), endSeconds);
            runtime.seekPaused(seconds);
            editorStartEdge = seconds;
            rebuildAtSongTime(player, seconds);
        }
        private final UUID ownerId;
        private final UUID sessionId = UUID.randomUUID();
        private final ServerWorld world;
        private final double returnX, returnY, returnZ;
        private final float returnYaw, returnPitch;
        private final ChartManifest chart;
        private PlaybackScore score;
        private PlaybackApproach approach;
        private final PlaybackDiagnostics diagnostics = new PlaybackDiagnostics();
        private final PlaybackProfile profile;
        private boolean sceneChanged;
        private String activeSceneId = "";
        private final boolean trackOnly;
        private final int playbackTrackId;
        private final SceneManifest.Stage openingStage;
        private SceneManifest.Point judgeCenter;

        private final cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime runtime;
        private final boolean formal;
        private final double rate;
        private final java.util.List<ChartManifest.Note> notes;
        private final java.util.List<HoldInterval> holdIntervals;
        private final Set<String> groupedHoldNoteIds = new java.util.HashSet<>();
        private final HoldPlaybackStateMachine holdPlayback = new HoldPlaybackStateMachine();
        private final Map<String, HoldInterval> holdIntervalsById = new java.util.HashMap<>();
        private final Set<String> activeHoldIntervalIds = new java.util.HashSet<>();
        private final java.util.List<JsonObject> effects;
        private java.util.List<JsonObject> timeEffects;
        private final java.util.IdentityHashMap<JsonObject,Long> timeOrigins = new java.util.IdentityHashMap<>();
        private final java.util.List<Double> effectTimes;
        private final java.util.List<String> effectTypes;
        private final Set<Integer> hiddenNoteTypes = new java.util.HashSet<>();
        private final Set<Integer> hiddenNoteTracks = new java.util.HashSet<>();
        private final StageNotePool notePool;
        private final boolean borrowedReserve;
        private final Map<Integer, TrackPlayback.Pose> frameTracks = new java.util.HashMap<>();
        private final Map<String, Double> notePositions = new java.util.HashMap<>();
        private final Map<Integer, Double> sourceTrackPositions = new java.util.HashMap<>(), visualTrackPositions = new java.util.HashMap<>();
        private double frameBeat;
        private final Map<Integer, Team> glowTeams = new java.util.HashMap<>();
        private Formatting observerGlowColor = Formatting.WHITE;
        private String judgeFrameColor = SceneManifest.DEFAULT_FRAME_COLOR;
        private String appliedFrameBlock;
        private SceneManifest.Anchor frameAnchor;
        private SceneManifest.Colors frameColors;
        private String pastedSceneId;
        private Long worldTime;
        private int lastShownTime = Integer.MIN_VALUE;
        private final long originalWorldTimeOfDay;
        private int originalClearWeatherTime;
        private int originalRainTime;
        private int originalThunderTime;
        private boolean originalRaining;
        private boolean originalThundering;
        private long originalWeatherCapturedAtTick;
        private boolean weatherChanged;
        private WeatherOptions.Option currentWeather = WeatherOptions.CLEAR;
        private final Map<String, ChartManifest.Note> notesById = new java.util.HashMap<>();
        private final Map<String, Double> noteTimes = new java.util.HashMap<>();

        private double endSeconds;
        private final double noteEndSeconds;
        private final java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffects;
        private final Map<net.minecraft.util.Identifier, net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffectsById = new java.util.HashMap<>();
        private final long originalStatusEffectsCapturedAtTick;
        private final Map<String, DisplayEntity.BlockDisplayEntity> displays = new java.util.HashMap<>();
        private final Map<String, List<HoldFillPlanner.Sample>> holdPaths = new java.util.HashMap<>();
        private final Map<String, java.util.List<DisplayEntity.BlockDisplayEntity>> holdDisplays = new java.util.HashMap<>();
        private final Map<String, PlaybackTextDisplayEntity> textDisplays = new java.util.HashMap<>();
        private final java.util.ArrayDeque<PlaybackTextDisplayEntity> textDisplayPool;
        private final java.util.ArrayDeque<PlaybackTextDisplayEntity> pendingSpawns = new java.util.ArrayDeque<>();
        private final Map<String, CaptionSeed> pendingCaptions = new java.util.HashMap<>();
        private static final int MAX_IDLE_CAPTIONS = 64;
        private final Map<String, double[]> textDisplayAnchors = new java.util.HashMap<>();
        private final Map<String, double[]> textDisplayLastPoses = new java.util.HashMap<>();
        private final Map<Integer, TrackPlayback.PoseBuffer> textDisplayPoseBuffers = new java.util.HashMap<>();
        private long textDisplayPoseUpdateId;
        private final Map<String, Integer> textDisplayTracks = new java.util.HashMap<>();
        private final Map<String, Double> textDisplayExpiresAtSeconds = new java.util.HashMap<>();
        private final Map<String, Double> textDisplaySyncUntilSeconds = new java.util.HashMap<>();
        private final Set<String> activeChartPotionEffects = new java.util.HashSet<>();
        private final java.util.Set<String> hitNotes = new java.util.HashSet<>();
        private double currentPlaybackBeat;
        private long lastDisplayUpdateTick = Long.MIN_VALUE;
        private double lastVisibilityBeat = Double.NaN;

        private boolean playedTapSoundThisTick;
        private boolean playedLookSoundThisTick;
        private void rebuildAtSongTime(ServerPlayerEntity player, double corrected) {
            lastStageSample = corrected;
            lastVisibilityBeat = Double.NaN;
            currentPlaybackBeat = score.beatAt(corrected);
            long rebuildStarted = System.nanoTime();
            clearEditorFireworks();
            // queueArenaScene coalesces requests when the target actually changes.
            // Cancelling a queued scene here also cancels same-scene seeks.
            if(editorReturnPreview==null&&!loopReset)cancelPlaybackSceneImports(this);
            // A pause/seek inside the editor keeps matching note entities alive. The next
            // visibility pass removes only notes outside the sampled range or the new filter.
            if(editorReturnPreview==null&&!loopReset){
                for (var display : displays.values()) recycle(display);
                displays.clear();
                clearHoldDisplays();
                String ownerDisplayTag = "rhythmc_preview:" + ownerId;
                for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                        entity -> entity.getCommandTags().contains(ownerDisplayTag))) {
                    display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
                }
            }else{
                lastDisplayUpdateTick=Long.MIN_VALUE;
                frameTracks.clear();sourceTrackPositions.clear();visualTrackPositions.clear();
            }
            hitNotes.clear();
            // The editor resets its note scheduler to lowerBound(corrected). Notes before
            // this time cannot become due, so there is no need to reinsert the whole prefix.
            if(editorReturnPreview==null&&!loopReset)for (ChartManifest.Note note : notes) {
                if (noteTimes.getOrDefault(note.id, Double.POSITIVE_INFINITY) < corrected) hitNotes.add(note.id);
            }
            rebuildPersistentEffectState(player, corrected);
            runtime.resetEventsAfterEffectState(corrected);
            diagnostics.recordSeekRebuild(System.nanoTime() - rebuildStarted);
        }
        private final List<Integer> stateEvents=new java.util.ArrayList<>();
        private void rebuildPersistentEffectState(ServerPlayerEntity player, double targetSeconds) {
            // Skip the potentially very large baked caption stream. Its own channel
            // index below handles expiry, removals and reverse seeks.
            Map<String,Integer> latest=new java.util.HashMap<>();
            for(int index:stateEvents){
                if(effectTimes.get(index)>targetSeconds)break;
                String type=effectTypes.get(index);
                if(PersistentEffectStateFold.seekDisposition(type)
                        ==PersistentEffectStateFold.SeekDisposition.LATEST_STATE)
                    latest.put(type.equals("CHANGE_ARENA")?"ARENA":type,index);
            }
            var latestStateIndexes=Set.copyOf(latest.values());
            observerGlowColor = initialGlowFormatting(chart.initialGlowColor);
            if(editorReturnPreview==null){
                resetWorldTime(player);
                resetWorldWeather();
                if(!trackOnly)applyInitialChartState();
            }else{
                if(!latest.containsKey("WEATHER")){
                    var initial=chart.initialWeather==null?null:WeatherOptions.parse(chart.initialWeather.trim().toUpperCase(java.util.Locale.ROOT));
                    if(initial==null || !initial.configured())resetWorldWeather();
                    else applyInitialWeather();
                }
                // Defer the time packet until the target beat is known. Sending the
                // original sky, then the start, then the sampled time makes a flash.
                if(latest.containsKey("TIME"))worldTime=originalWorldTimeOfDay;
                else if(chart.initialTime==null || chart.initialTime.isBlank() || chart.initialTime.trim().equals("不设置"))resetWorldTime(player);
                else worldTime=TimeFade.wrap(openingTime(chart.initialTime,originalWorldTimeOfDay));
            }
            if(editorReturnPreview==null) {
                if(!loopReset)clearTextDisplays();
                clearGlowTeam();
            }
            clearHiddenNoteFilter();
            if (!latest.containsKey("HIDE_NOTES")) updateHiddenNotes(maskAt(targetSeconds));
            judgeFrameColor = SceneManifest.DEFAULT_FRAME_COLOR;
            resetChartPotionEffects(player);
            for (int index : stateEvents) {
                JsonObject effect = effects.get(index);
                double effectTime = effectTimes.get(index);
                if (!Double.isFinite(effectTime) || effectTime > targetSeconds) break;
                String type = effectTypes.get(index);
                if (PersistentEffectStateFold.isPotionStateType(type)) {
                    if (type.equals("EFFECT")) applyPotionProxy(player, effect, targetSeconds);
                    else clearPotionEffect(player, effect);
                }
            }
            if (sceneChanged && !latest.containsKey("ARENA")) {
                try { queueArenaScene(openingSceneId(chart)); }
                catch (IOException exception) { throw new IllegalStateException("无法恢复初始场景 " + chart.initialArena, exception); }
            }
            JsonObject sampledTitle=null;
            for (int index : stateEvents) {
                JsonObject effect = effects.get(index);
                double effectTime = effectTimes.get(index);
                if (!Double.isFinite(effectTime) || effectTime > targetSeconds) break;
                String type = effectTypes.get(index);
                var disposition = PersistentEffectStateFold
                        .seekDisposition(type);
                switch (disposition) {
                    case FOLD_ONLY, SKIP_HISTORY -> {
                        // Potion/text state was rebuilt above; one-shot effects are never backfilled.
                    }
                    case APPLY_REMAINING -> {
                        if(editorReturnPreview==null)applyTitleAt(player,effect,targetSeconds);
                        else sampledTitle=effect;
                    }
                    case LATEST_STATE -> {
                        if (latestStateIndexes.contains(index)) {
                            if (type.equals("JUDGE_FRAME_COLOR")) judgeFrameColor = requestedJudgeFrameColor(effect);
                            else if(editorReturnPreview!=null && type.equals("HIDE_NOTES"))updateHiddenNotes(effect);
                            else if(editorReturnPreview==null || !type.equals("TIME"))
                                playTrackEffectSafely(this, player, effect, targetSeconds, index);
                        }
                    }
                    case NORMAL -> playTrackEffectSafely(this, player, effect, targetSeconds, index);
                }
            }
            // Publish once. Never expose a blank frame or a previous title during a seek.
            if(editorReturnPreview!=null){
                if(sampledTitle==null)stageTitle=null;
                else applyTitleAt(player,sampledTitle,targetSeconds);
            }
            applyCurrentJudgeFrameColor();
            if(editorReturnPreview==null)restoreWorldWeatherAtBeat(score.beatAt(targetSeconds));
            updateTimeEffect(player, score.beatAt(targetSeconds));
            initializeTextDisplays(targetSeconds);
            Team observers=glowTeams.get(1);
            if(observers!=null && observers.getColor()!=observerGlowColor)observers.setColor(observerGlowColor);
            applyVisualState();
            updateTextDisplays(targetSeconds, targetSeconds, true);
        }
        private void applyTitleAt(ServerPlayerEntity player, JsonObject effect, double targetSeconds) {
            double elapsedMillis = Math.max(0.0, (targetSeconds - effectSeconds(effect)) * 1000.0);
            int fadeIn = Math.max(0, effectInt(effect, "fadeIn", 500));
            int stay = Math.max(0, effectInt(effect, "stay", 2000));
            int fadeOut = Math.max(0, effectInt(effect, "fadeOut", 500));
            double total = (double)fadeIn + stay + fadeOut;
            if(editorReturnPreview!=null){
                String main=effectString(effect,"title",effectString(effect,"text",""));
                String sub=effectString(effect,"subtitle","");
                var fmt=EffectTextFormatter.getInstance();
                stageTitle=elapsedMillis>=total?null:new StageTitle(ownerId,fmt.text(main,0xFFFFFF),
                        fmt.text(sub,0xFFFFFF),effectSeconds(effect),fadeIn,stay,fadeOut);
                return;
            }
            if (elapsedMillis >= total) return;
            int elapsed = (int) elapsedMillis;
            int remainingFadeIn = elapsed < fadeIn ? fadeIn - elapsed : 0;
            int remainingStay = elapsed < fadeIn + stay
                    ? fadeIn + stay - Math.max(elapsed, fadeIn) : 0;
            int remainingFadeOut = elapsed < fadeIn + stay ? fadeOut : Math.max(0, (int) total - elapsed);
            String title = effectString(effect, "title", effectString(effect, "text", ""));
            String subtitle = effectString(effect, "subtitle", "");
            player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket(
                    millisecondsToPotionTicks(remainingFadeIn / rate), millisecondsToPotionTicks(remainingStay / rate),
                    millisecondsToPotionTicks(remainingFadeOut / rate)));
            if (!title.isBlank()) player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.TitleS2CPacket(EffectTextFormatter.getInstance().text(title, 0xFFFFFF)));
            if (!subtitle.isBlank()) player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.SubtitleS2CPacket(EffectTextFormatter.getInstance().text(subtitle, 0xFFFFFF)));
        }
        private void indexEffects(List<JsonObject> source) {
            record Timed(JsonObject event, double seconds) {}
            var ordered = new java.util.ArrayList<Timed>(source.size());
            for (var event : source) ordered.add(new Timed(event, effectSeconds(event)));
            // Stable sort: simultaneous creation, transform and removal retain chart order.
            ordered.sort(java.util.Comparator.comparingDouble(Timed::seconds));
            effects.clear();
            scrubIndex=null;
            stateEvents.clear();
            sampledCaptions=Map.of();
            stageMasks.clear();
            timeOrigins.clear();
            effectTimes.clear();
            effectTypes.clear();
            var times = new java.util.ArrayList<JsonObject>();
            for (var item : ordered) {
                String type = effectType(item.event());
                if(Double.isFinite(item.seconds()) && !PersistentEffectStateFold.isTextStateType(type)
                        && !type.equals("FIREWORK") && !type.equals("MESSAGE"))stateEvents.add(effects.size());
                effects.add(item.event());
                effectTimes.add(item.seconds());
                effectTypes.add(type);
                if ("HIDE_NOTES".equals(type)) stageMasks.put(item.seconds(), item.event());
                if ("TIME".equals(type)) times.add(item.event());
            }
            timeEffects = times;
            long previousTime=openingTime(chart.initialTime, originalWorldTimeOfDay);
            for(int i=0;i<timeEffects.size();i++) {
                JsonObject event=timeEffects.get(i);timeOrigins.put(event,previousTime);
                if(i+1<timeEffects.size()) {
                    long target=effectLong(event,"time",effectLong(event,"timeOfDay",previousTime));
                    double duration=effectDouble(event,"durationBeats",0);
                    double elapsed=effectDouble(timeEffects.get(i+1),"beat",0)-effectDouble(event,"beat",0);
                    previousTime=duration>0?TimeFade.at(previousTime,target,TimeFade.Direction.parse(effectString(event,"direction","CLOCKWISE")),elapsed/duration):TimeFade.wrap(target);
                }
            }
        }

        private Map<String,List<JsonObject>> stateAt(double seconds) {
            var state = new java.util.HashMap<String,List<JsonObject>>();
            for (int i = 0; i < effects.size() && effectTimes.get(i) <= seconds; i++) {
                String key = effectTypes.get(i);
                if (cn.qingtianxiaoyu.rhythmcmaker.client.playback.PersistentEffectStateFold.isTextStateType(key)) key = "TEXT";
                else if (key.equals("CLEAR_EFFECT")) key = "EFFECT";
                else if (key.equals("CHANGE_ARENA")) key = "ARENA";
                state.computeIfAbsent(key, unused -> new java.util.ArrayList<>()).add(effects.get(i));
            }
            return state;
        }

        /** Keep the clock, audio, player, note cursors, tickets and entity pools in place. */
        private void refreshEditorDraft(ServerPlayerEntity player, ChartManifest draft, boolean track) throws IOException {
            if (editorReturnPreview == null) throw new IllegalStateException("非编辑器播放");
            lastDisplayUpdateTick = Long.MIN_VALUE;
            if (track) {
                var updated = new PlaybackScore(draft, score.speedMultiplier(), score.appearDistance());
                boolean distanceChanged = chart.tracks.size() != draft.tracks.size();
                for (var next : draft.tracks) {
                    var previous = ChartTrackRules.find(chart, next.id);
                    if (previous == null || TrackPoints.continuesSpeed(previous) != TrackPoints.continuesSpeed(next) ||
                            cn.qingtianxiaoyu.rhythmcmaker.chart.playback.EditorSpeedCoverage.changed(previous.speedEvents,next.speedEvents)) {
                        distanceChanged = true;
                        break;
                    }
                }
                if (distanceChanged) {
                    approach = new PlaybackApproach(updated, notes);
                    notePositions.clear(); sourceTrackPositions.clear(); visualTrackPositions.clear();
                    clearHoldDisplays(); holdPaths.clear();
                }
                score = updated;
                chart.tracks = draft.tracks;
                chart.speedEvents = draft.speedEvents;
                frameTracks.clear(); textDisplayPoseBuffers.clear();
                if(trackOnly || !PictureTrack.hasBindings(chart))return;
                // A tracks-only preview snapshot has no effects of its own.
                draft=chart;
            }
            // Reindex at the last rendered sample. Using wall time here would swallow
            // messages, fireworks and state changes due between consecutive server ticks.
            double seconds = lastStageSample;
            currentPlaybackBeat = score.beatAt(seconds);
            var before = stateAt(seconds);
            indexEffects(PictureTrack.runtime(draft));
            chart.effects = draft.effects;
            chart.effectEditorLayout = draft.effectEditorLayout;
            endSeconds = Math.max(noteEndSeconds, effectTimes.isEmpty() ? 0 : effectTimes.getLast()) + .1;
            runtime.replaceEffects(effectTimes,seconds);
            var after = stateAt(seconds);
            Set<String> changed = new java.util.HashSet<>(before.keySet());
            changed.addAll(after.keySet());
            changed.removeIf(k -> java.util.Objects.equals(before.get(k),after.get(k)));
            for (var key : changed) {
                var group = after.getOrDefault(key,List.of());
                JsonObject last = group.isEmpty() ? null : group.getLast();
                switch (key) {
                    case "TITLE" -> {
                        if (last != null) applyTitleAt(player,last,seconds);
                        else stageTitle=null;
                    }
                    case "TEXT" -> {
                        initializeTextDisplays(seconds);
                        updateTextDisplays(seconds,seconds,true);
                    }
                    case "EFFECT" -> {
                        resetChartPotionEffects(player);
                        for (var item : group) {
                            if (effectType(item).equals("EFFECT")) applyPotionProxy(player,item,seconds);
                            else clearPotionEffect(player,item);
                        }
                    }
                    case "HIDE_NOTES" -> {
                        clearHiddenNoteFilter();
                        updateHiddenNotes(maskAt(seconds));
                        applyVisualState();
                    }
                    case "GLOW_COLOR" -> {
                        if (last != null) applyGlowColor(last);
                        else {
                            observerGlowColor = initialGlowFormatting(chart.initialGlowColor);
                            if (glowTeams.containsKey(1)) glowTeams.get(1).setColor(observerGlowColor);
                            updateGlowTeam();
                        }
                    }
                    case "JUDGE_FRAME_COLOR" -> {
                        judgeFrameColor = last == null ? SceneManifest.DEFAULT_FRAME_COLOR : requestedJudgeFrameColor(last);
                        applyCurrentJudgeFrameColor();
                    }
                    case "ARENA" -> {
                        if (last == null) queueArenaScene(openingSceneId(chart)); else applyArena(last);
                    }
                    case "TIME" -> {
                        if (last == null) {
                            resetWorldTime(player);
                            if (chart.initialTime != null && !chart.initialTime.isBlank() && !"不设置".equals(chart.initialTime)) {
                                worldTime = TimeFade.wrap(openingTime(chart.initialTime,originalWorldTimeOfDay));
                                updateTimeEffect(player,currentPlaybackBeat);
                            }
                        } else { applyTime(player,last); updateTimeEffect(player,currentPlaybackBeat); }
                    }
                    case "WEATHER" -> {
                        resetWorldWeather();
                        if (last != null) applyWeather(last); else applyInitialWeather();
                    }
                    default -> { /* Never replay messages and fireworks from the past. */ }
                }
            }
        }

        private PlaybackSession(UUID ownerId, ServerWorld world, double returnX, double returnY, double returnZ, float returnYaw, float returnPitch, ChartManifest chart, double startSeconds, long startNanos, String mode, double rate, java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffects) {
            this(ownerId,world,returnX,returnY,returnZ,returnYaw,returnPitch,chart,startSeconds,startNanos,mode,rate,originalStatusEffects,null);
        }
        private PlaybackSession(UUID ownerId, ServerWorld world, double returnX, double returnY, double returnZ, float returnYaw, float returnPitch, ChartManifest chart, double startSeconds, long startNanos, String mode, double rate, java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffects, PlayTest.Link trial) {
            this.trial=trial;
            this.ownerId = ownerId;
            this.profile=new PlaybackProfile(chart.id,ownerId);
            this.world = world;
            this.returnX = returnX;
            this.returnY = returnY;
            this.returnZ = returnZ;
            this.returnYaw = returnYaw;
            this.returnPitch = returnPitch;
            this.chart = chart;
            this.activeSceneId = trial!=null && trial.setup.basic() ? "" : openingSceneId(chart);
            this.openingStage = loadOpeningFrame();
            this.judgeCenter = playbackJudgeCenter(openingStage);
            this.originalWorldTimeOfDay = world.getTimeOfDay();
            captureOriginalWorldWeather();
            this.score = new PlaybackScore(chart, trial==null?config.playerSpeed:trial.setup.speed(), config.noteAppearDistance);
            var reserve = STAGE_RESERVES.get(ownerId);
            borrowedReserve = reserve != null && reserve.world == world && chart.id.equals(reserve.chartId);
            // Entry estimates size pools only; timing and notes still come from the current chart.
            var demandProfile = borrowedReserve ? reserve.profile : PlaybackDemandProfile.from(chart);
            notePool = borrowedReserve ? reserve.pool : new StageNotePool(demandProfile.maxVisibleNotes());
            this.textDisplayPool = new java.util.ArrayDeque<>(demandProfile.recommendedTextPoolCapacity());

            this.formal = !"scroll".equalsIgnoreCase(mode);
            this.trackOnly = "track".equalsIgnoreCase(mode);
            this.playbackTrackId = activeNoteTrack(chart);
            this.rate = rate;
            this.originalStatusEffects = new java.util.ArrayList<>(originalStatusEffects);
            this.originalStatusEffectsCapturedAtTick = world.getTime();
            for (net.minecraft.entity.effect.StatusEffectInstance effect : originalStatusEffects) {
                net.minecraft.util.Identifier id = net.minecraft.registry.Registries.STATUS_EFFECT.getId(effect.getEffectType().value());
                if (id != null) originalStatusEffectsById.put(id, new net.minecraft.entity.effect.StatusEffectInstance(effect));
            }
            this.notes = new java.util.ArrayList<>(HoldGroupModel.getInstance().runtimeNotes(chart));
            if (trackOnly) this.notes.removeIf(note -> note.trackId != playbackTrackId);
            effects = new java.util.ArrayList<>();
            effectTimes = new java.util.ArrayList<>();
            effectTypes = new java.util.ArrayList<>();
            indexEffects(trackOnly || chart.effects == null ? List.of() : PictureTrack.runtime(chart));
            this.notes.removeIf(note -> note == null || note.id == null || !Double.isFinite(note.beat));
            this.notes.sort(java.util.Comparator.comparingDouble(note -> note.beat));
            this.approach = new PlaybackApproach(score, notes);
            for (ChartManifest.Note note : this.notes) {
                notesById.put(note.id, note);
                double noteTime = score.secondsAt(note.beat);
                noteTimes.put(note.id, noteTime);

            }
            this.holdIntervals = HoldInterval.fromChart(chart).stream()
                    .filter(interval -> !trackOnly || interval.trackId() == playbackTrackId).toList();
            for (HoldInterval interval : holdIntervals) {
                holdIntervalsById.put(interval.id(), interval);
                for (ChartManifest.Note note : interval.members()) {
                    if (note.id != null) groupedHoldNoteIds.add(note.id);
                }
            }
            double initialBeat = score.beatAt(startSeconds);
            this.currentPlaybackBeat = initialBeat;
            holdPlayback.reset(holdIntervals, Math.nextDown(initialBeat));
            reconcileActiveHolds(initialBeat);
            noteEndSeconds = calculateNoteEndSeconds();
            this.endSeconds = Math.max(noteEndSeconds, effectTimes.isEmpty() ? 0 : effectTimes.getLast()) + .1;
            this.runtime = cn.qingtianxiaoyu.rhythmcmaker.client.playback.PlaybackRuntime.running(
                    startSeconds, startNanos, rate, this.effectTimes,
                    this.notes.stream().map(note -> noteTimes.get(note.id)).toList(),
                    PLAYBACK_RENDER_LEAD_TICKS);
            for (ChartManifest.Note note : notes) {
                if (noteTimes.getOrDefault(note.id, Double.POSITIVE_INFINITY) < startSeconds) hitNotes.add(note.id);
            }
            LOGGER.info("Playback stage initialized: chart={}, notes={}, startBeat={}", chart.id, notes.size(), initialBeat);
        }
        private boolean isGroupedHoldNote(ChartManifest.Note note) {
            return note != null && groupedHoldNoteIds.contains(note.id);
        }
        private void advanceHoldPlayback(double beat, ServerPlayerEntity player) {
            currentPlaybackBeat = beat;
            for (HoldPlaybackStateMachine.Transition transition : holdPlayback.update(beat)) {
                if (transition.type() == HoldPlaybackStateMachine.TransitionType.STARTED) {
                    activeHoldIntervalIds.add(transition.intervalId());
                    playHoldBoundarySound(player, true);
                } else if (transition.type() == HoldPlaybackStateMachine.TransitionType.ENDED) {
                    activeHoldIntervalIds.remove(transition.intervalId());
                    HoldInterval interval = holdIntervalsById.get(transition.intervalId());
                    if (interval != null && interval.hasEndJudgementBoundary()) playHoldBoundarySound(player, false);
                } else if (transition.type() == HoldPlaybackStateMachine.TransitionType.CANCELLED) {
                    activeHoldIntervalIds.remove(transition.intervalId());
                }
            }
        }
        private void reconcileActiveHolds(double beat) {
            activeHoldIntervalIds.clear();
            for (HoldInterval interval : holdIntervals) {
                if (beat >= interval.startBeat() && beat < interval.endBeat()) activeHoldIntervalIds.add(interval.id());
            }
        }
        private void playHoldBoundarySound(ServerPlayerEntity player, boolean start) {
            if(trial==null)RhythmcMaker.playHoldBoundarySound(world, player, start);
        }
        private void updateHoldDisplays(ServerPlayerEntity player, double songTime, double displaySeconds,
                                        boolean updatePositions, double lastBeat) {
            for (int i = firstBeatAtLeast(holdIntervals, currentPlaybackBeat, HoldInterval::startBeat); i < holdIntervals.size(); i++) {
                HoldInterval interval = holdIntervals.get(i);
                if (interval.startBeat() > lastBeat) break;
                if (holdDisplays.containsKey(interval.id())) continue;
                var head = interval.members().getFirst();
                // A farther head on another track must not stall visible intervals behind it.
                if (!shouldHide(head) && visible(head, songTime, relativeDistance(head, false)))
                    createHoldDisplays(interval);
            }
            for (String intervalId : activeHoldIntervalIds) {
                if (holdDisplays.containsKey(intervalId)) continue;
                HoldInterval interval = holdIntervalsById.get(intervalId);
                if (interval != null && !shouldHide(interval.members().getFirst())) createHoldDisplays(interval);
            }
            for (var iterator = holdDisplays.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                HoldInterval interval = holdIntervalsById.get(entry.getKey());
                if (interval == null || shouldHide(interval.members().getFirst())) {
                    recycleHoldDisplays(interval, entry.getValue());
                    iterator.remove();
                    continue;
                }
                var visualNotes = holdPaths.computeIfAbsent(interval.id(), id -> HoldFillPlanner.samples(interval, score));
                List<DisplayEntity.BlockDisplayEntity> displays = entry.getValue();
                for (int index = 0; index < displays.size() && index < visualNotes.size(); index++) {
                    DisplayEntity.BlockDisplayEntity display = displays.get(index);
                    var sample = visualNotes.get(index);
                    ChartManifest.Note visualNote = sample.note();
                    double distance = sample.distance() - framePosition(interval.trackId(), false);
                    if (!visible(visualNote, songTime, distance)) {
                        if (display != null) { recycle(display); displays.set(index, null); }
                    } else if (display == null) {
                        displays.set(index, spawnHoldSample(player, visualNote, songTime, distance));
                    } else if (updatePositions) {
                        applyNotePose(display, visualNote, displaySeconds, sample.distance() - framePosition(interval.trackId(), true), false);
                    }
                }
                if (displays.stream().allMatch(java.util.Objects::isNull)) iterator.remove();
            }
        }
        private void createHoldDisplays(HoldInterval interval) {
            var path = holdPaths.computeIfAbsent(interval.id(), id -> HoldFillPlanner.samples(interval, score));
            // Same frame's update pass spawns each visible sample at its own animation phase.
            holdDisplays.put(interval.id(), new java.util.ArrayList<>(java.util.Collections.nCopies(path.size(), null)));
        }
        private DisplayEntity.BlockDisplayEntity spawnHoldSample(ServerPlayerEntity player, ChartManifest.Note note, double seconds, double distance) {
            var display = acquire(note, seconds, distance);
            display.addCommandTag("rhythmc_preview:" + player.getUuid());
            display.setGlowing(true);
            assignGlowTeam(display, note.type);
            return display;
        }
        private void clearHoldDisplays() {
            for (Map.Entry<String, List<DisplayEntity.BlockDisplayEntity>> entry : holdDisplays.entrySet()) {
                recycleHoldDisplays(holdIntervalsById.get(entry.getKey()), entry.getValue());
            }
            holdDisplays.clear();
        }
        private void cancelHoldPlayback() {
            holdPlayback.cancelAll();
            activeHoldIntervalIds.clear();
            clearHoldDisplays();
        }
        private void recycleHoldDisplays(HoldInterval interval, List<DisplayEntity.BlockDisplayEntity> displays) {
            for (DisplayEntity.BlockDisplayEntity display : displays) {
                if (display == null) continue;
                if (interval == null) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
                else recycle(display);
            }
        }
        private void applyVisualState() {
            holdPlayback.seek(currentPlaybackBeat);
            activeHoldIntervalIds.clear();
            for (HoldInterval interval : holdIntervals) {
                if (currentPlaybackBeat < interval.startBeat() || currentPlaybackBeat >= interval.endBeat()) continue;
                if (shouldHide(interval.members().getFirst())) holdPlayback.cancel(interval.id());
                else activeHoldIntervalIds.add(interval.id());
            }
            for (var iterator = displays.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                ChartManifest.Note note = notesById.get(entry.getKey());
                if (note != null && shouldHide(note)) {
                    recycle(entry.getValue());
                    iterator.remove();
                }
            }
            for (var iterator = holdDisplays.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                HoldInterval interval = holdIntervalsById.get(entry.getKey());
                if (interval != null && shouldHide(interval.members().getFirst())) {
                    recycleHoldDisplays(interval, entry.getValue());
                    iterator.remove();
                }
            }
            updateGlowTeam();
        }
        private static <T> int firstBeatAtLeast(List<T> ordered, double beat, java.util.function.ToDoubleFunction<T> position) {
            int low = 0, high = ordered.size();
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (position.applyAsDouble(ordered.get(mid)) < beat) low = mid + 1; else high = mid;
            }
            return low;
        }
        private void restoreVisibleNotes(double songTime, double lastBeat) {
            int restored = 0;
            for (int i = firstBeatAtLeast(notes, score.beatAt(songTime - PlaybackScore.LATE_SECONDS), n -> n.beat); i < notes.size(); i++) {
                var note = notes.get(i);
                if (note.beat > lastBeat || restored >= PLAYBACK_MAX_PRELOADS_PER_TICK || displays.size() >= PLAYBACK_MAX_ACTIVE_DISPLAYS) break;
                if (shouldHide(note) || isGroupedHoldNote(note) || displays.containsKey(note.id)) continue;
                double distance = relativeDistance(note, false);
                if (visible(note, songTime, distance) && spawnNote(note, songTime, distance)) restored++;
            }
        }
        private boolean visible(ChartManifest.Note note, double seconds, double travel) {
            if(trial!=null && (trial.judged.contains(note.id)||trial.setup.practice()!=null&&!trial.setup.practice().includes(note.beat)))return false;
            return editorReturnPreview == null ? score.playbackVisible(note, seconds, travel)
                    : score.stageVisible(note, seconds, travel, score.appearDistance());
        }
        private boolean spawnNote(ChartManifest.Note note, double songTime, double distance) {
            if (displays.containsKey(note.id) || displays.size() >= PLAYBACK_MAX_ACTIVE_DISPLAYS) return false;
            var display = acquire(note, songTime, distance);
            display.addCommandTag("rhythmc_preview:" + ownerId);
            display.setGlowing(true);
            displays.put(note.id, display);
            assignGlowTeam(display, note.type);
            return true;
        }
        private boolean shouldHide(ChartManifest.Note note) {
            return cn.qingtianxiaoyu.rhythmcmaker.common.effect.HiddenNoteFilter.matches(hiddenNoteTypes,hiddenNoteTracks,note.type,note.trackId);
        }
        private void updateHiddenNotes(JsonObject effect) {
            if (effect == null) return;
            JsonObject properties = effectProperties(effect);
            com.google.gson.JsonElement hidden = effect.has("hidden") ? effect.get("hidden") : properties.get("hidden");
            com.google.gson.JsonElement noteTypes = effect.has("noteTypes") ? effect.get("noteTypes") : properties.get("noteTypes");
            com.google.gson.JsonElement tracks = effect.has("tracks") ? effect.get("tracks") : properties.get("tracks");
            if(editorReturnPreview!=null)activeMask=effect;
            hiddenNoteTypes.clear();
            hiddenNoteTracks.clear();
            java.util.Set<Integer> selectedTypes = new java.util.HashSet<>();
            java.util.Set<Integer> selectedTracks = new java.util.HashSet<>();
            if (noteTypes != null && noteTypes.isJsonArray()) for (com.google.gson.JsonElement value : noteTypes.getAsJsonArray()) addHiddenNoteType(selectedTypes, value);
            else if (noteTypes != null && noteTypes.isJsonPrimitive()) addHiddenNoteType(selectedTypes, noteTypes);
            if (tracks != null && tracks.isJsonArray()) for (com.google.gson.JsonElement value : tracks.getAsJsonArray()) addHiddenTrack(selectedTracks, value);
            else if (tracks != null && tracks.isJsonPrimitive()) addHiddenTrack(selectedTracks, tracks);
            boolean legacyHiddenAction = hidden != null && hidden.isJsonPrimitive() && hidden.getAsJsonPrimitive().isBoolean();
            if (legacyHiddenAction && !hidden.getAsBoolean()) return;
            hiddenNoteTypes.addAll(selectedTypes);
            hiddenNoteTracks.addAll(selectedTracks);
        }
        private void clearHiddenNoteFilter() {
            activeMask=null;
            hiddenNoteTypes.clear();
            hiddenNoteTracks.clear();
        }
        private void addHiddenNoteType(java.util.Set<Integer> selectedTypes, com.google.gson.JsonElement value) {
            if (value == null || !value.isJsonPrimitive()) return;
            try {
                if (value.getAsJsonPrimitive().isNumber()) {
                    selectedTypes.add(value.getAsInt());
                    return;
                }
                String type = value.getAsString().trim().toUpperCase(java.util.Locale.ROOT).replace('-', '_').replace(' ', '_');
                selectedTypes.add(switch (type) {
                    case "TAP", "NOTE", "CLICK", "NOTE_CLICK", "NOTE_TAP" -> 0;
                    case "LOOK", "NOTE_LOOK" -> 1;
                    case "HOLD", "NOTE_HOLD" -> 2;
                    case "DODGE", "NOTE_DODGE", "NOTE_DO_NOT_CLICK", "DO_NOT_CLICK" -> 3;
                    default -> -1;
                });
            } catch (RuntimeException ignored) {
                selectedTypes.add(-1);
            }
        }
        private void addHiddenTrack(java.util.Set<Integer> selectedTracks, com.google.gson.JsonElement value) {
            if (value == null || !value.isJsonPrimitive()) return;
            try { selectedTracks.add(value.getAsInt()); } catch (RuntimeException ignored) { }
        }
        private void clearHiddenNotesForArenaSwitch() {
            clearHiddenNoteFilter();
            applyVisualState();
        }
        private void assignGlowTeam(DisplayEntity.BlockDisplayEntity display, int type) {
            Team team = glowTeams.computeIfAbsent(type, this::createGlowTeam);
            if (world.getScoreboard().getScoreHolderTeam(display.getNameForScoreboard()) != team)
                world.getScoreboard().addScoreHolderToTeam(display.getNameForScoreboard(), team);
        }
        private void updateGlowTeam() {
            for (var entry : displays.entrySet()) {
                DisplayEntity.BlockDisplayEntity display = entry.getValue();
                ChartManifest.Note note = notesById.get(entry.getKey());
                display.setGlowing(true);
                assignGlowTeam(display, note == null ? 0 : note.type);
            }
        }
        private Team createGlowTeam(int type) {
            String suffix = type == 3 ? "red" : type == 2 ? "diamond" : type == 1 ? "observer" : "white";
            String name = "rhythmc_preview_glow_" + suffix;
            Team team = world.getScoreboard().getTeam(name);
            if (team == null) team = world.getScoreboard().addTeam(name);
            team.setColor(type == 3 ? Formatting.RED : type == 2 ? Formatting.AQUA : type == 1 ? observerGlowColor : Formatting.WHITE);
            return team;
        }
        private void applyGlowColor(JsonObject effect) {
            String value = effectString(effect, "color", "WHITE").strip();
            // Existing effects may explicitly request the two legacy-only colors.
            observerGlowColor = "RED".equalsIgnoreCase(value) ? Formatting.RED
                    : "AQUA".equalsIgnoreCase(value) ? Formatting.AQUA : initialGlowFormatting(value);
            Team observerTeam = glowTeams.get(1);
            if (observerTeam != null && observerTeam.getColor()!=observerGlowColor) observerTeam.setColor(observerGlowColor);
            updateGlowTeam();
        }
        private static String requestedJudgeFrameColor(JsonObject effect) {
            return SceneManifest.normalizeFrameColor(effectString(effect, "color", SceneManifest.DEFAULT_FRAME_COLOR));
        }
        private void applyJudgeFrameColor(JsonObject effect) {
            judgeFrameColor = requestedJudgeFrameColor(effect);
            applyCurrentJudgeFrameColor();
        }
        private SceneManifest.Stage loadOpeningFrame() {
            if (activeSceneId.isEmpty()) {
                var defaults = playbackPlatform(chart);
                adoptJudgeFrame(defaults.anchor(), defaultFrameColors(chart));
                return null;
            }
            try {
                var snapshot = ScenePackageStorage.read(SceneEditStorage.packagePath(world.getServer(), chart.id, activeSceneId));
                SceneManifest manifest = snapshot.manifest();
                var colors = manifest.colors();
                if (colors.frameBlocks().isEmpty()) {
                    colors = playbackFrameColors(manifest, cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.read(snapshot.structure()));
                } else if (!validSceneFrameBlock(colors.border())) {
                    colors = new SceneManifest.Colors(SceneManifest.Colors.defaults().border(), colors.frames(), colors.frameBlocks());
                }
                adoptJudgeFrame(manifest.anchor(), colors);
                return cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStageCoordinates.toMaker(manifest.stage());
            } catch (IOException exception) {
                LOGGER.warn("Failed to read playback stage {}", activeSceneId, exception);
                return null;
            }
        }
        private void adoptJudgeFrame(SceneManifest.Anchor anchor, SceneManifest.Colors colors) {
            frameAnchor = anchor;
            frameColors = colors;
            pastedSceneId = activeSceneId;
            appliedFrameBlock = colors.border();
        }
        private static SceneManifest.Point playbackJudgeCenter(SceneManifest.Stage stage) {
            if (stage == null) return new SceneManifest.Point(TEXT_DISPLAY_CENTER_X, TEXT_DISPLAY_CENTER_Y, TEXT_DISPLAY_CENTER_Z);
            SceneManifest.Point judge = stage.judge();
            return new SceneManifest.Point(PLAYBACK_PLATFORM_X + 0.5 + judge.x(), PLAYBACK_PLATFORM_Y + judge.y(),
                    PLAYBACK_PLATFORM_Z + 0.5 + judge.z());
        }
        private void teleportToOpeningStage(ServerPlayerEntity player) {
            SceneManifest.Spawn spawn = openingStage == null ? new SceneManifest.Spawn(0, 1, 0, 180) : openingStage.spawn();
            player.teleport(world, PLAYBACK_PLATFORM_X + 0.5 + spawn.x(), PLAYBACK_PLATFORM_Y + spawn.y(),
                    PLAYBACK_PLATFORM_Z + 0.5 + spawn.z(), Set.of(), (float) spawn.yaw(), 0.0f, false);
        }
        private void applySceneJudgePlane(SceneManifest manifest, SceneManifest.Anchor anchor, SceneManifest.Colors colors) {
            adoptJudgeFrame(anchor, colors);
            SceneManifest.Point previous = judgeCenter;
            judgeCenter = playbackJudgeCenter(manifest == null ? null
                    : cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStageCoordinates.toMaker(manifest.stage()));
            if (!previous.equals(judgeCenter)) {
                double dx = judgeCenter.x() - previous.x(), dy = judgeCenter.y() - previous.y(), dz = judgeCenter.z() - previous.z();
                for (DisplayEntity.TextDisplayEntity display : textDisplays.values()) {
                    display.setPosition(display.getX() + dx, display.getY() + dy, display.getZ() + dz);
                }
            }
            applyCurrentJudgeFrameColor();
        }
        private void applyCurrentJudgeFrameColor() {
            if (frameColors == null || !activeSceneId.equals(pastedSceneId) || frameColors.frameBlocks().isEmpty()
                    || SCENE_IMPORT_TASKS.stream().anyMatch(task -> sessionId.equals(task.playbackSessionId))) return;
            String blockId = frameColors.resolve(judgeFrameColor);
            if (!validSceneFrameBlock(blockId)) {
                String standard = SceneManifest.Colors.defaults().frames().get(judgeFrameColor);
                blockId = standard == null ? frameColors.border() : standard;
                if (!validSceneFrameBlock(blockId)) return;
            }
            if (blockId.equals(appliedFrameBlock)) return;
            BlockState state = parseImportedState(blockId);
            int baseX = PLAYBACK_PLATFORM_X - frameAnchor.x();
            int baseY = PLAYBACK_PLATFORM_Y - frameAnchor.y();
            int baseZ = PLAYBACK_PLATFORM_Z - frameAnchor.z();
            boolean applied = true;
            BlockPos.Mutable position = new BlockPos.Mutable();
            var custom=activeSceneId.isEmpty() && blockId.equals(frameColors.border())
                    && !Personalization.current().builtin() ? playbackKey(chart) : null;
            for (SceneManifest.FrameBlock frame : frameColors.frameBlocks()) {
                if(custom!=null) state=Personalization.current().get(custom).blocks().get(custom.index(frame.x(),frame.y(),frame.z()));
                position.set(baseX + frame.x(), baseY + frame.y(), baseZ + frame.z());
                if (!world.getBlockState(position).equals(state)) applied &= world.setBlockState(position, state, 2);
            }
            appliedFrameBlock = applied ? blockId : null;
        }
        private void clearGlowTeam() {
            for (DisplayEntity.BlockDisplayEntity display : displays.values()) {
                world.getScoreboard().clearTeam(display.getNameForScoreboard());
                display.setGlowing(false);
            }
            for (Team team : glowTeams.values()) if (world.getScoreboard().getTeam(team.getName()) == team) world.getScoreboard().removeTeam(team);
            glowTeams.clear();
        }
        private void applyPotionProxy(ServerPlayerEntity player, JsonObject effect, double targetSeconds) {
            double elapsedSeconds = Math.max(0.0, targetSeconds - effectSeconds(effect));
            int duration = PotionDurationAtSeek.remainingTicks(potionDurationTicks(effect, 1.0), elapsedSeconds, rate);
            if (duration <= 0) return;
            applyPotionProxy(player, effect, duration);
        }
        private void applyPotionProxy(ServerPlayerEntity player, JsonObject effect, int duration) {
            if (duration <= 0) return;
            String type = effectString(effect, "effectId", effectString(effect, "type", effectString(effect, "effect", effectString(effect, "potion", "UNKNOWN"))));
            if (type.isBlank() || type.equalsIgnoreCase("UNKNOWN")) {
                LOGGER.warn("Skipping RhythMC potion effect without a type: {}", effect);
                return;
            }
            try {
                net.minecraft.util.Identifier id = potionIdentifier(type);
                var entry = net.minecraft.registry.Registries.STATUS_EFFECT.getEntry(id).orElse(null);
                if (entry == null) {
                    LOGGER.warn("Unknown RhythMC potion effect '{}': {}", type, effect);
                    return;
                }
                int amplifier = Math.max(0, Math.min(255, effectInt(effect, "amplifier", effectInt(effect, "level", 0))));
                if(editorReturnPreview!=null){
                    // Vanilla wall-clock expiry continues even when the timeline is stopped.
                    // Give the preview a non-ticking instance and own its end on the song clock.
                    if(activeChartPotionEffects.contains(id.toString()))player.removeStatusEffect(entry);
                    double length=effectValue(effect,"durationTicks")!=null
                            ? effectDouble(effect,"durationTicks",100)*.05
                            : effectDouble(effect,"durationMillis",effectDouble(effect,"duration",5000))*.001;
                    potionEnds.put(id.toString(),effectSeconds(effect)+length);
                    duration=net.minecraft.entity.effect.StatusEffectInstance.INFINITE;
                }
                boolean applied = player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(entry, duration, amplifier,
                        effectBoolean(effect, "ambient", false), false, true));
                if (applied) activeChartPotionEffects.add(id.toString());
            } catch (RuntimeException exception) {
                LOGGER.warn("Failed to apply RhythMC potion effect '{}': {}", type, exception);
            }
        }
        private void clearPotionEffect(ServerPlayerEntity player, JsonObject effect) {
            JsonObject properties = effectProperties(effect);
            com.google.gson.JsonElement effects = effect != null && effect.has("effects") ? effect.get("effects") : properties.get("effects");
            if (effects != null && effects.isJsonArray()) {
                Set<String> requestedEffects = new java.util.HashSet<>();
                for (com.google.gson.JsonElement value : effects.getAsJsonArray()) {
                    if (value == null || !value.isJsonPrimitive()) continue;
                    try {
                        requestedEffects.add(potionIdentifier(value.getAsString()).toString());
                    } catch (RuntimeException ignored) {
                    }
                }
                if (requestedEffects.isEmpty()) {
                    clearAllPotionEffects(player);
                    return;
                }
                for (String id : PotionEffectClearPolicy.matchingActiveEffects(activeChartPotionEffects, requestedEffects, false, true)) {
                    clearPotionEffectValue(player, id);
                }
                return;
            }
            com.google.gson.JsonElement effectValue = effect == null ? null : effect.get("effects");
            if (effectValue == null) effectValue = properties.get("effects");
            boolean explicitList = effectValue != null;
            if (explicitList && effectValue.isJsonPrimitive()) {
                Set<String> requestedEffects;
                try {
                    requestedEffects = Set.of(potionIdentifier(effectValue.getAsString()).toString());
                } catch (RuntimeException ignored) {
                    requestedEffects = Set.of();
                }
                for (String id : PotionEffectClearPolicy.matchingActiveEffects(activeChartPotionEffects, requestedEffects, false, true)) {
                    clearPotionEffectValue(player, id);
                }
                return;
            }
            if (!explicitList) {
                clearAllPotionEffects(player);
                return;
            }
            for (String id : PotionEffectClearPolicy.matchingActiveEffects(activeChartPotionEffects, Set.of(), true, false)) {
                clearPotionEffectValue(player, id);
            }
        }
        private void clearAllPotionEffects(ServerPlayerEntity player) {
            if(editorReturnPreview!=null){resetChartPotionEffects(player);return;}
            for (net.minecraft.entity.effect.StatusEffectInstance activeEffect : new java.util.ArrayList<>(player.getStatusEffects())) {
                player.removeStatusEffect(activeEffect.getEffectType());
            }
            potionEnds.clear();
            activeChartPotionEffects.clear();
            originalStatusEffectsById.clear();
        }
        private void clearPotionEffectValue(ServerPlayerEntity player, String type) {
            try {
                net.minecraft.util.Identifier id = potionIdentifier(type);
                potionEnds.remove(id.toString());
                if (!activeChartPotionEffects.remove(id.toString())) return;
                var entry = net.minecraft.registry.Registries.STATUS_EFFECT.getEntry(id).orElse(null);
                if (entry == null) LOGGER.warn("Unknown RhythMC potion effect to clear '{}': {}", type, type);
                else {
                    if (player.hasStatusEffect(entry)) player.removeStatusEffect(entry);
                    restoreOriginalPotionEffect(player, id);
                }
            } catch (RuntimeException exception) {
                LOGGER.warn("Failed to clear RhythMC potion effect '{}': {}", type, exception);
            }
        }
        private void resetChartPotionEffects(ServerPlayerEntity player) {
            for (String effectId : PotionEffectClearPolicy.matchingActiveEffects(activeChartPotionEffects, Set.of(), true, false)) {
                net.minecraft.util.Identifier id = potionIdentifier(effectId);
                var entry = net.minecraft.registry.Registries.STATUS_EFFECT.getEntry(id).orElse(null);
                if (entry != null && player.hasStatusEffect(entry)) player.removeStatusEffect(entry);
                restoreOriginalPotionEffect(player, id);
            }
            potionEnds.clear();
            activeChartPotionEffects.clear();
        }
        private void restoreOriginalPotionEffect(ServerPlayerEntity player, net.minecraft.util.Identifier id) {
            net.minecraft.entity.effect.StatusEffectInstance original = originalStatusEffectsById.get(id);
            if (original == null) return;
            if (original.isInfinite()) {
                player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(original));
                return;
            }
            long elapsedTicks = Math.max(0L, world.getTime() - originalStatusEffectsCapturedAtTick);
            int remainingTicks = (int) Math.max(0L, original.getDuration() - elapsedTicks);
            if (remainingTicks == 0) return;
            player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(original.getEffectType(), remainingTicks,
                    original.getAmplifier(), original.isAmbient(), original.shouldShowParticles(), original.shouldShowIcon()));
        }
        private void applyInitialChartState() {
            String timeValue = chart.initialTime == null ? "" : chart.initialTime.trim();
            if (!timeValue.isEmpty() && !timeValue.equals("不设置")) {
                long time = openingTime(timeValue, world.getTimeOfDay());
                time = TimeFade.wrap(time);
                worldTime = time;
                lastShownTime = (int) time;
                world.setTimeOfDay(time);
                broadcastWorldTime(world, time, world.getGameRules().getValue(GameRules.ADVANCE_TIME));
            }
            applyInitialWeather();
        }
        private void applyInitialWeather() {
            String weather = chart.initialWeather == null ? "" : chart.initialWeather.trim().toUpperCase(java.util.Locale.ROOT);
            if (!weather.isEmpty() && !weather.equals("不设置")) {
                WeatherOptions.Option option = WeatherOptions.parse(weather);
                if (option == null || !option.configured()) return;
                currentWeather = option;
                weatherChanged = true;
                setWorldWeather(world, option.precipitating() ? 0 : Integer.MAX_VALUE,
                        Integer.MAX_VALUE, option.precipitating(), option.thunder());
            }
        }
        private static Formatting initialGlowFormatting(String value) {
            String code = GlowColors.code(value);
            return code == null ? Formatting.WHITE : Formatting.valueOf(code);
        }
        private void applyTime(ServerPlayerEntity player, JsonObject effect) {
            long time = TimeFade.wrap(effectLong(effect, "time", effectLong(effect, "timeOfDay", effectLong(effect, "worldTime", effectLong(effect, "value", world.getTimeOfDay())))));
            if (effectDouble(effect, "durationBeats", 0.0) > 0.0) {
                worldTime = time;
                lastShownTime = Integer.MIN_VALUE;
                updateTimeEffect(player, effectDouble(effect, "beat", 0.0));
                return;
            }
            worldTime = time;
            lastShownTime = (int) time;
            world.setTimeOfDay(time);
            broadcastWorldTime(world, time, world.getGameRules().getValue(GameRules.ADVANCE_TIME));
        }
        private void updateTimeEffect(ServerPlayerEntity player, double beat) {
            if (worldTime == null) return;
            JsonObject active = latestTimeEffectAt(beat);
            if (active == null) {
                long shown = worldTime;
                lastShownTime = (int) shown;
                world.setTimeOfDay(shown);
                broadcastWorldTime(world, shown, world.getGameRules().getValue(GameRules.ADVANCE_TIME));
                return;
            }
            double durationBeats = effectDouble(active, "durationBeats", 0.0);
            long shown;
            if (durationBeats > 0.0 && Double.isFinite(durationBeats)) {
                double startBeat = effectDouble(active, "beat", 0.0);
                double progress = (beat - startBeat) / durationBeats;
                long from = timeOrigins.get(active);
                long target = TimeFade.wrap(effectLong(active, "time", effectLong(active, "timeOfDay", world.getTimeOfDay())));
                shown = TimeFade.at(from, target, TimeFade.Direction.parse(effectString(active, "direction", "CLOCKWISE")), progress);
            } else {
                shown = TimeFade.wrap(effectLong(active, "time", effectLong(active, "timeOfDay", world.getTimeOfDay())));
            }
            worldTime = shown;
            lastShownTime = (int) shown;
            world.setTimeOfDay(shown);
            broadcastWorldTime(world, shown, world.getGameRules().getValue(GameRules.ADVANCE_TIME));
        }
        private JsonObject latestTimeEffectAt(double beat) {
            int lo=0, hi=timeEffects.size();
            while(lo<hi){int mid=(lo+hi)>>>1;if(effectDouble(timeEffects.get(mid),"beat",Double.POSITIVE_INFINITY)<=beat)lo=mid+1;else hi=mid;}
            return lo==0?null:timeEffects.get(lo-1);
        }
        private static long openingTime(String value,long fallback){
            if(value==null)return fallback;
            return switch(value.trim()){
                case "日出"->0L;case "正午"->6000L;case "日落"->12000L;case "午夜"->18000L;
                default->{try{yield Long.parseLong(value.trim());}catch(NumberFormatException ignored){yield fallback;}}
            };
        }
        private void resetClientTime(ServerPlayerEntity player) {
            resetWorldTime(player);
        }
        private void resetWorldTime(ServerPlayerEntity player) {
            if (worldTime == null) return;
            worldTime = null;
            lastShownTime = Integer.MIN_VALUE;
            world.setTimeOfDay(originalWorldTimeOfDay);
            broadcastWorldTime(world, world.getTimeOfDay(), world.getGameRules().getValue(GameRules.ADVANCE_TIME));
        }
        private void applyWeather(JsonObject effect) {
            String weather = effectString(effect, "weather", effectString(effect, "type", "clear")).trim().toUpperCase(java.util.Locale.ROOT);
            WeatherOptions.Option option = WeatherOptions.parse(weather);
            if (option == null || !option.configured()) return;
            currentWeather = option;
            weatherChanged = true;
            setWorldWeather(world, option.precipitating() ? 0 : Integer.MAX_VALUE,
                    Integer.MAX_VALUE, option.precipitating(), option.thunder());
        }
        private void resetWorldWeather() {
            if (!weatherChanged) return;
            weatherChanged = false;
            currentWeather = WeatherOptions.CLEAR;
            long elapsedTicks = Math.max(0L, world.getTime() - originalWeatherCapturedAtTick);
            int clearTime = Math.max(0, originalClearWeatherTime - (int) Math.min(Integer.MAX_VALUE, elapsedTicks));
            int rainTime = Math.max(0, originalRainTime - (int) Math.min(Integer.MAX_VALUE, elapsedTicks));
            int thunderTime = Math.max(0, originalThunderTime - (int) Math.min(Integer.MAX_VALUE, elapsedTicks));
            setWorldWeather(world, clearTime, originalThundering ? thunderTime : rainTime, originalRaining, originalThundering);
        }
        private void captureOriginalWorldWeather() {
            var properties = (ServerWorldProperties) world.getLevelProperties();
            originalClearWeatherTime = properties.getClearWeatherTime();
            originalRainTime = properties.getRainTime();
            originalThunderTime = properties.getThunderTime();
            originalRaining = world.isRaining();
            originalThundering = world.isThundering();
            originalWeatherCapturedAtTick = world.getTime();
        }
        private void restoreWorldWeatherAtBeat(double beat) {
            JsonObject latestWeather = null;
            for (JsonObject effect : effects) {
                if (!effectType(effect).equals("WEATHER")) continue;
                if (effectDouble(effect, "beat", Double.POSITIVE_INFINITY) > beat) break;
                latestWeather = effect;
            }
            if (latestWeather != null) applyWeather(latestWeather);
        }
        private void emitWeatherParticles(ServerPlayerEntity player) {
            if (!currentWeather.precipitating()) return;
            var particle = currentWeather.snow()
                    ? net.minecraft.particle.ParticleTypes.SNOWFLAKE
                    : net.minecraft.particle.ParticleTypes.RAIN;
            int count = currentWeather.snow() ? 20 : 28;
            world.spawnParticles(player, particle, true, true,
                    player.getX(), player.getY() + 6.0, player.getZ(), count,
                    4.5, 1.0, 4.5, 0.01);
        }
        private double calculateNoteEndSeconds() {
            double end = chart.durationSeconds;
            for (double noteTime : noteTimes.values()) if (Double.isFinite(noteTime)) end = Math.max(end, noteTime);
            for (HoldInterval interval : holdIntervals) {
                end = Math.max(end, score.secondsAt(interval.endBeat()));
            }
            return Math.max(0.0, end);
        }
        private double effectSeconds(JsonObject effect) {
            if (effect == null || !effect.has("beat")) return Double.POSITIVE_INFINITY;
            try {
                return score.secondsAt(effect.get("beat").getAsDouble());
            } catch (RuntimeException ignored) {
                return Double.POSITIVE_INFINITY;
            }
        }
        private TextDisplayBootstrap.ScrubIndex scrubIndex;
        private Map<String,TextDisplayEventFold.State> sampledCaptions=Map.of();
        private PlaybackTextDisplayEntity retainedCaption;

        private void initializeTextDisplays(double songTime) {
            boolean stage=editorReturnPreview!=null;
            if(stage && scrubIndex==null)scrubIndex=new TextDisplayBootstrap.ScrubIndex(effects,effectTimes,this::textEffectEnd);
            var states=stage?scrubIndex.at(songTime):TextDisplayBootstrap.foldUntil(effects,effectTimes,songTime,this::textEffectEnd);
            if(stage) {
                Set<String> stale=new java.util.HashSet<>(textDisplays.keySet());
                stale.addAll(textDisplayAnchors.keySet());
                stale.addAll(pendingCaptions.keySet());
                stale.addAll(textDisplayTracks.keySet());
                stale.removeAll(states.keySet());
                stale.forEach(this::removeCaption);
            }
            for (var entry : states.entrySet()) {
                String id=entry.getKey();
                TextDisplayEventFold.State state=entry.getValue();
                if(stage){
                    // Static artwork often spans hundreds of primitives. Do not re-send
                    // their glyphs, poses or interpolation epochs on every pointer sample.
                    var live=textDisplays.get(id);
                    if(state==sampledCaptions.get(id) && state.synchronizationIndex()<0
                            && live!=null && !live.isRemoved())continue;
                    // Reset logical channels independently of the live entity. A blank base
                    // may gain glyphs later in this same sample. Never publish a blank frame.
                    retainedCaption=textDisplays.remove(id);
                    var previous = sampledCaptions.get(id);
                    if (retainedCaption != null && (previous == null || previous.displayIndex() != state.displayIndex()))
                        retainedCaption.captionToken = null;
                    removeCaption(id);
                }
                try {
                    restoreCaption(entry,songTime);
                } finally {
                    if(retainedCaption!=null)releaseTextDisplay(retainedCaption);
                    retainedCaption=null;
                }
            }
            if(stage)sampledCaptions=states;
        }

        private void restoreCaption(Map.Entry<String,TextDisplayEventFold.State> entry,double songTime){
            var state=entry.getValue();
            int baseIndex = state.displayIndex();
            if (baseIndex >= 0) {
                JsonObject base = effects.get(baseIndex);
                applyTextEffect(base, true, effectTimes.get(baseIndex), songTime, entry.getKey());
            }
            for (int transformIndex : state.transformIndexes()) {
                JsonObject transform = effects.get(transformIndex);
                applyTextEffect(transform, true, effectTimes.get(transformIndex), songTime, entry.getKey());
            }
            if (state.synchronizationIndex() >= 0) {
                int synchronizationIndex = state.synchronizationIndex();
                JsonObject synchronization = effects.get(synchronizationIndex);
                applyTextEffect(synchronization, true, effectTimes.get(synchronizationIndex), songTime, entry.getKey());
            }
        }

        private double framePosition(int track, boolean visual) {
            var positions = visual ? visualTrackPositions : sourceTrackPositions;
            return positions.computeIfAbsent(track, id -> score.position(id, visual ? frameBeat : currentPlaybackBeat));
        }
        private double relativeDistance(ChartManifest.Note note, boolean visual) {
            return notePositions.computeIfAbsent(note.id, id -> score.position(note.trackId, note.beat)) - framePosition(note.trackId, visual);
        }
        private void applyNotePose(DisplayEntity.BlockDisplayEntity display, ChartManifest.Note note, double seconds, double travel, boolean firstFrame) {
            var entity = (PlaybackBlockDisplayEntity) display;
            double beat = firstFrame ? score.beatAt(seconds) : frameBeat;
            var track = firstFrame ? score.track(note.trackId).poseAt(beat)
                    : frameTracks.computeIfAbsent(note.trackId, id -> score.track(id).poseAt(beat));
            entity.lastPose = StageNoteFrame.apply(display, score, note, beat, travel, judgeCenter,
                    firstFrame ? null : entity.lastPose, track, noteHorizon());
        }
        private void clearTextDisplays() {
            sampledCaptions=Map.of();
            for (var display : textDisplays.values()) {
                CaptionFrames.end(display.getId());
                display.discard();
            }
            textDisplays.clear();
            textDisplayPool.forEach(display -> display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED));
            textDisplayPool.clear();
            pendingSpawns.clear();
            pendingCaptions.clear();
            textDisplayAnchors.clear();
            textDisplayLastPoses.clear();
            textDisplayTracks.clear();
            textDisplayExpiresAtSeconds.clear();
            textDisplaySyncUntilSeconds.clear();
        }
        private void updateTextDisplays(double songTime, double displaySeconds, boolean updatePoses) {
            for (var it = textDisplayExpiresAtSeconds.entrySet().iterator(); it.hasNext();) {
                var expiry = it.next();
                if (songTime >= expiry.getValue()) {
                    it.remove();
                    removeCaption(expiry.getKey());
                }
            }
            // Static captions (including baked picture primitives) have no
            // per-frame pose work. Expiries must still run while paused.
            if (!textDisplayTracks.isEmpty()) updateCaptionPoses(songTime, displaySeconds, updatePoses);
            // A base, all of its same-tick edits and track sync must reach the
            // client together. Never show the initial text before its seek sample.
            while (!pendingSpawns.isEmpty()) {
                var display = pendingSpawns.removeFirst();
                if (display.isRemoved()) continue;
                if (world.spawnEntity(display)) {
                    display.spawned = true;
                    diagnostics.recordGeneratedEntity();
                } else {
                    CaptionFrames.end(display.getId());
                    display.discard();
                    textDisplays.values().remove(display);
                }
            }
        }
        private void updateCaptionPoses(double songTime, double displaySeconds, boolean updatePoses) {
            double beat = updatePoses ? score.beatAt(displaySeconds) : 0;
            long poseUpdateId = ++textDisplayPoseUpdateId;
            for (var iterator = textDisplayTracks.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                String id = entry.getKey();
                Double syncUntil = textDisplaySyncUntilSeconds.get(id);
                if (syncUntil != null && songTime >= syncUntil) {
                    textDisplaySyncUntilSeconds.remove(id);
                    iterator.remove();
                    continue;
                }
                if (!updatePoses) continue;
                PlaybackTextDisplayEntity display = textDisplays.get(id);
                if (display != null && textDisplayAnchors.containsKey(id)) {
                    Integer track = entry.getValue();
                    TrackPlayback.Prepared profile = score.track(track);
                    TrackPlayback.PoseBuffer pose = textDisplayPoseBuffers.computeIfAbsent(track, ignored -> new TrackPlayback.PoseBuffer());
                    if (!pose.isEvaluated(poseUpdateId)) {
                        profile.fillPoseAt(beat, pose);
                        pose.markEvaluated(poseUpdateId);
                    }
                    double[] previousPose = textDisplayLastPoses.get(id);
                    if (previousPose == null) {
                        previousPose = new double[9];
                        textDisplayLastPoses.put(id, previousPose);
                    }
                    if (!sameTextDisplayPose(previousPose, pose)) {
                        smoothText(display,editorReturnPreview!=null && runtime.isPaused()?0:1);
                        setBufferedTextDisplayPose(display, pose);
                        previousPose[0] = pose.x(); previousPose[1] = pose.y(); previousPose[2] = pose.z();
                        previousPose[3] = pose.rotationX(); previousPose[4] = pose.rotationY(); previousPose[5] = pose.rotationZ();
                        previousPose[6] = pose.scaleX(); previousPose[7] = pose.scaleY(); previousPose[8] = pose.scaleZ();
                    }
                }
            }
        }
        private double textEffectEnd(JsonObject effect, double startSeconds) {
            return score.endSeconds(startSeconds, effectDouble(effect, "durationBeats", 0), effectDouble(effect, "duration", 0));
        }
        // Legacy charts often create an empty anchor, style it, then write the first glyph.
        // Keep the latest value of each channel without spawning an invisible world entity.
        private static final class CaptionSeed {
            private JsonObject pose;
            private int width = 200, background;
            private byte opacity = (byte) 255;
            private boolean shadow, glow;

            CaptionSeed(JsonObject base) {
                pose = base;
                if (base == null) return;
                width = Math.clamp(effectInt(base, "lineWidth", 200), 1, 4096);
                background = textDisplayBackground(base);
                opacity = textDisplayOpacity(base, "opacity", effectInt(base, "targetOpacity", 255));
                shadow = effectBoolean(base, "shadowed", false);
                glow = effectBoolean(base, "glowing", false);
            }

            void accept(String channel, JsonObject effect) {
                switch (channel) {
                    case "BACKGROUND_COLOR" -> background = textDisplayBackground(effect);
                    case "OPACITY" -> opacity = textDisplayOpacity(effect, "targetOpacity", effectInt(effect, "opacity", 255));
                    case "SHADOW" -> shadow = effectBoolean(effect, "shadowed", true);
                    case "GLOWING" -> glow = effectBoolean(effect, "glowing", true);
                    case "LINEAR_TRANSFORMATION" -> pose = effect;
                }
            }

            void write(DisplayEntity.TextDisplayEntity display, String value, JsonObject text) {
                display.setLineWidth(width);
                display.setTextOpacity(opacity);
                display.setBackground(background);
                setTextDisplayShadow(display, shadow);
                display.setBillboardMode(DisplayEntity.BillboardMode.FIXED);
                writeGlyphs(display, value, text);
            }
        }

        private static void writeGlyphs(DisplayEntity.TextDisplayEntity display, String value, JsonObject text) {
            Text glyphs = coloredText(value, textDisplayColor(text));
            if (display instanceof PlaybackTextDisplayEntity live)
                glyphs = CaptionFrames.stamp(glyphs, live.captionToken);
            display.setText(glyphs);
            display.setInvisible(value.isBlank() || display.getTextOpacity() == 0);
        }

        private void removeCaption(String id) {
            PlaybackTextDisplayEntity display = textDisplays.remove(id);
            if (display != null) releaseTextDisplay(display);
            pendingCaptions.remove(id);
            textDisplayAnchors.remove(id);
            textDisplayLastPoses.remove(id);
            textDisplayTracks.remove(id);
            textDisplaySyncUntilSeconds.remove(id);
            textDisplayExpiresAtSeconds.remove(id);
        }

        private void showCaption(String id, CaptionSeed seed, JsonObject text, String value, boolean bootstrap) {
            double[] position = textDisplayAnchors.computeIfAbsent(id, ignored -> new double[]{0, 1.5, 0});
            double[] rotation = effectVector(seed.pose, "rotation", new double[]{0, 0, 0});
            double[] scale = effectVector(seed.pose, "scale", new double[]{1, 1, 1});
            PlaybackTextDisplayEntity display = textDisplays.get(id);
            if(retainedCaption!=null && !retainedCaption.isRemoved() && display==null) {
                display=retainedCaption;
                retainedCaption=null;
                textDisplays.put(id,display);
            }
            if (display != null && display.isRemoved()) {
                CaptionFrames.end(display.getId());
                display = null;
            }
            if (display == null) display = acquireTextDisplay(id);
            if (display.captionToken == null || !bootstrap)
                display.captionToken = CaptionFrames.begin(display.getId(), editorReturnPreview == null ? null : id);
            ensureEffectPreviewDisplayRange(display);
            seed.write(display, value, text);
            display.setGlowing(seed.glow);
            display.resetTick = world.getServer().getTicks();
            setTextDisplayTransform(judgeCenter, display, position, rotation, scale);
            textDisplayLastPoses.put(id, new double[]{position[0], position[1], position[2], rotation[0], rotation[1], rotation[2], scale[0], scale[1], scale[2]});
            smoothText(display, bootstrap ? 0 : 1);
        }

        private void applyTextEffect(JsonObject effect, boolean bootstrap, double effectTime, double targetTime, String id) {
            if(!bootstrap && !sampledCaptions.isEmpty())sampledCaptions.remove(id);
            String type = effectType(effect);
            try {
                if (type.equals("TEXT_DISPLAY_REMOVE") || type.equals("REMOVE_HOLOGRAM")) {
                    removeCaption(id);
                    return;
                }
                if (textDisplayExpiresAtSeconds.getOrDefault(id, Double.POSITIVE_INFINITY) <= effectTime)
                    removeCaption(id);
                if (type.equals("TEXT_DISPLAY_EFFECT")) {
                    applyTextDisplayTransformation(id, effect, bootstrap, effectTime, targetTime);
                    return;
                }
                if (type.equals("TEXT_DISPLAY_DESYNC_TRACK")) {
                    textDisplayTracks.remove(id);
                    textDisplaySyncUntilSeconds.remove(id);
                    return;
                }
                if (type.equals("TEXT_DISPLAY_SYNC_TRACK")) {
                    int track = effectInt(effect, "track", 0);
                    textDisplayTracks.put(id, track);
                    double expiresAt = textEffectEnd(effect, effectTime);
                    if (expiresAt == Double.POSITIVE_INFINITY) textDisplaySyncUntilSeconds.remove(id);
                    else if (expiresAt > targetTime) textDisplaySyncUntilSeconds.put(id, expiresAt);
                    else {
                        textDisplaySyncUntilSeconds.remove(id);
                        textDisplayTracks.remove(id);
                    }
                    return;
                }
                String value = TextDisplayBootstrap.displayText(effect);
                double expiresAt = textEffectEnd(effect, effectTime);
                if (expiresAt <= targetTime) {
                    removeCaption(id);
                    return;
                }
                if (value.isBlank()) removeCaption(id);
                String positionKey = type.equals("HOLOGRAM") ? "location" : "position";
                textDisplayAnchors.put(id, relativeTextDisplayPosition(effect, positionKey));
                if (Double.isFinite(expiresAt)) textDisplayExpiresAtSeconds.put(id, expiresAt);
                else textDisplayExpiresAtSeconds.remove(id);
                CaptionSeed seed = new CaptionSeed(effect);
                if (value.isBlank()) pendingCaptions.put(id, seed);
                else {
                    pendingCaptions.remove(id);
                    showCaption(id, seed, effect, value, bootstrap);
                }
            } catch (RuntimeException exception) {
                LOGGER.error("Failed to apply RhythMC text or hologram effect: type={}, id={}, beat={}", type, id, effectDouble(effect, "beat", -1.0), exception);
                removeCaption(id);
            }
        }
        private PlaybackTextDisplayEntity acquireTextDisplay(String id) {
            boolean picture=CanvasPicture.part(id);
            // Metadata and movement are separate packets. Never collapse the blank
            // snapshot and the next assignment into one tick, even on a dense cut.
            int tick = world.getServer().getTicks();
            PlaybackTextDisplayEntity display = null;
            while (!textDisplayPool.isEmpty() && tick - textDisplayPool.getFirst().releasedTick >= 2) {
                var candidate = textDisplayPool.removeFirst();
                if (!candidate.isRemoved()) {
                    display = candidate;
                    break;
                }
            }
            if (display == null) {
                diagnostics.recordPoolMiss();
                display = new PlaybackTextDisplayEntity(world);
                display.addCommandTag("rhythmc_effect:" + ownerId + ":" + chart.id);
                pendingSpawns.addLast(display);
            } else {
                diagnostics.recordPoolHit();
            }
            display.picture = picture;
            textDisplays.put(id, display);
            return display;
        }
        private void releaseTextDisplay(PlaybackTextDisplayEntity display) {
            CaptionFrames.end(display.getId());
            display.captionToken = null;
            if (display.isRemoved()) return;
            // A paused client may otherwise keep drawing the pooled entity until
            // the next metadata update. In-range captions are retained by ID above.
            if (!display.spawned || (editorReturnPreview!=null && runtime.isPaused()) || textDisplayPool.size() >= MAX_IDLE_CAPTIONS) {
                display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
                return;
            }
            display.setInvisible(true);
            display.setGlowing(false);
            display.setDisplayFlags((byte) 0);
            display.setText(Text.empty());
            display.setTextOpacity((byte) 0);
            smoothText(display, 0);
            display.setBackground(0);
            display.releasedTick = world.getServer().getTicks();
            textDisplayPool.addLast(display);
            diagnostics.recordRecycledEntity();
        }
        private static boolean sameTextDisplayPose(double[] left, TrackPlayback.PoseBuffer right) {
            DisplayPose pose = DisplayPose.from(left);
            return pose != null && pose.matches(right);
        }

        private void smoothText(PlaybackTextDisplayEntity display,int ticks){
            // Spawn, background, opacity and follow can all run in the same server tick.
            // Never interpolate that first snapshot from the previous pooled caption.
            if(display.resetTick == world.getServer().getTicks())ticks=0;
            display.setTeleportDuration(Math.clamp(ticks,0,59));
            display.setInterpolationDuration(ticks);
            display.setStartInterpolation(0);
        }
        private void setBufferedTextDisplayPose(PlaybackTextDisplayEntity display, TrackPlayback.PoseBuffer pose) {
            display.pose(judgeCenter,pose.x(),pose.y(),pose.z(),pose.rotationX(),pose.rotationY(),pose.rotationZ(),
                    pose.scaleX(),pose.scaleY(),pose.scaleZ());
        }
        private void applyTextDisplayTransformation(String id, JsonObject effect, boolean bootstrap, double effectTime, double targetTime) {
            PlaybackTextDisplayEntity display = textDisplays.get(id);
            String transformation = effectString(effect, "type", "").toUpperCase(java.util.Locale.ROOT);
            if (display == null || display.isRemoved()) {
                CaptionSeed seed = pendingCaptions.computeIfAbsent(id, ignored -> new CaptionSeed(null));
                if ("TEXT".equals(transformation)) {
                    String value = TextDisplayBootstrap.displayText(effect);
                    if (!value.isBlank()) {
                        pendingCaptions.remove(id);
                        showCaption(id, seed, effect, value, bootstrap);
                    }
                } else {
                    seed.accept(transformation, effect);
                    if ("LINEAR_TRANSFORMATION".equals(transformation))
                        textDisplayAnchors.put(id, effectVector(effect, "position", new double[]{0, 1.5, 0}));
                }
                return;
            }
            switch (transformation) {
                case "TEXT" -> {
                    writeGlyphs(display, TextDisplayBootstrap.displayText(effect), effect);
                    smoothText(display,bootstrap ? 0 : 1);
                }
                case "SHADOW" -> setTextDisplayShadow(display, effectBoolean(effect, "shadowed", true));
                case "OPACITY" -> {
                    byte opacity = textDisplayOpacity(effect, "targetOpacity", effectInt(effect, "opacity", 255));
                    smoothText(display,bootstrap?0:1);
                    display.setTextOpacity(opacity);
                    display.setInvisible(opacity == 0 || display.getText().getString().isBlank());
                }
                case "BACKGROUND_COLOR" -> { smoothText(display,bootstrap?0:1);display.setBackground(textDisplayBackground(effect)); }
                case "GLOWING" -> display.setGlowing(effectBoolean(effect, "glowing", true));
                case "LINEAR_TRANSFORMATION" -> {
                    double[] position = effectVector(effect, "position", new double[]{0.0, 1.5, 0.0});
                    double[] rotation = effectVector(effect, "rotation", new double[]{0.0, 0.0, 0.0});
                    double[] scale = effectVector(effect, "scale", new double[]{1.0, 1.0, 1.0});
                    setTextDisplayTransform(judgeCenter, display, position, rotation, scale);
                    textDisplayLastPoses.put(id, new double[]{position[0], position[1], position[2], rotation[0], rotation[1], rotation[2], scale[0], scale[1], scale[2]});
                    double end = textEffectEnd(effect, effectTime);
                    int ticks = Double.isFinite(end) ? millisecondsToPotionTicks((end - targetTime) * 1000.0 / rate) : 0;
                    smoothText(display,bootstrap ? 0 : Math.max(1,ticks));
                    textDisplayAnchors.put(id, position.clone());
                }
                default -> LOGGER.warn("Unknown RhythMC text display transformation '{}'", transformation);
            }
        }
        private void applyArena(JsonObject effect) {
            String arena = effectString(effect, "arena", "").trim();
            if (arena.isBlank()) return;
            String sceneId = isSceneId(arena) ? arena : chart.arenaBindings == null ? null : chart.arenaBindings.get(arena);
            if (!isSceneId(sceneId)) {
                LOGGER.warn("Arena effect requires a stable RMA scene ID: {}", arena);
                return;
            }
            try {
                queueArenaScene(sceneId);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Failed to queue RhythMC arena effect '{}'", arena, exception);
            }
        }
        private void queueArenaScene(String sceneId) throws IOException {
            if(trial!=null && trial.setup.basic())return;
            if (sceneId.equals(activeSceneId)) return;
            var task = stageTask(world.getServer(), chart, sceneId, sessionId);
            SCENE_IMPORT_TASKS.removeIf(pending -> sessionId.equals(pending.playbackSessionId) && pending.writeCursor == 0 && pending.clearCursor == 0);
            activeSceneId = sceneId;
            sceneChanged = true;
            if(editorReturnPreview==null)clearHiddenNotesForArenaSwitch();
            queueStageTask(task);
        }
        private void launchFireworks(JsonObject effect) {
            JsonElement locations = effectValue(effect, "locations");
            if (locations != null && locations.isJsonArray()) {
                for (JsonElement location : locations.getAsJsonArray()) {
                    if (!location.isJsonArray() || location.getAsJsonArray().size() < 3) continue;
                    JsonArray vector = location.getAsJsonArray();
                    try {
                        launchFirework(
                                judgeCenter.x() + vector.get(0).getAsDouble(),
                                judgeCenter.y() + vector.get(1).getAsDouble(),
                                judgeCenter.z() + vector.get(2).getAsDouble(),
                                effect);
                    } catch (RuntimeException exception) {
                        LOGGER.warn("Ignoring invalid RhythMC firework location", exception);
                    }
                }
                return;
            }
            launchFirework(
                    effectDouble(effect, "x", judgeCenter.x()),
                    effectDouble(effect, "y", judgeCenter.y()),
                    effectDouble(effect, "z", judgeCenter.z()), effect);
        }
        private void launchFirework(double x, double y, double z, JsonObject effect) {
            int color = effectColor(effect);
            ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
            IntArrayList colors = new IntArrayList();
            com.google.gson.JsonElement colorValues = effect != null && effect.has("colors") ? effect.get("colors") : effectProperties(effect).get("colors");
            if (colorValues != null && colorValues.isJsonArray()) {
                for (com.google.gson.JsonElement value : colorValues.getAsJsonArray()) {
                    try { colors.add(value.isJsonArray() ? colorArray(value.getAsJsonArray(), 0xFFFFFF, false) : value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsInt() & 0xFFFFFF : parseEffectColor(value.getAsString())); }
                    catch (RuntimeException ignored) { }
                }
            }
            if (colors.isEmpty()) colors.add(color & 0xFFFFFF);
            IntArrayList fadeColors = new IntArrayList();
            com.google.gson.JsonElement fadeValues = effect != null && effect.has("fadeColors") ? effect.get("fadeColors") : effectProperties(effect).get("fadeColors");
            if (fadeValues != null && fadeValues.isJsonArray()) {
                for (com.google.gson.JsonElement value : fadeValues.getAsJsonArray()) {
                    try { fadeColors.add(value.isJsonArray() ? colorArray(value.getAsJsonArray(), 0xFFFFFF, false) : value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsInt() & 0xFFFFFF : parseEffectColor(value.getAsString())); }
                    catch (RuntimeException ignored) { }
                }
            }
            String shape = effectString(effect, "shape", effectString(effect, "type", "BURST")).toUpperCase(java.util.Locale.ROOT);
            FireworkExplosionComponent.Type explosionType;
            try { explosionType = FireworkExplosionComponent.Type.valueOf(shape); }
            catch (IllegalArgumentException ignored) { explosionType = FireworkExplosionComponent.Type.BURST; }

            FireworkExplosionComponent explosion = new FireworkExplosionComponent(
                    explosionType, colors, fadeColors, effectBoolean(effect, "trail", true), effectBoolean(effect, "flicker", true));
            int power = Math.max(0, Math.min(127, effectInt(effect, "power", 1)));
            int count = Math.max(1, Math.min(16, effectInt(effect, "count", 1)));
            stack.set(DataComponentTypes.FIREWORKS, new FireworksComponent(power, java.util.List.of(explosion)));
            for (int index = 0; index < count; index++) {
                double offset = index * .17;
                ItemStack item = index == 0 ? stack : stack.copy();
                FireworkRocketEntity rocket;
                if (editorReturnPreview == null) rocket = new FireworkRocketEntity(world, x + offset, y, z + offset, item);
                else {
                    rocket = new FireworkRocketEntity(world, x + offset, y, z + offset, item) {
                        @Override public boolean shouldSave() { return false; }
                    };
                    if (editorFireworks == null) editorFireworks = new java.util.ArrayList<>();
                    editorFireworks.removeIf(FireworkRocketEntity::isRemoved);
                    editorFireworks.add(rocket);
                }
                world.spawnEntity(rocket);
            }
        }

        private List<FireworkRocketEntity> editorFireworks;
        private void clearEditorFireworks() {
            if (editorFireworks == null) return;
            for (var rocket : editorFireworks) if (!rocket.isRemoved()) rocket.discard();
            editorFireworks.clear();
        }

        private boolean shouldUpdateDisplayPositions(long serverTick) {
            if (lastDisplayUpdateTick != Long.MIN_VALUE
                    && serverTick < lastDisplayUpdateTick + PLAYBACK_DISPLAY_UPDATE_INTERVAL_TICKS) return false;
            lastDisplayUpdateTick = serverTick;
            return true;
        }
        private DisplayEntity.BlockDisplayEntity acquire(ChartManifest.Note note, double seconds, double distance) {
            DisplayEntity.BlockDisplayEntity display = notePool.take(world.getServer().getTicks());
            boolean fresh = display == null || display.isRemoved();
            if (fresh) {
                diagnostics.recordPoolMiss();
                display = new PlaybackBlockDisplayEntity(world);
            } else diagnostics.recordPoolHit();
            display.setNoGravity(true);
            display.setInvulnerable(true);
            display.setInvisible(true);
            // Keep the old dodge hidden until this pooled display is assigned another note.
            if(trial!=null){
                if(note.type==3)trial.dodgeDisplays.put(display.getId(),note.id);
                else trial.dodgeDisplays.remove(display.getId());
            }
            display.setBlockState(trial!=null && trial.setup.glass() ? (switch(note.type){
                case 1->Blocks.GLASS;case 2->Blocks.LIGHT_BLUE_STAINED_GLASS;
                case 3->Blocks.RED_STAINED_GLASS;default->Blocks.LIGHT_GRAY_STAINED_GLASS;
            }).getDefaultState():blockStateForType(note.type));
            display.setTeleportDuration(0);
            display.setInterpolationDuration(0);
            if (editorReturnPreview == null && runtime.isRunning())
                distance = score.entryTravel(note, lastVisibilityBeat, currentPlaybackBeat, distance);
            applyNotePose(display, note, seconds, distance, true);
            if (editorReturnPreview == null) StageNoteFrame.armMovement(display, noteHorizon());
            display.addCommandTag("rhythmc_preview");
            ensureEffectPreviewDisplayRange(display);
            if (fresh) {
                if (!world.spawnEntity(display)) throw new IllegalStateException("播放音符实体生成失败");
                diagnostics.recordGeneratedEntity();
            }
            // Spawn at the final position before revealing the entity to prevent origin flashes.
            display.setInvisible(false);
            return display;
        }
        private void recycle(DisplayEntity.BlockDisplayEntity display) {
            if (display.isRemoved()) return;
            world.getScoreboard().clearTeam(display.getNameForScoreboard());
            display.removeCommandTag("rhythmc_preview:" + ownerId);
            display.removeCommandTag("rhythmc_preview");
            parkStageNote(display);
            notePool.release(display, world.getServer().getTicks());
            diagnostics.recordRecycledEntity();
        }
    }
    public static ItemStack createNoteEditTool() {
        return new ItemStack(NOTE_EDIT_ITEM);
    }
    public static boolean isNoteEditTool(ItemStack stack) {
        if (stack.isOf(NOTE_EDIT_ITEM)) return true;
        if (!stack.isOf(Items.BREEZE_ROD)) return false;
        Text customName = stack.get(DataComponentTypes.CUSTOM_NAME);
        return customName != null && customName.getString().equals("修改音符");
    }
    private static ItemStack menuStack(Item item) {
        return new ItemStack(item);
    }
    private static boolean isNoteItem(ItemStack stack) {
        return stack.isOf(TAP_NOTE_ITEM) || stack.isOf(LOOK_NOTE_ITEM) || stack.isOf(HOLD_NOTE_ITEM)
                || stack.isOf(DODGE_NOTE_ITEM) || stack.isOf(Blocks.OBSERVER.asItem())
                || stack.isOf(Blocks.REDSTONE_BLOCK.asItem()) || stack.isOf(Blocks.DIAMOND_BLOCK.asItem())
                || stack.isOf(Blocks.TNT.asItem());
    }
    private static boolean isNoteBlock(net.minecraft.block.Block block) {
        return block == Blocks.OBSERVER || block == Blocks.REDSTONE_BLOCK || block == Blocks.DIAMOND_BLOCK || block == Blocks.TNT;
    }
    private static boolean pastSong(ChartManifest chart,int z) {
        return chart.durationSeconds>0 && PlaybackCoordinates.editorBeatAtBlockZ(chart,z)>
                cn.qingtianxiaoyu.rhythmcmaker.chart.EditorSongRange.limit(chart)+1e-7;
    }
    private static boolean isValidNotePosition(BlockPos pos, ChartManifest chart, ServerWorld world) {
        if (chart == null) return false;
        return isValidNotePosition(pos, chart, -1);
    }
    private static boolean isValidNotePosition(BlockPos pos, ChartManifest chart, int cachedLength) {
        int x = pos.getX();
        int z = -pos.getZ() - 3;
        return x >= laneMinX(chart) && x <= laneMaxX(chart) && pos.getY() >= 65
                && pos.getY() <= EditorTrackLayout.of(chart).maximumWorldY() && z >= 0
                && z < (cachedLength >= 0 ? cachedLength : calculateTrackLength(chart));
    }
    private static double noteHeightBase(int type) { return type == 2 ? 65.0 : 66.0; }
    private static boolean isAllowedNoteTypeAtHeight(int y, int type) {
        return type >= 0 && (y == 65 ? type == 2 : y >= 66 && y <= 65 + EditorTrackLayout.MAX_HEIGHT && type != 2);
    }
    private static int noteType(ItemStack stack) {
        if (stack.isOf(LOOK_NOTE_ITEM) || stack.isOf(Blocks.OBSERVER.asItem())) return 1;
        if (stack.isOf(HOLD_NOTE_ITEM) || stack.isOf(HOLD_GROUP_NOTE_ITEM) || stack.isOf(Blocks.DIAMOND_BLOCK.asItem())) return 2;
        if (stack.isOf(DODGE_NOTE_ITEM) || stack.isOf(Blocks.REDSTONE_BLOCK.asItem())) return 3;
        return 0;
    }
    private static boolean containsNote(ChartManifest chart, ServerWorld world, BlockPos pos) {
        return chart.notes != null && chart.notes.stream().anyMatch(note -> onActiveTrack(chart, note) && isBlockNoteAt(note, pos));
    }

    private static boolean isBlockNoteAt(ChartManifest.Note note, BlockPos pos) {
        return note != null && !NoteEditRules.usesDisplayEntity(note)
            && note.x == pos.getX() && note.y == pos.getY() && note.z == pos.getZ();
    }
    private static void removeNote(ChartManifest chart, ServerWorld world, BlockPos pos, int brokenType, ServerPlayerEntity player) {
        ChartManifest.Note broken = chart.notes.stream()
                .filter(note -> onActiveTrack(chart, note) && note.type == brokenType && isBlockNoteAt(note, pos))
                .findFirst().orElse(null);
        boolean holdGroup = broken != null && broken.type == 2 && broken.holdGroup >= 0;
        List<ChartManifest.Note> removed = HoldGroupRules.removeGroup(chart, broken);
        forgetDeletedHoldHead(chart, removed);
        for (ChartManifest.Note note : removed) {
            removeNoteDisplay(world, noteTag(chart.id, note.id));
            if (NoteEditRules.usesDisplayEntity(note)) continue;
            BlockPos notePosition = BlockPos.ofFloored(note.x, note.y, note.z);
            boolean occupied = chart.notes.stream().anyMatch(remaining -> onActiveTrack(chart, remaining) && isBlockNoteAt(remaining, notePosition));
            if (!occupied && isNoteBlock(world.getBlockState(notePosition).getBlock())) {
                world.setBlockState(notePosition, Blocks.AIR.getDefaultState(), 3);
            }
        }
        invalidateTrackSnapUndo(player.getUuid());
        try {
            saveChart(world.getServer(), chart);
            noteChange(player.getUuid(),chart,holdGroup?"删除 HOLD 组":"删除音符",removed,List.of());
            if (holdGroup && !removed.isEmpty() && ServerPlayNetworking.canSend(player, EditorDeletionNotice.ID)) {
                ServerPlayNetworking.send(player, new EditorDeletionNotice(EditorDeletionNotice.Target.HOLD, removed.size()));
            }
        } catch (IOException failure) {
            sendEditorFeedback(player, Text.literal("音符删除保存失败"));
        }
    }
    private static void repositionNotes(ChartManifest chart) {
        EditorNoteLayout.repositionNotes(chart);
    }
    private static Map<String, BlockPos> captureNotePositions(ChartManifest chart) {
        Map<String, BlockPos> positions = new java.util.HashMap<>();
        if (chart.notes == null) return positions;
        int active = activeNoteTrack(chart);
        for (ChartManifest.Note note : chart.notes) {
            if (note == null || note.trackId != active || note.id == null || NoteEditRules.usesDisplayEntity(note)) continue;
            positions.put(note.id, BlockPos.ofFloored(note.x, note.y, note.z));
        }
        return positions;
    }
    private static void clearCurrentNoteBlocks(ServerWorld world, ChartManifest chart) {
        var positions = captureNotePositions(chart);
        if (positions.isEmpty()) return;
        // Preserve first-ID lookup and the original block visitation order. Imported
        // charts can contain duplicate positions and display-only notes.
        Map<String, Integer> types = java.util.HashMap.newHashMap(positions.size());
        for (var note : chart.notes) {
            if (note != null && positions.containsKey(note.id)) types.putIfAbsent(note.id, note.type);
        }
        for (var entry : positions.entrySet()) {
            if (noteTypeForBlockState(world.getBlockState(entry.getValue())) == types.get(entry.getKey())) {
                world.setBlockState(entry.getValue(), Blocks.AIR.getDefaultState(), 3);
            }
        }
    }
    private static Set<String> noteDisplayTags(ChartManifest chart, int trackId) {
        CachedChartState state = CHART_CACHE_BY_ID.get(chart.id);
        if (state == null) {
            return Set.copyOf(cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.noteTags(chart.notes, trackId, chart.id));
        }
        synchronized (state) {
            if (state.noteDisplayTagRevision != state.revision) {
                state.noteDisplayTagIndexes.clear();
                state.noteDisplayTagRevision = state.revision;
            }
            return state.noteDisplayTagIndexes.computeIfAbsent(trackId, ignored -> Set.copyOf(
                    cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.noteTags(chart.notes, trackId, chart.id)));
        }
    }
    private static void cleanupStaleNoteDisplays(ServerWorld world, ChunkPos chunkPos) {
        ChartManifest chart = chartForWorld(world);
        if (chart == null) return;
        var bounds = new net.minecraft.util.math.Box(chunkPos.getStartX(), world.getBottomY(), chunkPos.getStartZ(),
                chunkPos.getStartX() + 16, world.getBottomY() + world.getHeight(), chunkPos.getStartZ() + 16).expand(.001);
        cleanupStaleNoteDisplays(world, chart, world.getEntitiesByClass(DisplayEntity.BlockDisplayEntity.class, bounds,
                entity -> entity.getChunkPos().equals(chunkPos)));
    }
    private static void cleanupStaleNoteDisplays(ServerWorld world, ChartManifest chart,
            List<? extends DisplayEntity.BlockDisplayEntity> displays) {
        if (displays.isEmpty()) return;
        String holdPrefix = "rhythmc_hold_fill:" + chart.id + ":";
        String notePrefix = "rhythmc_note:" + chart.id + ":";
        var swap = TRACK_SWITCHES.get(world.getRegistryKey());
        int active = swap == null ? activeNoteTrack(chart) : swap.target();
        Set<String> validTags = noteDisplayTags(chart, active);
        String generationTag = noteDisplayGenerationTag(chart.id, noteDisplayGeneration(chart));
        for (DisplayEntity.BlockDisplayEntity display : displays) {
            boolean current=false, stale=false, filler=false;
            var tags=display.getCommandTags();
            for (String tag : tags) {
                if (tag.startsWith(notePrefix)) {
                    current=true;
                    if (!validTags.contains(tag)) stale=true;
                }
                if (tag.startsWith(holdPrefix)) filler=true;
            }
            if (current) ensureEffectPreviewDisplayRange(display);
            // Untagged legacy and foreign-chart displays share the same cleanup area.
            if (stale || filler || (current ? !tags.contains(generationTag) : isWithinEditorTrackCleanupArea(display, chart))) {
                display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            }
        }
    }
    private static boolean isWithinEditorTrackCleanupArea(DisplayEntity.BlockDisplayEntity display, ChartManifest chart) {
        int maximumHalfWidth = Math.max(EditorTrackLayout.MAX_LANE_COUNT / 2 + 1, chart.noteDisplayCleanupLaneCount / 2 + 1);
        int cleanupLength = Math.max(chart.trackLength, chart.noteDisplayCleanupTrackLength);
        return display.getX() >= -maximumHalfWidth && display.getX() <= maximumHalfWidth
                && display.getY() >= 63.0 && display.getY() <= 73.0
                && display.getZ() >= -3.0 - Math.max(0, cleanupLength) && display.getZ() <= -3.0;
    }
    private static void processNoteDisplayChunkCleanupTasks(MinecraftServer server) {
        int budget = 32;
        for (var iterator = NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.iterator(); iterator.hasNext() && budget-- > 0;) {
            NoteDisplayChunkCleanup task = iterator.next();
            iterator.remove();
            ServerWorld world = server.getWorld(task.worldKey());
            if (world == null) continue;
            cleanupStaleNoteDisplays(world, task.chunkPos());
            if (task.retriesRemaining() > 0) {
                NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.add(new NoteDisplayChunkCleanup(
                        task.worldKey(), task.chunkPos(), task.retriesRemaining() - 1));
            }
        }
    }
    private static ChartManifest chartForWorld(ServerWorld world) {
        if (!isEditorWorld(world)) return null;
        ChartManifest cached = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
        if (cached != null) return cached;
        try {
            ChartManifest chart = ChartStorage.findByDimensionId(world.getServer(), world.getRegistryKey().getValue().getPath());
            if (chart != null) {
                CHART_CACHE_BY_WORLD.put(world.getRegistryKey(), chart);
                return chart;
            }
        } catch (IOException exception) {
            LOGGER.warn("Failed to resolve chart for display cleanup", exception);
        }
        return null;
    }
    private static void clearChartNoteDisplays(ServerWorld world, ChartManifest chart) {
        String prefix = "rhythmc_note:" + chart.id + ":";
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY, entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix)))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }
    private static void clearAllChartNoteDisplays(ServerWorld world) {
        String prefix = "rhythmc_note:";
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY, entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix)))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }
    private static void refreshNoteDisplays(ServerWorld world, ChartManifest chart) {
        refreshNoteDisplays(world, chart, chart.trackLength, laneCount(chart));
    }
    private static void refreshNoteDisplays(ServerWorld world, ChartManifest chart, int previousTrackLength, int previousLaneCount) {
        var task = beginNoteRefresh(world,chart,previousTrackLength,previousLaneCount,false);
        if(task!=null) EDITOR_NOTE_REFRESH_TASKS.put(world.getRegistryKey(),task);
    }
    private static EditorNoteRefreshTask beginNoteRefresh(ServerWorld world, ChartManifest chart,
            int previousTrackLength,int previousLaneCount,boolean ordered) {
        HoldGroupModel.getInstance().reconcile(chart);
        if (prepareNoteDisplayGeneration(world, chart, previousTrackLength, previousLaneCount)<1) return null;
        CHART_CACHE_BY_WORLD.put(world.getRegistryKey(), chart);
        var state = CHART_CACHE_BY_ID.get(chart.id);
        if (state != null) synchronized (state) { state.noteTargetIndex = null; state.trackFootprint = null; }
        return new EditorNoteRefreshTask(chart,ordered);
    }
    private static void processEditorNoteRefreshTasks(MinecraftServer server) {
        for (var iterator = EDITOR_NOTE_REFRESH_TASKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ServerWorld world = server.getWorld(entry.getKey());
            if (world == null) {
                iterator.remove();
                continue;
            }
            EditorNoteRefreshTask task = entry.getValue();
            int budget = EditorTrackBuildPolicy.NOTES_PER_TICK;
            long deadline = System.nanoTime() + EditorTrackBuildPolicy.NOTE_SLICE_NANOS;
            while (budget-- > 0 && task.cursor < task.notes.size() && System.nanoTime() < deadline) {
                ChartManifest.Note note = task.notes.get(task.cursor++);
                updateNoteWorldRepresentation(world, task.chart, note, note, task);
            }
            if (task.cursor >= task.notes.size()) {
                long cleanupStart = System.nanoTime();
                int halfWidth = Math.max(EditorTrackLayout.MAX_LANE_COUNT / 2 + 1, task.chart.noteDisplayCleanupLaneCount / 2 + 1);
                int cleanupLength = Math.max(task.chart.trackLength, task.chart.noteDisplayCleanupTrackLength);
                var loadedTrackBounds = new net.minecraft.util.math.Box(-halfWidth - 1, 63, -4.0 - cleanupLength,
                        halfWidth + 1, 74, -2.0);
                // Hold fillers are already in the generation snapshot. Never re-project groups here.
                String legacy = "rhythmc_hold_fill:" + task.chart.id + ":";
                cleanupStaleNoteDisplays(world, task.chart, world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                        entity -> loadedTrackBounds.intersects(entity.getBoundingBox())
                                || entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(legacy))));
                LOGGER.info("Editor note sync: notes={}, elapsedMs={}, cleanupMs={}", task.notes.size(),
                        (System.nanoTime() - task.started) / 1_000_000, (System.nanoTime() - cleanupStart) / 1_000_000);
                iterator.remove();
            }
        }
    }
    private static final class EditorNoteRefreshTask {
        private final ChartManifest chart;
        private final java.util.List<ChartManifest.Note> notes;
        private final long started = System.nanoTime();
        private final Map<cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.BlockPosition, Set<String>> blockOwners;
        private final int trackLength;
        private int cursor;
        private EditorNoteRefreshTask(ChartManifest chart, boolean ordered) {
            this.chart = chart;
            int active = activeNoteTrack(chart);
            var selected = chart.notes == null ? java.util.stream.Stream.<ChartManifest.Note>empty() : chart.notes.stream()
                    .filter(n -> n != null && n.trackId == active && n.id != null && !n.id.isBlank());
            // Keep the chart's authored order. Sort the work list only, stably within each block.
            if (ordered) selected = selected.sorted(java.util.Comparator.comparingInt(n -> -(int)Math.floor(n.z)));
            this.notes = selected.toList();
            this.blockOwners = cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.blockOwners(notes, active);
            this.trackLength = notes.isEmpty() ? 0 : calculateTrackLength(chart);
        }
    }
    private static void removeNoteDisplay(ServerWorld world, String tag) {
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY, entity -> entity.getCommandTags().contains(tag))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }
    private static boolean hasFraction(double value) { return Math.abs(value - Math.rint(value)) > 0.000001; }
    private static void rebuildEditorHoldDisplays(ServerWorld world, ChartManifest chart, int trackId, int holdGroup) {
        clearEditorHoldDisplays(world, chart.id, trackId, holdGroup);
        List<ChartManifest.Note> previous = HoldGroupRules.members(chart, trackId, holdGroup).stream().map(RhythmcMaker::copyNote).toList();
        HoldGroupModel.getInstance().initializeRoles(chart);
        HoldGroupModel.getInstance().reconcileGroup(chart, trackId, holdGroup);
        List<ChartManifest.Note> current = HoldGroupRules.members(chart, trackId, holdGroup);
        for (ChartManifest.Note old : previous) {
            if (current.stream().noneMatch(note -> note.id.equals(old.id))) removeStoredNote(world, chart, old);
        }
        for (ChartManifest.Note note : current) {
            ChartManifest.Note old = previous.stream().filter(candidate -> candidate.id.equals(note.id)).findFirst().orElse(note);
            updateNoteWorldRepresentation(world, chart, note, old.x, old.y, old.z, old.type);
        }
    }
    private static void clearEditorHoldDisplays(ServerWorld world, String chartId, int trackId, int holdGroup) {
        String prefix = holdFillPrefix(chartId, trackId, holdGroup);
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix)))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }

    private static String holdFillPrefix(String chartId, int trackId, int holdGroup) {
        return "rhythmc_hold_fill:" + chartId + ":" + trackId + ":" + holdGroup + ":";
    }

    private static void updateNoteWorldRepresentation(ServerWorld world, ChartManifest chart, ChartManifest.Note note,
                                                      double previousX, double previousY, double previousZ, int previousType) {
        ChartManifest.Note previous = copyNote(note);
        previous.x = previousX;
        previous.y = previousY;
        previous.z = previousZ;
        previous.type = previousType;
        updateNoteWorldRepresentation(world, chart, note, previous);
    }

    private static void updateNoteWorldRepresentation(ServerWorld world, ChartManifest chart, ChartManifest.Note note,
                                                      ChartManifest.Note previous) {
        updateNoteWorldRepresentation(world, chart, note, previous, null);
    }

    private static void updateNoteWorldRepresentation(ServerWorld world, ChartManifest chart, ChartManifest.Note note,
            ChartManifest.Note previous, EditorNoteRefreshTask refresh) {
        var refreshOwners = refresh == null ? null : refresh.blockOwners;
        var swap = TRACK_SWITCHES.get(world.getRegistryKey());
        if (note == null || note.trackId != (swap == null ? activeNoteTrack(chart) : swap.target())) return;
        if (swap == null && refreshOwners == null) updateCachedNoteTarget(chart, previous, note);
        double previousX = previous.x;
        double previousY = previous.y;
        double previousZ = previous.z;
        int previousType = previous.type;
        // A refresh starts a new display generation; old entities are removed by the generation cleanup.
        List<? extends DisplayEntity.BlockDisplayEntity> taggedDisplays = swap != null || refreshOwners != null ? List.of() : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().contains(noteTag(chart.id, note.id)));
        boolean previousUsesDisplay = NoteEditRules.usesDisplayEntity(previous) || !taggedDisplays.isEmpty();
        BlockPos previousPosition = BlockPos.ofFloored(previousX, previousY, previousZ);
        BlockPos currentPosition = BlockPos.ofFloored(note.x, note.y, note.z);
        boolean needsDisplay = NoteEditRules.usesDisplayEntity(note);
        boolean validSlot = swap != null || isValidNotePosition(currentPosition, chart, refresh == null ? -1 : refresh.trackLength);
        BlockState existing = needsDisplay && !validSlot ? Blocks.AIR.getDefaultState() : world.getBlockState(currentPosition);
        boolean occupiedEditorDecoration = validSlot && !existing.isAir() && !isNoteBlock(existing.getBlock());
        boolean dragging = swap == null && NOTE_SLIDER_DRAGS.values().stream().anyMatch(drag -> drag.world() == world
                    && drag.chart() == chart && drag.noteId().equals(note.id));
        boolean currentUsesDisplay = needsDisplay || occupiedEditorDecoration || dragging;
        boolean samePosition = previousPosition.equals(currentPosition);
        if (!previousUsesDisplay && (currentUsesDisplay || !samePosition)
                && noteTypeForBlockState(world.getBlockState(previousPosition)) == previousType
                && (swap != null || !anotherBlockNoteAt(chart, note, previousPosition, refreshOwners))) {
            world.setBlockState(previousPosition, Blocks.AIR.getDefaultState(), 3);
        }
        if (currentUsesDisplay) {
            DisplayEntity.BlockDisplayEntity display = taggedDisplays.isEmpty() ? null : taggedDisplays.getFirst();
            for (int index = 1; index < taggedDisplays.size(); index++) taggedDisplays.get(index).remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            boolean newDisplay = display == null;
            if (newDisplay) {
                display = EntityType.BLOCK_DISPLAY.create(world, SpawnReason.COMMAND);
                if (display == null) {
                    if (swap != null) throw new IllegalStateException("无法创建分轨音符实体");
                    return;
                }
                display.addCommandTag(noteTag(chart.id, note.id));
                display.setDisplayWidth(1.0f);
                display.setDisplayHeight(1.0f);
                display.setNoGravity(true);
                display.setInvulnerable(true);
                ensureEffectPreviewDisplayRange(display);
            }
            display.setCustomName(Text.literal(noteReferenceName(chart.id, note.id)));
            display.setCustomNameVisible(false);
            display.setDisplayWidth(1.0f);
            display.setDisplayHeight(1.0f);
            display.setBlockState(blockStateForType(note.type));
            var transform = cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry.editorTransform(note);
            display.setTransformation(transform);
            display.setPosition(note.x + 0.5, note.y + 0.5, note.z + 0.5);
            net.minecraft.util.math.Box bounds = cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteGeometry.transformedBounds(
                    display.getX(), display.getY(), display.getZ(), transform.getMatrix());
            display.setBoundingBox(bounds);
            display.setDisplayWidth((float) Math.max(bounds.getLengthX(), bounds.getLengthZ()));
            display.setDisplayHeight((float) (bounds.getLengthY() * 2.0));
            String generation = noteDisplayGenerationTag(chart.id, noteDisplayGeneration(chart));
            if (!display.getCommandTags().contains(generation)) display.addCommandTag(generation);
            if (newDisplay && !world.spawnEntity(display) && swap != null) throw new IllegalStateException("无法放置分轨音符实体");
            return;
        }
        for (DisplayEntity.BlockDisplayEntity display : taggedDisplays) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        boolean otherAtCurrentPosition = swap == null && anotherBlockNoteAt(chart, note, currentPosition, refreshOwners);
        int currentBlockType = noteTypeForBlockState(existing);
        boolean replaceOwnBlock = !previousUsesDisplay && samePosition && currentBlockType == previousType;
        boolean validEditorSlot = swap == null ? validSlot : currentBlockType >= 0;
        if (!otherAtCurrentPosition && (existing.isAir() || replaceOwnBlock || validEditorSlot)) {
            var desired = blockStateForType(note.type);
            if (!existing.equals(desired)
                    && !world.setBlockState(currentPosition, desired, swap == null ? 3 : 2) && swap != null) {
                throw new IllegalStateException("无法放置轨道方块 " + currentPosition);
            }
        }
    }

    private static boolean anotherBlockNoteAt(ChartManifest chart, ChartManifest.Note note, BlockPos position,
            Map<cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.BlockPosition, Set<String>> refreshOwners) {
        if (refreshOwners != null) {
            var key = new cn.qingtianxiaoyu.rhythmcmaker.chart.editing.EditorNoteIndex.BlockPosition(position.getX(), position.getY(), position.getZ());
            var owners = refreshOwners.get(key);
            return owners != null && owners.size() > (owners.contains(note.id) ? 1 : 0);
        }
        return chart.notes.stream().anyMatch(candidate -> candidate != null && candidate.trackId == note.trackId
                && !note.id.equals(candidate.id) && isBlockNoteAt(candidate, position));
    }

    private static void updateCachedNoteTarget(ChartManifest chart, ChartManifest.Note previous,
                                               ChartManifest.Note current) {
        CachedChartState state = CHART_CACHE_BY_ID.get(chart.id);
        if (state == null) return;
        synchronized (state) { state.updateNoteTarget(previous, current); }
    }
    private static String noteTag(String chartId, String noteId) { return "rhythmc_note:" + chartId + ":" + noteId; }
    private static String noteReferenceName(String chartId, String noteId) { return "rhythmc_note_ref:" + chartId + ":" + noteId; }
    private static long noteDisplayGeneration(ChartManifest chart) { return Math.max(1L, chart.noteDisplayRevision); }
    private static long prepareNoteDisplayGeneration(ServerWorld world, ChartManifest chart, int previousTrackLength, int previousLaneCount) {
        long previousRevision = chart.noteDisplayRevision;
        int previousCleanupTrackLength = chart.noteDisplayCleanupTrackLength;
        int previousCleanupLaneCount = chart.noteDisplayCleanupLaneCount;
        long nextRevision = Math.max(Math.max(1L, previousRevision + 1L), System.currentTimeMillis());
        chart.noteDisplayRevision = nextRevision;
        chart.noteDisplayCleanupTrackLength = Math.max(Math.max(0, previousTrackLength), Math.max(chart.trackLength, previousCleanupTrackLength));
        chart.noteDisplayCleanupLaneCount = Math.max(Math.max(EditorTrackLayout.MIN_LANE_COUNT, previousLaneCount), Math.max(laneCount(chart), previousCleanupLaneCount));
        try {
            saveMetadataOnly(world.getServer(), chart);
            return nextRevision;
        } catch (IOException exception) {
            chart.noteDisplayRevision = previousRevision;
            chart.noteDisplayCleanupTrackLength = previousCleanupTrackLength;
            chart.noteDisplayCleanupLaneCount = previousCleanupLaneCount;
            LOGGER.error("Failed to persist note display revision for chart {}", chart.id, exception);
            return 0L;
        }
    }
    private static String noteDisplayGenerationTag(String chartId, long generation) { return "rhythmc_note_generation:" + chartId + ":" + generation; }
    private static net.minecraft.block.BlockState blockStateForType(int type) {
        return switch (type) {
            case 1 -> Blocks.OBSERVER.getDefaultState();
            case 2 -> Blocks.DIAMOND_BLOCK.getDefaultState();
            case 3 -> Blocks.REDSTONE_BLOCK.getDefaultState();
            default -> Blocks.TNT.getDefaultState();
        };
    }
    private static String noteTypeName(int type) {
        return cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteKind.ofType(type).label();
    }
    private static void installHubMap(Path worldRoot) {
        Path marker = worldRoot.resolve(HUB_MAP_MARKER);
        if (Files.exists(marker)) return;
        Path regionDirectory = worldRoot.resolve("region");
        // New saves only. Never overwrite an existing world's region files to install a lobby.
        for (String region : HUB_MAP_REGIONS) if (Files.exists(regionDirectory.resolve(region))) return;
        Path stagingDirectory = worldRoot.resolve(".rhythmc_maker_hub_map_staging");
        try {
            Files.createDirectories(regionDirectory);
            Files.createDirectories(stagingDirectory);
            for (String region : HUB_MAP_REGIONS) {
                String resourcePath = MOD_ID + "/templates/platform/region/" + region;
                try (InputStream input = RhythmcMaker.class.getClassLoader().getResourceAsStream(resourcePath)) {
                    if (input == null) throw new IOException("Missing embedded hub map resource: " + resourcePath);
                    Files.copy(input, stagingDirectory.resolve(region), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            for (String region : HUB_MAP_REGIONS) {
                Files.move(stagingDirectory.resolve(region), regionDirectory.resolve(region), StandardCopyOption.ATOMIC_MOVE);
            }
            Files.deleteIfExists(stagingDirectory);
            Files.createFile(marker);
            LOGGER.info("Installed Rhythmc maker hub template");
        } catch (IOException exception) {
            LOGGER.error("Failed to install Rhythmc maker hub template", exception);
        }
    }
    private static void restoreEditorTrackFoundation(ServerWorld world, int x, int length, int laneCount) {
        var key = new TrackStyle.Key(new TrackStyle.Size(laneCount,editorTrackHeight(world)),TrackStyle.Part.START);
        var blocks = Personalization.current().get(key).blocks();
        int max=EditorTrackLayout.MAX_LANE_COUNT/2+1;
        for(int dx=-max;dx<=max;dx++) for(int y=-1;y<=EditorTrackLayout.MAX_HEIGHT+1;y++) for(int z=-2;z<=2;z++) {
            var pos = new BlockPos(x+dx,65+y,z);
            BlockState desired = y>=0 && y<key.h() && Math.abs(dx)<=key.w()/2
                    ? blocks.get(key.index(dx+key.w()/2,y,z+2)) : Blocks.AIR.getDefaultState();
            if (world.getBlockState(pos)!=desired) world.setBlockState(pos,desired,2);
        }
    }

    static List<BlockState> classicBlocks(TrackStyle.Key key) {
        if(key.part().platform()) {
            var base=basePlatform(key.size().width(),key.h()-2).structure();
            var palette=base.palette().stream().map(RhythmcMaker::parseImportedState).toList();
            return java.util.Arrays.stream(base.blocks()).mapToObj(palette::get).toList();
        }
        var template=DECORATION_TEMPLATES.get(switch(key.part()) {
            case BEAT->"start"; case A->"yellow"; case B->"green"; default->throw new IllegalArgumentException();
        });
        var cells=new java.util.ArrayList<BlockState>();
        int wall=key.w()/2;
        for(int y=0;y<key.h();y++) for(int dx=-wall;dx<=wall;dx++) {
            int originalY=y==key.h()-1 ? 68 : Math.min(67,64+y);
            cells.add(decorationState(template,dx,originalY,wall-1,-wall,wall));
        }
        return cells;
    }

    // A recolored border remains a judge frame. Cyan decorations elsewhere never become one.
    private static SceneManifest.Colors defaultFrameColors(ChartManifest chart) {
        var base=basePlatform(laneCount(chart),EditorTrackLayout.of(chart).trackHeight());
        return base.structure().captureFrameBlocks(base.colors());
    }
    private static TrackStyle.Key playbackKey(ChartManifest chart) {
        return new TrackStyle.Key(new TrackStyle.Size(laneCount(chart),EditorTrackLayout.of(chart).trackHeight()),TrackStyle.Part.START);
    }
    private static cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.Cropped playbackPlatform(ChartManifest chart) {
        var base=basePlatform(laneCount(chart),EditorTrackLayout.of(chart).trackHeight());
        var style=Personalization.current();
        if (style.builtin()) return base;
        var key=playbackKey(chart);
        var cells=style.get(key).blocks();
        var palette=new java.util.ArrayList<String>();
        palette.add("minecraft:air");
        int[] data=new int[cells.size()];
        for (int i=0;i<data.length;i++) {
            String block=TrackStyle.materialId(cells.get(i));
            if (!palette.contains(block)) palette.add(block);
            data[i]=palette.indexOf(block);
        }
        var structure=new cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure(base.structure().size(),palette,data);
        return new cn.qingtianxiaoyu.rhythmcmaker.common.scene.SceneStructure.Cropped(structure,base.anchor(),base.stage(),base.colors());
    }

    private static void extendEditorArea(ServerWorld world, int x, int length) {
        extendEditorArea(world, x, length, 4, 3);
    }

    private static final Map<RegistryKey<World>,TrackStyle> BUILT_STYLES = new java.util.HashMap<>();
    private static String styleStamp(ChartManifest chart,TrackStyle style) {
        var size=new TrackStyle.Size(laneCount(chart),EditorTrackLayout.of(chart).trackHeight());
        StringBuilder data=new StringBuilder("editor-v1/");
        for(var part:TrackStyle.EDITABLE){
            var sample=style.get(new TrackStyle.Key(size,part));
            for(var block:sample.blocks())data.append(TrackStyle.materialId(block)).append(';');
            if(part==TrackStyle.Part.BEAT)
                for(int i=0;i<sample.blocks().size();i++)data.append(TrackStyle.materialId(sample.marker(i))).append(';');
        }
        return UUID.nameUUIDFromBytes(data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
    private static boolean hasEditorTrack(ChartManifest chart) {
        return chart.editorTrackBuiltLength == chart.trackLength
                && chart.editorTrackBuiltLaneCount == laneCount(chart)
                && chart.editorTrackBuiltDivisionsPerBeat == divisionsPerBeat(chart)
                && chart.editorTrackBuiltHeight == EditorTrackLayout.of(chart).trackHeight();
    }
    private static void markEditorTrackBuilt(MinecraftServer server, RegistryKey<World> worldKey, int length, int lanes, int divisions) {
        ChartManifest chart = CHART_CACHE_BY_WORLD.get(worldKey);
        if (chart == null) return;
        BUILT_STYLES.put(worldKey,Personalization.current());
        chart.editorTrackStyleStamp=styleStamp(chart,Personalization.current());
        chart.editorTrackBuiltLength = length;
        chart.editorTrackBuiltLaneCount = lanes;
        chart.editorTrackBuiltDivisionsPerBeat = divisions;
        chart.editorTrackBuiltHeight = EditorTrackLayout.of(chart).trackHeight();
        try { persistMetadataOnly(server, chart); }
        catch (IOException exception) { LOGGER.warn("Failed to persist completed editor track for chart {}", chart.id, exception); }
    }

    private static void extendEditorArea(ServerWorld world, int x, int length, int divisions, int laneCount) {
        extendEditorArea(world, x, length, divisions, laneCount, null);
    }

    private static void extendEditorArea(ServerWorld world, int x, int length, int divisions, int laneCount, UUID operationPlayerId) {
        int totalBeats = Math.max(8, length);
        divisions = EditorTrackLayout.boundedDivisionsPerBeat(divisions);
        laneCount = EditorTrackLayout.supportedLaneCount(laneCount);
        final int targetDivisions = divisions;
        final int targetLaneCount = laneCount;
        EDITOR_AREA_TASKS.compute(world.getRegistryKey(), (key, existing) -> {
            if (existing == null || existing.x != x || existing.divisions != targetDivisions || existing.laneCount != targetLaneCount || existing.height != editorTrackHeight(world)) {
                EditorAreaTask task = new EditorAreaTask(x, totalBeats, targetDivisions, targetLaneCount, editorTrackHeight(world), operationPlayerId);
                copyDecorationColumn(world, x, -3, DECORATION_TEMPLATES.get("start"), targetLaneCount);
                task.cursor = 1;
                return task;
            }
            existing.totalBeats = Math.max(existing.totalBeats, totalBeats);
            if (operationPlayerId != null) existing.operationPlayerId = operationPlayerId;
            return existing;
        });
    }
    private static void processEditorAreaTasks(MinecraftServer server) {
        for (var iterator = EDITOR_AREA_TASKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ServerWorld world = server.getWorld(entry.getKey());
            if (world == null) {
                EDITOR_AREA_TASKS.remove(entry.getKey(), entry.getValue());
                continue;
            }
            EditorAreaTask task = entry.getValue();
            int budget = EditorTrackBuildPolicy.columnsPerTick(task.totalBeats);
            long deadline = System.nanoTime() + EditorTrackBuildPolicy.COLUMN_SLICE_NANOS;
            while (budget-- > 0 && task.cursor < task.totalBeats && System.nanoTime() < deadline) {
                int targetZ = -3 - task.cursor;
                String template = task.cursor % task.divisions == 0 ? "start" : ((task.cursor - 1) % 2 == 0 ? "yellow" : "green");
                copyDecorationColumn(world, task.x, targetZ, DECORATION_TEMPLATES.get(template), task.laneCount);
                task.cursor++;
            }
            if (task.cursor >= task.totalBeats) {
                LOGGER.info("Editor track generation: columns={}, elapsedMs={}", task.totalBeats,
                        (System.nanoTime() - task.started) / 1_000_000);
                buildEditorTrackEndBarrier(world, task.x, task.totalBeats, task.laneCount);
                markEditorTrackBuilt(server, world.getRegistryKey(), task.totalBeats, task.laneCount, task.divisions);
                markPendingStartBeat(server, world);
                ChartManifest chartAfterBuild = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
                if (chartAfterBuild != null) refreshNoteDisplays(world, chartAfterBuild);
                EDITOR_AREA_TASKS.remove(entry.getKey(), task);
                if (task.operationPlayerId != null) {
                    ServerPlayerEntity player = server.getPlayerManager().getPlayer(task.operationPlayerId);
                    if (player != null) sendEditorFeedback(player, Text.literal("制谱器轨道生成完成"));
                } else {
                    ChartManifest chartForMessage = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
                    if (chartForMessage != null) for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                        if (chartForMessage.id.equals(ACTIVE_CHARTS.get(player.getUuid()))) sendEditorFeedback(player, Text.literal("制谱器轨道生成完成"));
                    }
                }
            }
        }
    }

    /**
     * Keep a bounded window of loading-only tickets ahead of the cursor. World writes and note
     * entity creation stay on the server thread. Tickets also expire after an interrupted rebuild.
     */
    private static final class GridRebuild {
        private static final ChunkTicketType LOAD = new ChunkTicketType(120,ChunkTicketType.FOR_LOADING);
        private final ChartManifest chart;
        private final int oldDivisions, oldMarker;
        private final boolean reuse;
        private final Map<TrackStyle.Part,List<BlockState>> samples = new java.util.EnumMap<>(TrackStyle.Part.class);
        private final BlockPos.Mutable pos = new BlockPos.Mutable();
        private final int width,height;
        private int firstChunk=1,nextChunk=1;
        private EditorNoteRefreshTask refresh;
        private List<ChartManifest.Note> recovery=List.of();
        private int recovered;
        private long waitingSince;

        GridRebuild(ChartManifest chart,int oldDivisions,boolean reuse){
            this.chart=chart;
            this.oldDivisions=oldDivisions;
            oldMarker=Math.max(0,chart.selectedStartBeat-1)*oldDivisions;
            this.reuse=reuse;
            var size=new TrackStyle.Size(laneCount(chart),EditorTrackLayout.of(chart).trackHeight());
            width=size.width()+2;
            height=size.height()+2;
            var style=Personalization.current();
            for(var part:List.of(TrackStyle.Part.BEAT,TrackStyle.Part.A,TrackStyle.Part.B))
                samples.put(part,style.get(new TrackStyle.Key(size,part)).blocks());
        }

        private void prefetch(ServerWorld world,int slot,int length,boolean entering){
            int lookahead=entering?EditorTrackBuildPolicy.ENTRY_LOOKAHEAD:EditorTrackBuildPolicy.GRID_LOOKAHEAD;
            int current=-((-3-slot)>>4);
            var manager=world.getChunkManager();
            int end=Math.min(-((-3-length)>>4)+1,current+lookahead);
            while(nextChunk<end){
                for(int x=-1;x<=0;x++)manager.addTicket(LOAD,new ChunkPos(x,-nextChunk),0);
                nextChunk++;
            }
            releaseBefore(world,current-(entering?EditorTrackBuildPolicy.ENTRY_RETAIN:1));
        }
        private void releaseBefore(ServerWorld world,int stop){
            while(firstChunk<stop && firstChunk<nextChunk){
                for(int x=-1;x<=0;x++)world.getChunkManager().removeTicket(LOAD,new ChunkPos(x,-firstChunk),0);
                firstChunk++;
            }
        }

        private void column(ServerWorld world,EditorTrackRebuildTask task,int slot){
            int z=-3-slot;
            while(task.obsoleteCursor<task.obsoleteBlocks.size()){
                var old=task.obsoleteBlocks.get(task.obsoleteCursor);
                if(old.getZ()<z && slot<task.totalWork)break;
                if(isNoteBlock(world.getBlockState(old).getBlock()))world.setBlockState(old,Blocks.AIR.getDefaultState(),3);
                task.obsoleteCursor++;
            }
            // Recover block notes from other tracks before drawing this column. Entity cleanup
            // is covered by beginNoteRefresh's generation, including chunks that unload again.
            while(recovered<recovery.size()){
                var note=recovery.get(recovered);
                if(Math.floor(note.z)<z && slot<task.totalWork)break;
                BlockPos old=BlockPos.ofFloored(note.x,note.y,note.z);
                if(noteTypeForBlockState(world.getBlockState(old))==note.type)
                    world.setBlockState(old,Blocks.AIR.getDefaultState(),net.minecraft.block.Block.NOTIFY_LISTENERS);
                recovered++;
            }
            boolean common=reuse && slot<Math.min(task.oldLength,task.newLength) && slot!=oldMarker;
            var oldPart=common?TrackStyle.Part.at(slot,oldDivisions):null;
            var newPart=slot<task.newLength?TrackStyle.Part.at(slot,task.divisions):null;
            if(!common || oldPart!=newPart) {
                var before=samples.get(oldPart);
                var after=samples.get(newPart);
                boolean compact=common || reuse && slot>=task.newLength;
                int half=compact?width/2:EditorTrackLayout.MAX_LANE_COUNT/2+1;
                int rows=compact?height:EditorTrackLayout.MAX_HEIGHT+2;
                // Stay in one chunk for each side of the lane. Read via the chunk; writes still
                // use the world so lighting, updates, saves and clients all see each change.
                var left=world.getChunk((task.x-half)>>4,z>>4);
                var right=world.getChunk((task.x+half)>>4,z>>4);
                for(int x=-half;x<=half;x++)for(int y=0;y<rows;y++){
                    int i=y*width+x+width/2;
                    BlockState desired=after!=null && y<height && Math.abs(x)<=width/2
                            ? after.get(i) : Blocks.AIR.getDefaultState();
                    if(before!=null && before.get(i)==desired)continue;
                    pos.set(task.x+x,64+y,z);
                    BlockState actual=((task.x+x)>>4==left.getPos().x?left:right).getBlockState(pos);
                    if(actual!=desired && !isNoteBlock(actual.getBlock()))
                        world.setBlockState(pos,desired,net.minecraft.block.Block.NOTIFY_LISTENERS|net.minecraft.block.Block.FORCE_STATE);
                }
                if(!compact && newPart!=null && !world.getBlockState(pos.set(task.x,63,z)).isAir())
                    world.setBlockState(pos,Blocks.AIR.getDefaultState(),2);
            }
            while(refresh.cursor<refresh.notes.size()){
                var note=refresh.notes.get(refresh.cursor);
                if(Math.floor(note.z)<z && slot<task.totalWork)break;
                updateNoteWorldRepresentation(world,chart,note,note,refresh);
                refresh.cursor++;
            }
        }

        void advance(ServerWorld world,EditorTrackRebuildTask task){
            int slot=task.cursor<task.newLength?task.cursor:task.clearCursor;
            prefetch(world,slot,task.totalWork,task.entering);
            if(refresh==null){
                refresh=beginNoteRefresh(world,chart,task.oldLength,task.previousLaneCount,true);
                if(refresh==null){
                    releaseBefore(world,nextChunk);
                    task.grid=null; // fall back to the general rebuild, including its generation refresh
                    return;
                }
                if(task.entering && chart.notes!=null){
                    int active=activeNoteTrack(chart);
                    recovery=chart.notes.stream().filter(n->n!=null && n.trackId!=active && n.id!=null
                            && Double.isFinite(n.x) && Double.isFinite(n.y) && Double.isFinite(n.z)
                            && !NoteEditRules.requiresDisplayEntity(n.x,n.y,n.z))
                            .sorted(java.util.Comparator.comparingDouble((ChartManifest.Note n)->n.z).reversed()).toList();
                }
                if(!reuse)restoreEditorTrackFoundation(world,task.x,task.newLength,task.laneCount);
                return; // let the chunk manager start the first batch
            }
            int budget=EditorTrackBuildPolicy.gridColumnsPerTick(task.totalWork);
            if(task.entering)budget=Math.max(EditorTrackBuildPolicy.ENTRY_COLUMNS,budget);
            long deadline=System.nanoTime()+(task.entering?EditorTrackBuildPolicy.ENTRY_SLICE_NANOS:EditorTrackBuildPolicy.GRID_SLICE_NANOS);
            // Include the old end wall on shrink. Growth overwrites it with a regular column.
            int end=task.totalWork+(task.oldLength>task.newLength?1:0);
            while(slot<end && budget-->0 && System.nanoTime()<deadline){
                if((slot+3)%16==1)prefetch(world,slot,task.totalWork,task.entering);
                if(task.entering && (slot+3)%16==1){
                    int cz=(-3-slot)>>4;
                    var chunks=world.getChunkManager();
                    if(chunks.getWorldChunk(-1,cz)==null || chunks.getWorldChunk(0,cz)==null){
                        // Yield to the chunk scheduler instead of immediately forcing the next
                        // pair. Fall back to a synchronous load if a short-lived ticket expired.
                        if(waitingSince==0)waitingSince=System.nanoTime();
                        if(System.nanoTime()-waitingSince<100_000_000L)break;
                    }
                    waitingSince=0;
                }
                column(world,task,slot++);
            }
            task.cursor=Math.min(slot,task.newLength);
            task.clearCursor=Math.max(task.newLength,slot);
            if(slot<end)return;
            buildEditorTrackEndBarrier(world,task.x,task.newLength,task.laneCount);
            markSelectedStartBeat(world,chart,chart.selectedStartBeat);
            releaseBefore(world,nextChunk);
            // The usual generation cleanup still owns out-of-range notes and stale entities.
            EDITOR_NOTE_REFRESH_TASKS.put(task.worldKey,refresh);
            task.displaysScheduled=true;
            task.columnsDone=System.nanoTime();
        }
    }

    private static void processEditorTrackRebuildTasks(MinecraftServer server) {
        for (var iterator = EDITOR_TRACK_REBUILD_TASKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            EditorTrackRebuildTask task = entry.getValue();
            ServerWorld world = server.getWorld(task.worldKey);
            if (world == null) {
                EDITOR_TRACK_ADJUSTMENTS.remove(task.playerId);
                EDITOR_TRACK_ADJUSTMENT_NOTICES.remove(task.playerId);
                iterator.remove();
                continue;
            }
            if(task.grid!=null && !task.displaysScheduled){
                task.grid.advance(world,task);
                continue;
            }
            int budget = EditorTrackBuildPolicy.columnsPerTick(task.totalWork);
            long deadline = System.nanoTime() + EditorTrackBuildPolicy.COLUMN_SLICE_NANOS;
            while (task.obsoleteCursor < task.obsoleteBlocks.size() && budget > 0 && System.nanoTime() < deadline) {
                BlockPos pos = task.obsoleteBlocks.get(task.obsoleteCursor++);
                if (isNoteBlock(world.getBlockState(pos).getBlock())) world.setBlockState(pos, Blocks.AIR.getDefaultState(), 3);
                budget--;
            }
            if (task.obsoleteCursor < task.obsoleteBlocks.size()) continue;
            if (task.oldTempoBlocks != null) {
                while (budget > 0 && task.tempoCursor < task.oldTempoBlocks.size() && System.nanoTime() < deadline) {
                    budget--;
                    var n = task.oldTempoBlocks.get(task.tempoCursor++);
                    var pos = BlockPos.ofFloored(n.x, n.y, n.z);
                    if (noteTypeForBlockState(world.getBlockState(pos)) == n.type)
                        world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2);
                }
                if (task.tempoCursor < task.oldTempoBlocks.size()) continue;
            }
            if (budget == 0 || System.nanoTime() >= deadline) continue;
            if (!task.foundationReady && task.grid==null) {
                restoreEditorTrackFoundation(world, task.x, task.newLength, task.laneCount);
                task.foundationReady = true;
            }
            while (budget-- > 0 && task.cursor < task.newLength && System.nanoTime() < deadline) {
                int slot = task.cursor++;
                int z = -3 - slot;
                String template = slot % task.divisions == 0 ? "start" : ((slot - 1) % 2 == 0 ? "yellow" : "green");
                copyDecorationColumn(world, task.x, z, DECORATION_TEMPLATES.get(template), task.laneCount);
            }
            if (task.cursor < task.newLength) continue;
            BlockPos.Mutable target = new BlockPos.Mutable();
            while (budget-- > 0 && task.clearCursor < task.oldLength && System.nanoTime() < deadline) {
                int slot = task.clearCursor++;
                int z = -3 - slot;
                for (int dx = -(EditorTrackLayout.MAX_LANE_COUNT / 2 + 1); dx <= EditorTrackLayout.MAX_LANE_COUNT / 2 + 1; dx++) {
                    for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
                        target.set(task.x + dx, y, z);
                        BlockState state = world.getBlockState(target);
                        if (!state.isAir() && !isNoteBlock(state.getBlock())) world.setBlockState(target, Blocks.AIR.getDefaultState(), 2);
                    }
                }
            }
            if (task.clearCursor < task.oldLength) continue;
            if (!task.displaysScheduled) {
                buildEditorTrackEndBarrier(world, task.x, task.newLength, task.laneCount);
                ChartManifest chart = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
                try {
                    if (chart == null && ACTIVE_CHARTS.get(task.playerId) != null)
                        chart = cachedChart(server, ACTIVE_CHARTS.get(task.playerId)); } catch (IOException ignored) { }
                if (chart != null) {
                    CHART_CACHE_BY_WORLD.put(world.getRegistryKey(), chart);
                    markSelectedStartBeat(world, chart, chart.selectedStartBeat);
                    refreshNoteDisplays(world, chart, task.oldLength, task.previousLaneCount);
                }
                task.displaysScheduled = true;
                task.columnsDone = System.nanoTime();
                continue;
            }
            if (hasPendingEditorTrackDisplayWork(world.getRegistryKey())) {
                continue;
            }
            markEditorTrackBuilt(server, world.getRegistryKey(), task.newLength, task.laneCount, task.divisions);
            if(task.entering && task.grid!=null)TRACK_INITIALIZED.add(task.worldKey);
            LOGGER.info("Editor track rebuild: columns={}, worldMs={}, finalMs={}, totalMs={}", task.totalWork,
                    (task.columnsDone - task.started) / 1_000_000, (System.nanoTime() - task.columnsDone) / 1_000_000,
                    (System.nanoTime() - task.started) / 1_000_000);
            iterator.remove();
            if(task.entering)continue;
            EDITOR_TRACK_ADJUSTMENTS.remove(task.playerId);
            EDITOR_TRACK_ADJUSTMENT_NOTICES.remove(task.playerId);
            ChartManifest completedChart = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
            if (completedChart != null) {
                String notice = task.grid==null ? "" : "制谱器轨道调整完成 · 每 Beat "+task.divisions+" 分";
                sendTrackState(world,completedChart,100,notice,false);
            }
        }
    }
    private static boolean hasPendingEditorTrackDisplayWork(RegistryKey<World> worldKey) {
        return EDITOR_NOTE_REFRESH_TASKS.containsKey(worldKey);
    }
    private static void clearEditorTrackColumns(ServerWorld world, int x, int length) {
        int maximumHalfWidth = EditorTrackLayout.MAX_LANE_COUNT / 2 + 1;
        for (int slot = 0; slot <= Math.max(0, length); slot++) {
            int z = -3 - slot;
            for (int dx = -maximumHalfWidth; dx <= maximumHalfWidth; dx++) {
                for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
                    world.setBlockState(new BlockPos(x + dx, y, z), Blocks.AIR.getDefaultState(), 2);
                }
            }
        }
    }

    private static void buildEditorTrackEndBarrier(ServerWorld world, int x, int trackLength, int laneCount) {
        int top = 65 + editorTrackHeight(world);
        int laneHalfWidth = laneCount / 2;
        int leftWall = -laneHalfWidth - 1;
        int rightWall = laneHalfWidth + 1;
        int z = -3 - Math.max(0, trackLength);
        for (int dx = leftWall; dx <= rightWall; dx++) {
            for (int y = 64; y <= top; y++) {
                world.setBlockState(new BlockPos(x + dx, y, z), Blocks.RED_STAINED_GLASS.getDefaultState(), 2);
            }
        }
    }

    private static void markPendingStartBeat(MinecraftServer server, ServerWorld world) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (player.getEntityWorld() != world) continue;
            ChartManifest chart = loadActiveChart(player, server);
            if (chart != null) markSelectedStartBeat(world, chart, selectedStartBeat(player, chart));
        }
    }

    private record SceneEditorAreaKey(RegistryKey<World> worldKey, int centerX) {}

    private static final class Rhythmc2ImportTransaction {
        private final ChartManifest chart;
        private final CompletableFuture<ChartManifest> completion;
        private final CustomLevel createdLevel;
        private final java.util.Set<Integer> sceneIndexes;
        private final long deadlineNanos;
        private Rhythmc2ImportTransaction(ChartManifest chart, CompletableFuture<ChartManifest> completion, CustomLevel createdLevel,
                                          java.util.Set<Integer> sceneIndexes, long deadlineNanos) {
            this.chart = chart;
            this.completion = completion;
            this.createdLevel = createdLevel;
            this.sceneIndexes = sceneIndexes;
            this.deadlineNanos = deadlineNanos;
        }
    }

    private static final class SceneEditorAreaTask {
        private final SceneEditStorage.Scene scene;
        private final int laneCount;
        private final String chartId;
        private final UUID operationPlayerId;
        private final SceneArea area;

        private SceneEditorAreaTask(SceneEditStorage.Scene scene, int laneCount, String chartId, UUID operationPlayerId) {
            this.scene = scene;
            this.laneCount = laneCount;
            this.chartId = chartId;
            this.operationPlayerId = operationPlayerId;
            this.area = new SceneArea(scene.x, SCENE_WORK_CENTER_Y, SCENE_SIZE, SCENE_SIZE, SCENE_SIZE, false);
        }
    }

    private static final class SceneCaptureTask {
        private final ServerWorld world;
        private final String chartId;
        private final int sceneIndex;
        private final String sceneId;
        private final SceneEditStorage.Scene source;
        private final SceneArea area;
        private final UUID playerId;
        private final boolean returnToEditor;
        private final Map<String, Integer> palette = new java.util.LinkedHashMap<>();
        private final Map<BlockState, Integer> states = new java.util.IdentityHashMap<>();
        private ByteArrayOutputStream blockData;
        private volatile int captureCursor, captureVolume;
        private CompletableFuture<Void> writing;
        private boolean reset;
        private UUID operationPlayerId;

        private SceneCaptureTask(ServerWorld world, String chartId, SceneEditStorage.Scene scene,
                                 UUID playerId, boolean returnToEditor) {
            this.world = world;
            this.chartId = chartId;
            this.sceneIndex = scene.index;
            this.sceneId = scene.sceneId;
            this.source = scene;
            this.area = new SceneArea(scene.x, SCENE_WORK_CENTER_Y, SCENE_SIZE, SCENE_SIZE, SCENE_SIZE, true);
            this.playerId = playerId;
            this.returnToEditor = returnToEditor;
        }

        private boolean process(boolean drain) throws IOException {
            if (writing == null) {
                if (blockData == null) {
                    if (!area.step(world, drain)) return false;
                    if (!area.hasBlocks()) throw new IOException("场景为空，拒绝保存空结构");
                    double[] anchor = SceneEditStorage.anchorWorld(source);
                    double[] spawn = SceneEditStorage.stageSpawnWorld(source);
                    area.include(anchor[0], anchor[1], anchor[2]);
                    area.include(spawn[0], spawn[1], spawn[2]);
                    captureVolume = area.width() * area.height() * area.length();
                    blockData = new ByteArrayOutputStream(captureVolume);
                    if (!drain && captureVolume > 16_384) return false;
                }
                if (!encode(drain)) return false;
                writing = SceneEditStorage.writeCaptureAsync(world.getServer(), chartId, source,
                        area.width(), area.height(), area.length(),
                        source.x - area.minX(), SCENE_WORK_CENTER_Y - area.minY(), -area.minZ(),
                        palette, blockData, CHART_PERSISTENCE_EXECUTOR);
                blockData = null;
            }
            if (!drain && !writing.isDone()) return false;
            try {
                writing.join(); // Only shutdown can wait. The worker needs no server callback.
                return true;
            } catch (java.util.concurrent.CompletionException failure) {
                if (failure.getCause() instanceof IOException io) throw io;
                throw failure;
            }
        }

        private boolean encode(boolean drain) {
            int width = area.width(), plane = width * area.length();
            int cursor = captureCursor;
            int end = drain ? captureVolume : Math.min(captureVolume, cursor + 262_144);
            long deadline = System.nanoTime() + 6_000_000L;
            while (cursor < end) {
                int x = area.minX() + cursor % width;
                int y = area.minY() + cursor / plane;
                int z = area.minZ() + (cursor % plane) / width;
                int stop = Math.min(end, cursor + width - cursor % width);
                do {
                    var state = area.state(x++, y, z);
                    Integer id = states.get(state);
                    if (id == null) {
                        id = palette.computeIfAbsent(blockStateId(state), ignored -> palette.size());
                        states.put(state, id);
                    }
                    writeSchematicVarInt(blockData, id);
                } while (++cursor < stop);
                if (!drain && (cursor & 4095) < width && System.nanoTime() >= deadline) break;
            }
            captureCursor = cursor;
            return cursor == captureVolume;
        }

        private int progressCompleted() { return area.completed() + captureCursor; }
        private int progressTotal() { return area.volume() + captureVolume; }
    }
    private record NoteDisplayChunkCleanup(RegistryKey<World> worldKey, ChunkPos chunkPos, int retriesRemaining) {}
    private static final class EditorTrackRebuildTask {
        private final long started = System.nanoTime();
        private GridRebuild grid;
        private boolean entering;
        private long columnsDone;
        private List<BlockPos> obsoleteBlocks = List.of();
        private int obsoleteCursor;
        private List<ChartManifest.Note> oldTempoBlocks;
        private int tempoCursor;
        private final RegistryKey<World> worldKey;
        private final int x;
        private final int oldLength;
        private final int newLength;
        private final int divisions;
        private final int laneCount;
        private final int previousLaneCount;
        private final UUID playerId;
        private final int previousBeat;
        private int cursor;
        private int clearCursor;
        private final int totalWork;
        private boolean foundationReady;
        private boolean displaysScheduled;
        private EditorTrackRebuildTask(RegistryKey<World> worldKey, int x, int oldLength, int newLength,
                                       int divisions, int laneCount, int previousLaneCount, UUID playerId, int previousBeat) {
            this.worldKey = worldKey;
            this.x = x;
            this.oldLength = Math.max(0, oldLength);
            this.newLength = Math.max(8, newLength);
            this.divisions = EditorTrackLayout.boundedDivisionsPerBeat(divisions);
            this.laneCount = EditorTrackLayout.supportedLaneCount(laneCount);
            this.previousLaneCount = EditorTrackLayout.isSupportedLaneCount(previousLaneCount) ? previousLaneCount : this.laneCount;
            this.playerId = playerId;
            this.previousBeat = Math.max(1, previousBeat);
            this.clearCursor = this.newLength;
            this.totalWork = Math.max(this.newLength, this.oldLength);
        }
    }
    private static final class EditorAreaTask {
        private final long started = System.nanoTime();
        private final int x;
        private final int divisions;
        private final int laneCount;
        private final int height;
        private int totalBeats;
        private int cursor;
        private UUID operationPlayerId;
        private EditorAreaTask(int x, int totalBeats, int divisions, int laneCount, int height, UUID operationPlayerId) {
            this.x = x;
            this.totalBeats = totalBeats;
            this.divisions = divisions;
            this.laneCount = laneCount;
            this.height = height;
            this.operationPlayerId = operationPlayerId;
        }
    }
    private static Map<Integer, BlockState> loadDecorationTemplate(String name) {
        Map<Integer, BlockState> result = new java.util.HashMap<>();
        String resource = MOD_ID + "/templates/track/" + name + ".nbt";
        try (InputStream input = RhythmcMaker.class.getClassLoader().getResourceAsStream(resource)) {
            if (input == null) throw new IOException("Missing decoration structure: " + resource);
            NbtCompound root = NbtIo.readCompressed(input, NbtSizeTracker.ofUnlimitedBytes());
            NbtList palette = root.getListOrEmpty("palette");
            NbtList blocks = root.getListOrEmpty("blocks");
            for (int i = 0; i < blocks.size(); i++) {
                NbtCompound block = blocks.getCompoundOrEmpty(i);
                NbtList pos = block.getListOrEmpty("pos");
                int key = (pos.getInt(1, 0) << 4) | pos.getInt(0, 0);
                int stateIndex = block.getInt("state", 0);
                NbtCompound state = palette.getCompoundOrEmpty(stateIndex);
                String blockName = state.getString("Name", "minecraft:air");
                BlockState blockState = Registries.BLOCK.get(Identifier.of(blockName)).getDefaultState();
                result.put(key, blockState);
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.error("Failed to load decoration structure {}", name, exception);
        }
        return result;
    }

    private static int editorTrackHeight(ServerWorld world) {
        ChartManifest chart = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
        return chart == null ? EditorTrackLayout.DEFAULT_HEIGHT : EditorTrackLayout.of(chart).trackHeight();
    }

    private static void copyDecorationColumn(ServerWorld world, int x, int targetZ, Map<Integer, BlockState> template, int laneCount) {
        int top = 65 + editorTrackHeight(world);
        int laneHalfWidth = laneCount / 2;
        int leftWall = -laneHalfWidth - 1;
        int rightWall = laneHalfWidth + 1;
        int maximumHalfWidth = EditorTrackLayout.MAX_LANE_COUNT / 2 + 1;
        var part=template==DECORATION_TEMPLATES.get("start") ? TrackStyle.Part.BEAT :
                template==DECORATION_TEMPLATES.get("yellow") ? TrackStyle.Part.A : TrackStyle.Part.B;
        var key=new TrackStyle.Key(new TrackStyle.Size(laneCount,top-65),part);
        var blocks=Personalization.current().get(key).blocks();
        BlockPos.Mutable target = new BlockPos.Mutable();
        for (int dx = -maximumHalfWidth; dx <= maximumHalfWidth; dx++) {
            for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
                target.set(x + dx, y, targetZ);
                BlockState existing = world.getBlockState(target);
                if (isNoteBlock(existing.getBlock())) continue;
                BlockState desired = y > top || dx < leftWall || dx > rightWall ? Blocks.AIR.getDefaultState()
                        : blocks.get(key.index(dx-leftWall,y-64,0));
                if (!existing.equals(desired)) world.setBlockState(target, desired, 2);
            }
        }
        BlockPos lowerTarget = new BlockPos(x, 63, targetZ);
        if (!world.getBlockState(lowerTarget).isAir()) world.setBlockState(lowerTarget, Blocks.AIR.getDefaultState(), 2);
    }

    private static BlockState decorationState(Map<Integer, BlockState> template, int dx, int y, int laneHalfWidth, int leftWall, int rightWall) {
        if (dx == leftWall) return template.getOrDefault(((y - 64) << 4), Blocks.AIR.getDefaultState());
        if (dx == rightWall) return template.getOrDefault(((y - 64) << 4) | 4, Blocks.AIR.getDefaultState());
        if (y == 64 && dx >= -laneHalfWidth && dx <= laneHalfWidth) {
            int templateX = dx < 0 ? 1 : dx > 0 ? 3 : 2;
            return template.getOrDefault(((y - 64) << 4) | templateX, Blocks.AIR.getDefaultState());
        }
        if (dx >= -1 && dx <= 1) return template.getOrDefault(((y - 64) << 4) | (dx + 2), Blocks.AIR.getDefaultState());
        return Blocks.AIR.getDefaultState();
    }
    public static boolean isAboutMenuItem(Item item) {
        return item == ABOUT_ITEM || item == LEGACY_ABOUT_ITEM;
    }

    private static Item registerMenuItem(String id, String name) {
        Identifier identifier = Identifier.of(MOD_ID, id);
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, identifier);
        return Registry.register(Registries.ITEM, key, new MenuItem(new Item.Settings().registryKey(key).maxCount(1), name));
    }

    private static Item registerNoteItem(String id, String name) {
        Identifier identifier = Identifier.of(MOD_ID, id);
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, identifier);
        return Registry.register(Registries.ITEM, key, new MenuItem(new Item.Settings().registryKey(key), name));
    }

    private record TrackSnapKey(double x, double y, double z, int type, int trackId, String groupNoteId) {}
    private record TrackSnapChangedNote(String id, double z, double beat, double time) {}
    private record TrackSnapRemovedNote(int index, ChartManifest.Note note) {}
    private record TrackSnapUndo(String chartId, java.util.List<ChartManifest.Note> originalNotes, Set<String> snappedNoteIds) {}
    private static final class TrackSnapUndoTask {
        private final ChartManifest chart;
        private final ServerWorld world;
        private final TrackSnapUndo undo;
        private final java.util.List<ChartManifest.Note> current;
        private final java.util.List<ChartManifest.Note> restored = new java.util.ArrayList<>();
        private final int total;
        private int cursor;
        private long lastProgressTick = -1L;
        private TrackSnapUndoTask(ChartManifest chart, ServerWorld world, TrackSnapUndo undo, java.util.List<ChartManifest.Note> current) {
            this.chart = chart; this.world = world; this.undo = undo; this.current = current;
            this.total = current.size() + undo.originalNotes.size();
        }
    }
    private static final class TrackSnapTask {
        private final UUID playerId;
        private final ChartManifest chart;
        private final ServerWorld world;
        private final java.util.List<ChartManifest.Note> original;
        private final java.util.List<ChartManifest.Note> retained = new java.util.ArrayList<>();
        private final java.util.List<TrackSnapChangedNote> changed = new java.util.ArrayList<>();
        private final java.util.List<TrackSnapRemovedNote> removed = new java.util.ArrayList<>();
        private final Set<TrackSnapKey> retainedKeys = new java.util.HashSet<>();
        private final int total;
        private int cursor;
        private long lastProgressTick = -1L;
        private TrackSnapTask(ServerPlayerEntity player, ChartManifest chart, ServerWorld world, java.util.List<ChartManifest.Note> original) {
            this.playerId = player.getUuid();
            this.chart = chart;
            this.world = world;
            this.original = original;
            this.total = original.size();
        }
    }


    private static final class MenuItem extends Item {
        private final Text name;

        private MenuItem(net.minecraft.item.Item.Settings settings, String name) {
            super(settings);
            this.name = Text.literal(name).setStyle(Style.EMPTY.withColor(Formatting.WHITE).withItalic(false));
        }

        @Override
        public Text getName(ItemStack stack) {
            return name;
        }
    }
}
