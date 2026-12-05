package cn.qingtianxiaoyu.rhythmcmaker.client;

import com.ibm.icu.text.Transliterator;

import java.util.Locale;

final class ItemSearchIndex {
    private final Transliterator transliterator = Transliterator.getInstance("Han-Latin; Latin-ASCII; Lower()");

    String pinyin(String text) {
        return normalize(transliterator.transliterate(text));
    }

    boolean matches(String id, String localizedName, String pinyin, String query) {
        String normalizedQuery = query.trim().toLowerCase(Locale.ROOT);
        String normalizedPinyinQuery = normalize(normalizedQuery);
        return id.toLowerCase(Locale.ROOT).contains(normalizedQuery)
                || localizedName.toLowerCase(Locale.ROOT).contains(normalizedQuery)
                || (!normalizedPinyinQuery.isEmpty() && pinyin.contains(normalizedPinyinQuery));
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
