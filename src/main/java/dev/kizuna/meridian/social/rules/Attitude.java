package dev.kizuna.meridian.social.rules;

/** 他肯不肯理你，从亲到疏五档。玩家只看得到一个词和他说话的口气，看不到数。 */
public enum Attitude {
    KINDRED("kindred"), WARM("warm"), PLAIN("plain"), WARY("wary"), REFUSE("refuse");

    /** 语言键、数据文件里用的名字。 */
    public final String key;

    Attitude(String key) {
        this.key = key;
    }

    /** 疏一档；已经不理人的还是不理人。 */
    public Attitude cooler() {
        return this == REFUSE ? REFUSE : values()[ordinal() + 1];
    }

    /** 还肯做事（问路、买卖）；不肯的只打个招呼。 */
    public boolean obliging() {
        return this != REFUSE;
    }
}
