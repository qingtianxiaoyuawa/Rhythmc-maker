package cn.qingtianxiaoyu.rhythmcmaker.chart.playback;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.text.Text;

/** Only immutable ownership tokens cross the integrated server / renderer boundary. */
public final class CaptionFrames {
    private CaptionFrames() {}

    private static final String PREFIX = "rhythmc:caption/";
    private static final AtomicLong next = new AtomicLong();
    private record Binding(String stageId, String token) {}
    private static final ConcurrentHashMap<Integer, Binding> live = new ConcurrentHashMap<>();

    public static String begin(int entityId, String stageId) {
        String token = PREFIX + entityId + "/" + next.incrementAndGet();
        live.put(entityId, new Binding(stageId, token));
        return token;
    }

    public static void end(int entityId) { live.remove(entityId); }
    public static void clear() { live.clear(); }
    public static String stageId(int entityId) {
        Binding binding = live.get(entityId);
        return binding == null ? null : binding.stageId;
    }

    // Insertion is inert on a display entity. Keeping it on the text root means it
    // reaches the client's cached glyphs atomically, including for identical strings.
    public static Text stamp(Text text, String token) {
        return text.copy().styled(style -> style.withInsertion(token));
    }

    public static boolean current(int entityId, Text cachedText) {
        String token = cachedText.getStyle().getInsertion();
        if (token == null || !token.startsWith(PREFIX)) return true;
        Binding binding = live.get(entityId);
        return binding != null && token.equals(binding.token);
    }

    // The rendering pass only receives a snapshot, without its source entity.
    public static boolean current(Text snapshot) {
        String token = snapshot.getStyle().getInsertion();
        if (token == null || !token.startsWith(PREFIX)) return true;
        int end = token.indexOf('/', PREFIX.length());
        if (end <= PREFIX.length() || end - PREFIX.length() > 11) return false;
        try {
            int entityId = Integer.parseInt(token, PREFIX.length(), end, 10);
            Binding binding = live.get(entityId);
            return binding != null && token.equals(binding.token);
        } catch (NumberFormatException malformed) {
            return false;
        }
    }
}
