package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.TextCompound;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.HoldGroupModel;
import cn.qingtianxiaoyu.rhythmcmaker.common.note.NoteEditorDraft;
import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Lossless Maker authoring format. Never read a runtime RMCC into this codec. */
public final class MakerRmcd {
    private static final String FORMAT = "rhythmc-maker-rmcd";
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
    private MakerRmcd() {}

    private record Document(String format, int formatVersion, ChartManifest chart, JsonObject fractions,
                            int tracks, int notes, int effects, int speedEvents) {}

    private static void validateCompounds(ChartManifest chart)throws IOException{
        if(chart.effectEditorLayout==null||chart.effectEditorLayout.groups==null)return;
        try{
            for(var group:chart.effectEditorLayout.groups){
                if(group!=null&&TextCompound.is(group.draft()))
                    TextCompound.validate(group.draft(),0);
            }
        }catch(RuntimeException invalid){throw new IOException("RMCD 文本复合片段无效",invalid);}
    }

    public static String encode(ChartManifest chart, boolean portable) throws IOException {
        if (chart == null || chart.notes == null || chart.effects == null || chart.tracks == null || chart.speedEvents == null)
            throw new IOException("不能保存不完整的工程");
        validateCompounds(chart);
        // Copy only the metadata. All collections are read from the same frozen snapshot.
        var data = ChartStorage.metadataOnly(chart);
        data.tracks = chart.tracks;
        data.notes = HoldGroupModel.getInstance().runtimeNotes(chart);
        data.effects = chart.effects;
        data.speedEvents = chart.speedEvents;
        if (portable) clearWorldState(data);
        var fractions = JsonParser.parseString(NoteEditorDraft.serialize(data)).getAsJsonObject();
        return JSON.toJson(new Document(FORMAT, 1, data, fractions, data.tracks.size(), data.notes.size(),
                data.effects.size(), data.speedEvents.size()));
    }

    static void clearWorldState(ChartManifest data) {
        data.dimensionId = null;
        data.editorTrackStyleStamp = null;
        data.editorTrackBuiltLength = data.editorTrackBuiltLaneCount = data.editorTrackBuiltDivisionsPerBeat = 0;
        data.editorTrackBuiltHeight = data.noteDisplayCleanupTrackLength = data.noteDisplayCleanupLaneCount = 0;
        data.noteDisplayRevision = 0;
        data.playbackStageInitialized = data.sceneImportIncomplete = false;
        data.lastEdited = "";
    }

    static ChartManifest read(Path path, String expected) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("缺少 chart.rmcd");
        String source = Files.readString(path);
        if (!hash(source).equals(expected)) throw new IOException("RMCD 工程校验失败");
        try {
            var d = JSON.fromJson(source, Document.class);
            var chart = d.chart();
            if (!FORMAT.equals(d.format()) || d.formatVersion() != 1 || chart == null
                    || chart.tracks.size() != d.tracks() || chart.notes.size() != d.notes()
                    || chart.effects.size() != d.effects() || chart.speedEvents.size() != d.speedEvents()
                    || !Double.isFinite(chart.bpm) || chart.bpm <= 0)
                throw new IOException("RMCD 版本不支持或工程不完整");
            validateCompounds(chart);
            chart.notes = new ArrayList<>(chart.notes);
            NoteEditorDraft.apply(d.fractions().toString(), chart);
            HoldGroupModel.getInstance().initializeRoles(chart);
            return chart;
        } catch (RuntimeException bad) {
            throw new IOException("无法读取 Maker RMCD 工程", bad);
        }
    }

    static String fileHash(Path path) throws IOException {
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            var digest = MessageDigest.getInstance("SHA-256");
            var stream = new DigestInputStream(input, digest);
            stream.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    public static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
