package cn.qingtianxiaoyu.rhythmcmaker.client;

public final class ItemSearchIndexRegression {
    private ItemSearchIndexRegression() {}

    public static void main(String[] args) {
        ItemSearchIndex index = new ItemSearchIndex();
        String name = "钻石";
        String pinyin = index.pinyin(name);
        check(index.matches("minecraft:diamond", name, pinyin, "minecraft:dia"), "English item ID search");
        check(index.matches("minecraft:diamond", name, pinyin, "钻石"), "Chinese item name search");
        check(index.matches("minecraft:diamond", name, pinyin, "zuanshi"), "unspaced pinyin search");
        check(index.matches("minecraft:diamond", name, pinyin, "zuan shi"), "spaced pinyin search");
        System.out.println("itemSearchRegression: PASS");
    }

    private static void check(boolean condition, String scenario) {
        if (!condition) throw new AssertionError(scenario);
    }
}
