package dev.kizuna.meridian.social.rules;

import java.util.Optional;

/** 一场搭话什么时候自己收场。 */
public final class TalkRules {
    /** 两人离开这么远就不谈了。 */
    public static final double APART = 4;
    /** 这么多刻没人点就放他走（60 秒），不把人扣在原地。 */
    public static final int IDLE_TICKS = 1200;
    /** 他转过身来以后隔这么多刻再起手势：身子转得比手势慢，早了手势会朝着原来的方向做。 */
    public static final int GESTURE_DELAY = 24;
    /** 说完告辞的话等他把手势做完才放他迈步；最多等这么多刻，到了不管做没做完都放人。 */
    public static final int PARTING_TICKS = 80;

    /** 盯着一个能搭话的人看这么多刻，他会朝你点一下头，准星旁出图标。 */
    public static final int NOTICE_TICKS = 20;
    /** 同一个人对同一名玩家，隔这么多刻才再点一次头（30 秒），免得来回扫一眼就点个不停。 */
    public static final int NOD_GAP = 600;

    private TalkRules() { }

    /** 收场的缘由。 */
    public enum End {
        /** 玩家说了告辞，或关了窗。 */
        LEFT,
        /** 走开了。 */
        APART,
        /** 太久没人点。 */
        IDLE,
        /** 哪一方挨了打，或他有了对手。 */
        TROUBLE,
        /** 转去做别的事（原版的交易界面这类自己会留人的）：不说告辞，当场放开交过去。 */
        HANDED,
        /** 人没了：他被移除、玩家下线或死了、换了维度。 */
        GONE;

        /** 收场时他还来得及说一句、做个告辞的动作。 */
        public boolean parting() {
            return this == LEFT || this == APART || this == IDLE;
        }
    }

    /**
     * 这一刻该不该收场。先看人还在不在，再看有没有麻烦，最后才是走远和超时。
     *
     * @param present  两人都还在同一个世界里活着
     * @param trouble  哪一方刚挨打，或他有了对手
     * @param distance 两人相距几格
     * @param idle     上一次点按钮到现在多少刻
     */
    public static Optional<End> ending(boolean present, boolean trouble, double distance, long idle) {
        if (!present) {
            return Optional.of(End.GONE);
        }
        if (trouble) {
            return Optional.of(End.TROUBLE);
        }
        if (distance > APART) {
            return Optional.of(End.APART);
        }
        if (idle >= IDLE_TICKS) {
            return Optional.of(End.IDLE);
        }
        return Optional.empty();
    }
}
