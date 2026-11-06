package cn.frkovo.rhythmcmaker;

import cn.frkovo.rhythmcmaker.chart.ChartManifest;
import cn.frkovo.rhythmcmaker.chart.NoteEditRules;
import com.google.gson.Gson;
import cn.frkovo.rhythmcmaker.chart.ChartStorage;
import cn.frkovo.rhythmcmaker.chart.ChartTiming;
import cn.frkovo.rhythmcmaker.chart.HoldInterval;
import cn.frkovo.rhythmcmaker.chart.HoldFillPlanner;
import cn.frkovo.rhythmcmaker.chart.HoldGroupRules;
import cn.frkovo.rhythmcmaker.common.note.EditorBeat;
import cn.frkovo.rhythmcmaker.common.note.HoldRole;
import cn.frkovo.rhythmcmaker.common.note.HoldGroupModel;
import cn.frkovo.rhythmcmaker.common.note.NoteGeometry;
import cn.frkovo.rhythmcmaker.common.note.NoteKind;
import cn.frkovo.rhythmcmaker.common.note.NoteTransformField;
import cn.frkovo.rhythmcmaker.chart.TimeFade;
import cn.frkovo.rhythmcmaker.chart.EditorTrackLayout;
import cn.frkovo.rhythmcmaker.chart.EditorNoteLayout;
import cn.frkovo.rhythmcmaker.chart.PlaybackCoordinates;
import cn.frkovo.rhythmcmaker.chart.TrackPlayback;
import cn.frkovo.rhythmcmaker.client.playback.HoldPlaybackStateMachine;
import cn.frkovo.rhythmcmaker.client.playback.PotionEffectClearPolicy;
import cn.frkovo.rhythmcmaker.client.playback.PotionDurationAtSeek;
import cn.frkovo.rhythmcmaker.client.playback.TextDisplayDurationAtSeek;
import cn.frkovo.rhythmcmaker.client.playback.PlaybackTimelineClock;
import cn.frkovo.rhythmcmaker.client.playback.PlaybackDemandProfile;
import cn.frkovo.rhythmcmaker.client.playback.PlaybackDiagnostics;
import cn.frkovo.rhythmcmaker.client.playback.DisplayPose;
import cn.frkovo.rhythmcmaker.client.playback.PersistentEffectStateFold;
import cn.frkovo.rhythmcmaker.client.playback.TextDisplayEventFold;
import cn.frkovo.rhythmcmaker.common.effect.EffectPayload;
import cn.frkovo.rhythmcmaker.config.RhythmcMakerConfig;
import cn.frkovo.rhythmcmaker.scene.SceneEditStorage;
import cn.frkovo.rhythmcmaker.worldedit.WorldEditIntegration;
import cn.frkovo.rhythmcmaker.chart.ChartStorage.ImportedScene;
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
import net.minecraft.particle.DustParticleEffect;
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
import cn.frkovo.rhythmcmaker.common.text.EffectTextFormatter;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import net.minecraft.world.WorldProperties;
import net.minecraft.world.level.ServerWorldProperties;
import net.minecraft.world.rule.GameRules;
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
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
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
    public static final Item AWA_ITEM = registerMenuItem("awa", "awa~");
    public static final Item SETTINGS_ITEM = registerMenuItem("settings", "设置");
    public static final Item MORE_SETTINGS_ITEM = registerMenuItem("more_settings", "更多选项");
    public static final Item SCENE_EDITOR_ITEM = registerMenuItem("scene_editor", "场景编辑器");
    public static final Item EFFECT_TRACK_ITEM = registerMenuItem("effect_track", "特效编辑器");
    public static final Item SAVE_SCENE_ITEM = registerMenuItem("save_scene", "保存场景");
    public static final Item CHART_MENU_ITEM = registerMenuItem("chart_menu", "谱面菜单");
    public static final Item MORE_OPTIONS_RETURN_ITEM = registerMenuItem("more_options_return", "返回");
    public static final Item PLAY_ITEM = registerMenuItem("play", "播放");
    public static final Item NOTE_EDIT_ITEM = registerMenuItem("note_edit", "修改音符");
    public static final Item EXPORT_ITEM = registerMenuItem("export", "导出");
    public static final Item TAP_NOTE_ITEM = registerNoteItem("tap_note", "TAP \u97f3\u7b26");
    public static final Item LOOK_NOTE_ITEM = registerNoteItem("look_note", "LOOK \u97f3\u7b26");
    public static final Item HOLD_NOTE_ITEM = registerNoteItem("hold_note", "HOLD \u97f3\u7b26");
    public static final Item DODGE_NOTE_ITEM = registerNoteItem("dodge_note", "DODGE \u97f3\u7b26");
    public static final Item HOLD_GROUP_NOTE_ITEM = registerNoteItem("hold_group_note", "HOLD\u7ec4 \u97f3\u7b26");
    private static final Map<UUID, String> ACTIVE_CHARTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_CHART_LANES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PENDING_PLAYER_SETUP = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingHoldGroup> PENDING_HOLD_GROUPS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> PENDING_EDITOR_ENTRIES = new ConcurrentHashMap<>();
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
    private static final Map<UUID, Integer> PENDING_SCENE_TELEPORTS = new ConcurrentHashMap<>();
    private static final Map<RegistryKey<World>, EditorNoteRefreshTask> EDITOR_NOTE_REFRESH_TASKS = new ConcurrentHashMap<>();
    private static final Set<NoteDisplayChunkCleanup> NOTE_DISPLAY_CHUNK_CLEANUP_TASKS = ConcurrentHashMap.newKeySet();
    private static final Map<RegistryKey<World>, EditorNoteDisplaySweepTask> EDITOR_NOTE_DISPLAY_SWEEP_TASKS = new ConcurrentHashMap<>();
    private static final Map<RegistryKey<World>, ChartManifest> CHART_CACHE_BY_WORLD = new ConcurrentHashMap<>();
    private static final Map<String, CachedChartState> CHART_CACHE_BY_ID = new ConcurrentHashMap<>();
    private static final Gson CHART_SNAPSHOT_GSON = new Gson();
    private static final ExecutorService CHART_PERSISTENCE_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "rhythmc-maker-chart-persistence");
        thread.setDaemon(true);
        return thread;
    });
    private static final ConcurrentLinkedQueue<SceneImportTask> SCENE_IMPORT_TASKS = new ConcurrentLinkedQueue<>();
    private static final Set<String> IMPORTING_CHARTS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Map<Integer, BlockState>> DECORATION_TEMPLATES = Map.of(
        "start", loadDecorationTemplate("start"),
        "yellow", loadDecorationTemplate("yellow"),
        "green", loadDecorationTemplate("green")
    );
    private static final String HUB_MAP_MARKER = ".rhythmc_maker_hub_map_v1_installed";
    private static final String EDITOR_MAP_MARKER = ".rhythmc_maker_editor_map_v4_installed";
    private static final String CHARTER_WORLD_MARKER = ".rhythmc_maker_charter_world_v1";

    private static final String[] HUB_MAP_REGIONS = {"r.-1.-1.mca", "r.-1.0.mca", "r.0.-1.mca", "r.0.0.mca"};
    private static final String[] EDITOR_MAP_REGIONS = {"r.-1.-1.mca", "r.-1.0.mca", "r.0.-1.mca", "r.0.0.mca"};
    private static final DateTimeFormatter LAST_EDITED_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int PLAYBACK_PLATFORM_X = 200;
    private static final int PLAYBACK_PLATFORM_Y = 65;
    private static final int PLAYBACK_PLATFORM_Z = 0;
    private static final double TEXT_DISPLAY_CENTER_X = 200.5;
    private static final double TEXT_DISPLAY_CENTER_Y = 66.0;
    private static final double TEXT_DISPLAY_CENTER_Z = -1.5;
    private static final int SCENE_EDIT_BASE_X = 600;
    private static final int SCENE_SIZE = 128;
    private static final int SCENE_EDIT_SPACING = 200;
    private static final int SCENE_EDIT_MIN_Z = -64;
    private static final int SCENE_EDIT_MAX_Z = 63;
    private static final int SCENE_EDIT_MIN_Y = PLAYBACK_PLATFORM_Y - SCENE_SIZE / 2;
    private static final int SCENE_EDIT_MAX_Y = SCENE_EDIT_MIN_Y + SCENE_SIZE - 1;
    private static final double PLAYBACK_FRAME_Z = PlaybackCoordinates.CHART_ORIGIN_Z;
    private static final double PLAYBACK_APPROACH_DISTANCE = 25.0;
    private static final int PLAYBACK_MAX_PRELOADS_PER_TICK = 64;
    private static final int PLAYBACK_MAX_EFFECTS_PER_TICK = 256;
    private static final int PLAYBACK_MAX_ACTIVE_DISPLAYS = 256;
    private static final double PLAYBACK_MAX_PRELOAD_SECONDS = 15.0;
    // The note always disappears at this fixed world-space line, independent of playerSpeed.
    // Remove on the judgment line so the model and hit sound stay synchronized.
    private static final int PLAYBACK_DISPLAY_UPDATE_INTERVAL_TICKS = 1;
    // Playback distance uses a 5x visual flow multiplier.

    private static final int PLAYBACK_START_DELAY_TICKS = 0;
    private static final float EFFECT_PREVIEW_DISPLAY_VIEW_RANGE = 128.0f;
    private static final int SCENE_IMPORT_BLOCKS_PER_TICK = 4096;
    private static final int SCENE_CAPTURE_BLOCKS_PER_TICK = 8192;
    private static final int EDITOR_TRACK_REBUILD_SLOTS_PER_TICK = 32;
    private static final int SCENE_MIN_X = PLAYBACK_PLATFORM_X - SCENE_SIZE / 2;
    private static final int SCENE_MAX_X = SCENE_MIN_X + SCENE_SIZE - 1;
    private static final int SCENE_MIN_Y = PLAYBACK_PLATFORM_Y - SCENE_SIZE / 2;
    private static final int SCENE_MAX_Y = SCENE_MIN_Y + SCENE_SIZE - 1;
    private static final int SCENE_MIN_Z = PLAYBACK_PLATFORM_Z - SCENE_SIZE / 2;
    private static final int SCENE_MAX_Z = SCENE_MIN_Z + SCENE_SIZE - 1;
    private static final int SCENE_BORDER_INTERVAL_TICKS = 4;
    private static final int SCENE_BORDER_STEP = 8;
    private static final DustParticleEffect SCENE_BORDER_GLOW = new DustParticleEffect(0x72E8FF, 1.35f);
    private static final DustParticleEffect SCENE_BORDER_WHITE_GLOW = new DustParticleEffect(0xF3F8FF, 1.2f);
    private static final DustParticleEffect SCENE_CENTER_GLOW = new DustParticleEffect(0xFF3030, 2.8f);
    private static final DustParticleEffect PLAYBACK_FRAME_GLOW = new DustParticleEffect(0x397BFF, 1.8f);
    private static volatile RhythmcMakerConfig config = new RhythmcMakerConfig();
    private static volatile MinecraftServer activeServer;
    private static volatile MinecraftServer chartCacheServer;
    private static long lastAutosaveTick;

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            activeServer = server;
            chartCacheServer = server;
            CHART_CACHE_BY_ID.clear();
            CHART_CACHE_BY_WORLD.clear();
            config = RhythmcMakerConfig.load(server);
            Path root = server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize();
            installHubMap(root);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            LOGGER.info("Rhythmc maker dynamic chart dimensions are loaded on demand");
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            flushChartPersistence(server);
            for (UUID playerId : Set.copyOf(PLAYBACK_CHUNK_TICKETS_BY_PLAYER.keySet())) releasePlaybackChunkTickets(server, playerId);
        });
        registerOptionalWorldEditIntegration();
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            if (!isEditorWorld(world)) return;
            ChunkPos chunkPos = chunk.getPos();
            // Chunk generation can complete on a worker executor. All observer, entity,
            // and world mutation calls below must run on the server thread.
            world.getServer().execute(() -> {
                if (!isEditorWorld(world)) return;
                cleanupStaleNoteDisplays(world, chunkPos);
                scheduleNoteDisplayChunkCleanup(world, chunkPos, false);
            });
        });
        ServerWorldEvents.LOAD.register((server, world) -> {
            if (world.getRegistryKey() == World.OVERWORLD && isCharterWorld(server, world)) {
                configureCharterWorld(server, world);
            }
            if (isEditorWorld(world)) configureEditorWorld(server, world);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            updatePendingHoldGroups(server);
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
            processPendingEditorEntries(server);
            processEditorAreaTasks(server);
            processEditorTrackRebuildTasks(server);
            processSceneEditorAreaTasks(server);
            processSceneCaptureTasks(server);
            processEditorNoteRefreshTasks(server);
            processNoteDisplayChunkCleanupTasks(server);
            processEditorNoteDisplaySweepTasks(server);
            processTrackSnapTasks(server);
            processTrackSnapUndoTasks(server);
            processScrollJudgementSessions(server);
            processPlaybackSessions(server);
            long tick = server.getTicks();
            if (tick % SCENE_BORDER_INTERVAL_TICKS == 0) showSceneBoundary(server);
            if (tick - lastAutosaveTick < ticksForSeconds(config.autosaveIntervalSeconds)) return;
            lastAutosaveTick = server.getTicks();
            for (CachedChartState state : CHART_CACHE_BY_ID.values()) {
                synchronizeChartNoteDisplays(server, state);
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
            SceneEditStorage.Scene sceneArea = chart == null ? null : sceneAtPosition(serverWorld, target, chart);
            Integer activeScene = ACTIVE_SCENE_EDITORS.get(serverPlayer.getUuid());
            if (SCENE_CAPTURE_PENDING.contains(serverPlayer.getUuid())) return ActionResult.FAIL;
            if (isWorldEditSelectionAxe(serverPlayer.getStackInHand(hand))) return ActionResult.PASS;
            if (activeScene != null) return chart != null && chart.id.equals(ACTIVE_SCENE_CHARTS.get(serverPlayer.getUuid()))
                    && sceneArea != null && sceneArea.index == activeScene ? ActionResult.PASS : ActionResult.FAIL;
            if (sceneArea != null) return ActionResult.FAIL;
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
            if (!isValidNotePosition(target, chart, serverWorld)) return ActionResult.FAIL;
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
            SceneEditStorage.Scene sceneArea = chart == null ? null : sceneAtPosition(serverWorld, pos, chart);
            Integer activeScene = ACTIVE_SCENE_EDITORS.get(serverPlayer.getUuid());
            if (activeScene != null && isWorldEditSelectionAxe(serverPlayer.getMainHandStack())) return true;
            if (SCENE_CAPTURE_PENDING.contains(serverPlayer.getUuid()) || hasPlaybackSession(player.getUuid())) return false;
            if (activeScene != null) return chart != null && chart.id.equals(ACTIVE_SCENE_CHARTS.get(serverPlayer.getUuid()))
                    && sceneArea != null && sceneArea.index == activeScene;
            if (sceneArea != null) return false;
            if (chart == null) return false;
            if (!isNoteBlock(state.getBlock())) return false;
return true;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerWorld serverWorld) || !isEditorWorld(world)
                    || !(player instanceof ServerPlayerEntity serverPlayer) || !isNoteBlock(state.getBlock())) return;
            ChartManifest chart = loadActiveChart(serverPlayer, serverWorld.getServer());
            int brokenType = noteTypeForBlockState(state);
            boolean exactNoteBlock = chart != null && chart.notes != null && chart.notes.stream()
                    .anyMatch(note -> NoteEditRules.hasBlockRepresentationAt(note, brokenType, pos.getX(), pos.getY(), pos.getZ()));
            if (exactNoteBlock) removeNote(chart, serverWorld, pos, brokenType, serverPlayer.getUuid());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            cancelPendingHoldGroup(player.getUuid());
            boolean returningFromChart = player.getEntityWorld() instanceof ServerWorld world && isEditorWorld(world);
            PENDING_PLAYER_SETUP.remove(player.getUuid());
            PENDING_EDITOR_ENTRIES.remove(player.getUuid());
            restoreSceneHotbar(player);
            queueSceneCaptureOnDisconnect(server, player);
            ACTIVE_SCENE_EDITORS.remove(player.getUuid());
            ACTIVE_SCENE_CHARTS.remove(player.getUuid());
            TRACK_SNAP_TASKS.remove(player.getUuid());
            TRACK_SNAP_UNDO_TASKS.remove(player.getUuid());
            SCENE_OPERATION_STATUS.remove(player.getUuid());
            DIMENSION_TRAVEL_READY.remove(player.getUuid());
            stopPlayback(server, player, false);
            if (returningFromChart && isCharterWorld(server, server.getOverworld())) {
                player.teleport(server.getOverworld(), CHARTER_SPAWN.getX(), CHARTER_SPAWN.getY(), CHARTER_SPAWN.getZ(), Set.of(), 0.0f, 0.0f, false);
                setPlayerSpawn(player, server.getOverworld(), CHARTER_SPAWN);
            }
            saveActiveChart(server, player);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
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
            for (cn.frkovo.rhythmcmaker.common.note.NoteCoordinateField field : cn.frkovo.rhythmcmaker.common.note.NoteCoordinateField.values()) {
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
             dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_sync_formal_playback")
                 .then(net.minecraft.server.command.CommandManager.argument("songSeconds", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                     .executes(context -> syncFormalPlayback(context.getSource(), com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(context, "songSeconds")))));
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
                                com.mojang.brigadier.arguments.StringArgumentType.getString(context, "mode"))))));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_prepare")
                .executes(context -> prepareEffectPreview(context.getSource())));
            dispatcher.register(net.minecraft.server.command.CommandManager.literal("rhythmc_effect_preview_close")
                .executes(context -> closeEffectPreview(context.getSource())));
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
        world.getGameRules().setValue(GameRules.ADVANCE_TIME, true, server);
        ((ServerWorldProperties) world.getLevelProperties()).setGameMode(GameMode.CREATIVE);
        world.setSpawnPoint(WorldProperties.SpawnPoint.create(world.getRegistryKey(), EDITOR_SPAWN, 0.0f, 0.0f));
    }
    private static void prepareHubPlayer(MinecraftServer server, ServerPlayerEntity player, ServerWorld hub) {
        configureCharterWorld(server, hub);
        player.getInventory().clear();
        player.changeGameMode(GameMode.CREATIVE);
        if (player.getEntityWorld() == hub) {
            player.requestTeleport(0.0, 65.0, 0.0);
        } else {
            player.teleport(hub, 0.0, 65.0, 0.0, Set.of(), 0.0f, 0.0f, false);
        }
        setPlayerSpawn(player, hub, CHARTER_SPAWN);
        giveCharterItems(player);
        LOGGER.info("Prepared hub player {} at {}", player.getName().getString(), player.getBlockPos());
    }
    private static void prepareEditorPlayer(MinecraftServer server, ServerPlayerEntity player, ServerWorld editor) {
        configureEditorWorld(server, editor);
        setEditorPlayerSpawn(player, editor);
        player.getInventory().clear();
        player.changeGameMode(GameMode.CREATIVE);
        if (player.getEntityWorld() == editor) {
            player.requestTeleport(EDITOR_SPAWN.getX(), EDITOR_SPAWN.getY(), EDITOR_SPAWN.getZ());
        } else {
            player.teleport(editor, EDITOR_SPAWN.getX(), EDITOR_SPAWN.getY(), EDITOR_SPAWN.getZ(), Set.of(), 0.0f, 0.0f, false);
        }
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
    private static void giveCharterItems(ServerPlayerEntity player) {
        player.getInventory().clear();
        player.getInventory().setStack(0, menuStack(START_CHART_ITEM));
        player.getInventory().setStack(4, menuStack(AWA_ITEM));
        player.getInventory().setStack(8, menuStack(SETTINGS_ITEM));
        player.currentScreenHandler.sendContentUpdates();
    }
    private static void giveEditorItems(ServerPlayerEntity player) {
        player.getInventory().clear();
        player.getInventory().setStack(0, new ItemStack(LOOK_NOTE_ITEM));
        player.getInventory().setStack(1, new ItemStack(DODGE_NOTE_ITEM));
        player.getInventory().setStack(2, new ItemStack(HOLD_NOTE_ITEM));
        player.getInventory().setStack(3, new ItemStack(TAP_NOTE_ITEM));
        player.getInventory().setStack(4, menuStack(PLAY_ITEM));
        player.getInventory().setStack(5, menuStack(NOTE_EDIT_ITEM));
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
        player.getInventory().clear();
        player.getInventory().setStack(0, menuStack(SCENE_EDITOR_ITEM));
        player.getInventory().setStack(1, menuStack(EFFECT_TRACK_ITEM));
        player.getInventory().setStack(4, menuStack(EXPORT_ITEM));

        player.getInventory().setStack(7, menuStack(SETTINGS_ITEM));
        player.getInventory().setStack(8, menuStack(MORE_OPTIONS_RETURN_ITEM));
        player.currentScreenHandler.sendContentUpdates();
        return 1;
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
    private static int enterChartDimension(net.minecraft.server.command.ServerCommandSource source, String chartId) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        stopPlayback(source.getServer(), player, false);
        if (!DIMENSION_TRAVEL_READY.contains(player.getUuid())) {
            player.sendMessage(Text.literal("制谱器正在完成玩家初始化，请稍后重试"), false);
            return 0;
        }
        ChartManifest chart;
        try {
            chart = cachedChart(source.getServer(), chartId);
            if (chart == null) { player.sendMessage(Text.literal("找不到谱面：" + chartId), false); return 0; }
            cacheChart(source.getServer(), chart);
            if (IMPORTING_CHARTS.contains(chart.id)) { player.sendMessage(Text.literal("该谱面的场景仍在导入，请稍后重试"), true); return 0; }
            chart.trackLength = calculateTrackLength(chart);
            saveChart(source.getServer(), chart);
            String previousDimensionId = chart.dimensionId;
            ChartDimensionManager.key(chart);
            if (!chart.dimensionId.equals(previousDimensionId)) saveChart(source.getServer(), chart);
            ServerWorld editor = ChartDimensionManager.getOrCreate(source.getServer(), chart);
            if (EDITOR_TRACK_REBUILD_TASKS.containsKey(editor.getRegistryKey())) {
                player.sendMessage(Text.literal("该谱面的制谱器轨道仍在生成，请稍后进入"), true);
                return 0;
            }
            String validationError = validateEditorEntry(source.getServer(), player, chart, editor);
            if (validationError != null) {
                player.sendMessage(Text.literal("进入谱面制谱维度已取消：" + validationError), false);
                return 0;
            }
            String previousChartId = ACTIVE_CHARTS.get(player.getUuid());
            if (previousChartId != null && !previousChartId.equals(chartId)) {
                ChartManifest previousChart = cachedChart(source.getServer(), previousChartId);
                if (previousChart != null) clearChartNoteBlocks(editor, previousChart);
            }
            EDITOR_NOTE_REFRESH_TASKS.remove(editor.getRegistryKey());
            clearAllChartNoteDisplays(editor);
            ACTIVE_CHARTS.put(player.getUuid(), chartId);
            CHART_CACHE_BY_WORLD.put(editor.getRegistryKey(), chart);
            ACTIVE_CHART_LANES.put(player.getUuid(), laneCount(chart));
            SELECTED_START_BEATS.put(player.getUuid(), Math.max(1, Math.min(Math.max(1, chart.beatCount), chart.selectedStartBeat)));
            if (!hasEditorTrack(chart)) {
                restoreEditorTrackFoundation(editor, 0, chart.trackLength, laneCount(chart));
                extendEditorArea(editor, 0, chart.trackLength, chartBeats(source.getServer(), chartId), laneCount(chart), player.getUuid());
            }
            Path initialScene = SceneEditStorage.schematicPath(source.getServer(), chart.id, 1);
            SceneEditorAreaKey initialAreaKey = new SceneEditorAreaKey(editor.getRegistryKey(), PLAYBACK_PLATFORM_X);
            boolean initialCapturePending = SCENE_CAPTURE_TASKS.stream()
                    .anyMatch(task -> chart.id.equals(task.chartId) && task.sceneIndex == 1);
            boolean initialScenePending = SCENE_EDITOR_AREA_TASKS.containsKey(initialAreaKey)
                    || initialCapturePending || IMPORTING_CHARTS.contains(chart.id);
            if ((!chart.sceneInitialized || !Files.isRegularFile(initialScene)) && !initialScenePending) {
                if (Files.isRegularFile(initialScene)) {
                    SCENE_IMPORT_TASKS.offer(new SceneImportTask(chart, initialScene, PLAYBACK_PLATFORM_X, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z));
                    IMPORTING_CHARTS.add(chart.id);
                } else {
                    SceneEditStorage.save(source.getServer(), chart.id, SceneEditStorage.list(source.getServer(), chart.id));
                    queueSceneEditorArea(editor, PLAYBACK_PLATFORM_X, laneCount(chart), chart.id, 1);
                }
                chart.sceneInitialized = true;
                saveChart(source.getServer(), chart);
                queueChartSave(source.getServer(), CHART_CACHE_BY_ID.get(chart.id));
            }
            markSelectedStartBeat(editor, chart, selectedStartBeat(player, chart));
            // Queue note updates so the dimension-change packet is not delayed by a full-chart refresh.
            refreshNoteDisplays(editor, chart);
            PENDING_EDITOR_ENTRIES.put(player.getUuid(), chartId);
        } catch (IOException | RuntimeException exception) {
            ACTIVE_CHARTS.remove(player.getUuid());
            ACTIVE_CHART_LANES.remove(player.getUuid());
            SELECTED_START_BEATS.remove(player.getUuid());
            LOGGER.error("Failed to enter Rhythmc maker chart dimension {}", chartId, exception);
            player.sendMessage(Text.literal("进入谱面制谱维度失败，请查看 latest.log"), false);
            return 0;
        }
        player.sendMessage(Text.literal("正在进入谱面制谱维度：" + chart.title), true);
        return 1;
    }
    private static void cancelPlaybackSceneImports(PlaybackSession session) {
        SCENE_IMPORT_TASKS.removeIf(task -> session.sessionId.equals(task.playbackSessionId));
        if (SCENE_IMPORT_TASKS.stream().noneMatch(task -> task.chart.id.equals(session.chart.id))) {
            IMPORTING_CHARTS.remove(session.chart.id);
        }
    }
    private static void processSceneImportTasks(MinecraftServer server) {
        SceneImportTask task = SCENE_IMPORT_TASKS.peek();
        if (task == null) return;
        try {
            if (!task.process(server, SCENE_IMPORT_BLOCKS_PER_TICK)) return;
            SCENE_IMPORT_TASKS.poll();
            boolean remaining = SCENE_IMPORT_TASKS.stream().anyMatch(pending -> pending.chart.id.equals(task.chart.id));
            if (!remaining) {
                IMPORTING_CHARTS.remove(task.chart.id);
                LOGGER.info("Finished importing Rhythmc scenes for chart {}", task.chart.id);
            }
        } catch (IOException | RuntimeException exception) {
            SCENE_IMPORT_TASKS.poll();
            SCENE_IMPORT_TASKS.removeIf(pending -> pending.chart.id.equals(task.chart.id));
            IMPORTING_CHARTS.remove(task.chart.id);
            LOGGER.error("Failed to import Rhythmc scenes for chart {}", task.chart.id, exception);
        }
    }
    private static void processPendingEditorEntries(MinecraftServer server) {
        for (var iterator = PENDING_EDITOR_ENTRIES.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            iterator.remove();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            if (player == null || !entry.getValue().equals(ACTIVE_CHARTS.get(player.getUuid()))) continue;
            if (!DIMENSION_TRAVEL_READY.contains(player.getUuid())) continue;
            try {
                ChartManifest chart = cachedChart(server, entry.getValue());
                if (chart == null) continue;
                ServerWorld editor = ChartDimensionManager.getOrCreate(server, chart);
                String validationError = validateEditorEntry(server, player, chart, editor);
                if (validationError != null) {
                    ACTIVE_CHARTS.remove(player.getUuid());
                    SELECTED_START_BEATS.remove(player.getUuid());
                    player.sendMessage(Text.literal("进入谱面制谱维度已取消：" + validationError), false);
                    continue;
                }
                prepareEditorPlayer(server, player, editor);
                player.sendMessage(Text.literal("进入谱面：“" + chart.title + "”"), true);
            } catch (IOException | RuntimeException exception) {
                ACTIVE_CHARTS.remove(player.getUuid());
                SELECTED_START_BEATS.remove(player.getUuid());
                LOGGER.error("Failed to complete Rhythmc maker chart entry {}", entry.getValue(), exception);
                player.sendMessage(Text.literal("进入谱面制谱维度失败，请查看 latest.log"), false);
            }
        }
    }
    private static void verifyStaticEditorPool(MinecraftServer server) {
        ChartDimensionManager.preloadCharts(server);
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
    private static int returnHub(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        cancelPendingHoldGroup(player.getUuid());
        ServerWorld hub = source.getServer().getOverworld();
        if (!isCharterWorld(source.getServer(), hub)) { player.sendMessage(Text.literal("当前存档没有制谱器大厅"), false); return 0; }
        stopPlayback(source.getServer(), player, false);
        String chartId = ACTIVE_CHARTS.get(player.getUuid());
        if (chartId != null) {
            try {
                ChartManifest chart = cachedChart(source.getServer(), chartId);
                if (chart != null) {
                    chart.lastEdited = LocalDateTime.now().format(LAST_EDITED_FORMAT);
                    saveChart(source.getServer(), chart);
                    queueChartSave(source.getServer(), CHART_CACHE_BY_ID.get(chart.id));
                }
            } catch (IOException exception) {
                LOGGER.warn("Failed to record chart return time for {}", chartId, exception);
            }
        }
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
            saveChart(source.getServer(), chart);
            refreshNoteDisplays(world, chart);
        } catch (IOException ignored) {
            return 0;
        }
        player.sendMessage(Text.literal("谱面偏移值：" + chart.offsetMillis + " ms"), true);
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
            player.sendMessage(Text.literal("轨道宽度必须是 1 至 " + EditorTrackLayout.MAX_LANE_COUNT + " 的奇数"), true);
            return 0;
        }

        if (!EditorTrackLayout.isSupportedHeight(targetHeight)) return 0;
        EditorTrackLayout previousLayout = EditorTrackLayout.of(chart);
        EditorTrackLayout targetLayout = EditorTrackLayout.of(targetLaneCount, targetDivisions, targetHeight);
        if (targetHeight < previousLayout.trackHeight() && targetLayout.hasNotesAbove(chart)) {
            player.sendMessage(Text.literal("无法降低轨道：请先移动或删除超高音符"), true);
            return 0;
        }
        int previousDivisions = divisionsPerBeat(chart);
        int previousLaneCount = laneCount(chart);
        int previousTrackLength = Math.max(chart.trackLength, calculateTrackLength(chart));
        if (targetDivisions == previousDivisions && targetLaneCount == previousLaneCount && targetHeight == previousLayout.trackHeight()) {
            player.sendMessage(Text.literal("制谱器轨道已是 " + targetLaneCount + " × " + targetDivisions), true);
            return 1;
        }
        if (targetLaneCount < previousLaneCount && hasNotesOutsideLaneRange(chart, targetLaneCount)) {
            player.sendMessage(Text.literal("无法缩窄轨道：请先移动或删除外侧轨道上的音符"), true);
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
                    player.sendMessage(Text.literal("制谱器轨道正在生成，请等待当前任务完成"), true);
                    return 0;
                }
                EDITOR_TRACK_ADJUSTMENTS.add(player.getUuid());
                EDITOR_AREA_TASKS.remove(editor.getRegistryKey());
                EDITOR_NOTE_REFRESH_TASKS.remove(editor.getRegistryKey());
                EDITOR_NOTE_DISPLAY_SWEEP_TASKS.remove(editor.getRegistryKey());
            }
            targetLayout.applyTo(chart);
            ACTIVE_CHART_LANES.put(player.getUuid(), targetLaneCount);
            repositionNotes(chart);
            HoldGroupModel.getInstance().reconcile(chart);
            if (editor != null) clearNoteBlocks(editor, chart, oldNotePositions);
            chart.trackLength = calculateTrackLength(chart);
            saveChart(source.getServer(), chart);
            invalidateTrackSnapUndo(player.getUuid());
            if (editor != null) CHART_CACHE_BY_WORLD.put(editor.getRegistryKey(), chart);
            if (editor != null) {
                EditorTrackRebuildTask rebuildTask = new EditorTrackRebuildTask(editor.getRegistryKey(), 0, previousTrackLength, chart.trackLength, targetDivisions, targetLaneCount, previousLaneCount, player.getUuid(), previousBeat);
                EDITOR_TRACK_REBUILD_TASKS.put(editor.getRegistryKey(), rebuildTask);
            }
            if (editor == null) {
                player.sendMessage(Text.literal("制谱器轨道已更新为 " + laneCount(chart) + " × " + divisionsPerBeat(chart)), true);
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
            player.sendMessage(Text.literal("制谱器轨道更新失败，已恢复原布局"), true);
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
            player.sendMessage(Text.literal("没有需要吸附的音符"), true);
            return 1;
        }
        TrackSnapTask task = new TrackSnapTask(player, chart, world, original);
        TRACK_SNAP_TASKS.put(player.getUuid(), task);
        beginSceneOperation(player.getUuid(), "正在吸附中：0%（0/" + task.total + "）");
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
                double targetZ = cn.frkovo.rhythmcmaker.common.note.NoteSnapModel.getInstance().targetZ(task.chart, note);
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
            if (task.lastProgressTick < 0 || tick - task.lastProgressTick >= 20L) {
                task.lastProgressTick = tick;
                int percent = task.total == 0 ? 100 : Math.min(99, task.cursor * 100 / task.total);
                updateSceneOperation(playerId, "正在吸附中：" + percent + "%（" + task.cursor + "/" + task.total + "）");
            }
            if (task.cursor >= task.total) finishTrackSnapTask(server, playerId, task);
        }
    }

    private static void finishTrackSnapTask(MinecraftServer server, UUID playerId, TrackSnapTask task) {
        if (!TRACK_SNAP_TASKS.remove(playerId, task)) return;
        try {
            if (task.changed.isEmpty() && task.removed.isEmpty()) {
                completeSceneOperation(playerId, "没有需要吸附的音符");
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
            completeSceneOperation(playerId, "轨道吸附完成：修改 " + task.changed.size() + " 个，删除重复 " + task.removed.size() + " 个，剩余 " + task.retained.size() + " 个");
        } catch (IOException | RuntimeException exception) {
            task.chart.notes = task.original;
            completeSceneOperation(playerId, "轨道吸附失败，已完全回滚");
            LOGGER.warn("Failed to persist fractional note snap for chart {}", task.chart.id, exception);
        }
    }

    private static int undoFractionalNoteSnap(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        TrackSnapUndo undo = TRACK_SNAP_UNDOS.get(player.getUuid());
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (undo == null || chart == null || !undo.chartId.equals(chart.id) || !(player.getEntityWorld() instanceof ServerWorld world)) {
            player.sendMessage(Text.literal("没有可撤销的轨道吸附"), true);
            return 0;
        }
        if (isSceneOperationBusy(player.getUuid())) return 0;
        TrackSnapUndoTask task = new TrackSnapUndoTask(chart, world, undo, copyNotes(chart.notes));
        TRACK_SNAP_UNDO_TASKS.put(player.getUuid(), task);
        beginSceneOperation(player.getUuid(), "正在撤销吸附：0%（0/" + task.total + "）");
        return 1;
    }
    private static void processTrackSnapUndoTasks(MinecraftServer server) {
        for (var entry : TRACK_SNAP_UNDO_TASKS.entrySet()) {
            UUID playerId = entry.getKey();
            TrackSnapUndoTask task = entry.getValue();
            task.cursor = Math.min(task.total, task.cursor + 32);
            int percent = task.total == 0 ? 100 : Math.min(99, task.cursor * 100 / task.total);
            updateSceneOperation(playerId, "正在撤销吸附：" + percent + "%（" + task.cursor + "/" + task.total + "）");
            if (task.cursor >= task.total) finishTrackSnapUndoTask(server, playerId, task);
        }
    }

    private static void finishTrackSnapUndoTask(MinecraftServer server, UUID playerId, TrackSnapUndoTask task) {
        if (!TRACK_SNAP_UNDO_TASKS.remove(playerId, task)) return;
        try {
            clearCurrentNoteBlocks(task.world, task.chart);
            java.util.List<ChartManifest.Note> restored = new java.util.ArrayList<>();
            java.util.Set<String> snappedNoteIds = task.undo.snappedNoteIds;
            for (ChartManifest.Note note : task.undo.originalNotes) {
                ChartManifest.Note copy = copyNote(note);
                restored.add(copy);
            }
            for (ChartManifest.Note note : task.current) {
                if (note.id == null || note.id.isBlank() || !snappedNoteIds.contains(note.id)) restored.add(copyNote(note));
            }
            task.chart.notes = restored;
            updateChartTotalBeats(task.chart);
            saveChartSynchronously(server, task.chart);
            TRACK_SNAP_UNDOS.remove(playerId);
            refreshNoteDisplays(task.world, task.chart);
            completeSceneOperation(playerId, "已撤销上次轨道吸附");
        } catch (IOException | RuntimeException exception) {
            completeSceneOperation(playerId, "撤销保存失败，未完成撤销");
            LOGGER.warn("Failed to undo fractional note snap for chart {}", task.chart.id, exception);
        }
    }

    private static java.util.List<ChartManifest.Note> copyNotes(java.util.List<ChartManifest.Note> notes) {
        java.util.List<ChartManifest.Note> result = new java.util.ArrayList<>();
        if (notes != null) for (ChartManifest.Note note : notes) if (note != null) result.add(copyNote(note));
        return result;
    }
    private static ChartManifest.Note copyNote(ChartManifest.Note source) {
        ChartManifest.Note target = new ChartManifest.Note();
        target.id = source.id; target.type = source.type; target.trackId = source.trackId; target.beat = source.beat; target.time = source.time;
        target.x = source.x; target.y = source.y; target.z = source.z; target.sourceX = source.sourceX; target.sourceY = source.sourceY; target.sourceZ = source.sourceZ;
        target.scaleX = source.scaleX; target.scaleY = source.scaleY; target.scaleZ = source.scaleZ; target.rotationX = source.rotationX; target.rotationY = source.rotationY; target.rotationZ = source.rotationZ; target.holdGroup = source.holdGroup;
        target.holdRole = source.holdRole; target.visualOnly = source.visualOnly; target.editorBeat = source.editorBeat;
        return target;
    }

private static void flushActiveChart(MinecraftServer server, ServerPlayerEntity player) {
        String id = ACTIVE_CHARTS.get(player.getUuid());
        if (id == null) return;
        CachedChartState state = CHART_CACHE_BY_ID.get(id);
        try {
            if (state == null) state = cacheChart(server, ChartStorage.find(server, id));
            if (state != null) saveChartSynchronously(server, state.chart);
        } catch (IOException exception) {
            LOGGER.error("Failed to flush active chart {}", id, exception);
            player.sendMessage(Text.literal("谱面写回失败，已保留当前编辑状态"), false);
        }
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
        synchronized (state) {
            state.revision++;
            state.saving = false;
            state.dirty = true;
        }
        ChartStorage.update(server, chart);
        synchronized (state) {
            state.dirty = false;
        }
    }
    private static void saveChart(MinecraftServer server, ChartManifest chart) throws IOException {
        CachedChartState state = cacheChart(server, chart);
        if (state == null) throw new IOException("谱面缓存无效");
        synchronized (state) {
            state.revision++;
            state.dirty = true;
        }
    }
    public static void saveCurrentChart(MinecraftServer server, ServerPlayerEntity player) { saveActiveChart(server, player); }
    public static void updateChart(MinecraftServer server, ChartManifest chart) throws IOException {
        CachedChartState state = cacheChart(server, chart);
        synchronized (state) { state.chart = chart; }
        saveChart(server, chart);
        if (state != null) queueChartSave(server, state);
    }
    public static String activeChart(ServerPlayerEntity player) { return ACTIVE_CHARTS.get(player.getUuid()); }
    public static boolean canUndoTrackSnap(UUID playerId) { return playerId != null && TRACK_SNAP_UNDOS.containsKey(playerId); }
    public static void saveEffectEditor(MinecraftServer server, ServerPlayerEntity player,
                                       java.util.List<com.google.gson.JsonObject> effects,
                                       cn.frkovo.rhythmcmaker.common.effect.editor.EffectEditorLayout layout) throws IOException {
        ChartManifest current = cachedChart(server, activeChart(player));
        if (current == null) throw new IOException("活动谱面已关闭");
        current.effects = effects;
        current.effectEditorLayout = layout;
        updateChart(server, current);
    }
    public static void invalidateChart(String chartId) {
        if (chartId == null || chartId.isBlank()) return;
        CHART_CACHE_BY_ID.remove(chartId);
        CHART_CACHE_BY_WORLD.entrySet().removeIf(entry -> entry.getValue() != null && chartId.equals(entry.getValue().id));
    }

    public static boolean isChartImporting(String chartId) {
        return chartId != null && IMPORTING_CHARTS.contains(chartId);
    }

    public static boolean isEditorTrackAdjustmentPending(UUID playerId) {
        return EDITOR_TRACK_ADJUSTMENTS.contains(playerId);
    }

    public static boolean updateEffectEditorDivisions(ServerPlayerEntity player, int divisions) throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        ChartManifest chart = cachedChart(player.getEntityWorld().getServer(), activeChart(player));
        return chart != null && updateEditorLayout(player.getCommandSource(), chart, divisions, laneCount(chart)) == 1;
    }
    private static boolean rejectEditorTrackAdjustment(ServerPlayerEntity player) {
        if (!EDITOR_TRACK_ADJUSTMENTS.contains(player.getUuid())) return false;
        long tick = activeServer == null ? Long.MAX_VALUE : activeServer.getTicks();
        long previousNotice = EDITOR_TRACK_ADJUSTMENT_NOTICES.getOrDefault(player.getUuid(), Long.MIN_VALUE);
        if (tick - previousNotice >= 20L) {
            player.sendMessage(Text.literal("正在调整制谱器轨道中，请等待调整完成"), true);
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
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        List<ChartManifest.Note> previous = editedNoteSnapshot(chart, note);
        if (!cn.frkovo.rhythmcmaker.common.note.NoteEditingModel.getInstance().setPosition(chart, note, x, y, beat)) return 0;
        return finishNoteEdit(player, world, chart, note, previous);
    }

    private static int editChartNoteCoordinate(net.minecraft.server.command.ServerCommandSource source, String noteId,
                                               cn.frkovo.rhythmcmaker.common.note.NoteCoordinateField field, double value)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ChartManifest chart = loadActiveChart(source.getPlayerOrThrow(), source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        double x = field == cn.frkovo.rhythmcmaker.common.note.NoteCoordinateField.X ? value : note.x;
        double y = field == cn.frkovo.rhythmcmaker.common.note.NoteCoordinateField.Y ? value : NoteEditRules.editorRelativeY(note.y, note.type);
        return editChartNote(source, noteId, x, y, note.beat);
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
        player.sendMessage(Text.literal("音符已更新"), true);
        return 1;
    }

    private static int changeChartNoteType(net.minecraft.server.command.ServerCommandSource source, String noteId, int type)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null || (type < 0 || type > 3)) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null || note.type == type || note.holdGroup >= 0) return 0;
        int oldType = note.type;
        double oldX = note.x;
        double oldY = note.y;
        double oldZ = note.z;
        if (!cn.frkovo.rhythmcmaker.common.note.NoteEditingModel.getInstance().setType(chart, note, type)) return 0;
        updateNoteWorldRepresentation(world, chart, note, oldX, oldY, oldZ, oldType);
        invalidateTrackSnapUndo(player.getUuid());
        CachedChartState state = cacheChart(source.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(source.getServer(), state);
        player.sendMessage(Text.literal("音符类型已改为 " + noteTypeName(type)), true);
        return 1;
    }

    private static int editChartNoteTiming(net.minecraft.server.command.ServerCommandSource source, String noteId, double beat)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Double.isFinite(beat) || beat < 0.0 || beat > EditorBeat.MAX_WHOLE) return 0;
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null && noteId.equals(candidate.id)).findFirst().orElse(null);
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
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        List<ChartManifest.Note> previous = editedNoteSnapshot(chart, note);
        if (!cn.frkovo.rhythmcmaker.common.note.NoteEditingModel.getInstance().setBeat(chart, note, new EditorBeat(whole, numerator, denominator))) return 0;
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
        ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null && noteId.equals(candidate.id)).findFirst().orElse(null);
        if (note == null) return 0;
        List<ChartManifest.Note> previous = editedNoteSnapshot(chart, note);
        if (!cn.frkovo.rhythmcmaker.common.note.NoteEditingModel.getInstance().setTransform(chart, note, field, value)) return 0;
        return finishNoteEdit(player, world, chart, note, previous);
    }

    private static int deleteChartNote(net.minecraft.server.command.ServerCommandSource source, String noteId)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)
                || !isNoteEditTool(player.getMainHandStack())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || chart.notes == null) return 0;
        ChartManifest.Note selected = chart.notes.stream().filter(note -> note != null && noteId.equals(note.id)).findFirst().orElse(null);
        if (selected == null) return 0;
        int removedGroup = selected.holdGroup;
        List<ChartManifest.Note> removed = selected.holdGroup < 0
                ? List.of(selected) : HoldGroupRules.members(chart, selected.trackId, selected.holdGroup);
        if (removedGroup >= 0) clearEditorHoldDisplays(world, chart.id, selected.trackId, removedGroup);
        for (ChartManifest.Note note : removed) removeStoredNote(world, chart, note);
        chart.notes.removeAll(removed);
        CachedChartState state = cacheChart(source.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(source.getServer(), state);
        updateChartTotalBeats(chart);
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
        if (chart == null || !isValidNotePosition(target, chart, world) || target.getY() != 65
                || containsNote(chart, world, target)) return ActionResult.FAIL;
        if (player.getInventory().getStack(player.getInventory().getSelectedSlot()).isOf(HOLD_GROUP_NOTE_ITEM) == false) {
            return ActionResult.FAIL;
        }
        double beat = PlaybackCoordinates.editorBeatAtBlockZ(chart, target.getZ());
        int trackId = activeNoteTrack(chart);
        PendingHoldGroup pending = PENDING_HOLD_GROUPS.get(player.getUuid());
        if (pending != null) {
            if (!pending.chart().id.equals(chart.id) || pending.world() != world
                    || pending.selectedSlot() != player.getInventory().getSelectedSlot()) {
                cancelPendingHoldGroup(player.getUuid());
                return ActionResult.FAIL;
            }
            if (!HoldGroupRules.canAppend(pending.head(), trackId, beat)) {
                player.sendMessage(Text.literal("\u5c3e\u97f3\u7b26\u5fc5\u987b\u4f4d\u4e8e\u540c\u8f68\u9053\u4e14 Beat \u665a\u4e8e\u5934\u97f3\u7b26"), true);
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
            player.sendMessage(Text.literal("\u8bf7\u653e\u7f6e\u5c3e\u97f3\u7b26"), true);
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
            player.sendMessage(Text.literal("Hold \u97f3\u7b26\u7ec4\u5df2\u521b\u5efa"), true);
            rebuildEditorHoldDisplays(world, chart, trackId, groupId);
        }
        invalidateTrackSnapUndo(player.getUuid());
        updateNoteWorldRepresentation(world, chart, note, note.x, note.y, note.z, note.type);
        CachedChartState state = cacheChart(world.getServer(), chart);
        synchronized (state) { state.revision++; state.dirty = true; }
        queueChartSave(world.getServer(), state);
        return ActionResult.SUCCESS;
    }

    private static int activeNoteTrack(ChartManifest chart) {
        return chart.tracks == null || chart.tracks.isEmpty() ? 0 : chart.tracks.getFirst().id;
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
        removeNoteDisplay(world, noteTag(chart.id, note.id));
        if (NoteEditRules.requiresDisplayEntity(note.x, note.y, note.z)) return;
        BlockPos position = BlockPos.ofFloored(note.x, note.y, note.z);
        boolean shared = chart.notes.stream().anyMatch(candidate -> candidate != null && candidate != note && isBlockNoteAt(candidate, position));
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
        if (chart == null || chart.id == null || chart.id.isBlank()) return null;
        if (chartCacheServer != server) {
            chartCacheServer = server;
            CHART_CACHE_BY_ID.clear();
            CHART_CACHE_BY_WORLD.clear();
        }
        CachedChartState state = CHART_CACHE_BY_ID.computeIfAbsent(chart.id, ignored -> new CachedChartState(chart));
        synchronized (state) {
            if (!hasChartContent(state.chart) && hasChartContent(chart)) state.chart = chart;
        }
        return state;
    }

    private static boolean hasChartContent(ChartManifest chart) {
        return chart != null && ((chart.tracks != null && !chart.tracks.isEmpty())
                || (chart.notes != null && !chart.notes.isEmpty())
                || (chart.effects != null && !chart.effects.isEmpty()));
    }

    public static ChartManifest activeChartSnapshot(MinecraftServer server, String chartId) {
        CachedChartState state = CHART_CACHE_BY_ID.get(chartId);
        if (state == null) return null;
        synchronized (state) { return copyChart(state.chart); }
    }

    private static ChartManifest cachedChart(MinecraftServer server, String chartId) throws IOException {
        if (chartId == null || chartId.isBlank()) return null;
        CachedChartState cached = CHART_CACHE_BY_ID.get(chartId);
        if (cached != null && hasChartContent(cached.chart)) return cached.chart;
        ChartManifest chart = ChartStorage.find(server, chartId);
        if (chart == null) return cached == null ? null : cached.chart;
        CachedChartState state = cacheChart(server, chart);
        synchronized (state) {
            if (!state.dirty && hasChartContent(chart)) state.chart = chart;
            return state.chart;
        }
    }

    private static boolean queueChartSave(MinecraftServer server, CachedChartState state) {
        long revision;
        ChartManifest snapshot;
        synchronized (state) {
            if (!state.dirty || state.saving) return false;
            state.saving = true;
            revision = state.revision;
            snapshot = copyChart(state.chart);
        }
        CHART_PERSISTENCE_EXECUTOR.submit(() -> {
            try {
                ChartStorage.update(server, snapshot);
                boolean savedCurrentRevision;
                synchronized (state) {
                    savedCurrentRevision = state.revision == revision;
                    if (savedCurrentRevision) state.dirty = false;
                    state.saving = false;
                }
            } catch (IOException exception) {
                synchronized (state) { state.saving = false; }
                server.execute(() -> LOGGER.warn("Failed to persist chart {}", state.chart.id, exception));
            }
        });
        return true;
    }

    private static ChartManifest copyChart(ChartManifest chart) {
        return cn.frkovo.rhythmcmaker.common.note.NoteEditorDraft.snapshot(chart);
    }

    private static void flushChartPersistence(MinecraftServer server) {
        for (CachedChartState state : CHART_CACHE_BY_ID.values()) {
            synchronizeChartNoteDisplays(server, state);
            if (state.dirty) queueChartSave(server, state);
        }
        try {
            CHART_PERSISTENCE_EXECUTOR.submit(() -> { }).get(30L, TimeUnit.SECONDS);
        } catch (Exception exception) {
            LOGGER.error("Timed out while flushing chart persistence", exception);
        }
        for (CachedChartState state : CHART_CACHE_BY_ID.values()) {
            ChartManifest snapshot;
            long revision;
            synchronized (state) {
                if (!state.dirty || state.saving) continue;
                state.saving = true;
                revision = state.revision;
                snapshot = copyChart(state.chart);
            }
            try {
                ChartStorage.update(server, snapshot);
                synchronized (state) {
                    if (state.revision == revision) state.dirty = false;
                    state.saving = false;
                }
            } catch (IOException exception) {
                synchronized (state) { state.saving = false; }
                LOGGER.error("Failed to flush chart {}", snapshot.id, exception);
            }
        }
    }

    private static void synchronizeChartNoteDisplays(MinecraftServer server, CachedChartState state) {
        ChartManifest chart;
        synchronized (state) { chart = state.chart; }
        if (chart == null || chart.id == null || chart.notes == null || chart.notes.isEmpty()) return;
        java.util.Map<String, ChartManifest.Note> notesById = new java.util.HashMap<>();
        for (ChartManifest.Note note : chart.notes) if (note != null && note.id != null && !note.id.isBlank()) notesById.put(note.id, note);
        boolean changed = false;
        String prefix = "rhythmc_note:" + chart.id + ":";
        for (ServerWorld world : server.getWorlds()) {
            if (!isEditorWorld(world)) continue;
            ChartManifest worldChart = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
            if (worldChart == null) worldChart = chartForWorld(world);
            if (worldChart == null || !chart.id.equals(worldChart.id)) continue;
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
                if (note == null || NoteEditRules.usesDisplayEntity(note)) continue;
                int type = noteTypeForBlockState(world.getBlockState(BlockPos.ofFloored(note.x, note.y, note.z)));
                if (type >= 0 && note.type != type) {
                    note.type = type;
                    changed = true;
                }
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
        private boolean dirty;
        private boolean saving;
        private CachedChartState(ChartManifest chart) { this.chart = chart; }
    }
    private static int calculateTrackLength(ChartManifest chart) {
        double beats = chart.durationSeconds > 0 && chart.bpm > 0 ? ChartTiming.secondsToBeat(chart, chart.durationSeconds) : 8.0;
        chart.totalBeats = beats;
        chart.beatCount = Math.max(1, (int) Math.ceil(beats));
        return Math.max(8, chart.beatCount * divisionsPerBeat(chart));
    }

    private static void updateChartTotalBeats(ChartManifest chart) {
        if (chart.notes == null) { chart.totalBeats = 0.0; return; }
        chart.totalBeats = chart.notes.stream().filter(java.util.Objects::nonNull).mapToDouble(note -> note.beat).max().orElse(0.0);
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
    public static void updateConfig(MinecraftServer server, RhythmcMakerConfig updated) throws IOException { updated.save(server); config = updated; }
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
        try { saveChart(server, chart); } catch (IOException ignored) { return 0; }
        restoreSelectedStartBeat(world, chart, previous);
        markSelectedStartBeat(world, chart, selected);
        player.sendMessage(Text.literal("播放起始 Beat：" + selected), true);
        return 1;
    }
    private static int setStartBeat(net.minecraft.server.command.ServerCommandSource source, int requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (hasPlaybackSession(player.getUuid())) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        int maximum = Math.max(1, chart.beatCount);
        if (requestedBeat > maximum) {
            player.sendMessage(Text.literal("谱面没有这么长awa~"), true);
            return 0;
        }
        int previous = selectedStartBeat(player, chart);
        if (requestedBeat == previous) return 1;
        int selectedBeat = Math.max(1, Math.min(maximum, requestedBeat));
        SELECTED_START_BEATS.put(player.getUuid(), selectedBeat);
        chart.selectedStartBeat = selectedBeat;
        try { saveChart(source.getServer(), chart); } catch (IOException ignored) { return 0; }
        restoreSelectedStartBeat(world, chart, previous);
        markSelectedStartBeat(world, chart, selectedBeat);
        player.sendMessage(Text.literal("播放起始 Beat：" + selectedBeat), true);
        return 1;
    }
    private static int teleportToBeat(net.minecraft.server.command.ServerCommandSource source, int requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        if (requestedBeat > Math.max(1, chart.beatCount)) {
            player.sendMessage(Text.literal("谱面没有这么长awa~"), true);
            return 0;
        }
        double targetZ = PlaybackCoordinates.editorWorldZAtBeat(chart, requestedBeat - 1.0);
        player.teleport(world, player.getX(), player.getY(), targetZ, Set.of(), player.getYaw(), player.getPitch(), false);
        player.sendMessage(Text.literal("已传送至 Beat " + requestedBeat), true);
        return 1;
    }
    private static int teleportToSongTime(net.minecraft.server.command.ServerCommandSource source, double requestedSeconds) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        double totalSeconds = totalChartSeconds(chart);
        if (!Double.isFinite(requestedSeconds) || requestedSeconds > totalSeconds) {
            player.sendMessage(Text.literal("谱面没有这么长awa~"), true);
            return 0;
        }
        double targetZ = PlaybackCoordinates.editorWorldZAtBeat(chart, ChartTiming.secondsToBeat(chart, requestedSeconds));
        player.teleport(world, player.getX(), player.getY(), targetZ, Set.of(), player.getYaw(), player.getPitch(), false);
        player.sendMessage(Text.literal("已传送至 " + String.format(Locale.ROOT, "%.2f", requestedSeconds) + " 秒"), true);
        return 1;
    }
    private static int teleportToPlaybackScene(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (hasPlaybackSession(player.getUuid())) {
            player.sendMessage(Text.literal("播放中不能使用快捷传送"), true);
            return 0;
        }
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || loadActiveChart(player, source.getServer()) == null) {
            player.sendMessage(Text.literal("当前不在制谱器谱面世界"), true);
            return 0;
        }
        player.teleport(world, PLAYBACK_PLATFORM_X + 0.5, PLAYBACK_PLATFORM_Y + 1.0, PLAYBACK_PLATFORM_Z + 0.5, Set.of(), 180.0f, 0.0f, false);
        player.sendMessage(Text.literal("已传送到播放场景"), true);
        return 1;
    }
    private static int teleportToEditorPlatform(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (hasPlaybackSession(player.getUuid())) {
            player.sendMessage(Text.literal("播放中不能使用快捷传送"), true);
            return 0;
        }
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || loadActiveChart(player, source.getServer()) == null) {
            player.sendMessage(Text.literal("当前不在制谱器谱面世界"), true);
            return 0;
        }
        player.teleport(world, 0.5, 66.0, 0.5, Set.of(), 0.0f, 0.0f, false);
        player.sendMessage(Text.literal("已传送到制谱器平台"), true);
        return 1;
    }
    private static int teleportToSceneEditor(net.minecraft.server.command.ServerCommandSource source, int index) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return 0;
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) { player.sendMessage(Text.literal("当前没有活动谱面"), true); return 0; }
        try {
            SceneEditStorage.Scene scene = SceneEditStorage.list(source.getServer(), chart.id).stream().filter(value -> value.index == index).findFirst().orElse(null);
            if (scene == null) { player.sendMessage(Text.literal("场景不存在"), true); return 0; }
            SceneEditorAreaTask pendingTask = SCENE_EDITOR_AREA_TASKS.get(new SceneEditorAreaKey(world.getRegistryKey(), scene.x));
            if (pendingTask != null) {
                PENDING_SCENE_TELEPORTS.put(player.getUuid(), scene.index);
                player.sendMessage(Text.literal("场景平台正在生成，请稍候…"), true);
                return 1;
            }
            saveSceneHotbar(player);
            ACTIVE_SCENE_EDITORS.put(player.getUuid(), scene.index);
            ACTIVE_SCENE_CHARTS.put(player.getUuid(), chart.id);
            player.teleport(world, scene.x + 0.5, 66.0, 0.5, Set.of(), 0.0f, 0.0f, false);
            player.getInventory().setStack(0, menuStack(SAVE_SCENE_ITEM));
            player.currentScreenHandler.sendContentUpdates();
            player.sendMessage(Text.literal("已进入 " + scene.displayName + " 搭建场地，右键保存场景后返回"), true);
            return 1;
        } catch (IOException exception) {
            player.sendMessage(Text.literal("读取场景失败：" + exception.getMessage()), true);
            return 0;
        }
    }
    public static java.util.List<SceneEditStorage.Scene> sceneEditors(MinecraftServer server, String chartId) throws IOException {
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
        ChartManifest chart = cachedChart(server, chartId);
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chartId);
        int index = scenes.stream().mapToInt(scene -> scene.index).max().orElse(0) + 1;
        SceneEditStorage.Scene scene = new SceneEditStorage.Scene(index);
        scene.displayName = nextEffectArenaName(scenes);
        scene.name = stableSceneName(chart == null ? chartId : chart.title, scene.displayName);
        if (iconId != null && iconId.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) scene.icon = iconId;
        scenes.add(scene);
        SceneEditStorage.save(server, chartId, scenes);
        if (chart != null) {
            ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
            if (operationPlayerId != null) beginSceneOperation(operationPlayerId, "场景正在生成或重置中，期间请勿进行其他操作");
            queueSceneEditorArea(world, scene.x, laneCount(chart), chart.id, scene.index, operationPlayerId, "生成成功");
        }
        return scene;
    }
    private static String nextEffectArenaName(java.util.List<SceneEditStorage.Scene> scenes) {
        java.util.Set<String> names = scenes.stream().map(scene -> scene.displayName).collect(java.util.stream.Collectors.toSet());
        int suffix = 1;
        while (names.contains("effect_arena_" + suffix)) suffix++;
        return "effect_arena_" + suffix;
    }
    private static String stableSceneName(String songTitle, String displayName) {
        return sceneNamePart(songTitle) + "-" + sceneNamePart(displayName);
    }
    private static String sceneNamePart(String value) {
        String normalized = value == null ? "" : value.trim().replaceAll("[^a-zA-Z0-9._-]+", "_");
        return normalized.isBlank() ? "scene" : normalized;
    }
    public static void saveSceneEditor(MinecraftServer server, String chartId, SceneEditStorage.Scene scene) throws IOException {
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chartId);
        for (int index = 0; index < scenes.size(); index++) if (scenes.get(index).index == scene.index) scenes.set(index, scene);
        SceneEditStorage.save(server, chartId, scenes);
    }
    public static void installImportedScenes(MinecraftServer server, ChartManifest chart, java.util.List<ImportedScene> imported) throws IOException {
        if (imported == null || imported.stream().noneMatch(RhythmcMaker::isCompleteImportedScene)) return;
        java.util.List<ImportedScene> completeScenes = imported.stream().filter(RhythmcMaker::isCompleteImportedScene).toList();
        chart.sceneImportIncomplete = false;
        ChartDimensionManager.key(chart);
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chart.id);
        java.util.List<SceneImportTask> pending = new java.util.ArrayList<>();
        int nextIndex = scenes.stream().mapToInt(scene -> scene.index).max().orElse(0) + 1;
        ImportedScene initial = completeScenes.stream().filter(ImportedScene::initial).findFirst().orElse(null);
        if (initial != null) {
            SceneEditStorage.Scene initialScene = scenes.stream().filter(scene -> scene.initial).findFirst().orElseThrow();
            initialScene.name = readSceneName(initial.info(), initialScene.name);
            initialScene.displayName = readSceneDisplayName(initial.info(), initialScene.displayName);
            chart.initialArena = initialScene.name;
            SceneEditStorage.copySchematic(server, chart.id, initialScene.index, initial.schem());
            chart.sceneInitialized = true;
            pending.add(new SceneImportTask(chart, initial.schem(), PLAYBACK_PLATFORM_X, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z));
        }
        for (ImportedScene importedScene : completeScenes) {
            if (importedScene.initial()) continue;
            int sceneIndex = nextIndex++;
            SceneEditStorage.Scene scene = new SceneEditStorage.Scene(sceneIndex);
            scene.displayName = readSceneDisplayName(importedScene.info(), "场景" + sceneIndex);
            scene.name = stableSceneName(chart.title, scene.displayName);
            scene.icon = readSceneIcon(importedScene.info());
            scene.saved = true;
            scenes.add(scene);
            SceneEditStorage.copySchematic(server, chart.id, sceneIndex, importedScene.schem());
            pending.add(new SceneImportTask(chart, importedScene.schem(), scene.x, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z));
        }
        SceneEditStorage.save(server, chart.id, scenes);
        updateChart(server, chart);
        for (SceneImportTask task : pending) SCENE_IMPORT_TASKS.add(task);
        if (!pending.isEmpty()) {
            IMPORTING_CHARTS.add(chart.id);
            LOGGER.info("Queued {} Rhythmc scene imports for chart {}", pending.size(), chart.id);
        }
    }
    public static void installDefaultArenaScenes(MinecraftServer server, ChartManifest chart, java.util.List<String> arenaNames) throws IOException {
        if (chart == null || arenaNames == null) return;
        ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (String name : arenaNames) if (name != null && !name.isBlank()) names.add(name.trim());
        java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chart.id);
        int nextIndex = scenes.stream().mapToInt(scene -> scene.index).max().orElse(0) + 1;
        SceneEditStorage.Scene initialScene = scenes.stream().filter(scene -> scene.initial).findFirst().orElseThrow();
        String importedInitialName = chart.initialArena;
        if (importedInitialName != null && !importedInitialName.isBlank()) {
            initialScene.displayName = importedInitialName;
            initialScene.name = stableSceneName(chart.title, initialScene.displayName);
            chart.arenaBindings.put(importedInitialName, "scene-editor:" + initialScene.index);
        } else {
            initialScene.displayName = "initial_arena";
            initialScene.name = stableSceneName(chart.title, initialScene.displayName);
        }
        chart.initialArena = initialScene.name;
        chart.arenaBindings.put(initialScene.name, "scene-editor:" + initialScene.index);
        if (!Files.isRegularFile(SceneEditStorage.schematicPath(server, chart.id, initialScene.index))) {
            SceneEditorAreaKey initialAreaKey = new SceneEditorAreaKey(world.getRegistryKey(), initialScene.x);
            if (!SCENE_EDITOR_AREA_TASKS.containsKey(initialAreaKey)) {
                queueSceneEditorArea(world, initialScene.x, laneCount(chart), chart.id, initialScene.index);
            }
            chart.sceneInitialized = true;
        }
        for (String arenaName : names) {
            if (arenaName.equals(importedInitialName)) continue;
            SceneEditStorage.Scene existing = scenes.stream().filter(scene -> arenaName.equals(scene.displayName)).findFirst().orElse(null);
            if (existing != null || chart.arenaBindings.containsKey(arenaName)) {
                if (existing != null) chart.arenaBindings.put(arenaName, "scene-editor:" + existing.index);
                continue;
            }
            int index = nextIndex++;
            SceneEditStorage.Scene scene = new SceneEditStorage.Scene(index);
            scene.displayName = arenaName;
            scene.saved = false;
            scenes.add(scene);
            chart.arenaBindings.put(scene.name, "scene-editor:" + index);
            if (!scene.displayName.equals(arenaName)) chart.arenaBindings.put(arenaName, "scene-editor:" + index);
            queueSceneEditorArea(world, scene.x, laneCount(chart), chart.id, scene.index);
        }
        SceneEditStorage.save(server, chart.id, scenes);
        saveChart(server, chart);
    }
    private static boolean isCompleteImportedScene(ImportedScene scene) {
        return scene != null && scene.schem() != null && scene.info() != null
                && Files.isRegularFile(scene.schem()) && Files.isRegularFile(scene.info());
    }
    private static String readSceneName(Path info, String fallback) {
        if (info == null || !Files.isRegularFile(info)) return fallback;
        try {
            for (String line : Files.readAllLines(info)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("name:")) {
                    String value = trimmed.substring(5).trim().replace("\"", "");
                    if (!value.isBlank()) return value;
                }
            }
        } catch (IOException ignored) { }
        return fallback;
    }

    private static String readSceneDisplayName(Path info, String fallback) {
        if (info == null || !Files.isRegularFile(info)) return fallback;
        try {
            for (String line : Files.readAllLines(info, java.nio.charset.StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("display-name:")) continue;
                String value = trimmed.substring("display-name:".length()).trim().replace("\"", "");
                if (!value.isBlank()) return value;
            }
        } catch (IOException ignored) { }
        return fallback;
    }
    private static String readSceneIcon(Path info) {
        if (info == null || !Files.isRegularFile(info)) return "minecraft:grass_block";
        try {
            for (String line : Files.readAllLines(info)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("icon:")) {
                    String value = trimmed.substring(5).trim().replace("\"", "");
                    if (value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) return value;
                }
            }
        } catch (IOException ignored) { }
        return "minecraft:grass_block";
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
    private static int readSchematicVarInt(byte[] data, int[] cursor) throws IOException {
        int value = 0, shift = 0;
        while (cursor[0] < data.length && shift < 35) {
            int current = data[cursor[0]++] & 0xFF;
            value |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) return value;
            shift += 7;
        }
        throw new IOException("场景文件 BlockData 损坏");
    }
    private static final class SceneImportTask {
        private final ChartManifest chart;
        private final Path file;
        private final int centerX;
        private final int centerY;
        private final int centerZ;
        private final UUID playbackSessionId;
        private ServerWorld world;
        private int width;
        private int height;
        private int length;
        private int baseX;
        private int baseY;
        private int baseZ;
        private int clearMinX;
        private int clearMinY;
        private int clearMinZ;
        private int clearWidth;
        private int clearHeight;
        private int clearLength;
        private int clearCursor;
        private int writeCursor;
        private int nonAirCount;
        private int[] positions;
        private BlockState[] states;
        private boolean loaded;
        private SceneImportTask(ChartManifest chart, Path file, int centerX, int centerY, int centerZ) {
            this(chart, file, centerX, centerY, centerZ, null);
        }
        private SceneImportTask(ChartManifest chart, Path file, int centerX, int centerY, int centerZ, UUID playbackSessionId) {
            this.chart = chart;
            this.file = file;
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.playbackSessionId = playbackSessionId;
        }
        private boolean process(MinecraftServer server, int budget) throws IOException {
            if (!loaded) load();
            if (world == null) world = ChartDimensionManager.getOrCreate(server, chart);
            while (budget > 0 && clearCursor < clearWidth * clearHeight * clearLength) {
                int local = clearCursor++;
                int localX = clearMinX + local % clearWidth;
                int localZ = clearMinZ + (local / clearWidth) % clearLength;
                int localY = clearMinY + local / (clearWidth * clearLength);
                BlockPos target = new BlockPos(baseX + localX, baseY + localY, baseZ + localZ);
                if (!world.getBlockState(target).isAir()) world.setBlockState(target, Blocks.AIR.getDefaultState(), 2);
                budget--;
            }
            while (budget > 0 && writeCursor < nonAirCount) {
                int local = positions[writeCursor];
                int localX = local % width;
                int localZ = (local / width) % length;
                int localY = local / (width * length);
                BlockPos target = new BlockPos(baseX + localX, baseY + localY, baseZ + localZ);
                BlockState desired = states[writeCursor++];
                if (!world.getBlockState(target).equals(desired)) world.setBlockState(target, desired, 2);
                budget--;
            }
            return clearCursor >= clearWidth * clearHeight * clearLength && writeCursor >= nonAirCount;
        }
        private void load() throws IOException {
            if (file == null || !Files.isRegularFile(file)) throw new IOException("场景文件不存在：" + file);
            NbtCompound root;
            try (InputStream input = Files.newInputStream(file)) {
                root = NbtIo.readCompressed(input, NbtSizeTracker.ofUnlimitedBytes());
            }
            width = root.getShort("Width", (short) 0);
            height = root.getShort("Height", (short) 0);
            length = root.getShort("Length", (short) 0);
            long totalLong = (long) width * height * length;
            if (width <= 0 || height <= 0 || length <= 0 || width > SCENE_SIZE || height > SCENE_SIZE || length > SCENE_SIZE || totalLong > Integer.MAX_VALUE) {
                throw new IOException("场景文件尺寸无效");
            }
            NbtCompound palette = root.getCompoundOrEmpty("Palette");
            java.util.Map<Integer, BlockState> paletteStates = new java.util.HashMap<>();
            for (String key : palette.getKeys()) {
                int paletteIndex = palette.getInt(key, -1);
                if (paletteIndex < 0) throw new IOException("场景文件 Palette 索引无效");
                paletteStates.put(paletteIndex, parseImportedState(key));
            }
            if (paletteStates.isEmpty()) throw new IOException("场景文件缺少 Palette");
            byte[] data = root.getByteArray("BlockData").orElseThrow(() -> new IOException("场景文件缺少 BlockData"));
            int total = (int) totalLong;
            int[] decodedPositions = new int[total];
            BlockState[] decodedStates = new BlockState[total];
            int[] cursor = {0};
            int minLocalX = width;
            int minLocalY = height;
            int minLocalZ = length;
            int maxLocalX = -1;
            int maxLocalY = -1;
            int maxLocalZ = -1;
            for (int y = 0; y < height; y++) for (int z = 0; z < length; z++) for (int x = 0; x < width; x++) {
                int paletteIndex = readSchematicVarInt(data, cursor);
                BlockState state = paletteStates.get(paletteIndex);
                if (state == null) throw new IOException("场景文件包含无效 Palette 索引：" + paletteIndex);
                int flat = (y * length + z) * width + x;
                if (state.isAir()) continue;
                decodedPositions[nonAirCount] = flat;
                decodedStates[nonAirCount++] = state;
                minLocalX = Math.min(minLocalX, x);
                minLocalY = Math.min(minLocalY, y);
                minLocalZ = Math.min(minLocalZ, z);
                maxLocalX = Math.max(maxLocalX, x);
                maxLocalY = Math.max(maxLocalY, y);
                maxLocalZ = Math.max(maxLocalZ, z);
            }
            if (cursor[0] != data.length) throw new IOException("场景文件 BlockData 长度不匹配");
            positions = java.util.Arrays.copyOf(decodedPositions, nonAirCount);
            states = java.util.Arrays.copyOf(decodedStates, nonAirCount);
            baseX = centerX - width / 2;
            baseY = centerY - height / 2;
            baseZ = centerZ - length / 2;
            if (nonAirCount == 0) {
                clearMinX = clearMinY = clearMinZ = clearWidth = clearHeight = clearLength = 0;
            } else {
                clearMinX = minLocalX;
                clearMinY = minLocalY;
                clearMinZ = minLocalZ;
                clearWidth = maxLocalX - minLocalX + 1;
                clearHeight = maxLocalY - minLocalY + 1;
                clearLength = maxLocalZ - minLocalZ + 1;
            }
            loaded = true;
            LOGGER.info("Prepared Rhythmc scene import {}: {}x{}x{}, non-air {}", file.getFileName(), width, height, length, nonAirCount);
        }
    }
    private static int resetSceneEditorCommand(net.minecraft.server.command.ServerCommandSource source, int index) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) { player.sendMessage(Text.literal("当前没有活动谱面"), true); return 0; }
        resetSceneEditor(source.getServer(), chart, index, player.getUuid());
        source.sendFeedback(() -> Text.literal("场景重置任务已开始，完成后才能继续编辑"), false);
        return 1;
    }
    private static int deleteSceneEditorCommand(net.minecraft.server.command.ServerCommandSource source, int index) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null) { player.sendMessage(Text.literal("当前没有活动谱面"), true); return 0; }
        if (index <= 1) { player.sendMessage(Text.literal("初始场景不能删除"), true); return 0; }
        java.util.List<SceneEditStorage.Scene> scenes;
        try { scenes = SceneEditStorage.list(source.getServer(), chart.id); }
        catch (IOException exception) { player.sendMessage(Text.literal("读取场景列表失败：" + exception.getMessage()), true); return 0; }
        SceneEditStorage.Scene target = scenes.stream().filter(scene -> scene.index == index).findFirst().orElse(null);
        if (target == null) { player.sendMessage(Text.literal("场景不存在，未删除"), true); return 0; }
        if (isSceneReferenced(chart, target)) { player.sendMessage(Text.literal("该场景仍被谱面初始场景或 ARENA 特效引用，请先解除引用"), true); return 0; }
        if (!deleteSceneEditor(source.getServer(), chart, index)) { player.sendMessage(Text.literal("场景删除失败，请检查日志"), true); return 0; }
        source.sendFeedback(() -> Text.literal("场景已删除，后续场景已前移补位"), false);
        return 1;
    }
    private static int saveSceneEditorCommand(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        Integer index = ACTIVE_SCENE_EDITORS.get(player.getUuid());
        if (index == null) { player.sendMessage(Text.literal("当前不在场景搭建模式"), true); return 0; }
        if (SCENE_CAPTURE_PENDING.contains(player.getUuid())) { player.sendMessage(Text.literal("场景正在保存，请稍候"), true); return 0; }
        String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
        ChartManifest chart;
        try { chart = chartId == null ? null : cachedChart(source.getServer(), chartId); }
        catch (IOException exception) { chart = null; }
        if (chart == null) {
            ACTIVE_SCENE_EDITORS.remove(player.getUuid());
            ACTIVE_SCENE_CHARTS.remove(player.getUuid());
            restoreSceneHotbar(player);
            player.sendMessage(Text.literal("当前没有活动谱面"), true);
            return 0;
        }
        try {
            java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(source.getServer(), chart.id);
            SceneEditStorage.Scene scene = scenes.stream().filter(value -> value.index == index).findFirst().orElse(null);
            if (scene == null) {
                ACTIVE_SCENE_EDITORS.remove(player.getUuid());
                ACTIVE_SCENE_CHARTS.remove(player.getUuid());
                restoreSceneHotbar(player);
                player.sendMessage(Text.literal("场景不存在"), true);
                return 0;
            }
            if (!(player.getEntityWorld() instanceof ServerWorld world)) return 0;
            queueSceneCapture(world, chart.id, scene.index, scene.x, player.getUuid(), true);
            return 1;
        } catch (IOException exception) {
            ACTIVE_SCENE_EDITORS.remove(player.getUuid());
            ACTIVE_SCENE_CHARTS.remove(player.getUuid());
            player.sendMessage(Text.literal("保存场景失败：" + exception.getMessage()), true);
            return 0;
        }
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

    private static void queueSceneCapture(ServerWorld world, String chartId, int sceneIndex, int centerX, UUID playerId, boolean returnToEditor) {
        if (playerId != null && !SCENE_CAPTURE_PENDING.add(playerId)) return;
        SCENE_CAPTURE_TASKS.offer(new SceneCaptureTask(world, chartId, sceneIndex, centerX, playerId, returnToEditor));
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
            ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
            SceneEditStorage.deleteSchematic(server, chart.id, index);
            if (operationPlayerId != null) beginSceneOperation(operationPlayerId, "场景正在生成或重置中，期间请勿进行其他操作");
            queueSceneEditorArea(world, scene.x, laneCount(chart), chart.id, index, operationPlayerId, "重置成功");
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
            return new EditorOperationProgress("正在调整制谱器轨道", completed, Math.max(1, rebuild.totalWork));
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
            if (playerId.equals(capture.playerId)) {
                return new EditorOperationProgress("正在保存场景", capture.cursor, SCENE_SIZE * SCENE_SIZE * SCENE_SIZE);
            }
        }
        for (SceneEditorAreaTask sceneArea : SCENE_EDITOR_AREA_TASKS.values()) {
            if (playerId.equals(sceneArea.operationPlayerId)) {
                return new EditorOperationProgress("正在生成场景", sceneArea.clearCursor, SCENE_SIZE * SCENE_SIZE * SCENE_SIZE);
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

    public static boolean consumeTrackSnapUndoInvalidation(UUID playerId) {
        return playerId != null && TRACK_SNAP_UNDO_INVALIDATIONS.remove(playerId);
    }

    private static void invalidateTrackSnapUndo(UUID playerId) {
        if (playerId != null && TRACK_SNAP_UNDOS.remove(playerId) != null) TRACK_SNAP_UNDO_INVALIDATIONS.add(playerId);
    }

    private static void beginSceneOperation(UUID playerId, String status) {
        SCENE_OPERATION_NOTICES.remove(playerId);
        SCENE_OPERATION_STATUS.put(playerId, status);
    }
    private static void updateSceneOperation(UUID playerId, String status) {
        if (playerId != null && SCENE_OPERATION_STATUS.containsKey(playerId)) SCENE_OPERATION_STATUS.put(playerId, status);
    }

    private static void completeSceneOperation(UUID playerId, String message) {
        if (playerId == null) return;
        SCENE_OPERATION_STATUS.remove(playerId);
        SCENE_OPERATION_NOTICES.put(playerId, message);
    }
    private static boolean isSceneReferenced(ChartManifest chart, SceneEditStorage.Scene scene) {
        String targetBinding = "scene-editor:" + scene.index;
        if (scene.name.equals(chart.initialArena) || scene.displayName.equals(chart.initialArena) || targetBinding.equals(chart.arenaBindings.get(chart.initialArena))) return true;
        for (com.google.gson.JsonObject effect : chart.effects) {
            if (effect == null) continue;
            String effectType = effect.has("effectType") ? effect.get("effectType").getAsString()
                    : effect.has("eventType") ? effect.get("eventType").getAsString() : "";
            if (!effectType.equalsIgnoreCase("ARENA") && !effectType.equalsIgnoreCase("CHANGE_ARENA")) continue;
            com.google.gson.JsonObject properties = effect.has("properties") && effect.get("properties").isJsonObject()
                    ? effect.getAsJsonObject("properties") : effect;
            if (!properties.has("arena") || !properties.get("arena").isJsonPrimitive()) continue;
            String arena = properties.get("arena").getAsString();
            if (scene.name.equals(arena) || scene.displayName.equals(arena) || targetBinding.equals(chart.arenaBindings.get(arena))) return true;
        }
        return false;
    }
    private static boolean deleteSceneEditor(MinecraftServer server, ChartManifest chart, int index) {
        try {
            java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, chart.id);
            int removedPosition = -1;
            for (int position = 0; position < scenes.size(); position++) if (scenes.get(position).index == index) { removedPosition = position; break; }
            if (index <= 1 || removedPosition < 0) return false;
            ServerWorld world = ChartDimensionManager.getOrCreate(server, chart);
            SceneEditStorage.Scene removedScene = scenes.get(removedPosition);
            SceneEditStorage.deleteSceneFiles(server, chart.id, removedScene);
            for (int sourcePosition = removedPosition + 1; sourcePosition < scenes.size(); sourcePosition++) {
                moveSceneArea(world, scenes.get(sourcePosition).x, scenes.get(sourcePosition - 1).x);
            }
            if (removedPosition == scenes.size() - 1) clearSceneEditorArea(world, removedScene.x);
            scenes.remove(removedPosition);
            chart.arenaBindings.entrySet().removeIf(entry -> ("scene-editor:" + index).equals(entry.getValue()));
            for (int position = 0; position < scenes.size(); position++) {
                SceneEditStorage.Scene scene = scenes.get(position);
                int previousIndex = scene.index;
                scene.index = position + 1;
                if (scene.initial) scene.x = PLAYBACK_PLATFORM_X;
                else scene.x = SCENE_EDIT_BASE_X + (position - 1) * SCENE_EDIT_SPACING;
                String previousBinding = "scene-editor:" + previousIndex;
                String nextBinding = "scene-editor:" + scene.index;
                chart.arenaBindings.replaceAll((name, binding) -> previousBinding.equals(binding) ? nextBinding : binding);
            }
            for (com.google.gson.JsonObject effect : chart.effects) {
                if (effect == null) continue;
                String effectType = effect.has("effectType") ? effect.get("effectType").getAsString()
                        : effect.has("eventType") ? effect.get("eventType").getAsString() : "";
                if (!effectType.equalsIgnoreCase("ARENA") && !effectType.equalsIgnoreCase("CHANGE_ARENA")) continue;
                com.google.gson.JsonObject properties = effect.has("properties") && effect.get("properties").isJsonObject()
                        ? effect.getAsJsonObject("properties") : effect;
                if (!properties.has("arena") || !properties.get("arena").isJsonPrimitive()) continue;
                String binding = chart.arenaBindings.get(properties.get("arena").getAsString());
                if (binding == null) properties.remove("arenaPath");
                else properties.addProperty("arenaPath", binding);
            }
            SceneEditStorage.save(server, chart.id, scenes);
            saveChart(server, chart);
            return true;
        } catch (IOException exception) {
            LOGGER.warn("Failed to delete scene editor {}", index, exception);
            return false;
        }
    }
    private static void moveSceneArea(ServerWorld world, int fromCenterX, int toCenterX) {
        BlockState[] states = new BlockState[SCENE_SIZE * SCENE_SIZE * SCENE_SIZE];
        int cursor = 0;
        for (int localX = -SCENE_SIZE / 2; localX < SCENE_SIZE / 2; localX++) {
            for (int y = SCENE_EDIT_MIN_Y; y <= SCENE_EDIT_MAX_Y; y++) {
                for (int z = SCENE_EDIT_MIN_Z; z <= SCENE_EDIT_MAX_Z; z++) {
                    states[cursor++] = world.getBlockState(new BlockPos(fromCenterX + localX, y, z));
                }
            }
        }
        clearSceneEditorArea(world, toCenterX);
        cursor = 0;
        for (int localX = -SCENE_SIZE / 2; localX < SCENE_SIZE / 2; localX++) {
            for (int y = SCENE_EDIT_MIN_Y; y <= SCENE_EDIT_MAX_Y; y++) {
                for (int z = SCENE_EDIT_MIN_Z; z <= SCENE_EDIT_MAX_Z; z++) {
                    BlockState state = states[cursor++];
                    if (!state.isAir()) world.setBlockState(new BlockPos(toCenterX + localX, y, z), state, 3);
                }
            }
        }
        clearSceneEditorArea(world, fromCenterX);
    }    private static double totalChartSeconds(ChartManifest chart) {
        if (chart.durationSeconds > 0.0 && Double.isFinite(chart.durationSeconds)) return chart.durationSeconds;
        if (chart.totalBeats > 0.0 && chart.bpm > 0.0) return cn.frkovo.rhythmcmaker.chart.ChartTiming.beatToSeconds(chart, chart.totalBeats);
        return Math.max(1, chart.beatCount) * 60.0 / Math.max(1.0, chart.bpm);
    }
    private static void restoreSelectedStartBeat(ServerWorld world, ChartManifest chart, int selectedBeat) {
        clearSelectedStartBeatColumn(world, chart, selectedBeat);
    }
    private static void markSelectedStartBeat(ServerWorld world, ChartManifest chart, int selectedBeat) {
        clearSelectedStartBeatColumn(world, chart, selectedBeat);
        int z = (int) Math.floor(PlaybackCoordinates.editorWorldZAtBeat(chart, Math.max(0, selectedBeat - 1.0)));
        int left = laneWallLeftX(chart);
        int right = laneWallRightX(chart);
        int topY = EditorTrackLayout.of(chart).startBeatFrameTopY();
        for (int x = left; x <= right; x++) for (int y = 64; y <= topY; y++) {
            if (x != left && x != right && y != 64) continue;
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = world.getBlockState(pos);
            if (!isNoteBlock(state.getBlock())) world.setBlockState(pos, Blocks.LIME_CONCRETE.getDefaultState(), 3);
        }
    }
    private static void clearSelectedStartBeatColumn(ServerWorld world, ChartManifest chart, int selectedBeat) {
        int z = (int) Math.floor(PlaybackCoordinates.editorWorldZAtBeat(chart, Math.max(0, selectedBeat - 1.0)));
        for (int x = laneWallLeftX(chart); x <= laneWallRightX(chart); x++) for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (world.getBlockState(pos).isOf(Blocks.LIME_CONCRETE)) world.setBlockState(pos, Blocks.RED_CONCRETE.getDefaultState(), 3);
        }
    }
    private static void clearSelectedStartBeatMarkers(ServerWorld world, ChartManifest chart) {
        int length = Math.max(Math.max(1, chart.trackLength), calculateTrackLength(chart));
        for (int slot = 0; slot <= length; slot++) {
            int z = (int) Math.floor(PlaybackCoordinates.editorWorldZAtBeat(chart, slot));
            for (int x = laneWallLeftX(chart); x <= laneWallRightX(chart); x++) for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
                BlockPos pos = new BlockPos(x, y, z);
                if (world.getBlockState(pos).isOf(Blocks.LIME_CONCRETE)) world.setBlockState(pos, Blocks.RED_CONCRETE.getDefaultState(), 3);
            }
        }
    }
        private static void buildPlaybackArea(ServerWorld world, int laneCount) {
        int laneHalfWidth = laneCount / 2;
        int wallHalfWidth = laneHalfWidth + 1;
        int maximumHalfWidth = EditorTrackLayout.MAX_LANE_COUNT / 2 + 1;
        for (int x = -maximumHalfWidth; x <= maximumHalfWidth; x++) for (int y = 65; y <= 69; y++) for (int z = -2; z <= 2; z++) {
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, y, PLAYBACK_PLATFORM_Z + z), Blocks.AIR.getDefaultState(), 3);
        }
        for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) for (int z = -2; z <= 2; z++) {
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, 65, PLAYBACK_PLATFORM_Z + z), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
        }
        world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X, 65, PLAYBACK_PLATFORM_Z), Blocks.VERDANT_FROGLIGHT.getDefaultState(), 3);
        for (int y = 66; y <= 67; y++) {
            for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, y, PLAYBACK_PLATFORM_Z + 2), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
            for (int z = -1; z <= 1; z++) {
                world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X - wallHalfWidth, y, PLAYBACK_PLATFORM_Z + z), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
                world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + wallHalfWidth, y, PLAYBACK_PLATFORM_Z + z), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
            }
        }
        for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, 68, PLAYBACK_PLATFORM_Z + 2), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
        for (int z = -1; z <= 1; z++) {
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X - wallHalfWidth, 68, PLAYBACK_PLATFORM_Z + z), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + wallHalfWidth, 68, PLAYBACK_PLATFORM_Z + z), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
        }
        for (int x = -laneHalfWidth; x <= laneHalfWidth; x++) for (int z = -1; z <= 1; z++) {
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, 69, PLAYBACK_PLATFORM_Z + z), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
        }
        for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) {
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, 65, PLAYBACK_PLATFORM_Z - 2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + x, 69, PLAYBACK_PLATFORM_Z - 2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
        }
        for (int y = 66; y <= 68; y++) {
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X - wallHalfWidth, y, PLAYBACK_PLATFORM_Z - 2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
            world.setBlockState(new BlockPos(PLAYBACK_PLATFORM_X + wallHalfWidth, y, PLAYBACK_PLATFORM_Z - 2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
        }
    }
    private static void buildSceneEditorStructure(ServerWorld world, int centerX, int laneCount) {
        int laneHalfWidth = Math.max(0, laneCount / 2);
        int wallHalfWidth = laneHalfWidth + 1;
        for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) for (int z = -2; z <= 2; z++) {
            world.setBlockState(new BlockPos(centerX + x, 65, z), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
        }
        world.setBlockState(new BlockPos(centerX, 65, 0), Blocks.VERDANT_FROGLIGHT.getDefaultState(), 3);
        for (int y = 66; y <= 67; y++) {
            for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) world.setBlockState(new BlockPos(centerX + x, y, 2), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
            for (int z = -1; z <= 1; z++) {
                world.setBlockState(new BlockPos(centerX - wallHalfWidth, y, z), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
                world.setBlockState(new BlockPos(centerX + wallHalfWidth, y, z), Blocks.WHITE_CONCRETE.getDefaultState(), 3);
            }
        }
        for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) world.setBlockState(new BlockPos(centerX + x, 68, 2), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
        for (int z = -1; z <= 1; z++) {
            world.setBlockState(new BlockPos(centerX - wallHalfWidth, 68, z), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
            world.setBlockState(new BlockPos(centerX + wallHalfWidth, 68, z), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
        }
        for (int x = -laneHalfWidth; x <= laneHalfWidth; x++) for (int z = -1; z <= 1; z++) {
            world.setBlockState(new BlockPos(centerX + x, 69, z), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 3);
        }
        for (int x = -wallHalfWidth; x <= wallHalfWidth; x++) {
            world.setBlockState(new BlockPos(centerX + x, 65, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
            world.setBlockState(new BlockPos(centerX + x, 69, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
        }
        for (int y = 66; y <= 68; y++) {
            world.setBlockState(new BlockPos(centerX - wallHalfWidth, y, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
            world.setBlockState(new BlockPos(centerX + wallHalfWidth, y, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 3);
        }
    }
    private static void queueSceneEditorArea(ServerWorld world, int centerX, int laneCount) {
        SCENE_EDITOR_AREA_TASKS.put(new SceneEditorAreaKey(world.getRegistryKey(), centerX), new SceneEditorAreaTask(centerX, laneCount, null, -1, null, null));
    }
    private static void queueSceneEditorArea(ServerWorld world, int centerX, int laneCount, String chartId, int sceneIndex) {
        queueSceneEditorArea(world, centerX, laneCount, chartId, sceneIndex, null, null);
    }
    private static void queueSceneEditorArea(ServerWorld world, int centerX, int laneCount, String chartId, int sceneIndex, UUID operationPlayerId, String operationSuccessMessage) {
        SCENE_EDITOR_AREA_TASKS.put(new SceneEditorAreaKey(world.getRegistryKey(), centerX), new SceneEditorAreaTask(centerX, laneCount, chartId, sceneIndex, operationPlayerId, operationSuccessMessage));
    }
    private static void clearSceneEditorArea(ServerWorld world, int centerX) {
        for (int x = centerX - SCENE_SIZE / 2; x < centerX + SCENE_SIZE / 2; x++) {
            for (int y = SCENE_EDIT_MIN_Y; y <= SCENE_EDIT_MAX_Y; y++) {
                for (int z = SCENE_EDIT_MIN_Z; z <= SCENE_EDIT_MAX_Z; z++) {
                    world.setBlockState(new BlockPos(x, y, z), Blocks.AIR.getDefaultState(), 2);
                }
            }
        }
    }
    private static void processSceneEditorAreaTasks(MinecraftServer server) {
        for (var iterator = SCENE_EDITOR_AREA_TASKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ServerWorld world = server.getWorld(entry.getKey().worldKey());
            if (world == null) {
                completeSceneOperation(entry.getValue().operationPlayerId, "场景生成失败：目标维度不可用");
                iterator.remove();
                continue;
            }
            SceneEditorAreaTask task = entry.getValue();
            int budget = 4096;
            int total = SCENE_SIZE * SCENE_SIZE * SCENE_SIZE;
            while (budget-- > 0 && task.clearCursor < total) {
                int local = task.clearCursor++;
                int localX = -SCENE_SIZE / 2 + local % SCENE_SIZE;
                int localZ = SCENE_EDIT_MIN_Z + (local / SCENE_SIZE) % SCENE_SIZE;
                int localY = SCENE_EDIT_MIN_Y + local / (SCENE_SIZE * SCENE_SIZE);
                BlockPos target = new BlockPos(task.centerX + localX, localY, localZ);
                if (!world.getBlockState(target).isAir()) world.setBlockState(target, Blocks.AIR.getDefaultState(), 2);
            }
            if (task.clearCursor < total) continue;
            if (!task.structureBuilt) {
                if (task.centerX == PLAYBACK_PLATFORM_X) buildPlaybackArea(world, task.laneCount);
                else buildSceneEditorStructure(world, task.centerX, task.laneCount);
                task.structureBuilt = true;
            }
            iterator.remove();
            completeSceneOperation(task.operationPlayerId, task.operationSuccessMessage);
            if (task.chartId != null && task.sceneIndex > 0) SCENE_CAPTURE_TASKS.offer(new SceneCaptureTask(world, task.chartId, task.sceneIndex, task.centerX, null, false));
            for (var pending : PENDING_SCENE_TELEPORTS.entrySet()) {
                if (pending.getValue() != task.sceneIndex) continue;
                ServerPlayerEntity player = server.getPlayerManager().getPlayer(pending.getKey());
                if (player == null || task.chartId == null) continue;
                try {
                    ChartManifest chart = cachedChart(server, task.chartId);
                    SceneEditStorage.Scene scene = chart == null ? null : SceneEditStorage.list(server, chart.id).stream().filter(value -> value.index == task.sceneIndex).findFirst().orElse(null);
                    if (chart != null && scene != null) {
                        saveSceneHotbar(player);
                        ACTIVE_SCENE_EDITORS.put(player.getUuid(), scene.index);
                        ACTIVE_SCENE_CHARTS.put(player.getUuid(), chart.id);
                        player.teleport(world, scene.x + 0.5, 66.0, 0.5, Set.of(), 0.0f, 0.0f, false);
                        player.getInventory().setStack(0, menuStack(SAVE_SCENE_ITEM));
                        player.currentScreenHandler.sendContentUpdates();
                        player.sendMessage(Text.literal("已进入 " + scene.displayName + " 搭建场地，右键保存场景后返回"), true);
                    }
                } catch (IOException exception) {
                    player.sendMessage(Text.literal("进入场景失败：" + exception.getMessage()), true);
                }
                PENDING_SCENE_TELEPORTS.remove(pending.getKey(), pending.getValue());
            }
        }
    }

    private static int sceneMinX(int centerX) { return centerX - SCENE_SIZE / 2; }
    private static int sceneMaxX(int centerX) { return centerX + SCENE_SIZE / 2 - 1; }
    private static boolean isInsideSceneArea(ServerPlayerEntity player, int centerX) {
        return player.getX() >= sceneMinX(centerX) && player.getX() < centerX + SCENE_SIZE / 2
                && player.getY() >= SCENE_EDIT_MIN_Y && player.getY() < SCENE_EDIT_MAX_Y + 1.0
                && player.getZ() >= SCENE_EDIT_MIN_Z && player.getZ() < SCENE_EDIT_MAX_Z + 1.0;
    }
    private static void processSceneCaptureTasks(MinecraftServer server) {
        int pendingTasks = SCENE_CAPTURE_TASKS.size();
        for (int index = 0; index < pendingTasks; index++) {
            SceneCaptureTask task = SCENE_CAPTURE_TASKS.poll();
            if (task == null) break;
            try {
                if (!task.process()) {
                    SCENE_CAPTURE_TASKS.offer(task);
                    continue;
                }
                java.util.List<SceneEditStorage.Scene> scenes = SceneEditStorage.list(server, task.chartId);
                SceneEditStorage.Scene scene = scenes.stream().filter(value -> value.index == task.sceneIndex).findFirst().orElse(null);
                if (scene == null) throw new IOException("场景已不存在");
                scene.saved = true;
                SceneEditStorage.save(server, task.chartId, scenes);
                finishSceneCapture(server, task, null);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Failed to capture scene {} for chart {}", task.sceneIndex, task.chartId, exception);
                finishSceneCapture(server, task, exception);
            }
        }
    }
    private static void finishSceneCapture(MinecraftServer server, SceneCaptureTask task, Exception failure) {
        if (task.playerId == null) return;
        SCENE_CAPTURE_PENDING.remove(task.playerId);
        ACTIVE_SCENE_EDITORS.remove(task.playerId);
        ACTIVE_SCENE_CHARTS.remove(task.playerId);
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(task.playerId);
        if (player == null) return;
        restoreSceneHotbar(player);
        if (failure == null) {
            if (task.returnToEditor) {
                player.teleport(task.world, EDITOR_SPAWN.getX(), EDITOR_SPAWN.getY(), EDITOR_SPAWN.getZ(), Set.of(), 0.0f, 0.0f, false);
            }
            player.sendMessage(Text.literal(task.returnToEditor ? "场景结构已保存，已返回制谱器轨道" : "场景结构已保存"), true);
        } else {
            player.sendMessage(Text.literal("场景结构保存失败：" + failure.getMessage()), true);
        }
    }
    private static void queueSceneCaptureOnDisconnect(MinecraftServer server, ServerPlayerEntity player) {
        Integer sceneIndex = ACTIVE_SCENE_EDITORS.get(player.getUuid());
        String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
        if (sceneIndex == null || sceneIndex == 1 || chartId == null || SCENE_CAPTURE_PENDING.contains(player.getUuid()) || !(player.getEntityWorld() instanceof ServerWorld)) return;
        try {
            ChartManifest chart = cachedChart(server, chartId);
            if (chart == null) return;
            SceneEditStorage.Scene scene = SceneEditStorage.list(server, chart.id).stream().filter(value -> value.index == sceneIndex).findFirst().orElse(null);
            if (scene != null) queueSceneCapture(ChartDimensionManager.getOrCreate(server, chart), chart.id, scene.index, scene.x, null, false);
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
    private static boolean isWorldEditSelectionAxe(ItemStack stack) {
        return stack != null && stack.isOf(Items.WOODEN_AXE);
    }

    private static void registerOptionalWorldEditIntegration() {
        try {
            WorldEditIntegration.register();
        } catch (LinkageError exception) {
            LOGGER.warn("WorldEdit is unavailable; optional integration is disabled", exception);
        }
    }

    public enum WorldEditWriteTarget {
        DENIED,
        TRACK_NOTE,
        SCENE
    }

    public static WorldEditWriteTarget worldEditWriteTarget(UUID playerId, int x, int y, int z, String blockId) {
        MinecraftServer server = activeServer;
        if (server == null || playerId == null || blockId == null) return WorldEditWriteTarget.DENIED;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return WorldEditWriteTarget.DENIED;
        if (rejectEditorTrackAdjustment(player)) return WorldEditWriteTarget.DENIED;
        ChartManifest chart = loadActiveChart(player, server);
        if (chart == null) return WorldEditWriteTarget.DENIED;
        Integer activeScene = ACTIVE_SCENE_EDITORS.get(playerId);
        String activeChart = ACTIVE_SCENE_CHARTS.get(playerId);
        if (activeScene != null) {
            if (!chart.id.equals(activeChart)) return WorldEditWriteTarget.DENIED;
            try {
                SceneEditStorage.Scene scene = SceneEditStorage.list(server, chart.id).stream()
                        .filter(value -> value.index == activeScene)
                        .findFirst().orElse(null);
                return scene != null
                        && x >= sceneMinX(scene.x) && x <= sceneMaxX(scene.x)
                        && y >= SCENE_EDIT_MIN_Y && y <= SCENE_EDIT_MAX_Y
                        && z >= SCENE_EDIT_MIN_Z && z <= SCENE_EDIT_MAX_Z
                        ? WorldEditWriteTarget.SCENE : WorldEditWriteTarget.DENIED;
            } catch (IOException exception) {
                LOGGER.warn("Failed to validate WorldEdit scene edit", exception);
                return WorldEditWriteTarget.DENIED;
            }
        }
        if (!isWorldEditTrackBlock(blockId) || !isValidNotePosition(new BlockPos(x, y, z), chart, world)) return WorldEditWriteTarget.DENIED;
        int type = worldEditNoteType(blockId);
        return type < 0 || isAllowedNoteTypeAtHeight(y, type)
                ? WorldEditWriteTarget.TRACK_NOTE : WorldEditWriteTarget.DENIED;
    }

    public static void syncWorldEditTrackNote(UUID playerId, int x, int y, int z, String blockId) {
        MinecraftServer server = activeServer;
        if (server == null || playerId == null) return;
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerId);
        if (player == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) return;
        ChartManifest chart = loadActiveChart(player, server);
        if (chart == null) return;
        BlockPos pos = new BlockPos(x, y, z);
        if (chart.notes == null) chart.notes = new java.util.ArrayList<>();
        chart.notes.removeIf(note -> isBlockNoteAt(note, pos));
        int type = worldEditNoteType(blockId);
        if (type >= 0) {
            ChartManifest.Note note = new ChartManifest.Note();
            note.id = UUID.randomUUID().toString();
            note.type = type;
            note.x = x;
            note.y = y;
            note.z = z;
            note.beat = PlaybackCoordinates.editorBeatAtBlockZ(chart, z);
            note.time = ChartTiming.beatToSeconds(chart, note.beat);
            chart.notes.add(note);
        }
        chart.totalBeats = chart.notes.stream().filter(java.util.Objects::nonNull)
                .mapToDouble(note -> note.beat).max().orElse(0.0);
        invalidateTrackSnapUndo(playerId);
        try { saveChart(server, chart); } catch (IOException exception) { LOGGER.warn("Failed to sync WorldEdit note", exception); }
        refreshNoteDisplays(world, chart);
    }

    private static boolean isWorldEditTrackBlock(String blockId) {
        return "minecraft:air".equals(blockId) || "minecraft:cave_air".equals(blockId)
                || "minecraft:void_air".equals(blockId) || worldEditNoteType(blockId) >= 0;
    }

    private static int worldEditNoteType(String blockId) {
        return switch (blockId) {
            case "minecraft:tnt" -> 0;
            case "minecraft:observer" -> 1;
            case "minecraft:diamond_block" -> 2;
            case "minecraft:redstone_block" -> 3;
            default -> -1;
        };
    }
    private static SceneEditStorage.Scene sceneAtPosition(ServerWorld world, BlockPos pos, ChartManifest chart) {
        try {
            for (SceneEditStorage.Scene scene : SceneEditStorage.list(world.getServer(), chart.id)) {
                if (pos.getX() >= sceneMinX(scene.x) && pos.getX() <= sceneMaxX(scene.x)
                        && pos.getY() >= SCENE_EDIT_MIN_Y && pos.getY() <= SCENE_EDIT_MAX_Y
                        && pos.getZ() >= SCENE_EDIT_MIN_Z && pos.getZ() <= SCENE_EDIT_MAX_Z) return scene;
            }
        } catch (IOException exception) {
            LOGGER.warn("Failed to inspect scene editor areas", exception);
        }
        return null;
    }
private static void showSceneBoundary(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world)) continue;
            Integer activeIndex = ACTIVE_SCENE_EDITORS.get(player.getUuid());
            String chartId = ACTIVE_SCENE_CHARTS.get(player.getUuid());
            if (activeIndex == null || chartId == null) continue;
            int centerX;
            int laneCount;
            try {
                ChartManifest chart = cachedChart(server, chartId);
                if (chart == null) continue;
                SceneEditStorage.Scene scene = SceneEditStorage.list(server, chart.id).stream()
                    .filter(value -> value.index == activeIndex).findFirst().orElse(null);
                if (scene == null) continue;
                centerX = scene.x;
                laneCount = Math.max(1, Math.min(9, chart.laneCount));
            } catch (IOException exception) {
                continue;
            }
            int minX = sceneMinX(centerX);
            int maxX = sceneMaxX(centerX);
            int particleStep = Math.max(1, SCENE_BORDER_STEP);
            for (int y = SCENE_EDIT_MIN_Y; y <= SCENE_EDIT_MAX_Y; y += particleStep) {
                for (int z = SCENE_EDIT_MIN_Z; z <= SCENE_EDIT_MAX_Z; z += particleStep) {
                    showAlternatingSceneParticle(world, player, minX, y, z, y / particleStep + z / particleStep);
                    showAlternatingSceneParticle(world, player, maxX, y, z, y / particleStep + z / particleStep);
                }
            }
            for (int x = minX; x <= maxX; x += particleStep) {
                for (int z = SCENE_EDIT_MIN_Z; z <= SCENE_EDIT_MAX_Z; z += particleStep) {
                    showAlternatingSceneParticle(world, player, x, SCENE_EDIT_MIN_Y, z, x / particleStep + z / particleStep);
                    showAlternatingSceneParticle(world, player, x, SCENE_EDIT_MAX_Y, z, x / particleStep + z / particleStep);
                }
            }
            for (int x = minX; x <= maxX; x += particleStep) {
                for (int y = SCENE_EDIT_MIN_Y; y <= SCENE_EDIT_MAX_Y; y += particleStep) {
                    showAlternatingSceneParticle(world, player, x, y, SCENE_EDIT_MIN_Z, x / particleStep + y / particleStep);
                    showAlternatingSceneParticle(world, player, x, y, SCENE_EDIT_MAX_Z, x / particleStep + y / particleStep);
                }
            }
            showParticle(world, player, SCENE_CENTER_GLOW, centerX, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z);
            showPlaybackFrame(world, player, laneCount, centerX);
        }
    }
    private static void showAlternatingSceneParticle(ServerWorld world, ServerPlayerEntity player, int x, int y, int z, int pattern) {
        showSceneParticle(world, player, (pattern & 1) == 0 ? SCENE_BORDER_GLOW : SCENE_BORDER_WHITE_GLOW, x, y, z);
    }    private static void showPlaybackFrame(ServerWorld world, ServerPlayerEntity player, int laneCount) {
        showPlaybackFrame(world, player, laneCount, PLAYBACK_PLATFORM_X);
    }
    private static void showPlaybackFrame(ServerWorld world, ServerPlayerEntity player, int laneCount, int centerX) {
        int laneHalfWidth = Math.max(0, laneCount / 2);
        int left = centerX - laneHalfWidth;
        int right = centerX + laneHalfWidth;
        for (int x = left; x <= right; x++) for (int y = 66; y <= 68; y++) {
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, y, PLAYBACK_FRAME_Z);
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, y, PLAYBACK_FRAME_Z + 3);
        }
        for (int y = 66; y <= 68; y++) for (double z = PLAYBACK_FRAME_Z; z <= PLAYBACK_FRAME_Z + 3.0; z += 1.0) {
            showParticle(world, player, PLAYBACK_FRAME_GLOW, left, y, z);
            showParticle(world, player, PLAYBACK_FRAME_GLOW, right, y, z);
        }
        for (int x = left; x <= right; x++) for (double z = PLAYBACK_FRAME_Z; z <= PLAYBACK_FRAME_Z + 3.0; z += 1.0) {
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, 66, z);
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, 68, z);
        }
        for (int x = left; x <= right; x++) for (int y = 65; y <= 68; y++) {
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, y, -3);
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, y, -30);
        }
        for (int y = 65; y <= 68; y++) for (int z = -30; z <= -3; z++) {
            showParticle(world, player, PLAYBACK_FRAME_GLOW, left, y, z);
            showParticle(world, player, PLAYBACK_FRAME_GLOW, right, y, z);
        }
        for (int x = left; x <= right; x++) for (int z = -30; z <= -3; z++) {
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, 65, z);
            showParticle(world, player, PLAYBACK_FRAME_GLOW, x, 68, z);
        }
    }
    private static void showSceneParticle(ServerWorld world, ServerPlayerEntity player, DustParticleEffect effect, int x, int y, int z) {
        showParticle(world, player, effect, x, y, z, 128.0);
    }
    private static void showParticle(ServerWorld world, ServerPlayerEntity player, DustParticleEffect effect, int x, int y, int z) {
        showParticle(world, player, effect, (double) x + 0.5, (double) y + 0.5, (double) z + 0.5, 64.0);
    }
    private static void showParticle(ServerWorld world, ServerPlayerEntity player, DustParticleEffect effect, double x, double y, double z) {
        showParticle(world, player, effect, x, y, z, 64.0);
    }
    private static void showParticle(ServerWorld world, ServerPlayerEntity player, DustParticleEffect effect, int x, int y, int z, double maximumDistance) {
        showParticle(world, player, effect, (double) x + 0.5, (double) y + 0.5, (double) z + 0.5, maximumDistance);
    }
    private static void showParticle(ServerWorld world, ServerPlayerEntity player, DustParticleEffect effect, double px, double py, double pz, double maximumDistance) {
        double dx = player.getX() - px, dy = player.getY() - py, dz = player.getZ() - pz;
        if (dx * dx + dy * dy + dz * dz > maximumDistance * maximumDistance) return;
        world.spawnParticles(player, effect, false, false, px, py, pz, 1, 0.0, 0.0, 0.0, 0.0);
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
        if (session == null || !session.formal || !Double.isFinite(songSeconds)) return 0;
        session.resync(player, songSeconds);
        return 1;
    }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException { return togglePlayback(source, -1, "formal"); }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source, int requestedStartBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException { return togglePlayback(source, requestedStartBeat, "formal"); }
    private static int togglePlayback(net.minecraft.server.command.ServerCommandSource source, int requestedStartBeat, String requestedMode) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        if (ACTIVE_SCENE_EDITORS.containsKey(player.getUuid())) {
            player.sendMessage(Text.literal("场景搭建期间不能播放谱面"), true);
            return 0;
        }
        if (hasPlaybackSession(player.getUuid())) {
            stopPlayback(source.getServer(), player, true);
            return 1;
        }
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || chart.bpm <= 0) return 0;
        cleanupPlaybackDisplayEntities(world, player.getUuid(), chart.id);
        acquirePlaybackChunkTickets(player.getUuid(), world, BlockPos.ofFloored(player.getX(), player.getY(), player.getZ()));
        ensurePlaybackChunksLoaded(world);
        int startBeatIndex = requestedStartBeat > 0 ? Math.max(1, Math.min(Math.max(1, chart.beatCount), requestedStartBeat)) : selectedStartBeat(player, chart);
        double startBeat = PlaybackCoordinates.beatAtIndex(startBeatIndex);
        String mode = "scroll".equalsIgnoreCase(requestedMode) ? "scroll" : "formal";
        double rate = playbackPitchRate();
        double startSeconds = PlaybackCoordinates.songTimeAtBeat(chart, ChartTiming.prepare(chart), startBeat);
        long startNanos = System.nanoTime() + PLAYBACK_START_DELAY_TICKS * 50_000_000L;
        if ("scroll".equals(mode)) {
            SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), new ScrollJudgementSession(world, chart, player, startSeconds, startNanos, rate));
        } else {
            java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalEffects = new java.util.ArrayList<>();
            for (net.minecraft.entity.effect.StatusEffectInstance effect : player.getStatusEffects()) {
                originalEffects.add(new net.minecraft.entity.effect.StatusEffectInstance(effect));
            }
            PlaybackSession session = new PlaybackSession(player.getUuid(), world, player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch(), chart, startSeconds, startNanos, mode, rate, originalEffects);
            PLAYBACK_SESSIONS.put(player.getUuid(), session);
            session.rebuildPersistentEffectState(player, Math.nextDown(startSeconds));
            player.teleport(world, PLAYBACK_PLATFORM_X + 0.5, PLAYBACK_PLATFORM_Y + 1.0, PLAYBACK_PLATFORM_Z + 0.5, Set.of(), 180.0f, 0.0f, false);
        }
        player.sendMessage(Text.literal("开始" + ("scroll".equals(mode) ? "滚动" : "正式") + "播放：Beat " + startBeatIndex + "，" + rate + "x"), true);
        return 1;
    }
    private static int prepareEffectPreview(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || chart.bpm <= 0) return 0;
        stopPlayback(source.getServer(), player, false);
        ScrollJudgementSession session = new ScrollJudgementSession(world, chart, player, true);
        SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), session);
        ensureEffectPreviewPlayer(player, world, chart, 0.0);
        return 1;
    }
    private static int playEffectPreview(net.minecraft.server.command.ServerCommandSource source, double requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ChartManifest chart = loadActiveChart(player, source.getServer());
        if (chart == null || !(player.getEntityWorld() instanceof ServerWorld world) || !isEditorWorld(world) || chart.bpm <= 0) return 0;
        double beat = Math.max(0.0, Math.min(Math.max(0.0, chart.totalBeats), requestedBeat));
        double rate = playbackPitchRate();
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || session.world != world) {
            stopPlayback(source.getServer(), player, false);
            session = new ScrollJudgementSession(world, chart, player, true);
            SCROLL_JUDGEMENT_SESSIONS.put(player.getUuid(), session);
        }
        session.start(PlaybackCoordinates.songTimeAtBeat(chart, session.timing, beat), System.nanoTime(), rate, player);
        activateEffectPreviewPlayer(player, world, chart, beat);
        return 1;
    }
    private static int seekEffectPreview(net.minecraft.server.command.ServerCommandSource source, double requestedBeat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        ScrollJudgementSession session = SCROLL_JUDGEMENT_SESSIONS.get(player.getUuid());
        if (session == null || !session.effectPreview || !(player.getEntityWorld() instanceof ServerWorld world)
                || session.world != world) return 0;
        double beat = Math.max(0.0, Math.min(Math.max(0.0, session.chart.totalBeats), requestedBeat));
        session.seekToBeat(beat, player);
        ensureEffectPreviewPlayer(player, world, session.chart, beat);
        return 1;
    }
    private static int closeEffectPreview(net.minecraft.server.command.ServerCommandSource source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity player = source.getPlayerOrThrow();
        stopPlayback(source.getServer(), player, false);
        restoreEffectPreviewPlayer(player);
        return 1;
    }
    private static void ensureEffectPreviewPlayer(ServerPlayerEntity player, ServerWorld world, ChartManifest chart, double beat) {
        UUID playerId = player.getUuid();
        EffectPreviewPlayerState state = EFFECT_PREVIEW_PLAYERS.get(playerId);
        if (state == null || state.world != world) {
            state = new EffectPreviewPlayerState(world, player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
            EFFECT_PREVIEW_PLAYERS.put(playerId, state);
        }
        if (!state.anchorEnabled) return;
        double targetX = laneWallRightX(chart) + 0.5;
        double targetY = 72.0;
        double targetZ = PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        ensurePlaybackChunkLoaded(world, new ChunkPos(BlockPos.ofFloored(targetX, targetY, targetZ)));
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
            state = new EffectPreviewPlayerState(world, player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
            EFFECT_PREVIEW_PLAYERS.put(playerId, state);
        }
        state.anchorEnabled = true;
        ensureEffectPreviewPlayer(player, world, chart, beat);
    }
    private static void restoreEffectPreviewPlayer(ServerPlayerEntity player) {
        EffectPreviewPlayerState state = EFFECT_PREVIEW_PLAYERS.remove(player.getUuid());
        if (state == null) return;
        if (!(player.getEntityWorld() instanceof ServerWorld world) || world != state.world) {
            player.teleport(state.world, state.returnX, state.returnY, state.returnZ, Set.of(), state.returnYaw, state.returnPitch, false);
            player.changeGameMode(GameMode.CREATIVE);
            return;
        }
        player.teleport(world, state.returnX, state.returnY, state.returnZ, Set.of(), state.returnYaw, state.returnPitch, false);
        player.changeGameMode(GameMode.CREATIVE);
    }
    public static void ensureEffectPreviewDisplayRange(DisplayEntity display) {
        if (display == null || !display.getCommandTags().stream().anyMatch(RhythmcMaker::isEffectPreviewDisplay)) return;
        if (display.getViewRange() != EFFECT_PREVIEW_DISPLAY_VIEW_RANGE) display.setViewRange(EFFECT_PREVIEW_DISPLAY_VIEW_RANGE);
    }
    private static void ensurePlaybackChunksLoaded(ServerWorld world) {
        int centerChunkX = Math.floorDiv(PLAYBACK_PLATFORM_X, 16);
        int centerChunkZ = Math.floorDiv(PLAYBACK_PLATFORM_Z, 16);
        for (int chunkX = centerChunkX - 1; chunkX <= centerChunkX + 1; chunkX++) {
            for (int chunkZ = centerChunkZ - 1; chunkZ <= centerChunkZ + 1; chunkZ++) {
                ensurePlaybackChunkLoaded(world, new ChunkPos(chunkX, chunkZ));
            }
        }
    }
    private static void acquirePlaybackChunkTickets(UUID playerId, ServerWorld world, BlockPos returnPosition) {
        releasePlaybackChunkTickets(world.getServer(), playerId);
        Set<PlaybackChunkTicketKey> tickets = new java.util.HashSet<>();
        int centerChunkX = Math.floorDiv(PLAYBACK_PLATFORM_X, 16);
        int centerChunkZ = Math.floorDiv(PLAYBACK_PLATFORM_Z, 16);
        addPlaybackChunkTicketArea(world, centerChunkX, centerChunkZ, 4, tickets);
        addPlaybackChunkTicketArea(world, Math.floorDiv(returnPosition.getX(), 16), Math.floorDiv(returnPosition.getZ(), 16), 2, tickets);
        PLAYBACK_CHUNK_TICKETS_BY_PLAYER.put(playerId, tickets);
    }
    private static void addPlaybackChunkTicketArea(ServerWorld world, int centerChunkX, int centerChunkZ, int radius,
                                                  Set<PlaybackChunkTicketKey> tickets) {
        for (int chunkX = centerChunkX - radius; chunkX <= centerChunkX + radius; chunkX++) {
            for (int chunkZ = centerChunkZ - radius; chunkZ <= centerChunkZ + radius; chunkZ++) {
                ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
                PlaybackChunkTicketKey key = new PlaybackChunkTicketKey(world.getRegistryKey(), chunkPos.toLong());
                if (!tickets.add(key)) continue;
                int references = PLAYBACK_CHUNK_TICKET_REFERENCES.merge(key, 1, Integer::sum);
                if (references == 1) world.getChunkManager().addTicket(ChunkTicketType.PLAYER_LOADING, chunkPos, 0);
            }
        }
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
            if (System.nanoTime() < session.startNanos) continue;
            double songTime = session.startSeconds + (System.nanoTime() - session.startNanos) / 1_000_000_000.0 * session.rate;
            boolean updateDisplayPositions = session.shouldUpdateDisplayPositions(server.getTicks());
            session.playedTapSoundThisTick = false;
            session.playedLookSoundThisTick = false;
            session.updateClientTime(player);
            if (session.formal) {
                try {
                    session.updateTextDisplays(songTime);
                } catch (RuntimeException exception) {
                    LOGGER.error("Failed to update formal-playback text displays; clearing affected displays", exception);
                    session.clearTextDisplays();
                }
            } else {
                session.updateTextDisplays(songTime);
            }
            if (session.formal) {
                int effectsProcessedThisTick = 0;
                while (session.nextEffectIndex < session.effects.size()) {
                    JsonObject effect = session.effects.get(session.nextEffectIndex);
                    if (session.effectSeconds(effect) > songTime) break;
                    if (effectsProcessedThisTick++ >= PLAYBACK_MAX_EFFECTS_PER_TICK) break;
                    session.nextEffectIndex++;
                    playTrackEffectSafely(session, player, effect);
                }
            }
            if (session.formal) {
                session.advanceHoldPlayback(PlaybackCoordinates.beatAtSongTime(session.chart, session.timing, songTime), player);
                session.playHiddenNoteJudgements(player, songTime);
                session.updateHoldDisplays(player, songTime, updateDisplayPositions);
                int preloadedThisTick = 0;
                for (var iterator = session.displays.entrySet().iterator(); iterator.hasNext();) {
                    var entry = iterator.next();
                    ChartManifest.Note note = session.notesById.get(entry.getKey());
                    DisplayEntity.BlockDisplayEntity display = entry.getValue();
                    if (note == null) { display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED); iterator.remove(); continue; }
                    if (session.shouldHide(note)) { session.recycle(note, display); iterator.remove(); continue; }
                    display.setGlowing(true);
                    double noteTime = session.noteTimes.getOrDefault(note.id, Double.POSITIVE_INFINITY);
                    double relativeDistance = session.relativeDistance(note, songTime);
                    if (noteTime <= songTime && session.hitNotes.add(note.id) && !session.isGroupedHoldNote(note)) playHitSound(session, player, note);
                    if (relativeDistance <= 0.0) {
                        session.recycle(note, display); iterator.remove(); continue;
                    }
                    double displayZ = PLAYBACK_FRAME_Z - relativeDistance;
                    if (updateDisplayPositions) {
                        display.setTeleportDuration(1);
                        display.setInterpolationDuration(cn.frkovo.rhythmcmaker.client.playback.PlaybackDisplayInterpolation
                                .ticksForUpdateInterval(PLAYBACK_DISPLAY_UPDATE_INTERVAL_TICKS));
                        session.applyNotePose(display, note, songTime, displayZ);
                    }
                }
                while (session.nextNoteIndex < session.notes.size()) {
                    if (preloadedThisTick >= PLAYBACK_MAX_PRELOADS_PER_TICK
                            || session.displays.size() >= PLAYBACK_MAX_ACTIVE_DISPLAYS) break;
                    ChartManifest.Note note = session.notes.get(session.nextNoteIndex);
                    double noteTime = session.noteTimes.getOrDefault(note.id, Double.POSITIVE_INFINITY);
                    if (!Double.isFinite(noteTime)) {
                        session.nextNoteIndex++;
                        continue;
                    }
                    if (noteTime - songTime > PLAYBACK_MAX_PRELOAD_SECONDS) break;
                    double relativeDistance = session.relativeDistance(note, songTime);
                    if (!Double.isFinite(relativeDistance) || relativeDistance < 0.0) {
                        session.nextNoteIndex++;
                        continue;
                    }
                    if (relativeDistance > PLAYBACK_APPROACH_DISTANCE) break;
                    session.nextNoteIndex++;
                    if (session.shouldHide(note) || session.isGroupedHoldNote(note)) continue;
                    double displayZ = PLAYBACK_FRAME_Z - Math.max(0.0, relativeDistance);
                    double[] position = session.displayPosition(note, songTime, displayZ);
                    DisplayEntity.BlockDisplayEntity display = session.acquire(note, blockStateForType(note.type), position[0], position[1], position[2]);
                    if (display == null) continue;
                    session.applyNotePose(display, note, songTime, displayZ);
                    display.addCommandTag("rhythmc_preview:" + player.getUuid());
                    display.setGlowing(true);
                    session.displays.put(note.id, display);
                    session.updateGlowTeam();
                    preloadedThisTick++;
                }
                session.restoreVisibleNotes(player, songTime);
            }
            if (songTime >= session.endSeconds) stopPlayback(server, player, session.formal);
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
            if (!session.playing || System.nanoTime() < session.startNanos) continue;
            double songTime = session.startSeconds + (System.nanoTime() - session.startNanos) / 1_000_000_000.0 * session.rate;
            session.currentBeat = PlaybackCoordinates.beatAtSongTime(session.chart, session.timing, songTime);
            if (session.effectPreview) ensureEffectPreviewPlayer(player, session.world, session.chart, session.currentBeat);
            session.playedTapSoundThisTick = false;
            session.playedLookSoundThisTick = false;
            int processed = 0;
            PlaybackSession effectSession = session.effectSession;
            if (effectSession != null) {
                effectSession.updateClientTime(player);
                try {
                    effectSession.updateTextDisplays(songTime);
                } catch (RuntimeException exception) {
                    LOGGER.error("Failed to update formal scroll-playback text displays; clearing affected displays", exception);
                    effectSession.clearTextDisplays();
                }
            }
            while (effectSession != null && effectSession.nextEffectIndex < effectSession.effects.size()
                    && effectSession.effectTimes.get(effectSession.nextEffectIndex) <= songTime
                    && processed++ < PLAYBACK_MAX_PRELOADS_PER_TICK) {
                JsonObject effect = effectSession.effects.get(effectSession.nextEffectIndex++);
                if (session.effectPreview) playTrackEffect(effectSession, player, effect);
                else playTrackEffectSafely(effectSession, player, effect);
            }
            while (session.nextNoteIndex < session.notes.size()
                    && session.noteTimes.get(session.nextNoteIndex) <= songTime
                    && processed++ < PLAYBACK_MAX_PRELOADS_PER_TICK) {
                ChartManifest.Note note = session.notes.get(session.nextNoteIndex++);
                playHitSound(session, player, note);
            }
            if (songTime >= session.endSeconds) {
                if (session.effectPreview) {
                    // A finished editor preview remains open. Keep the stopped session and
                    // the player anchor at the final judgment-line position until close.
                    session.currentBeat = PlaybackCoordinates.beatAtSongTime(session.chart, session.timing, session.endSeconds);
                    ensureEffectPreviewPlayer(player, session.world, session.chart, session.currentBeat);
                    session.playing = false;
                    if (session.effectSession != null) {
                        session.effectSession.resetClientTime(player);
                        session.effectSession.resetWorldTime(player);
                        session.effectSession.resetWorldWeather();
                        session.effectSession.clearTextDisplays();
                        session.effectSession.clearGlowTeam();
                        session.effectSession = null;
                    }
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
            sound = net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value();
            pitch = 0.5f;
        }
        session.world.playSound(null, player.getX(), player.getY(), player.getZ(), sound,
            net.minecraft.sound.SoundCategory.PLAYERS, (float) Math.max(0.1, Math.min(5.0, config.noteJudgementVolumeMultiplier)), pitch);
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
            sound = net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value();
            pitch = 0.5f;
        }
        session.world.playSound(null, player.getX(), player.getY(), player.getZ(), sound,
            net.minecraft.sound.SoundCategory.PLAYERS, (float) Math.max(0.1, Math.min(5.0, config.noteJudgementVolumeMultiplier)), pitch);
    }
    private static void playTrackEffect(PlaybackSession session, ServerPlayerEntity player, JsonObject effect) {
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
            case "TITLE" -> session.applyTitle(player, effect);
            case "MESSAGE" -> sendMessageEffect(player, effect, text);
            case "TEXT_DISPLAY", "TEXT_DISPLAY_EFFECT", "TEXT_DISPLAY_SYNC_TRACK", "TEXT_DISPLAY_DESYNC_TRACK", "TEXT_DISPLAY_REMOVE", "HOLOGRAM", "REMOVE_HOLOGRAM" -> session.applyTextEffect(effect);
            case "TIME" -> session.applyTime(player, effect);
            case "WEATHER" -> session.applyWeather(effect);
            case "EFFECT" -> session.applyPotionProxy(player, effect);
            case "CLEAR_EFFECT" -> session.clearPotionEffect(player, effect);
            case "ARENA", "CHANGE_ARENA" -> session.applyArena(effect);
            case "FIREWORK" -> session.launchFireworks(effect);
            default -> LOGGER.warn("Ignoring unsupported RhythMC effect '{}' instead of substituting a particle placeholder", type);
        }
    }
    private static void playTrackEffectSafely(PlaybackSession session, ServerPlayerEntity player, JsonObject effect) {
        try {
            playTrackEffect(session, player, effect);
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
    private static Formatting effectFormatting(JsonObject effect, String key, Formatting fallback) {
        Formatting formatting = Formatting.byName(effectString(effect, key, "white").toLowerCase(java.util.Locale.ROOT));
        return formatting == null || !formatting.isColor() ? fallback : formatting;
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
    private static String textDisplayContents(JsonObject effect) {
        JsonElement contents = effectValue(effect, "contents");
        if (contents == null) return "";
        if (contents.isJsonPrimitive()) return contents.getAsString();
        if (!contents.isJsonArray()) return "";
        StringBuilder result = new StringBuilder();
        for (JsonElement value : contents.getAsJsonArray()) if (value.isJsonPrimitive()) {
            if (result.length() > 0) result.append('\n');
            result.append(value.getAsString());
        }
        return result.toString();
    }
    private static double[] relativeTextDisplayPosition(JsonObject effect, String key) {
        return effectVector(effect, key, new double[]{effectDouble(effect, "x", 0.0), effectDouble(effect, "y", 1.5), effectDouble(effect, "z", 0.0)});
    }
    private static void setTextDisplayPose(DisplayEntity.TextDisplayEntity display, double[] position, double[] rotation, double[] scale) {
        display.setPosition(TEXT_DISPLAY_CENTER_X + position[0], TEXT_DISPLAY_CENTER_Y + position[1], TEXT_DISPLAY_CENTER_Z + position[2]);
        display.setTransformation(new AffineTransformation(new Vector3f(), new Quaternionf().rotationXYZ((float) Math.toRadians(rotation[0]), (float) Math.toRadians(rotation[1]), (float) Math.toRadians(rotation[2])), new Vector3f((float) scale[0], (float) scale[1], (float) scale[2]), new Quaternionf()));
    }
    private static void setTextDisplayTransform(DisplayEntity.TextDisplayEntity display, double[] position, double[] rotation, double[] scale) {
        setTextDisplayPose(display, position, rotation, scale);
        float bounds = (float) Math.max(0.1, Math.min(64.0, Math.max(Math.abs(scale[0]), Math.max(Math.abs(scale[1]), Math.abs(scale[2]))) * 2.0));
        display.setDisplayWidth(bounds);
        display.setDisplayHeight(bounds);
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
        return 0x40000000;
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
        String numeric = switch (normalized) {
            case "1" -> "speed"; case "2" -> "slowness"; case "3" -> "haste"; case "4" -> "mining_fatigue";
            case "5" -> "strength"; case "6" -> "instant_health"; case "7" -> "instant_damage"; case "8" -> "jump_boost";
            case "9" -> "nausea"; case "10" -> "regeneration"; case "11" -> "resistance"; case "12" -> "fire_resistance";
            case "13" -> "water_breathing"; case "14" -> "invisibility"; case "15" -> "blindness"; case "16" -> "night_vision";
            case "17" -> "hunger"; case "18" -> "weakness"; case "19" -> "poison"; case "20" -> "wither";
            case "21" -> "health_boost"; case "22" -> "absorption"; case "23" -> "saturation"; case "24" -> "glowing";
            case "25" -> "levitation"; case "26" -> "luck"; case "27" -> "unluck"; case "28" -> "slow_falling";
            case "29" -> "conduit_power"; case "30" -> "dolphins_grace"; case "31" -> "bad_omen";
            case "32" -> "hero_of_the_village"; case "33" -> "darkness"; default -> normalized;
        };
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
    private static void stopPlayback(MinecraftServer server, ServerPlayerEntity player, boolean returnPlayer) {
        releasePlaybackChunkTickets(server, player.getUuid());
        restoreEffectPreviewPlayer(player);
        ScrollJudgementSession scrollSession = SCROLL_JUDGEMENT_SESSIONS.remove(player.getUuid());
        if (scrollSession != null) {
            cleanupPlaybackDisplayEntities(scrollSession.world, player.getUuid(), scrollSession.chart.id);
            if (scrollSession.effectSession != null) {
                scrollSession.effectSession.resetClientTime(player);
                scrollSession.effectSession.resetWorldTime(player);
                scrollSession.effectSession.resetWorldWeather();
                scrollSession.effectSession.clearTextDisplays();
                scrollSession.effectSession.clearGlowTeam();
            }
            return;
        }
        PlaybackSession session = PLAYBACK_SESSIONS.remove(player.getUuid());
        if (session == null) return;
        session.cancelHoldPlayback();
        cancelPlaybackSceneImports(session);
        cleanupPlaybackDisplayEntities(session.world, player.getUuid(), session.chart.id);
        try {
            session.resetClientTime(player);
            session.resetWorldTime(player);
            session.resetWorldWeather();
            session.clearGlowTeam();
            for (DisplayEntity.BlockDisplayEntity display : session.displays.values()) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            session.clearHoldDisplays();
            session.clearDisplayPools();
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
            }
            if (returnPlayer && session.formal) {
                try {
                    player.teleport(session.world, session.returnX, session.returnY, session.returnZ, Set.of(), session.returnYaw, session.returnPitch, false);
                    player.sendMessage(Text.literal("播放结束"), true);
                } catch (RuntimeException exception) {
                    LOGGER.error("Failed to return player {} after playback", player.getUuid(), exception);
                }
            }
        }
    }
    private static void restoreInitialPlaybackScene(MinecraftServer server, PlaybackSession session) {
        try {
            SceneEditStorage.Scene initial = SceneEditStorage.list(server, session.chart.id).stream()
                    .filter(scene -> scene.initial && scene.saved).findFirst().orElse(null);
            if (initial == null) return;
            Path sceneFile = SceneEditStorage.schematicPath(server, session.chart.id, initial.index);
            if (!Files.isRegularFile(sceneFile)) return;
            SCENE_IMPORT_TASKS.offer(new SceneImportTask(session.chart, sceneFile, PLAYBACK_PLATFORM_X, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z));
            IMPORTING_CHARTS.add(session.chart.id);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Failed to restore initial playback scene for {}", session.chart.id, exception);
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
        private double lastPreviewX = Double.NaN;
        private double lastPreviewY = Double.NaN;
        private double lastPreviewZ = Double.NaN;

        private EffectPreviewPlayerState(ServerWorld world, double returnX, double returnY, double returnZ,
                                          float returnYaw, float returnPitch) {
            this.world = world;
            this.returnX = returnX;
            this.returnY = returnY;
            this.returnZ = returnZ;
            this.returnYaw = returnYaw;
            this.returnPitch = returnPitch;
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
        private final ServerWorld world;
        private final ChartManifest chart;
        private final ChartTiming.Prepared timing;
        private double startSeconds;
        private long startNanos;
        private double rate;
        private final java.util.List<ChartManifest.Note> notes;
        private final java.util.List<Double> noteTimes;
        private final double endSeconds;
        private int nextNoteIndex;
        private PlaybackSession effectSession;
        private final boolean effectPreview;
        private double currentBeat;
        private boolean playing;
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
            this.world = world;
            this.chart = chart;
            this.timing = ChartTiming.prepare(chart);
            this.startSeconds = 0.0;
            this.startNanos = Long.MAX_VALUE;
this.rate = 1.0;
            this.notes = new java.util.ArrayList<>(HoldGroupModel.getInstance().runtimeNotes(chart));
            this.notes.removeIf(note -> note == null || note.id == null);
            this.notes.sort(java.util.Comparator.comparingDouble(note -> effectiveNoteTime(note, chart)));
            this.noteTimes = new java.util.ArrayList<>(notes.size());
            for (ChartManifest.Note note : notes) noteTimes.add(effectiveNoteTime(note, chart));
            this.endSeconds = playbackEndTime(chart);
            this.effectSession = null;
            this.effectPreview = effectPreview;
            this.currentBeat = 0.0;
            this.playing = false;
        }

        private void start(double startSeconds, long startNanos, double rate, ServerPlayerEntity player) {
            clearEffectSession(player);
            this.startSeconds = startSeconds;
            this.startNanos = startNanos;
            this.rate = rate;
            this.currentBeat = PlaybackCoordinates.beatAtSongTime(chart, timing, startSeconds);
            if (effectPreview) ensureEffectPreviewPlayer(player, world, chart, currentBeat);
            this.nextNoteIndex = 0;
            this.playedTapSoundThisTick = false;
            this.playedLookSoundThisTick = false;
            this.effectSession = null;
            while (nextNoteIndex < noteTimes.size() && noteTimes.get(nextNoteIndex) < startSeconds) nextNoteIndex++;
            this.playing = true;
        }

        private void seekToBeat(double beat, ServerPlayerEntity player) {
            clearEffectSession(player);
            this.currentBeat = beat;
            this.startSeconds = PlaybackCoordinates.songTimeAtBeat(chart, timing, beat);
            this.startNanos = Long.MAX_VALUE;
            this.nextNoteIndex = 0;
            while (nextNoteIndex < noteTimes.size() && noteTimes.get(nextNoteIndex) < startSeconds) nextNoteIndex++;
            this.playing = false;
            if (effectPreview) ensureEffectPreviewPlayer(player, world, chart, beat);
        }

        private void clearEffectSession(ServerPlayerEntity player) {
            if (effectSession == null) return;
            effectSession.resetClientTime(player);
            effectSession.resetWorldTime(player);
            effectSession.resetWorldWeather();
            effectSession.clearTextDisplays();
            effectSession.clearGlowTeam();
            for (DisplayEntity.BlockDisplayEntity display : effectSession.displays.values()) {
                display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            }
            effectSession.clearDisplayPools();
            effectSession.displays.clear();
            effectSession.clearHiddenNoteFilter();
            effectSession = null;
        }
    }
    private static void cleanupOrphanedPlaybackDisplays(ServerWorld world) {
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().contains("rhythmc_preview"))) {
            boolean active = PLAYBACK_SESSIONS.values().stream().anyMatch(session -> session.world == world
                    && (session.displays.containsValue(display) || session.displayPools.values().stream().anyMatch(pool -> pool.contains(display))));
            if (!active) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
        for (DisplayEntity.TextDisplayEntity display : world.getEntitiesByType(EntityType.TEXT_DISPLAY,
                entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith("rhythmc_effect:")))) {
            boolean active = PLAYBACK_SESSIONS.values().stream().anyMatch(session -> session.world == world
                    && (session.textDisplays.containsValue(display) || session.textDisplayPool.contains(display)));
            if (!active) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }
    private record HiddenNoteKey(int trackId, int noteType) {}
    private static final class PlaybackTextDisplayEntity extends DisplayEntity.TextDisplayEntity {
        private PlaybackTextDisplayEntity(ServerWorld world) {
            super(EntityType.TEXT_DISPLAY, world);
        }

        @Override
        public boolean shouldSave() {
            return false;
        }
    }

    private static final class PlaybackBlockDisplayEntity extends DisplayEntity.BlockDisplayEntity {
        private PlaybackBlockDisplayEntity(ServerWorld world) {
            super(EntityType.BLOCK_DISPLAY, world);
        }

        @Override
        public boolean shouldSave() {
            return false;
        }
    }

    private static final class PlaybackSession {
        private final UUID ownerId;
        private final UUID sessionId = UUID.randomUUID();
        private final ServerWorld world;
        private final double returnX, returnY, returnZ;
        private final float returnYaw, returnPitch;
        private final ChartManifest chart;
        private final ChartTiming.Prepared timing;
        private final PlaybackDemandProfile demandProfile;
        private final PlaybackDiagnostics diagnostics = new PlaybackDiagnostics();
        private boolean sceneChanged;

        private final Map<Integer, TrackPlayback.Prepared> trackProfiles = new java.util.HashMap<>();
        private double startSeconds;
        private long startNanos;
        private final boolean formal;
        private final double rate;
        private final java.util.List<ChartManifest.Note> notes;
        private final java.util.List<HoldInterval> holdIntervals;
        private final Set<String> groupedHoldNoteIds = new java.util.HashSet<>();
        private final HoldPlaybackStateMachine holdPlayback = new HoldPlaybackStateMachine();
        private final Map<String, HoldInterval> holdIntervalsById = new java.util.HashMap<>();
        private final Set<String> activeHoldIntervalIds = new java.util.HashSet<>();
        private int nextHoldVisualIndex;
        private final java.util.List<JsonObject> effects;
        private final java.util.List<Double> effectTimes;
        private final java.util.List<String> effectTypes;
        private final Set<Integer> hiddenNoteTypes = new java.util.HashSet<>();
        private final Set<Integer> hiddenNoteTracks = new java.util.HashSet<>();
        private final Map<HiddenNoteKey, java.util.ArrayDeque<DisplayEntity.BlockDisplayEntity>> displayPools = new java.util.HashMap<>();
        private final Map<Integer, Team> glowTeams = new java.util.HashMap<>();
        private Formatting observerGlowColor = Formatting.WHITE;
        private String judgeFrameColor = "border";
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
        private final Map<String, ChartManifest.Note> notesById = new java.util.HashMap<>();
        private final Map<String, Double> noteTimes = new java.util.HashMap<>();

        private final double endSeconds;
        private final java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffects;
        private final Map<net.minecraft.util.Identifier, net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffectsById = new java.util.HashMap<>();
        private final long originalStatusEffectsCapturedAtTick;
        private int nextNoteIndex;
        private final Map<String, DisplayEntity.BlockDisplayEntity> displays = new java.util.HashMap<>();
        private final Map<String, java.util.List<DisplayEntity.BlockDisplayEntity>> holdDisplays = new java.util.HashMap<>();
        private final Map<String, DisplayEntity.TextDisplayEntity> textDisplays = new java.util.HashMap<>();
        private final java.util.ArrayDeque<DisplayEntity.TextDisplayEntity> textDisplayPool;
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
        private int nextEffectIndex;
        private int nextHiddenNoteIndex;
        private long lastDisplayUpdateTick = Long.MIN_VALUE;
        private long lastResyncNanos;

        private boolean playedTapSoundThisTick;
        private boolean playedLookSoundThisTick;
        private void resync(ServerPlayerEntity player, double songSeconds) {
            long now = System.nanoTime();
            if (now - lastResyncNanos < 100_000_000L) return;
            double current = startSeconds + Math.max(0.0, (now - startNanos) / 1_000_000_000.0) * rate;
            double delta = songSeconds - current;
            if (Math.abs(delta) < 0.05) return;
            lastResyncNanos = now;
            if (Math.abs(delta) < 0.15) {
                startSeconds += delta * 0.25;
                return;
            }
            double corrected = Math.max(0.0, songSeconds);
            startSeconds = corrected;
            startNanos = now;
            currentPlaybackBeat = PlaybackCoordinates.beatAtSongTime(chart, timing, corrected);
            holdPlayback.seek(currentPlaybackBeat);
            reconcileActiveHolds(currentPlaybackBeat);
            nextHoldVisualIndex = 0;
            while (nextHoldVisualIndex < holdIntervals.size()
                    && holdIntervals.get(nextHoldVisualIndex).endBeat() <= currentPlaybackBeat) nextHoldVisualIndex++;
            long rebuildStarted = System.nanoTime();
            cancelPlaybackSceneImports(this);
            for (DisplayEntity.BlockDisplayEntity display : displays.values()) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            displays.clear();
            clearHoldDisplays();
            clearDisplayPools();
            String ownerDisplayTag = "rhythmc_preview:" + ownerId;
            for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                    entity -> entity.getCommandTags().contains(ownerDisplayTag))) {
                display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            }
            hitNotes.clear();
            nextNoteIndex = 0;
            nextHiddenNoteIndex = 0;
            while (nextNoteIndex < notes.size() && noteTimes.getOrDefault(notes.get(nextNoteIndex).id, Double.POSITIVE_INFINITY) < corrected) {
                hitNotes.add(notes.get(nextNoteIndex).id);
                nextNoteIndex++;
            }
            rebuildPersistentEffectState(player, corrected);
            nextEffectIndex = 0;
            while (nextEffectIndex < effects.size() && effectSeconds(effects.get(nextEffectIndex)) <= corrected) nextEffectIndex++;
            diagnostics.recordSeekRebuild(System.nanoTime() - rebuildStarted);
        }
        private void rebuildPersistentEffectState(ServerPlayerEntity player, double targetSeconds) {
            resetClientTime(player);
            resetWorldTime(player);
            resetWorldWeather();
            clearTextDisplays();
            clearGlowTeam();
            clearHiddenNoteFilter();
            observerGlowColor = Formatting.WHITE;
            judgeFrameColor = "border";
            resetChartPotionEffects(player);
            for (int index = 0; index < effects.size(); index++) {
                JsonObject effect = effects.get(index);
                double effectTime = effectSeconds(effect);
                if (!Double.isFinite(effectTime) || effectTime > targetSeconds) break;
                String type = effectType(effect);
                if (type.equals("EFFECT") || type.equals("CLEAR_EFFECT")) {
                    if (type.equals("EFFECT")) applyPotionProxy(player, effect, targetSeconds);
                    else clearPotionEffect(player, effect);
                }
            }
            java.util.List<Integer> persistentIndexes = PersistentEffectStateFold.latestEventIndexes(effectTypes, effectTimes, targetSeconds);
            boolean restoresArena = false;
            for (int index : persistentIndexes) {
                if (PersistentEffectStateFold.isArenaType(effectTypes.get(index))) restoresArena = true;
                playTrackEffectSafely(this, player, effects.get(index));
            }
            restoreWorldWeatherAtBeat(PlaybackCoordinates.beatAtSongTime(chart, timing, targetSeconds));
            updateTimeEffect(player, PlaybackCoordinates.beatAtSongTime(chart, timing, targetSeconds));
            if (sceneChanged && !restoresArena) restoreInitialPlaybackScene(world.getServer(), this);
            initializeTextDisplays(targetSeconds);
            applyVisualState();
            updateTextDisplays(targetSeconds);
        }
        private PlaybackSession(UUID ownerId, ServerWorld world, double returnX, double returnY, double returnZ, float returnYaw, float returnPitch, ChartManifest chart, double startSeconds, long startNanos, String mode, double rate, java.util.List<net.minecraft.entity.effect.StatusEffectInstance> originalStatusEffects) {
            this.ownerId = ownerId;
            this.world = world;
            this.returnX = returnX;
            this.returnY = returnY;
            this.returnZ = returnZ;
            this.returnYaw = returnYaw;
            this.returnPitch = returnPitch;
            this.chart = chart;
            this.originalWorldTimeOfDay = world.getTimeOfDay();
            captureOriginalWorldWeather();
            this.timing = ChartTiming.prepare(chart);
            this.demandProfile = PlaybackDemandProfile.from(chart);
            this.textDisplayPool = new java.util.ArrayDeque<>(demandProfile.recommendedTextPoolCapacity());

            if (chart.tracks != null) for (ChartManifest.Track track : chart.tracks) if (track != null) trackProfiles.put(track.id, TrackPlayback.prepare(track, chart.speedEvents));
            trackProfiles.computeIfAbsent(0, ignored -> TrackPlayback.prepare(null, chart.speedEvents));
            this.startSeconds = startSeconds;
            this.startNanos = startNanos;
            this.formal = !"scroll".equalsIgnoreCase(mode);
            this.rate = rate;
            this.originalStatusEffects = new java.util.ArrayList<>(originalStatusEffects);
            this.originalStatusEffectsCapturedAtTick = world.getTime();
            for (net.minecraft.entity.effect.StatusEffectInstance effect : originalStatusEffects) {
                net.minecraft.util.Identifier id = net.minecraft.registry.Registries.STATUS_EFFECT.getId(effect.getEffectType().value());
                if (id != null) originalStatusEffectsById.put(id, new net.minecraft.entity.effect.StatusEffectInstance(effect));
            }
            this.notes = new java.util.ArrayList<>(HoldGroupModel.getInstance().runtimeNotes(chart));
            this.effects = new java.util.ArrayList<>(chart.effects == null ? java.util.List.of() : chart.effects);
            this.effects.sort(java.util.Comparator.comparingDouble(this::effectSeconds));
            this.effectTimes = new java.util.ArrayList<>(this.effects.size());
            this.effectTypes = new java.util.ArrayList<>(this.effects.size());
            for (JsonObject effect : this.effects) {
                this.effectTimes.add(effectSeconds(effect));
                this.effectTypes.add(effectType(effect));
            }
            this.notes.removeIf(note -> note == null || note.id == null);
            this.notes.sort(java.util.Comparator.comparingDouble(note -> effectiveNoteTime(note, chart)));
            for (ChartManifest.Note note : this.notes) {
                notesById.put(note.id, note);
                double noteTime = effectiveNoteTime(note, chart);
                noteTimes.put(note.id, noteTime);

            }
            this.holdIntervals = HoldInterval.fromChart(chart);
            for (HoldInterval interval : holdIntervals) {
                holdIntervalsById.put(interval.id(), interval);
                for (ChartManifest.Note note : interval.members()) {
                    if (note.id != null) groupedHoldNoteIds.add(note.id);
                }
            }
            double initialBeat = PlaybackCoordinates.beatAtSongTime(chart, timing, startSeconds);
            this.currentPlaybackBeat = initialBeat;
            holdPlayback.reset(holdIntervals, Math.nextDown(initialBeat));
            reconcileActiveHolds(initialBeat);
            this.endSeconds = calculateEndSeconds();
            while (nextNoteIndex < notes.size() && noteTimes.getOrDefault(notes.get(nextNoteIndex).id, Double.POSITIVE_INFINITY) < startSeconds) {
                hitNotes.add(notes.get(nextNoteIndex).id);
                nextNoteIndex++;
            }
            while (nextEffectIndex < effects.size() && effectSeconds(effects.get(nextEffectIndex)) < startSeconds) nextEffectIndex++;
            double firstDistance = nextNoteIndex < notes.size() ? relativeDistance(notes.get(nextNoteIndex), startSeconds) : Double.NaN;
            LOGGER.info("Playback preload initialized: chart={}, notes={}, nextNoteIndex={}, firstDistance={}, activeDisplays={}",
                    chart.id, notes.size(), nextNoteIndex, firstDistance, displays.size());
        }
        private void playHiddenNoteJudgements(ServerPlayerEntity player, double songTime) {
            while (nextHiddenNoteIndex < notes.size()) {
                ChartManifest.Note note = notes.get(nextHiddenNoteIndex);
                double noteTime = noteTimes.getOrDefault(note.id, Double.POSITIVE_INFINITY);
                if (noteTime > songTime) break;
                nextHiddenNoteIndex++;
                if (shouldHide(note) && hitNotes.add(note.id) && !isGroupedHoldNote(note)) playHitSound(this, player, note);
            }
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
            net.minecraft.sound.SoundEvent sound = start
                    ? net.minecraft.sound.SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_ON
                    : net.minecraft.sound.SoundEvents.BLOCK_STONE_PRESSURE_PLATE_CLICK_OFF;
            world.playSound(null, player.getX(), player.getY(), player.getZ(), sound,
                    net.minecraft.sound.SoundCategory.PLAYERS,
                    (float) Math.max(0.1, Math.min(5.0, config.noteJudgementVolumeMultiplier)), 1.0f);
        }
        private void updateHoldDisplays(ServerPlayerEntity player, double songTime, boolean updatePositions) {
            double beat = PlaybackCoordinates.beatAtSongTime(chart, timing, songTime);
            while (nextHoldVisualIndex < holdIntervals.size()) {
                HoldInterval interval = holdIntervals.get(nextHoldVisualIndex);
                ChartManifest.Note start = interval.members().getFirst();
                double startTime = noteTimes.getOrDefault(start.id, Double.POSITIVE_INFINITY);
                if (startTime - songTime > PLAYBACK_MAX_PRELOAD_SECONDS) break;
                if (shouldHide(start)) {
                    nextHoldVisualIndex++;
                    continue;
                }
                double distance = relativeDistance(start, songTime);
                if (cn.frkovo.rhythmcmaker.client.playback.HoldVisualPreloadRules.shouldWaitForApproach(distance, PLAYBACK_APPROACH_DISTANCE)) break;
                nextHoldVisualIndex++;
                if (!Double.isFinite(distance) || distance < 0.0) continue;
                createHoldDisplays(player, interval, songTime);
            }
            for (String intervalId : activeHoldIntervalIds) {
                if (holdDisplays.containsKey(intervalId)) continue;
                HoldInterval interval = holdIntervalsById.get(intervalId);
                if (interval != null && !shouldHide(interval.members().getFirst())) createHoldDisplays(player, interval, songTime);
            }
            for (var iterator = holdDisplays.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                HoldInterval interval = holdIntervalsById.get(entry.getKey());
                if (interval == null || shouldHide(interval.members().getFirst())) {
                    recycleHoldDisplays(interval, entry.getValue());
                    iterator.remove();
                    continue;
                }
                List<ChartManifest.Note> visualNotes = holdVisualNotes(interval);
                List<DisplayEntity.BlockDisplayEntity> displays = entry.getValue();
                for (int index = 0; index < displays.size() && index < visualNotes.size(); index++) {
                    DisplayEntity.BlockDisplayEntity display = displays.get(index);
                    if (display == null) continue;
                    ChartManifest.Note visualNote = visualNotes.get(index);
                    double distance = relativeDistance(visualNote, songTime);
                    if (!Double.isFinite(distance) || distance <= 0.0) {
                        recycle(visualNote, display);
                        displays.set(index, null);
                        continue;
                    }
                    if (updatePositions) applyNotePose(display, visualNote, songTime, PLAYBACK_FRAME_Z - distance);
                }
                if (displays.stream().allMatch(java.util.Objects::isNull)) iterator.remove();
            }
        }
        private void createHoldDisplays(ServerPlayerEntity player, HoldInterval interval, double songTime) {
            ChartManifest.Note representative = interval.members().getFirst();
            List<ChartManifest.Note> visualNotes = holdVisualNotes(interval);
            List<DisplayEntity.BlockDisplayEntity> displays = new java.util.ArrayList<>(visualNotes.size());
            Team team = glowTeams.computeIfAbsent(representative.type, this::createGlowTeam);
            for (ChartManifest.Note visualNote : visualNotes) {
                double distance = relativeDistance(visualNote, songTime);
                if (!Double.isFinite(distance) || distance <= 0.0) {
                    displays.add(null);
                    continue;
                }
                double displayZ = PLAYBACK_FRAME_Z - distance;
                double[] position = displayPosition(visualNote, songTime, displayZ);
                DisplayEntity.BlockDisplayEntity display = acquire(visualNote, blockStateForType(visualNote.type), position[0], position[1], position[2]);
                if (display == null) {
                    displays.add(null);
                    continue;
                }
                applyNotePose(display, visualNote, songTime, displayZ);
                display.addCommandTag("rhythmc_preview:" + player.getUuid());
                display.setGlowing(true);
                if (world.getScoreboard().getScoreHolderTeam(display.getNameForScoreboard()) != team) {
                    world.getScoreboard().addScoreHolderToTeam(display.getNameForScoreboard(), team);
                }
                displays.add(display);
            }
            if (displays.stream().anyMatch(java.util.Objects::nonNull)) holdDisplays.put(interval.id(), displays);
        }
        private List<ChartManifest.Note> holdVisualNotes(HoldInterval interval) {
            List<ChartManifest.Note> members = interval.members();
            if (members.size() < 2) return members;
            List<ChartManifest.Note> visualNotes = new java.util.ArrayList<>();
            TrackPlayback.Prepared track = trackProfiles.getOrDefault(interval.trackId(), trackProfiles.get(0));
            for (int pairIndex = 0; pairIndex + 1 < members.size(); pairIndex++) {
                ChartManifest.Note start = members.get(pairIndex);
                ChartManifest.Note end = members.get(pairIndex + 1);
                visualNotes.add(start);
                double travel = PlaybackCoordinates.distanceBetweenBeats(chart, track, start.beat, end.beat, config.playerSpeed);
                double startOffset = start.sourceZ == null ? 0.0 : start.sourceZ;
                double endOffset = end.sourceZ == null ? 0.0 : end.sourceZ;
                double span = Math.abs(travel + endOffset - startOffset);
                int fillCount = HoldFillPlanner.fillCount(span, start.scaleZ, end.scaleZ);
                for (int fillIndex = 1; fillIndex <= fillCount; fillIndex++) {
                    double progress = (double) fillIndex / (fillCount + 1);
                    ChartManifest.Note fill = copyNote(start);
                    fill.id = interval.id() + ":fill:" + pairIndex + ":" + fillIndex;
                    fill.holdGroup = -1;
                    fill.beat = HoldFillPlanner.interpolate(start.beat, end.beat, progress);
                    fill.time = ChartTiming.beatToSeconds(chart, fill.beat);
                    fill.x = HoldFillPlanner.interpolate(start.x, end.x, progress);
                    fill.y = HoldFillPlanner.interpolate(start.y, end.y, progress);
                    fill.sourceX = interpolateNullable(start.sourceX, end.sourceX, progress);
                    fill.sourceY = interpolateNullable(start.sourceY, end.sourceY, progress);
                    fill.sourceZ = interpolateNullable(start.sourceZ, end.sourceZ, progress);
                    fill.scaleX = HoldFillPlanner.interpolate(start.scaleX, end.scaleX, progress);
                    fill.scaleY = HoldFillPlanner.interpolate(start.scaleY, end.scaleY, progress);
                    fill.scaleZ = HoldFillPlanner.interpolate(start.scaleZ, end.scaleZ, progress);
                    visualNotes.add(fill);
                }
            }
            visualNotes.add(members.getLast());
            return visualNotes;
        }
        private static Double interpolateNullable(Double start, Double end, double progress) {
            if (start == null && end == null) return null;
            double startValue = start == null ? end : start;
            double endValue = end == null ? start : end;
            return HoldFillPlanner.interpolate(startValue, endValue, progress);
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
                else recycle(interval.members().getFirst(), display);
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
            nextHoldVisualIndex = 0;
            while (nextHoldVisualIndex < holdIntervals.size()
                    && holdIntervals.get(nextHoldVisualIndex).endBeat() <= currentPlaybackBeat) nextHoldVisualIndex++;
            for (var iterator = displays.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                ChartManifest.Note note = notesById.get(entry.getKey());
                if (note != null && shouldHide(note)) {
                    recycle(note, entry.getValue());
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
        private void restoreVisibleNotes(ServerPlayerEntity player, double songTime) {
            int restored = 0;
            int start = Math.max(0, nextNoteIndex - PLAYBACK_MAX_ACTIVE_DISPLAYS);
            int end = Math.min(notes.size(), Math.max(nextNoteIndex + PLAYBACK_MAX_ACTIVE_DISPLAYS, start + PLAYBACK_MAX_ACTIVE_DISPLAYS));
            for (int index = start; index < end; index++) {
                ChartManifest.Note note = notes.get(index);
                if (restored >= PLAYBACK_MAX_PRELOADS_PER_TICK || shouldHide(note) || isGroupedHoldNote(note) || displays.containsKey(note.id)) continue;
                double noteTime = noteTimes.getOrDefault(note.id, Double.POSITIVE_INFINITY);
                if (!Double.isFinite(noteTime) || noteTime <= songTime) continue;
                double relativeDistance = relativeDistance(note, songTime);
                if (!Double.isFinite(relativeDistance) || relativeDistance < 0.0 || relativeDistance > PLAYBACK_APPROACH_DISTANCE) continue;
                double displayZ = PLAYBACK_FRAME_Z - Math.max(0.0, relativeDistance);
                double[] position = displayPosition(note, songTime, displayZ);
                DisplayEntity.BlockDisplayEntity display = acquire(note, blockStateForType(note.type), position[0], position[1], position[2]);
                if (display == null) continue;
                applyNotePose(display, note, songTime, displayZ);
                display.addCommandTag("rhythmc_preview:" + player.getUuid());
                display.setGlowing(true);
                displays.put(note.id, display);
                restored++;
            }
            if (restored > 0) updateGlowTeam();
        }
        private boolean shouldHide(ChartManifest.Note note) {
            return hiddenNoteTypes.contains(note.type) || hiddenNoteTracks.contains(note.trackId);
        }
        private void updateHiddenNotes(JsonObject effect) {
            if (effect == null) return;
            JsonObject properties = effectProperties(effect);
            com.google.gson.JsonElement hidden = effect.has("hidden") ? effect.get("hidden") : properties.get("hidden");
            com.google.gson.JsonElement noteTypes = effect.has("noteTypes") ? effect.get("noteTypes") : properties.get("noteTypes");
            com.google.gson.JsonElement tracks = effect.has("tracks") ? effect.get("tracks") : properties.get("tracks");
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
        private HiddenNoteKey hiddenNoteKey(ChartManifest.Note note) { return new HiddenNoteKey(note.trackId, note.type); }
        private void clearDisplayPools() {
            for (java.util.ArrayDeque<DisplayEntity.BlockDisplayEntity> pool : displayPools.values())
                for (DisplayEntity.BlockDisplayEntity display : pool) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            displayPools.clear();
        }
        private void clearHiddenNotesForArenaSwitch() {
            clearHiddenNoteFilter();
            clearDisplayPools();
            applyVisualState();
        }
        private void updateGlowTeam() {
            for (var entry : displays.entrySet()) {
                DisplayEntity.BlockDisplayEntity display = entry.getValue();
                ChartManifest.Note note = notesById.get(entry.getKey());
                Team team = glowTeams.computeIfAbsent(note == null ? 0 : note.type, this::createGlowTeam);
                display.setGlowing(true);
                if (world.getScoreboard().getScoreHolderTeam(display.getNameForScoreboard()) != team) {
                    world.getScoreboard().addScoreHolderToTeam(display.getNameForScoreboard(), team);
                }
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
            observerGlowColor = effectFormatting(effect, "color", Formatting.WHITE);
            Team observerTeam = glowTeams.get(1);
            if (observerTeam != null) observerTeam.setColor(observerGlowColor);
            updateGlowTeam();
        }
        private void applyJudgeFrameColor(JsonObject effect) {
            String color = effectString(effect, "color", "border").trim();
            judgeFrameColor = color.isBlank() ? "border" : color;
        }
        private void clearGlowTeam() {
            for (DisplayEntity.BlockDisplayEntity display : displays.values()) {
                world.getScoreboard().clearTeam(display.getNameForScoreboard());
                display.setGlowing(false);
            }
            for (Team team : glowTeams.values()) if (world.getScoreboard().getTeam(team.getName()) == team) world.getScoreboard().removeTeam(team);
            glowTeams.clear();
        }
        private void applyPotionProxy(ServerPlayerEntity player, JsonObject effect) {
            applyPotionProxy(player, effect, potionDurationTicks(effect, rate));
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
            for (net.minecraft.entity.effect.StatusEffectInstance activeEffect : new java.util.ArrayList<>(player.getStatusEffects())) {
                player.removeStatusEffect(activeEffect.getEffectType());
            }
            activeChartPotionEffects.clear();
            originalStatusEffectsById.clear();
        }
        private void clearPotionEffectValue(ServerPlayerEntity player, String type) {
            try {
                net.minecraft.util.Identifier id = potionIdentifier(type);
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
        private void applyTime(ServerPlayerEntity player, JsonObject effect) {
            long time = TimeFade.wrap(effectLong(effect, "time", effectLong(effect, "timeOfDay", effectLong(effect, "worldTime", effectLong(effect, "value", world.getTimeOfDay())))));
            if (effect.has("durationBeats") && effectDouble(effect, "durationBeats", 0.0) > 0.0) {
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
        private void updateClientTime(ServerPlayerEntity player) {
            double beat = PlaybackCoordinates.beatAtSongTime(chart, timing,
                    startSeconds + (System.nanoTime() - startNanos) / 1_000_000_000.0 * rate);
            updateTimeEffect(player, beat);
        }
        private void updateTimeEffect(ServerPlayerEntity player, double beat) {
            if (worldTime == null) return;
            JsonObject active = latestTimeEffectAt(beat);
            if (active == null) return;
            double durationBeats = effectDouble(active, "durationBeats", 0.0);
            if (!(durationBeats > 0.0) || !Double.isFinite(durationBeats)) return;
            double startBeat = effectDouble(active, "beat", 0.0);
            double progress = (beat - startBeat) / durationBeats;
            long from = timeBeforeEffect(active, beat);
            long target = TimeFade.wrap(effectLong(active, "time", effectLong(active, "timeOfDay", world.getTimeOfDay())));
            long shown = TimeFade.at(from, target, TimeFade.Direction.parse(effectString(active, "direction", "CLOCKWISE")), progress);
            worldTime = shown;
            if (shown != lastShownTime) {
                lastShownTime = (int) shown;
                world.setTimeOfDay(shown);
                broadcastWorldTime(world, shown, world.getGameRules().getValue(GameRules.ADVANCE_TIME));
            }
        }
        private JsonObject latestTimeEffectAt(double beat) {
            JsonObject latest = null;
            for (JsonObject effect : effects) {
                if (!effectType(effect).equals("TIME")) continue;
                if (effectDouble(effect, "beat", Double.POSITIVE_INFINITY) > beat) break;
                latest = effect;
            }
            return latest;
        }
        private long timeBeforeEffect(JsonObject target, double beat) {
            long time = originalWorldTimeOfDay;
            for (JsonObject effect : effects) {
                if (!effectType(effect).equals("TIME")) continue;
                if (effect == target) break;
                double startBeat = effectDouble(effect, "beat", Double.POSITIVE_INFINITY);
                if (startBeat > beat) break;
                double duration = effectDouble(effect, "durationBeats", 0.0);
                long targetTime = TimeFade.wrap(effectLong(effect, "time", time));
                time = duration > 0.0
                        ? TimeFade.at(time, targetTime, TimeFade.Direction.parse(effectString(effect, "direction", "CLOCKWISE")),
                                (effectDouble(target, "beat", 0.0) - startBeat) / duration)
                        : targetTime;
            }
            return time;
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
            boolean thunder = weather.equals("THUNDER") || weather.equals("THUNDERSTORM") || weather.equals("STORM");
            boolean raining = thunder || weather.equals("RAIN") || weather.equals("DOWNFALL");
            weatherChanged = true;
            setWorldWeather(world, raining ? 0 : Integer.MAX_VALUE, Integer.MAX_VALUE, raining, thunder);
        }
        private void resetWorldWeather() {
            if (!weatherChanged) return;
            weatherChanged = false;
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
            if (latestWeather == null) {
                resetWorldWeather();
                captureOriginalWorldWeather();
            }
            else applyWeather(latestWeather);
        }
        private double calculateEndSeconds() {
            double end = chart.durationSeconds + chart.offsetMillis / 1000.0;
            for (double noteTime : noteTimes.values()) if (Double.isFinite(noteTime)) end = Math.max(end, noteTime);
            for (HoldInterval interval : holdIntervals) {
                end = Math.max(end, PlaybackCoordinates.songTimeAtBeat(chart, timing, interval.endBeat()));
            }
            for (double effectTime : effectTimes) end = Math.max(end, effectTime);
            return Math.max(0.0, end) + 0.1;
        }
        private double effectSeconds(JsonObject effect) {
            if (effect == null || !effect.has("beat")) return Double.POSITIVE_INFINITY;
            try {
                return timing.beatToSeconds(effect.get("beat").getAsDouble()) + chart.offsetMillis / 1000.0;
            } catch (RuntimeException ignored) {
                return Double.POSITIVE_INFINITY;
            }
        }
        private void initializeTextDisplays(double songTime) {
            java.util.List<TextDisplayEventFold.Event> eventsToFold = new java.util.ArrayList<>();
            for (int index = 0; index < effects.size(); index++) {
                JsonObject effect = effects.get(index);
                double effectTime = effectTimes.get(index);
                if (effectTime > songTime) break;
                String type = effectType(effect);
                TextDisplayEventFold.Kind kind = TextDisplayEventFold.Kind.from(type);
                if (kind == null) continue;
                if (kind == TextDisplayEventFold.Kind.DISPLAY) {
                    String text = effectString(effect, "text", effectString(effect, "content", ""));
                    if (text.isBlank()) text = textDisplayContents(effect);
                    if (text.isBlank()) kind = TextDisplayEventFold.Kind.CLEAR_DISPLAY;
                }
                String id = effectString(effect, "id", effectString(effect, "displayId", "rhythmc_effect_" + index));
                eventsToFold.add(new TextDisplayEventFold.Event(id, kind, index));
            }
            Map<String, TextDisplayEventFold.State> states = TextDisplayEventFold.fold(eventsToFold);
            for (var entry : states.entrySet()) {
                TextDisplayEventFold.State state = entry.getValue();
                int baseIndex = state.displayIndex();
                JsonObject base = effects.get(baseIndex);
                applyTextEffect(base, true, effectTimes.get(baseIndex), songTime, entry.getKey());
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
        }

        private double relativeDistance(ChartManifest.Note note, double songTime) {
            double beat = PlaybackCoordinates.beatAtSongTime(chart, timing, songTime);
            TrackPlayback.Prepared track = trackProfiles.getOrDefault(note.trackId, trackProfiles.get(0));
            return PlaybackCoordinates.distanceBetweenBeats(chart, track, beat, note.beat, config.playerSpeed);
        }
        private double[] displayPosition(ChartManifest.Note note, double songTime, double displayZ) {
            double beat = timing.secondsToBeat(songTime - chart.offsetMillis / 1000.0);
            TrackPlayback.Pose pose = trackProfiles.getOrDefault(note.trackId, trackProfiles.get(0)).poseAt(beat);
            Vector3f local = new Vector3f((float) note.x,
                    (float) (note.y - noteHeightBase(note.type)),
                    (float) (note.sourceZ == null ? 0.0 : note.sourceZ));
            local.mul((float) pose.scaleX(), (float) pose.scaleY(), (float) pose.scaleZ());
            trackRotation(pose).transform(local);
            double baseY = note.type == 2 ? PLAYBACK_PLATFORM_Y : PLAYBACK_PLATFORM_Y + 1.0;
            return PlaybackCoordinates.centeredNotePosition(PLAYBACK_PLATFORM_X + local.x() + pose.x(),
                    baseY + local.y() + pose.y(), displayZ - local.z() - pose.z());
        }
        private void applyNotePose(DisplayEntity.BlockDisplayEntity display, ChartManifest.Note note, double songTime, double displayZ) {
            double beat = timing.secondsToBeat(songTime - chart.offsetMillis / 1000.0);
            TrackPlayback.Pose pose = trackProfiles.getOrDefault(note.trackId, trackProfiles.get(0)).poseAt(beat);
            double[] position = displayPosition(note, songTime, displayZ);
            display.setPosition(position[0], position[1], position[2]);
            Quaternionf rotation = trackRotation(pose).mul(cn.frkovo.rhythmcmaker.common.note.NoteGeometry.rotation(note));
            Vector3f scale = new Vector3f((float) (note.scaleX * pose.scaleX()),
                    (float) (note.scaleY * pose.scaleY()), (float) (note.scaleZ * pose.scaleZ()));
            display.setTransformation(cn.frkovo.rhythmcmaker.common.note.NoteGeometry.centeredTransform(rotation, scale));
        }
        private static Quaternionf trackRotation(TrackPlayback.Pose pose) {
            return new Quaternionf().rotationXYZ((float) Math.toRadians(pose.rotationX()),
                    (float) Math.toRadians(pose.rotationY()), (float) Math.toRadians(pose.rotationZ()));
        }
        private void applyTitle(ServerPlayerEntity player, JsonObject effect) {
            String title = effectString(effect, "title", effectString(effect, "text", ""));
            String subtitle = effectString(effect, "subtitle", "");
            int fadeIn = millisecondsToPotionTicks(Math.max(0, effectInt(effect, "fadeIn", 500)));
            int stay = millisecondsToPotionTicks(Math.max(0, effectInt(effect, "stay", 2000)));
            int fadeOut = millisecondsToPotionTicks(Math.max(0, effectInt(effect, "fadeOut", 500)));
            player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket(fadeIn, stay, fadeOut));
            if (!title.isBlank()) player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.TitleS2CPacket(EffectTextFormatter.getInstance().text(title, 0xFFFFFF)));
            if (!subtitle.isBlank()) player.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.SubtitleS2CPacket(EffectTextFormatter.getInstance().text(subtitle, 0xFFFFFF)));
        }
        private void clearTextDisplays() {
            for (DisplayEntity.TextDisplayEntity display : textDisplays.values()) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            textDisplays.clear();
            textDisplayPool.forEach(display -> display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED));
            textDisplayPool.clear();
            textDisplayAnchors.clear();
            textDisplayLastPoses.clear();
            textDisplayTracks.clear();
            textDisplayExpiresAtSeconds.clear();
            textDisplaySyncUntilSeconds.clear();
        }
        private void updateTextDisplays(double songTime) {
            double beat = timing.secondsToBeat(songTime - chart.offsetMillis / 1000.0);
            long poseUpdateId = ++textDisplayPoseUpdateId;
            for (var iterator = textDisplays.entrySet().iterator(); iterator.hasNext();) {
                var entry = iterator.next();
                String id = entry.getKey();
                DisplayEntity.TextDisplayEntity display = entry.getValue();
                Double expires = textDisplayExpiresAtSeconds.get(id);
                if (expires != null && songTime >= expires) {
                    iterator.remove();
                    releaseTextDisplay(id, display);
                    textDisplayAnchors.remove(id);
                    textDisplayLastPoses.remove(id);
                    textDisplayTracks.remove(id);
                    textDisplayExpiresAtSeconds.remove(id);
                    textDisplaySyncUntilSeconds.remove(id);
                    continue;
                }
                Double syncUntil = textDisplaySyncUntilSeconds.get(id);
                if (syncUntil != null && songTime >= syncUntil) {
                    textDisplaySyncUntilSeconds.remove(id);
                    textDisplayTracks.remove(id);
                }
                Integer track = textDisplayTracks.get(id);
                double[] anchor = textDisplayAnchors.get(id);
                if (track != null && anchor != null) {
                    TrackPlayback.Prepared profile = trackProfiles.getOrDefault(track, trackProfiles.get(0));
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
                        setBufferedTextDisplayPose(display, pose);
                        previousPose[0] = pose.x(); previousPose[1] = pose.y(); previousPose[2] = pose.z();
                        previousPose[3] = pose.rotationX(); previousPose[4] = pose.rotationY(); previousPose[5] = pose.rotationZ();
                        previousPose[6] = pose.scaleX(); previousPose[7] = pose.scaleY(); previousPose[8] = pose.scaleZ();
                    }
                }
            }
        }
        private void applyTextEffect(JsonObject effect) {
            double now = System.nanoTime();
            double currentSongTime = startSeconds + Math.max(0.0, now - startNanos) / 1_000_000_000.0 * rate;
            applyTextEffect(effect, false, effectSeconds(effect), currentSongTime);
        }
        private void applyTextEffect(JsonObject effect, boolean bootstrap, double effectTime, double targetTime) {
            String type = effectType(effect);
            String id = effectString(effect, "id", effectString(effect, "displayId", "rhythmc_effect_" + textDisplays.size()));
            applyTextEffect(effect, bootstrap, effectTime, targetTime, id);
        }
        private void applyTextEffect(JsonObject effect, boolean bootstrap, double effectTime, double targetTime, String id) {
            String type = effectType(effect);
            try {
                if (type.equals("TEXT_DISPLAY_REMOVE") || type.equals("REMOVE_HOLOGRAM")) {
                    DisplayEntity.TextDisplayEntity display = textDisplays.remove(id);
                    if (display != null) releaseTextDisplay(id, display);
                    textDisplayAnchors.remove(id);
                    textDisplayLastPoses.remove(id);
                    textDisplayTracks.remove(id);
                    textDisplayExpiresAtSeconds.remove(id);
                    textDisplaySyncUntilSeconds.remove(id);
                    return;
                }
                if (type.equals("TEXT_DISPLAY_EFFECT")) {
                    applyTextDisplayTransformation(id, effect, bootstrap);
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
                    long duration = Math.max(0L, (long) effectDouble(effect, "duration", 31_536_000_000L));
                    double expiresAt = PlaybackTimelineClock.songTimeAfterWallMillis(bootstrap ? effectTime : targetTime, duration, rate);
                    if (duration == 0) textDisplaySyncUntilSeconds.remove(id);
                    else if (expiresAt > targetTime) textDisplaySyncUntilSeconds.put(id, expiresAt);
                    else {
                        textDisplaySyncUntilSeconds.remove(id);
                        textDisplayTracks.remove(id);
                    }
                    return;
                }
                String value = effectString(effect, "text", effectString(effect, "content", ""));
                if (value.isBlank()) value = textDisplayContents(effect);
                long duration = (long) effectDouble(effect, "duration", 0.0);
                long remainingDuration = bootstrap
                        ? TextDisplayDurationAtSeek.remainingMillis(duration, targetTime - effectTime)
                        : duration;
                String positionKey = type.equals("HOLOGRAM") ? "location" : "position";
                double[] position = relativeTextDisplayPosition(effect, positionKey);
                textDisplayAnchors.put(id, position.clone());
                if (duration > 0 && remainingDuration <= 0) {
                    DisplayEntity.TextDisplayEntity display = textDisplays.remove(id);
                    if (display != null) releaseTextDisplay(id, display);
                    textDisplayAnchors.remove(id);
                    textDisplayLastPoses.remove(id);
                    textDisplayTracks.remove(id);
                    textDisplayExpiresAtSeconds.remove(id);
                    textDisplaySyncUntilSeconds.remove(id);
                    return;
                }
                double expiresAt = PlaybackTimelineClock.songTimeAfterWallMillis(targetTime, remainingDuration, rate);
                if (value.isBlank()) {
                    DisplayEntity.TextDisplayEntity display = textDisplays.remove(id);
                    if (display != null) releaseTextDisplay(id, display);
                    textDisplayLastPoses.remove(id);
                    textDisplayTracks.remove(id);
                    textDisplayExpiresAtSeconds.remove(id);
                    textDisplaySyncUntilSeconds.remove(id);
                    return;
                }
                double[] rotation = effectVector(effect, "rotation", new double[]{0.0, 0.0, 0.0});
                double[] scale = effectVector(effect, "scale", new double[]{1.0, 1.0, 1.0});
                DisplayEntity.TextDisplayEntity display = textDisplays.get(id);
                if (display == null || display.isRemoved()) display = acquireTextDisplay(id, position);
                ensureEffectPreviewDisplayRange(display);
                display.setText(coloredText(value, textDisplayColor(effect)));
                display.setLineWidth(Math.max(1, Math.min(4096, effectInt(effect, "lineWidth", 200))));
                display.setTextOpacity(textDisplayOpacity(effect, "opacity", 255));
                display.setInvisible(false);
                display.setBackground(textDisplayBackground(effect));
                display.setBillboardMode(DisplayEntity.BillboardMode.FIXED);
                setTextDisplayTransform(display, position, rotation, scale);
                textDisplayLastPoses.put(id, new double[]{position[0], position[1], position[2], rotation[0], rotation[1], rotation[2], scale[0], scale[1], scale[2]});
                setTextDisplayShadow(display, effectBoolean(effect, "shadowed", false));
                display.setGlowing(effectBoolean(effect, "glowing", false));
                if (remainingDuration > 0 && expiresAt > targetTime) textDisplayExpiresAtSeconds.put(id, expiresAt);
                else textDisplayExpiresAtSeconds.remove(id);
                display.setInterpolationDuration(bootstrap ? 0 : 1);
            } catch (RuntimeException exception) {
                LOGGER.error("Failed to apply RhythMC text or hologram effect: type={}, id={}, beat={}", type, id, effectDouble(effect, "beat", -1.0), exception);
                DisplayEntity.TextDisplayEntity display = textDisplays.remove(id);
                if (display != null) releaseTextDisplay(id, display);
                textDisplayAnchors.remove(id);
                textDisplayLastPoses.remove(id);
                textDisplayTracks.remove(id);
                textDisplayExpiresAtSeconds.remove(id);
                textDisplaySyncUntilSeconds.remove(id);
            }
        }
        private DisplayEntity.TextDisplayEntity acquireTextDisplay(String id, double[] initialPosition) {
            DisplayEntity.TextDisplayEntity display = textDisplayPool.pollFirst();
            if (display == null || display.isRemoved()) {
                diagnostics.recordPoolMiss();
                display = createTextDisplay(initialPosition);
            } else {
                diagnostics.recordPoolHit();
                display.setInterpolationDuration(0);
                display.setInvisible(true);
                display.setText(Text.empty());
                setTextDisplayTransform(display, initialPosition, new double[]{0.0, 0.0, 0.0}, new double[]{1.0, 1.0, 1.0});
            }
            textDisplays.put(id, display);
            return display;
        }
        private DisplayEntity.TextDisplayEntity createTextDisplay(double[] initialPosition) {
            DisplayEntity.TextDisplayEntity display = new PlaybackTextDisplayEntity(world);
            display.addCommandTag("rhythmc_effect:" + ownerId + ":" + chart.id);
            setTextDisplayTransform(display, initialPosition, new double[]{0.0, 0.0, 0.0}, new double[]{1.0, 1.0, 1.0});
            display.setText(Text.empty());
            display.setTextOpacity((byte) 0);
            display.setInvisible(true);
            display.setBillboardMode(DisplayEntity.BillboardMode.FIXED);
            display.setInterpolationDuration(0);
            world.spawnEntity(display);
            diagnostics.recordGeneratedEntity();
            return display;
        }
        private void releaseTextDisplay(String id, DisplayEntity.TextDisplayEntity display) {
            textDisplays.remove(id);
            display.setInvisible(true);
            display.setText(Text.empty());
            display.setTextOpacity((byte) 0);
            display.setInterpolationDuration(0);
            textDisplayPool.addLast(display);
            diagnostics.recordRecycledEntity();
        }
        private static boolean sameTextDisplayPose(double[] left, TrackPlayback.PoseBuffer right) {
            DisplayPose pose = DisplayPose.from(left);
            return pose != null && pose.matches(right);
        }

        private static void setBufferedTextDisplayPose(DisplayEntity.TextDisplayEntity display, TrackPlayback.PoseBuffer pose) {
            display.setPosition(TEXT_DISPLAY_CENTER_X + pose.x(), TEXT_DISPLAY_CENTER_Y + pose.y(), TEXT_DISPLAY_CENTER_Z + pose.z());
            display.setTransformation(new AffineTransformation(new Vector3f(),
                    new Quaternionf().rotationXYZ((float) Math.toRadians(pose.rotationX()), (float) Math.toRadians(pose.rotationY()), (float) Math.toRadians(pose.rotationZ())),
                    new Vector3f((float) pose.scaleX(), (float) pose.scaleY(), (float) pose.scaleZ()), new Quaternionf()));
        }
        private void applyTextDisplayTransformation(String id, JsonObject effect, boolean bootstrap) {
            DisplayEntity.TextDisplayEntity display = textDisplays.get(id);
            boolean created = display == null || display.isRemoved();
            if (created) display = acquireTextDisplay(id, textDisplayAnchors.getOrDefault(id, new double[]{0.0, 1.5, 0.0}));
            String transformation = effectString(effect, "type", "").toUpperCase(java.util.Locale.ROOT);
            switch (transformation) {
                case "TEXT" -> {
                    String value = effectString(effect, "text", effectString(effect, "content", ""));
                    display.setText(coloredText(value, textDisplayColor(effect)));
                    display.setInvisible(value.isBlank());
                    display.setTextOpacity(value.isBlank() ? (byte) 0 : (byte) 255);
                    display.setDisplayWidth(value.isBlank() ? 0.1f : 4.0f);
                    display.setDisplayHeight(value.isBlank() ? 0.1f : 4.0f);
                    if (created) {
                        double[] anchor = textDisplayAnchors.get(id);
                        if (anchor != null) setTextDisplayPose(display, anchor, new double[]{0.0, 0.0, 0.0}, new double[]{1.0, 1.0, 1.0});
                    }
                    display.setInterpolationDuration(bootstrap ? 0 : 1);
                }
                case "SHADOW" -> setTextDisplayShadow(display, effectBoolean(effect, "shadowed", true));
                case "OPACITY" -> {
                    byte opacity = textDisplayOpacity(effect, "targetOpacity", 255);
                    display.setTextOpacity(opacity);
                    display.setInvisible(opacity == 0);
                }
                case "BACKGROUND_COLOR" -> display.setBackground(textDisplayBackground(effect));
                case "GLOWING" -> display.setGlowing(effectBoolean(effect, "glowing", true));
                case "LINEAR_TRANSFORMATION" -> {
                    double[] position = effectVector(effect, "position", new double[]{0.0, 1.5, 0.0});
                    double[] rotation = effectVector(effect, "rotation", new double[]{0.0, 0.0, 0.0});
                    double[] scale = effectVector(effect, "scale", new double[]{1.0, 1.0, 1.0});
                    setTextDisplayTransform(display, position, rotation, scale);
                    textDisplayLastPoses.put(id, new double[]{position[0], position[1], position[2], rotation[0], rotation[1], rotation[2], scale[0], scale[1], scale[2]});
                    long durationMillis = Math.max(0L, (long) effectDouble(effect, "duration", 0.0));
                    int interpolationTicks = (int) Math.min(59L, Math.max(0L, (durationMillis + 49L) / 50L));
                    display.setInterpolationDuration(Math.min(20, interpolationTicks));
                    textDisplayAnchors.put(id, position.clone());
                }
                default -> LOGGER.warn("Unknown RhythMC text display transformation '{}'", transformation);
            }
            if (display.getText().getString().isBlank()) {
                String value = effectString(effect, "text", effectString(effect, "content", ""));
                if (!value.isBlank()) display.setText(coloredText(value, textDisplayColor(effect)));
            }
            if (display.getTextOpacity() != 0) display.setInvisible(false);
            display.setInterpolationDuration(bootstrap ? 0 : 1);
        }
        private void applyArena(JsonObject effect) {
            String arena = effectString(effect, "arena", "").trim();
            if (arena.isBlank()) return;
            String binding = effectString(effect, "arenaPath", "").trim();
            if (binding.isBlank()) binding = chart.arenaBindings.get(arena);
            try {
                Path sceneFile = SceneEditStorage.schematicPath(world.getServer(), chart.id, arena);
                if (Files.isRegularFile(sceneFile)) {
                    sceneChanged = true;
                    clearHiddenNotesForArenaSwitch();
                    SCENE_IMPORT_TASKS.offer(new SceneImportTask(chart, sceneFile, PLAYBACK_PLATFORM_X, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z, sessionId));
                    IMPORTING_CHARTS.add(chart.id);
                    return;
                }
            } catch (IOException exception) {
                LOGGER.debug("Arena '{}' does not resolve by scene name for chart {}", arena, chart.id);
            }
            if (binding == null || binding.isBlank()) {
                LOGGER.warn("RhythMC arena effect has no binding: {}", arena);
                return;
            }
            try {
                Path sceneFile;
                if (binding.startsWith("scene-editor:")) {
                    int sceneIndex = Integer.parseInt(binding.substring("scene-editor:".length()));
                    sceneFile = SceneEditStorage.schematicPath(world.getServer(), chart.id, sceneIndex);
                } else {
                    sceneFile = Path.of(binding);
                }
                if (!Files.isRegularFile(sceneFile)) {
                    LOGGER.warn("RhythMC arena schematic does not exist: {}", sceneFile);
                    return;
                }
                sceneChanged = true;
                clearHiddenNotesForArenaSwitch();
                SCENE_IMPORT_TASKS.offer(new SceneImportTask(chart, sceneFile, PLAYBACK_PLATFORM_X, PLAYBACK_PLATFORM_Y, PLAYBACK_PLATFORM_Z, sessionId));
                IMPORTING_CHARTS.add(chart.id);
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Failed to queue RhythMC arena effect '{}'", arena, exception);
            }
        }
        private void launchFireworks(JsonObject effect) {
            JsonElement locations = effectValue(effect, "locations");
            if (locations != null && locations.isJsonArray()) {
                for (JsonElement location : locations.getAsJsonArray()) {
                    if (!location.isJsonArray() || location.getAsJsonArray().size() < 3) continue;
                    JsonArray vector = location.getAsJsonArray();
                    try {
                        launchFirework(
                                TEXT_DISPLAY_CENTER_X + vector.get(0).getAsDouble(),
                                TEXT_DISPLAY_CENTER_Y + vector.get(1).getAsDouble(),
                                TEXT_DISPLAY_CENTER_Z + vector.get(2).getAsDouble(),
                                effect);
                    } catch (RuntimeException exception) {
                        LOGGER.warn("Ignoring invalid RhythMC firework location", exception);
                    }
                }
                return;
            }
            launchFirework(
                    effectDouble(effect, "x", TEXT_DISPLAY_CENTER_X),
                    effectDouble(effect, "y", TEXT_DISPLAY_CENTER_Y),
                    effectDouble(effect, "z", TEXT_DISPLAY_CENTER_Z), effect);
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
            FireworkRocketEntity rocket = new FireworkRocketEntity(world, x, y, z, stack);
            world.spawnEntity(rocket);
            for (int index = 1; index < count; index++) {
                FireworkRocketEntity extra = new FireworkRocketEntity(world, x + (index * 0.17), y, z + (index * 0.17), stack.copy());
                world.spawnEntity(extra);
            }
        }

        private boolean shouldUpdateDisplayPositions(long serverTick) {
            if (lastDisplayUpdateTick != Long.MIN_VALUE
                    && serverTick < lastDisplayUpdateTick + PLAYBACK_DISPLAY_UPDATE_INTERVAL_TICKS) return false;
            lastDisplayUpdateTick = serverTick;
            return true;
        }
        private DisplayEntity.BlockDisplayEntity acquire(ChartManifest.Note note, BlockState state, double x, double y, double z) {
            java.util.ArrayDeque<DisplayEntity.BlockDisplayEntity> pool = displayPools.computeIfAbsent(hiddenNoteKey(note), ignored -> new java.util.ArrayDeque<>());
            DisplayEntity.BlockDisplayEntity display = pool.pollFirst();
            boolean fresh = display == null || display.isRemoved();
            if (fresh) {
                display = new PlaybackBlockDisplayEntity(world);
            }
            display.setNoGravity(true);
            display.setInvulnerable(true);
            display.setInvisible(true);
            display.setBlockState(state);
            display.setTeleportDuration(0);
            display.setInterpolationDuration(0);
            display.setPosition(x, y, z);
            if (fresh) {
                display.addCommandTag("rhythmc_preview");
                ensureEffectPreviewDisplayRange(display);
                world.spawnEntity(display);
            }
            ensureEffectPreviewDisplayRange(display);
            // Spawn at the final position before revealing the entity to prevent origin flashes.
            display.setInvisible(false);
            display.setTeleportDuration(1);
            return display;
        }
        private void recycle(ChartManifest.Note note, DisplayEntity.BlockDisplayEntity display) {
            if (display.isRemoved()) return;
            display.setInvisible(true);
            display.setTeleportDuration(0);
            display.setInterpolationDuration(0);
            display.setPosition(PLAYBACK_PLATFORM_X, -64.0, PLAYBACK_PLATFORM_Z);
            displayPools.computeIfAbsent(hiddenNoteKey(note), ignored -> new java.util.ArrayDeque<>()).addLast(display);
        }
    }
    private static double playbackEndTime(ChartManifest chart) {
        double end = chart.durationSeconds + chart.offsetMillis / 1000.0;
        if (chart.notes != null) for (ChartManifest.Note note : chart.notes) {
            if (note != null) end = Math.max(end, effectiveNoteTime(note, chart));
        }
        return Math.max(0.0, end) + 0.1;
    }
    private static double effectiveNoteTime(ChartManifest.Note note, ChartManifest chart) { return note.time + chart.offsetMillis / 1000.0; }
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
    private static boolean isValidNotePosition(BlockPos pos, ChartManifest chart, ServerWorld world) {
        if (chart == null) return false;
        int x = pos.getX();
        int z = -pos.getZ() - 3;
        return x >= laneMinX(chart) && x <= laneMaxX(chart) && pos.getY() >= 65
                && pos.getY() <= EditorTrackLayout.of(chart).maximumWorldY() && z >= 0 && z < calculateTrackLength(chart);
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
        return chart.notes != null && chart.notes.stream().anyMatch(note -> isBlockNoteAt(note, pos));
    }

    private static boolean isBlockNoteAt(ChartManifest.Note note, BlockPos pos) {
        return note != null && !NoteEditRules.usesDisplayEntity(note)
            && note.x == pos.getX() && note.y == pos.getY() && note.z == pos.getZ();
    }
    private static void removeNote(ChartManifest chart, ServerWorld world, BlockPos pos, int brokenType, UUID playerId) {
        ChartManifest.Note broken = chart.notes.stream()
                .filter(note -> note != null && note.type == brokenType && isBlockNoteAt(note, pos))
                .findFirst().orElse(null);
        List<ChartManifest.Note> removed = HoldGroupRules.removeGroup(chart, broken);
        for (ChartManifest.Note note : removed) {
            removeNoteDisplay(world, noteTag(chart.id, note.id));
            if (NoteEditRules.usesDisplayEntity(note)) continue;
            BlockPos notePosition = BlockPos.ofFloored(note.x, note.y, note.z);
            boolean occupied = chart.notes.stream().anyMatch(remaining -> remaining != null && isBlockNoteAt(remaining, notePosition));
            if (!occupied && isNoteBlock(world.getBlockState(notePosition).getBlock())) {
                world.setBlockState(notePosition, Blocks.AIR.getDefaultState(), 3);
            }
        }
        invalidateTrackSnapUndo(playerId);
        try { saveChart(world.getServer(), chart); } catch (IOException ignored) { }
    }
    private static void repositionNotes(ChartManifest chart) {
        EditorNoteLayout.repositionNotes(chart);
    }
    private static Map<String, BlockPos> captureNotePositions(ChartManifest chart) {
        Map<String, BlockPos> positions = new java.util.HashMap<>();
        if (chart.notes == null) return positions;
        for (ChartManifest.Note note : chart.notes) {
            if (note == null || note.id == null || NoteEditRules.usesDisplayEntity(note)) continue;
            positions.put(note.id, BlockPos.ofFloored(note.x, note.y, note.z));
        }
        return positions;
    }
    private static void clearNoteBlocks(ServerWorld world, ChartManifest chart, Map<String, BlockPos> positions) {
        for (Map.Entry<String, BlockPos> entry : positions.entrySet()) {
            BlockPos position = entry.getValue();
            boolean occupied = chart.notes.stream().anyMatch(note -> note != null && isBlockNoteAt(note, position));
            if (!occupied && isNoteBlock(world.getBlockState(position).getBlock())) world.setBlockState(position, Blocks.AIR.getDefaultState(), 3);
        }
    }
    private static void clearCurrentNoteBlocks(ServerWorld world, ChartManifest chart) {
        Map<String, BlockPos> positions = captureNotePositions(chart);
        for (Map.Entry<String, BlockPos> entry : positions.entrySet()) {
            ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null
                    && entry.getKey().equals(candidate.id)).findFirst().orElse(null);
            if (note != null && noteTypeForBlockState(world.getBlockState(entry.getValue())) == note.type) {
                world.setBlockState(entry.getValue(), Blocks.AIR.getDefaultState(), 3);
            }
        }
    }
    private static void clearChartNoteBlocks(ServerWorld world, ChartManifest chart) {
        Map<String, BlockPos> positions = captureNotePositions(chart);
        for (Map.Entry<String, BlockPos> entry : positions.entrySet()) {
            ChartManifest.Note note = chart.notes.stream().filter(candidate -> candidate != null
                    && entry.getKey().equals(candidate.id)).findFirst().orElse(null);
            if (note != null && noteTypeForBlockState(world.getBlockState(entry.getValue())) == note.type) {
                world.setBlockState(entry.getValue(), Blocks.AIR.getDefaultState(), 3);
            }
        }
    }
    private static void cleanupStaleNoteDisplays(ServerWorld world, ChunkPos chunkPos) {
        ChartManifest chart = chartForWorld(world);
        if (chart == null) return;
        List<? extends DisplayEntity.BlockDisplayEntity> displays = world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getChunkPos().equals(chunkPos));
        if (displays.isEmpty()) return;
        String notePrefix = "rhythmc_note:" + chart.id + ":";
        Set<String> validTags = new java.util.HashSet<>();
        if (chart.notes != null) for (ChartManifest.Note note : chart.notes) {
            if (note != null && note.id != null && !note.id.isBlank()) validTags.add(noteTag(chart.id, note.id));
        }
        String generationTag = noteDisplayGenerationTag(chart.id, noteDisplayGeneration(chart));
        for (DisplayEntity.BlockDisplayEntity display : displays) {
            boolean taggedNote = display.getCommandTags().stream().anyMatch(tag -> tag.startsWith("rhythmc_note:"));
            boolean currentChartNote = display.getCommandTags().stream().anyMatch(tag -> tag.startsWith(notePrefix));
            boolean stale = currentChartNote && display.getCommandTags().stream()
                    .anyMatch(tag -> tag.startsWith(notePrefix) && !validTags.contains(tag));
            boolean oldGeneration = currentChartNote && !display.getCommandTags().contains(generationTag);
            boolean foreignChartNote = taggedNote && !currentChartNote && isWithinEditorTrackCleanupArea(display, chart);
            boolean legacyTrackDisplay = !taggedNote && isWithinEditorTrackCleanupArea(display, chart);
            if (stale || oldGeneration || foreignChartNote || legacyTrackDisplay) {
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
    private static void scheduleNoteDisplayChunkCleanup(ServerWorld world, ChunkPos chunkPos, boolean releaseForcedChunk) {
        NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.add(new NoteDisplayChunkCleanup(
                world.getRegistryKey(), chunkPos, 2, releaseForcedChunk));
    }
    private static void processNoteDisplayChunkCleanupTasks(MinecraftServer server) {
        int budget = 32;
        Set<RegistryKey<World>> completedWorlds = new java.util.HashSet<>();
        for (var iterator = NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.iterator(); iterator.hasNext() && budget-- > 0;) {
            NoteDisplayChunkCleanup task = iterator.next();
            ServerWorld world = server.getWorld(task.worldKey());
            if (world != null) {
                cleanupStaleNoteDisplays(world, task.chunkPos());
                if (task.retriesRemaining() > 0) {
                    NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.add(new NoteDisplayChunkCleanup(
                            task.worldKey(), task.chunkPos(), task.retriesRemaining() - 1, task.releaseForcedChunk()));
                } else if (task.releaseForcedChunk()) {
                    world.setChunkForced(task.chunkPos().x, task.chunkPos().z, false);
                }
            }
            iterator.remove();
            if (task.releaseForcedChunk() && task.retriesRemaining() == 0) completedWorlds.add(task.worldKey());
        }
        for (RegistryKey<World> worldKey : completedWorlds) {
            if (hasPendingNoteDisplayChunkCleanup(worldKey) || EDITOR_NOTE_REFRESH_TASKS.containsKey(worldKey)
                    || EDITOR_NOTE_DISPLAY_SWEEP_TASKS.containsKey(worldKey)) continue;
            ServerWorld world = server.getWorld(worldKey);
            ChartManifest chart = CHART_CACHE_BY_WORLD.get(worldKey);
            if (world != null && chart != null) rebuildAllEditorHoldDisplays(world, chart);
        }
    }
    private static void scheduleNoteDisplaySweep(ServerWorld world, ChartManifest chart) {
        int maximumHalfWidth = Math.max(EditorTrackLayout.MAX_LANE_COUNT / 2 + 1, chart.noteDisplayCleanupLaneCount / 2 + 1);
        int minimumX = -maximumHalfWidth;
        int maximumX = maximumHalfWidth;
        if (chart.notes != null) for (ChartManifest.Note note : chart.notes) {
            if (note == null || !Double.isFinite(note.x)) continue;
            int x = (int) Math.floor(note.x);
            minimumX = Math.min(minimumX, x);
            maximumX = Math.max(maximumX, x);
        }
        int cleanupLength = Math.max(chart.trackLength, chart.noteDisplayCleanupTrackLength);
        int minimumChunkX = Math.floorDiv(minimumX, 16);
        int maximumChunkX = Math.floorDiv(maximumX, 16);
        int minimumChunkZ = Math.floorDiv(-3 - Math.max(0, cleanupLength), 16);
        int maximumChunkZ = Math.floorDiv(-3, 16);
        EDITOR_NOTE_DISPLAY_SWEEP_TASKS.put(world.getRegistryKey(), new EditorNoteDisplaySweepTask(
                world.getRegistryKey(), chart.id, minimumChunkX, maximumChunkX, minimumChunkZ, maximumChunkZ));
    }
    private static void processEditorNoteDisplaySweepTasks(MinecraftServer server) {
        final int chunkBudget = 2;
        for (var iterator = EDITOR_NOTE_DISPLAY_SWEEP_TASKS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            EditorNoteDisplaySweepTask task = entry.getValue();
            ServerWorld world = server.getWorld(task.worldKey);
            if (world == null) {
                iterator.remove();
                continue;
            }
            int remaining = chunkBudget;
            while (remaining-- > 0 && task.hasNext()) {
                ChunkPos chunkPos = task.nextChunk();
                world.setChunkForced(chunkPos.x, chunkPos.z, true);
                world.getChunk(chunkPos.x, chunkPos.z);
                scheduleNoteDisplayChunkCleanup(world, chunkPos, true);
            }
            if (task.hasNext()) continue;
            iterator.remove();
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
        HoldGroupModel.getInstance().reconcile(chart);
        long generation = prepareNoteDisplayGeneration(world, chart, previousTrackLength, previousLaneCount);
        if (generation < 1) return;
        CHART_CACHE_BY_WORLD.put(world.getRegistryKey(), chart);
        scheduleNoteDisplaySweep(world, chart);
        if (chart.notes == null) {
            EDITOR_NOTE_REFRESH_TASKS.remove(world.getRegistryKey());
            removeStaleNoteDisplays(world, chart.id, generation);
            rebuildAllEditorHoldDisplays(world, chart);
            return;
        }
        EDITOR_NOTE_REFRESH_TASKS.put(world.getRegistryKey(), new EditorNoteRefreshTask(chart, generation));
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
            int budget = 64;
            while (budget-- > 0 && task.cursor < task.notes.size()) {
                ChartManifest.Note note = task.notes.get(task.cursor++);
                if (note == null || note.id == null || note.id.isBlank() || task.chart.notes == null
                        || task.chart.notes.stream().noneMatch(current -> current != null && note.id.equals(current.id))) continue;
                updateNoteWorldRepresentation(world, task.chart, note, note.x, note.y, note.z, note.type);
            }
            if (task.cursor >= task.notes.size()) {
                removeStaleNoteDisplays(world, task.chartId, task.generation);
                if (!EDITOR_NOTE_DISPLAY_SWEEP_TASKS.containsKey(world.getRegistryKey())) {
                    rebuildAllEditorHoldDisplays(world, task.chart);
                }
                iterator.remove();
            }
        }
    }
    private static final class EditorNoteRefreshTask {
        private final String chartId;
        private final long generation;
        private final ChartManifest chart;
        private final java.util.List<ChartManifest.Note> notes;
        private int cursor;
        private EditorNoteRefreshTask(ChartManifest chart, long generation) {
            this.chartId = chart.id;
            this.generation = generation;
            this.chart = chart;
            this.notes = new java.util.ArrayList<>(chart.notes == null ? java.util.List.of() : chart.notes);
        }
    }
    private static void removeStaleNoteDisplays(ServerWorld world, String chartId, long generation) {
        String prefix = "rhythmc_note:" + chartId + ":";
        String generationTag = noteDisplayGenerationTag(chartId, generation);
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix)))) {
            if (!display.getCommandTags().contains(generationTag)) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
    }    private static void removeNoteDisplay(ServerWorld world, String tag) {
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
    private static boolean hasPendingNoteDisplayChunkCleanup(RegistryKey<World> worldKey) {
        return NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.stream()
                .anyMatch(task -> task.releaseForcedChunk() && task.worldKey().equals(worldKey));
    }

    private static void rebuildAllEditorHoldDisplays(ServerWorld world, ChartManifest chart) {
        String prefix = "rhythmc_hold_fill:" + chart.id + ":";
        for (DisplayEntity.BlockDisplayEntity display : world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().stream().anyMatch(tag -> tag.startsWith(prefix)))) {
            display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        }
        if (chart.notes == null) return;
        Set<EditorHoldGroupKey> holdGroups = new java.util.HashSet<>();
        for (ChartManifest.Note note : chart.notes) {
            if (note != null && note.holdGroup >= 0) holdGroups.add(new EditorHoldGroupKey(note.trackId, note.holdGroup));
        }
        for (EditorHoldGroupKey holdGroup : holdGroups) {
            List<ChartManifest.Note> members = chart.notes.stream()
                    .filter(note -> note != null && note.trackId == holdGroup.trackId() && note.holdGroup == holdGroup.holdGroup())
                    .toList();
            if (!members.isEmpty()) rebuildEditorHoldDisplays(world, chart, holdGroup.trackId(), holdGroup.holdGroup());
        }
    }

    private record EditorHoldGroupKey(int trackId, int holdGroup) {}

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

    private static String holdFillTag(String chartId, int trackId, int holdGroup, int fillIndex) {
        return holdFillPrefix(chartId, trackId, holdGroup) + fillIndex;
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
        double previousX = previous.x;
        double previousY = previous.y;
        double previousZ = previous.z;
        int previousType = previous.type;
        boolean previousUsesDisplay = NoteEditRules.usesDisplayEntity(previous);
        boolean currentUsesDisplay = NoteEditRules.usesDisplayEntity(note);
        BlockPos previousPosition = BlockPos.ofFloored(previousX, previousY, previousZ);
        BlockPos currentPosition = BlockPos.ofFloored(note.x, note.y, note.z);
        boolean samePosition = previousPosition.equals(currentPosition);
        boolean otherAtPreviousPosition = chart.notes.stream().anyMatch(candidate -> candidate != null
                && !note.id.equals(candidate.id) && isBlockNoteAt(candidate, previousPosition));
        if (!previousUsesDisplay && (currentUsesDisplay || !samePosition)
                && noteTypeForBlockState(world.getBlockState(previousPosition)) == previousType && !otherAtPreviousPosition) {
            world.setBlockState(previousPosition, Blocks.AIR.getDefaultState(), 3);
        }
        List<? extends DisplayEntity.BlockDisplayEntity> taggedDisplays = world.getEntitiesByType(EntityType.BLOCK_DISPLAY,
                entity -> entity.getCommandTags().contains(noteTag(chart.id, note.id)));
        if (currentUsesDisplay) {
            DisplayEntity.BlockDisplayEntity display = taggedDisplays.isEmpty() ? null : taggedDisplays.getFirst();
            for (int index = 1; index < taggedDisplays.size(); index++) taggedDisplays.get(index).remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
            boolean newDisplay = display == null;
            if (newDisplay) {
                display = EntityType.BLOCK_DISPLAY.create(world, SpawnReason.COMMAND);
                if (display == null) return;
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
            display.setTransformation(cn.frkovo.rhythmcmaker.common.note.NoteGeometry.editorTransform(note));
            display.setPosition(note.x + 0.5, note.y + 0.5, note.z + 0.5);
            net.minecraft.util.math.Box bounds = cn.frkovo.rhythmcmaker.common.note.NoteGeometry.transformedBounds(
                    display.getX(), display.getY(), display.getZ(), cn.frkovo.rhythmcmaker.common.note.NoteGeometry.editorTransform(note).getMatrix());
            display.setBoundingBox(bounds);
            display.setDisplayWidth((float) Math.max(bounds.getLengthX(), bounds.getLengthZ()));
            display.setDisplayHeight((float) (bounds.getLengthY() * 2.0));
            String generation = noteDisplayGenerationTag(chart.id, noteDisplayGeneration(chart));
            if (!display.getCommandTags().contains(generation)) display.addCommandTag(generation);
            if (newDisplay) world.spawnEntity(display);
            return;
        }
        for (DisplayEntity.BlockDisplayEntity display : taggedDisplays) display.remove(net.minecraft.entity.Entity.RemovalReason.DISCARDED);
        boolean otherAtCurrentPosition = chart.notes.stream().anyMatch(candidate -> candidate != null
                && !note.id.equals(candidate.id) && isBlockNoteAt(candidate, currentPosition));
        int currentBlockType = noteTypeForBlockState(world.getBlockState(currentPosition));
        boolean replaceOwnBlock = !previousUsesDisplay && samePosition && currentBlockType == previousType;
        if (!otherAtCurrentPosition && (world.getBlockState(currentPosition).isAir() || replaceOwnBlock)) {
            world.setBlockState(currentPosition, blockStateForType(note.type), 3);
        }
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
            saveChart(world.getServer(), chart);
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
        return cn.frkovo.rhythmcmaker.common.note.NoteKind.ofType(type).label();
    }
    private static void installHubMap(Path worldRoot) {
        Path marker = worldRoot.resolve(HUB_MAP_MARKER);
        if (Files.exists(marker)) return;
        Path regionDirectory = worldRoot.resolve("region");
        Path stagingDirectory = worldRoot.resolve(".rhythmc_maker_hub_map_staging");
        try {
            Files.createDirectories(regionDirectory);
            Files.createDirectories(stagingDirectory);
            for (String region : HUB_MAP_REGIONS) {
                String resourcePath = "data/" + MOD_ID + "/charter_map/region/" + region;
                try (InputStream input = RhythmcMaker.class.getClassLoader().getResourceAsStream(resourcePath)) {
                    if (input == null) throw new IOException("Missing embedded hub map resource: " + resourcePath);
                    Files.copy(input, stagingDirectory.resolve(region), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            for (String region : HUB_MAP_REGIONS) {
                Files.move(stagingDirectory.resolve(region), regionDirectory.resolve(region), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            Files.deleteIfExists(stagingDirectory);
            Files.createFile(marker);
            LOGGER.info("Installed Rhythmc maker hub map after server shutdown");
        } catch (IOException exception) {
            LOGGER.error("Failed to install Rhythmc maker hub map after server shutdown", exception);
        }
    }
    private static void installEditorMap(Path worldRoot) {
        Path editorRoot = worldRoot.resolve("dimensions").resolve(MOD_ID).resolve("charter");
        Path marker = editorRoot.resolve(EDITOR_MAP_MARKER);
        if (Files.exists(marker)) return;
        Path regionDirectory = editorRoot.resolve("region");
        Path stagingDirectory = editorRoot.resolve(".rhythmc_maker_editor_map_staging");
        try {
            Files.createDirectories(regionDirectory);
            Files.createDirectories(stagingDirectory);
            for (String region : EDITOR_MAP_REGIONS) {
                String resourcePath = "data/" + MOD_ID + "/editor_map/region/" + region;
                try (InputStream input = RhythmcMaker.class.getClassLoader().getResourceAsStream(resourcePath)) {
                    if (input == null) throw new IOException("Missing embedded editor map resource: " + resourcePath);
                    Files.copy(input, stagingDirectory.resolve(region), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            for (String region : EDITOR_MAP_REGIONS) {
                Files.move(stagingDirectory.resolve(region), regionDirectory.resolve(region), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            Files.deleteIfExists(stagingDirectory);
            Files.createFile(marker);
            LOGGER.info("Installed Rhythmc maker editor map at {}", editorRoot);
        } catch (IOException exception) {
            LOGGER.error("Failed to install Rhythmc maker editor map", exception);
        }
    }
    private static void restoreEditorTrackFoundation(ServerWorld world, int x, int length, int laneCount) {
        int top = 65 + editorTrackHeight(world);
        int laneHalfWidth = laneCount / 2;
        int leftWall = -laneHalfWidth - 1;
        int rightWall = laneHalfWidth + 1;
        int maximumHalfWidth = EditorTrackLayout.MAX_LANE_COUNT / 2 + 1;
        for (int dx = -maximumHalfWidth; dx <= maximumHalfWidth; dx++) for (int y = 64; y <= 66 + EditorTrackLayout.MAX_HEIGHT; y++) for (int z = -2; z <= 2; z++) {
            world.setBlockState(new BlockPos(x + dx, y, z), Blocks.AIR.getDefaultState(), 2);
        }
        for (int dx = leftWall; dx <= rightWall; dx++) for (int dz = -2; dz <= 2; dz++) {
            world.setBlockState(new BlockPos(x + dx, 65, dz), Blocks.WHITE_CONCRETE.getDefaultState(), 2);
        }
        world.setBlockState(new BlockPos(x, 65, 0), Blocks.VERDANT_FROGLIGHT.getDefaultState(), 2);
        for (int y = 66; y < top; y++) {
            for (int dx = leftWall; dx <= rightWall; dx++) world.setBlockState(new BlockPos(x + dx, y, 2), Blocks.WHITE_CONCRETE.getDefaultState(), 2);
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlockState(new BlockPos(x + leftWall, y, dz), Blocks.WHITE_CONCRETE.getDefaultState(), 2);
                world.setBlockState(new BlockPos(x + rightWall, y, dz), Blocks.WHITE_CONCRETE.getDefaultState(), 2);
            }
        }
        for (int dx = leftWall; dx <= rightWall; dx++) world.setBlockState(new BlockPos(x + dx, top, 2), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 2);
        for (int dz = -1; dz <= 1; dz++) {
            world.setBlockState(new BlockPos(x + leftWall, top, dz), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 2);
            world.setBlockState(new BlockPos(x + rightWall, top, dz), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 2);
        }
        for (int dx = -laneHalfWidth; dx <= laneHalfWidth; dx++) for (int dz = -1; dz <= 1; dz++) {
            world.setBlockState(new BlockPos(x + dx, top + 1, dz), Blocks.WHITE_STAINED_GLASS.getDefaultState(), 2);
        }
        for (int dx = leftWall; dx <= rightWall; dx++) {
            world.setBlockState(new BlockPos(x + dx, top + 1, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 2);
            world.setBlockState(new BlockPos(x + dx, 65, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 2);
        }
        for (int y = 66; y <= top; y++) {
            world.setBlockState(new BlockPos(x + leftWall, y, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 2);
            world.setBlockState(new BlockPos(x + rightWall, y, -2), Blocks.CYAN_CONCRETE.getDefaultState(), 2);
        }
    }
    private static void extendEditorArea(ServerWorld world, int x, int length) {
        extendEditorArea(world, x, length, 4, 3);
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
        chart.editorTrackBuiltLength = length;
        chart.editorTrackBuiltLaneCount = lanes;
        chart.editorTrackBuiltDivisionsPerBeat = divisions;
        chart.editorTrackBuiltHeight = EditorTrackLayout.of(chart).trackHeight();
        try { updateChart(server, chart); }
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
            int budget = 8;
            while (budget-- > 0 && task.cursor < task.totalBeats) {
                int targetZ = -3 - task.cursor;
                String template = task.cursor % task.divisions == 0 ? "start" : ((task.cursor - 1) % 2 == 0 ? "yellow" : "green");
                copyDecorationColumn(world, task.x, targetZ, DECORATION_TEMPLATES.get(template), task.laneCount);
                task.cursor++;
            }
            if (task.cursor >= task.totalBeats) {
                buildEditorTrackEndBarrier(world, task.x, task.totalBeats, task.laneCount);
                markEditorTrackBuilt(server, world.getRegistryKey(), task.totalBeats, task.laneCount, task.divisions);
                markPendingStartBeat(server, world);
                EDITOR_AREA_TASKS.remove(entry.getKey(), task);
                if (task.operationPlayerId != null) {
                    ServerPlayerEntity player = server.getPlayerManager().getPlayer(task.operationPlayerId);
                    if (player != null) player.sendMessage(Text.literal("制谱器轨道生成完成"), true);
                } else {
                    ChartManifest chart = CHART_CACHE_BY_WORLD.get(world.getRegistryKey());
                    if (chart != null) for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                        if (chart.id.equals(ACTIVE_CHARTS.get(player.getUuid()))) player.sendMessage(Text.literal("制谱器轨道生成完成"), true);
                    }
                }
            }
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
            int budget = EDITOR_TRACK_REBUILD_SLOTS_PER_TICK;
            if (!task.foundationReady) {
                restoreEditorTrackFoundation(world, task.x, task.newLength, task.laneCount);
                task.foundationReady = true;
            }
            while (budget-- > 0 && task.cursor < task.newLength) {
                int slot = task.cursor++;
                int z = -3 - slot;
                String template = slot % task.divisions == 0 ? "start" : ((slot - 1) % 2 == 0 ? "yellow" : "green");
                copyDecorationColumn(world, task.x, z, DECORATION_TEMPLATES.get(template), task.laneCount);
            }
            if (task.cursor < task.newLength) continue;
            while (budget-- > 0 && task.clearCursor < task.oldLength) {
                int slot = task.clearCursor++;
                if (slot < task.newLength) continue;
                int z = -3 - slot;
                for (int dx = -(EditorTrackLayout.MAX_LANE_COUNT / 2 + 1); dx <= EditorTrackLayout.MAX_LANE_COUNT / 2 + 1; dx++) {
                    for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
                        BlockPos pos = new BlockPos(task.x + dx, y, z);
                        if (!isNoteBlock(world.getBlockState(pos).getBlock())) world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2);
                    }
                }
            }
            if (task.clearCursor < task.oldLength) continue;
            if (!task.displaysScheduled) {
                buildEditorTrackEndBarrier(world, task.x, task.newLength, task.laneCount);
                ChartManifest chart = null;
                try { chart = cachedChart(server, ACTIVE_CHARTS.get(task.playerId)); } catch (IOException ignored) { }
                if (chart != null) {
                    CHART_CACHE_BY_WORLD.put(world.getRegistryKey(), chart);
                    markSelectedStartBeat(world, chart, chart.selectedStartBeat);
                    refreshNoteDisplays(world, chart, task.oldLength, task.previousLaneCount);
                }
                task.displaysScheduled = true;
                continue;
            }
            if (hasPendingEditorTrackDisplayWork(world.getRegistryKey())) {
                continue;
            }
            ServerPlayerEntity completedPlayer = server.getPlayerManager().getPlayer(task.playerId);
            markEditorTrackBuilt(server, world.getRegistryKey(), task.newLength, task.laneCount, task.divisions);
            if (completedPlayer != null) {
                EDITOR_TRACK_ADJUSTMENTS.remove(completedPlayer.getUuid());
                EDITOR_TRACK_ADJUSTMENT_NOTICES.remove(completedPlayer.getUuid());
                completedPlayer.sendMessage(Text.literal("制谱器轨道调整完成：" + task.laneCount + " × " + task.divisions), true);
            }
            iterator.remove();
        }
    }
    private static boolean hasPendingEditorTrackDisplayWork(RegistryKey<World> worldKey) {
        return EDITOR_NOTE_REFRESH_TASKS.containsKey(worldKey)
                || EDITOR_NOTE_DISPLAY_SWEEP_TASKS.containsKey(worldKey)
                || NOTE_DISPLAY_CHUNK_CLEANUP_TASKS.stream()
                .anyMatch(task -> task.worldKey().equals(worldKey) && task.releaseForcedChunk());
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

    private static final class SceneEditorAreaTask {
        private final int centerX;
        private final int laneCount;
        private final String chartId;
        private final int sceneIndex;
        private final UUID operationPlayerId;
        private final String operationSuccessMessage;
        private int clearCursor;
        private boolean structureBuilt;
        private SceneEditorAreaTask(int centerX, int laneCount, String chartId, int sceneIndex, UUID operationPlayerId, String operationSuccessMessage) {
            this.centerX = centerX;
            this.laneCount = laneCount;
            this.chartId = chartId;
            this.sceneIndex = sceneIndex;
            this.operationPlayerId = operationPlayerId;
            this.operationSuccessMessage = operationSuccessMessage;
        }
    }

    private static final class SceneCaptureTask {
        private final ServerWorld world;
        private final String chartId;
        private final int sceneIndex;
        private final int centerX;
        private final UUID playerId;
        private final boolean returnToEditor;
        private final Map<String, Integer> palette = new java.util.LinkedHashMap<>();
        private final ByteArrayOutputStream blockData = new ByteArrayOutputStream(1 << 20);
        private int cursor;

        private SceneCaptureTask(ServerWorld world, String chartId, int sceneIndex, int centerX, UUID playerId, boolean returnToEditor) {
            this.world = world;
            this.chartId = chartId;
            this.sceneIndex = sceneIndex;
            this.centerX = centerX;
            this.playerId = playerId;
            this.returnToEditor = returnToEditor;
        }

        private boolean process() throws IOException {
            int total = SCENE_SIZE * SCENE_SIZE * SCENE_SIZE;
            int budget = SCENE_CAPTURE_BLOCKS_PER_TICK;
            while (budget-- > 0 && cursor < total) {
                int localX = cursor % SCENE_SIZE;
                int localZ = (cursor / SCENE_SIZE) % SCENE_SIZE;
                int localY = cursor / (SCENE_SIZE * SCENE_SIZE);
                BlockState state = world.getBlockState(new BlockPos(centerX - SCENE_SIZE / 2 + localX, SCENE_EDIT_MIN_Y + localY, SCENE_EDIT_MIN_Z + localZ));
                String id = blockStateId(state);
                int paletteIndex = palette.computeIfAbsent(id, ignored -> palette.size());
                writeSchematicVarInt(blockData, paletteIndex);
                cursor++;
            }
            if (cursor < total) return false;
            SceneEditStorage.writeSchematic(world.getServer(), chartId, sceneIndex, palette, blockData.toByteArray());
            return true;
        }
    }
    private record NoteDisplayChunkCleanup(RegistryKey<World> worldKey, ChunkPos chunkPos, int retriesRemaining,
                                           boolean releaseForcedChunk) {}
    private static final class EditorNoteDisplaySweepTask {
        private final RegistryKey<World> worldKey;
        private final String chartId;
        private final int maximumChunkX;
        private final int minimumChunkZ;
        private final int maximumChunkZ;
        private int chunkX;
        private int chunkZ;
        private EditorNoteDisplaySweepTask(RegistryKey<World> worldKey, String chartId, int minimumChunkX, int maximumChunkX,
                                           int minimumChunkZ, int maximumChunkZ) {
            this.worldKey = worldKey;
            this.chartId = chartId;
            this.chunkX = minimumChunkX;
            this.maximumChunkX = maximumChunkX;
            this.minimumChunkZ = minimumChunkZ;
            this.maximumChunkZ = maximumChunkZ;
            this.chunkZ = minimumChunkZ;
        }
        private boolean hasNext() { return chunkX <= maximumChunkX; }
        private ChunkPos nextChunk() {
            ChunkPos result = new ChunkPos(chunkX, chunkZ);
            if (++chunkZ > maximumChunkZ) {
                chunkZ = minimumChunkZ;
                chunkX++;
            }
            return result;
        }
    }
    private static final class EditorTrackRebuildTask {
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
            this.totalWork = this.newLength + Math.max(0, this.oldLength - this.newLength);
        }
    }
    private static final class EditorAreaTask {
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
        String resource = "data/" + MOD_ID + "/structures/" + name + ".nbt";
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
        for (int dx = -maximumHalfWidth; dx <= maximumHalfWidth; dx++) {
            for (int y = 64; y <= 65 + EditorTrackLayout.MAX_HEIGHT; y++) {
                BlockPos target = new BlockPos(x + dx, y, targetZ);
                if (isNoteBlock(world.getBlockState(target).getBlock())) continue;
                int templateY = y <= 65 ? y : y == top ? 68 : Math.min(67, y);
                BlockState desired = y > top ? Blocks.AIR.getDefaultState()
                        : decorationState(template, dx, templateY, laneHalfWidth, leftWall, rightWall);
                if (!world.getBlockState(target).equals(desired)) world.setBlockState(target, desired, 2);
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
        private final int total;
        private int cursor;
        private long lastProgressTick = -1L;
        private TrackSnapUndoTask(ChartManifest chart, ServerWorld world, TrackSnapUndo undo, java.util.List<ChartManifest.Note> current) {
            this.chart = chart; this.world = world; this.undo = undo; this.current = current;
            this.total = Math.max(1, current.size() + undo.originalNotes.size());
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
