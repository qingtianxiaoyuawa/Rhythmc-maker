package cn.qingtianxiaoyu.rhythmcmaker.client;

import cn.qingtianxiaoyu.rhythmcmaker.chart.*;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.ChartTrackRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.editing.NoteEditRules;
import cn.qingtianxiaoyu.rhythmcmaker.chart.playback.PlaybackCoordinates;
import java.util.*;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.EmptyBlockRenderView;

/** A view of the score, not a second set of notes placed into the editor world. */
public final class EditorNotePreview {
    private static final Block[] BLOCKS = {Blocks.TNT, Blocks.OBSERVER, Blocks.DIAMOND_BLOCK, Blocks.REDSTONE_BLOCK};
    // Chunk mesh workers may read this concurrently. Publish immutable snapshots only.
    private static volatile Map<BlockPos, Block> mask = Map.of();
    private static Set<ChunkSectionPos> sections = Set.of();
    private static Set<String> displayIds = Set.of();
    private static ChartManifest chart;
    private static ChartManifest.Track draft;
    private static long revision;
    private static int active, divisions;
    private static List<ChartManifest.Track> profiles;
    private record SpeedKey(double start, double end, double from, double to, int easing) {
        SpeedKey(ChartManifest.NumEvent e) { this(e.startBeat, e.endBeat, e.startValue, e.endValue, e.easingType); }
    }
    private static List<SpeedKey> indexedSpeed = List.of();
    private static PlaybackScore score;
    private static final Map<Integer, Lane> lanes = new HashMap<>();
    private record Entry(ChartManifest.Note note, double distance) {}
    private static final class Lane {
        final ArrayList<Entry> entries = new ArrayList<>();
        double maxDepth;
        int first(double distance) {
            int lo = 0, hi = entries.size();
            while (lo < hi) { int m = (lo + hi) >>> 1; if (entries.get(m).distance < distance) lo = m + 1; else hi = m; }
            return lo;
        }
    }

    static void register() {
        ModelLoadingPlugin.register(ctx -> ctx.modifyBlockModelAfterBake().register(ModelModifier.WRAP_LAST_PHASE, (model, baked) -> {
            if (!Arrays.asList(BLOCKS).contains(baked.state().getBlock())) return model;
            return new WrapperBlockStateModel(model) {
                private boolean masked(BlockRenderView view, BlockPos pos, BlockState state) {
                    return view != EmptyBlockRenderView.INSTANCE && mask.get(pos) == state.getBlock();
                }
                @Override public void emitQuads(QuadEmitter out, BlockRenderView view, BlockPos pos, BlockState state, Random rng, Predicate<Direction> cull) {
                    if (!masked(view, pos, state)) super.emitQuads(out, view, pos, state, rng, cull);
                }
                @Override public Object createGeometryKey(BlockRenderView view, BlockPos pos, BlockState state, Random rng) {
                    return masked(view, pos, state) ? this : super.createGeometryKey(view, pos, state, rng);
                }
            };
        }));
        WorldRenderEvents.AFTER_ENTITIES.register(EditorNotePreview::render);
    }

    public static boolean replaces(DisplayEntity entity) {
        if (chart == null || !(entity instanceof DisplayEntity.BlockDisplayEntity)) return false;
        String id = NoteTargetResolver.resolveNoteId(entity, chart.id);
        return id != null && displayIds.contains(id);
    }

    private static void setMask(Map<BlockPos, Block> next, Set<String> ids) {
        displayIds = Set.copyOf(ids);
        if (mask.equals(next)) return;
        var dirty = new HashSet<>(sections);
        var newSections = new HashSet<ChunkSectionPos>();
        for (var pos : next.keySet()) newSections.add(ChunkSectionPos.from(pos));
        mask = Map.copyOf(next); sections = newSections; dirty.addAll(sections);
        var client = MinecraftClient.getInstance();
        if (client.world != null) for (var section : dirty)
            client.worldRenderer.scheduleChunkRender(section.getSectionX(), section.getSectionY(), section.getSectionZ());
    }

    static void clear() {
        setMask(Map.of(), Set.of());
        indexedSpeed = List.of(); chart = null; draft = null; profiles = null; score = null; lanes.clear();
    }

    private static void render(WorldRenderContext context) {
        var client = MinecraftClient.getInstance();
        if (!RhythmcMakerClient.isTimelineEditor(client.currentScreen) || !RhythmcMakerClient.isEffectEditorPreviewPrepared()) {
            if (chart != null) clear();
            return;
        }
        var current = ClientChartAccess.activeChart();
        var editor = client.currentScreen instanceof TrackEditorScreen track ? track : null;
        var edited = editor == null ? null : editor.previewTrack();
        if (current == null || current.notes == null || editor != null && edited == null) { clear(); return; }
        int physical = TrackEditorClient.state != null && current.id.equals(TrackEditorClient.state.chart())
                ? TrackEditorClient.state.active() : ChartTrackRules.active(current);
        long version = editor == null ? 0 : editor.previewRevision();
        var savedProfiles = TrackEditorClient.state != null && current.id.equals(TrackEditorClient.state.chart()) && !TrackEditorClient.tracks.isEmpty()
                ? TrackEditorClient.tracks : current.tracks;
        boolean worldChanged = current != chart || active != physical || divisions != current.divisionsPerBeat;
        if (worldChanged || edited != draft || revision != version || profiles != savedProfiles) {
            var speed = edited == null ? List.<SpeedKey>of() : edited.speedEvents.stream().filter(Objects::nonNull).map(SpeedKey::new).toList();
            boolean reindex = worldChanged || draft != edited || profiles != savedProfiles || !indexedSpeed.equals(speed);
            indexedSpeed = speed;
            chart = current; active = physical; divisions = chart.divisionsPerBeat; draft = edited; revision = version; profiles = savedProfiles;
            score = new PlaybackScore(chart, ClientChartAccess.config().playerSpeed, edited == null ? profiles : List.of(edited));
            if (reindex) indexNotes(worldChanged);
        }
        double beat = RhythmcMakerClient.editorPreviewFrameBeat(), seconds = score.secondsAt(beat);
        var camera = client.gameRenderer.getCamera().getCameraPos();
        double centerZ = PlaybackCoordinates.editorWorldZAtBeat(chart, beat);
        double radius = client.options.getViewDistance().getValue() * 16.0 + camera.distanceTo(new net.minecraft.util.math.Vec3d(.5, 66, centerZ));
        var matrices = context.matrices();
        for (var part : lanes.entrySet()) {
            int id = part.getKey(); Lane lane = part.getValue();
            var pose = score.track(id).poseAt(beat); double here = score.position(id, beat);
            double range = radius + Math.abs(pose.x()) + Math.abs(pose.y()) + Math.abs(pose.z()) + Math.abs(pose.scaleZ()) * lane.maxDepth;
            for (int i = lane.first(here - range); i < lane.entries.size(); i++) {
                var entry = lane.entries.get(i); var note = entry.note();
                if (entry.distance > here + range) break;
                double travel = entry.distance - here;
                if (!score.visible(note, seconds, travel, Double.POSITIVE_INFINITY)) continue;
                var entrance = score.entrance(note, beat); if (entrance.hidden()) continue;
                var visual = NotePlaybackPose.sample(note, pose, entrance, travel);
                var o = visual.offset(); var scale = visual.scale();
                matrices.push();
                try {
                    matrices.translate(.5 + o.x - camera.x, (note.type == 2 ? 65.5 : 66.5) + o.y - camera.y, centerZ - o.z - camera.z);
                    matrices.multiply(visual.rotation()); matrices.scale(scale.x, scale.y, scale.z); matrices.translate(-.5, -.5, -.5);
                    client.getBlockRenderManager().renderBlockAsEntity(BLOCKS[note.type].getDefaultState(), matrices, context.consumers(),
                            LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
                } finally { matrices.pop(); }
            }
        }
    }

    private static void indexNotes(boolean worldChanged) {
        lanes.clear();
        var blocks = new HashMap<BlockPos, Block>(); var ids = new HashSet<String>();
        for (var n : chart.notes) {
            if (n == null || n.type < 0 || n.type >= BLOCKS.length || draft != null && n.trackId != draft.id) continue;
            if (worldChanged && n.trackId == active) {
                if (n.id != null) ids.add(n.id);
                if (!NoteEditRules.usesDisplayEntity(n)) blocks.put(BlockPos.ofFloored(n.x, n.y, n.z), BLOCKS[n.type]);
            }
            Lane lane = lanes.computeIfAbsent(n.trackId, ignored -> new Lane());
            lane.entries.add(new Entry(n, score.position(n.trackId, n.beat)));
            if (n.sourceZ != null) lane.maxDepth = Math.max(lane.maxDepth, Math.abs(n.sourceZ));
        }
        for (var lane : lanes.values()) lane.entries.sort(Comparator.comparingDouble(Entry::distance));
        if (worldChanged) setMask(blocks, ids);
    }
}
