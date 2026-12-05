package cn.qingtianxiaoyu.rhythmcmaker.common.importing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ImportedSceneSelection {
    public record Candidate(String stableId, String displayName) {
    }

    public record Selection(int initialIndex, List<Integer> effectIndexes, String matchedReference) {
        public boolean generatedDefault() {
            return initialIndex < 0;
        }
    }

    private ImportedSceneSelection() {}

    public static Selection select(String initialReference, List<Candidate> candidates) {
        List<Candidate> values = candidates == null ? List.of() : List.copyOf(candidates);
        int initialIndex = -1;
        String reference = initialReference == null ? "" : initialReference.trim();
        if (!reference.isBlank()) {
            List<Integer> matches = new ArrayList<>();
            String normalized = normalizeReference(reference);
            for (int index = 0; index < values.size(); index++) {
                Candidate candidate = values.get(index);
                if (candidate == null) continue;
                if (stableIdMatches(normalized, candidate.stableId())
                        || displayNameMatches(reference, candidate.displayName())) {
                    matches.add(index);
                }
            }
            if (matches.size() > 1) {
                throw new IllegalArgumentException("初始场景引用匹配到多个场景：" + reference);
            }
            if (!matches.isEmpty()) initialIndex = matches.getFirst();
        }
        List<Integer> effects = new ArrayList<>();
        for (int index = 0; index < values.size(); index++) {
            if (index != initialIndex) effects.add(index);
        }
        return new Selection(initialIndex, List.copyOf(effects), initialIndex < 0 ? "" : reference);
    }

    static String normalizeReference(String reference) {
        String value = reference.trim().replace('\\', '/');
        if (value.startsWith("rhythmc:arena.")) value = value.substring("rhythmc:arena.".length());
        int slash = value.lastIndexOf('/');
        if (slash >= 0) value = value.substring(slash + 1);
        if (value.toLowerCase(Locale.ROOT).endsWith(".rma")) value = value.substring(0, value.length() - 4);
        return value;
    }

    private static boolean stableIdMatches(String normalizedReference, String stableId) {
        if (stableId == null || stableId.isBlank()) return false;
        return normalizeReference(stableId).equals(normalizedReference);
    }

    private static boolean displayNameMatches(String reference, String displayName) {
        return displayName != null && !displayName.isBlank() && displayName.equals(reference);
    }
}
