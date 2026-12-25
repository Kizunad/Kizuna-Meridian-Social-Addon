package dev.kizuna.meridian.social.rules;

/** 他开口说的是哪一类话。每类备几句轮着说；招呼按态度分档，别的不分。 */
public enum Fact {
    /** 开窗时的招呼，按态度五档各备。 */
    GREET("greet", 2, true),
    /** 招呼之外：看见你手里亮着兵器。 */
    ARMED("armed", 2, false),
    /** 你打过他，他不理你。 */
    GRUDGE("grudge", 2, false),
    /** 他正忙着（在逃、在打、在睡），顾不上。 */
    BUSY("busy", 2, false),
    FAREWELL("farewell", 3, false),
    WAY_KNOWN("way.known", 3, false),
    WAY_UNKNOWN("way.unknown", 2, false),
    WAY_REFUSED("way.refused", 1, false),
    TRADE_OPEN("trade.open", 2, false),
    TRADE_EMPTY("trade.empty", 2, false),
    TRADE_BROKE("trade.broke", 1, false),
    TRADE_DONE("trade.done", 2, false);

    /** 语言键里的一段。 */
    public final String key;
    /** 每档备几句。 */
    public final int variants;
    /** 按态度分档。 */
    public final boolean graded;

    Fact(String key, int variants, boolean graded) {
        this.key = key;
        this.variants = variants;
        this.graded = graded;
    }

    /**
     * 这一句的语言键：{@code <前缀>.<类>[.<态度>].<第几句>}，句号从 1 起。
     * pick 是任意非负数，按句数取余。
     */
    public String line(String prefix, Attitude attitude, int pick) {
        String grade = graded ? "." + attitude.key : "";
        return prefix + "." + key + grade + "." + (Math.floorMod(pick, variants) + 1);
    }
}
