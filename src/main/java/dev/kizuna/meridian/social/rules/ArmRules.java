package dev.kizuna.meridian.social.rules;

/** 玩家自己那两下（抬手打招呼、抱拳告辞）做多快、用哪一版。纯算，不碰世界。 */
public final class ArmRules {
    /** 再乏再伤也不慢过这个数。 */
    public static final float SLOWEST = 0.6F;
    /** 动画只许放慢不许加快，练得再壮也是常速。 */
    public static final float FASTEST = 1F;

    private ArmRules() { }

    /** 两臂此刻的力气比平常，各是多少；1 是完好。读不到身体的按完好算。 */
    public record Arms(double left, double right) {
        public static final Arms SOUND = new Arms(1, 1);

        public Arms {
            left = Double.isNaN(left) ? 1 : left;
            right = Double.isNaN(right) ? 1 : right;
        }
    }

    /** 抬手、抱拳的快慢：两臂力气的平均，训练、疲劳、伤势都已算在里头。 */
    public static float rate(Arms arms) {
        double ratio = (arms.left() + arms.right()) / 2;
        return (float) Math.max(SLOWEST, Math.min(FASTEST, ratio));
    }

    /** 右臂伤了、乏了而左臂还好些：换左手做。 */
    public static boolean leftLeads(Arms arms) {
        return arms.right() < GestureRules.WEAK && arms.left() > arms.right();
    }

    /** 抬手打招呼的四版。 */
    public enum Hail { PLAIN, OFF, HELD, HELD_OFF }

    /**
     * @param leftLeads 换左手做
     * @param mainHeld  右手（主手）拿着东西
     * @param offHeld   左手（副手）拿着东西
     */
    public static Hail hail(boolean leftLeads, boolean mainHeld, boolean offHeld) {
        if (leftLeads) {
            return offHeld ? Hail.HELD_OFF : Hail.OFF;
        }
        return mainHeld ? Hail.HELD : Hail.PLAIN;
    }

    /** 抱拳告辞的四版：两手都空着才真抱拳，一只手拿着东西就只把空着的那只搭上去。 */
    public enum Part { PLAIN, OFF, HELD, HELD_OFF }

    public static Part part(boolean leftLeads, boolean mainHeld, boolean offHeld) {
        if (mainHeld) {
            return Part.HELD;
        }
        if (offHeld) {
            return Part.HELD_OFF;
        }
        return leftLeads ? Part.OFF : Part.PLAIN;
    }
}
