package dev.kizuna.meridian.social.rules;

/** 态度怎么定：声望来源给一个底，再看他的性格和你此刻的样子。 */
public final class AttitudeRules {
    /** 打过他以后，这么多游戏刻内他不理你（一个游戏日）。 */
    public static final long GRUDGE_TICKS = 24_000;

    private AttitudeRules() { }

    /**
     * @param base   声望来源给的档；没有来源时是「平常」
     * @param temper 他的性格
     * @param armed  你手里亮着兵器
     */
    public static Attitude settle(Attitude base, Temper temper, boolean armed) {
        return armed && temper == Temper.TIMID ? base.cooler() : base;
    }

    /** 打过他的那一刻记在 struckAt（没打过为负），now 时他还记不记仇。 */
    public static boolean grudging(long struckAt, long now) {
        return struckAt >= 0 && now - struckAt < GRUDGE_TICKS;
    }
}
