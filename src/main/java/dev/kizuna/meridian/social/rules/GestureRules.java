package dev.kizuna.meridian.social.rules;

import java.util.Map;
import java.util.Set;

/**
 * 搭话时他手上做什么：招呼、告辞、不理人各是哪一段，做多久，哪只手做。纯算，不碰世界。
 * 名字是 PA-Mobs 一次性手势的名字（播 {@code gesture_<名>}），都在公共的交谈动作池里。
 */
public final class GestureRules {
    public static final String GREET_NOD = "social_greet_nod";
    public static final String GREET_PALM = "social_greet_palm";
    public static final String GREET_WARY = "social_greet_wary";
    public static final String FLINCH = "social_flinch";
    public static final String FAREWELL_BOW = "social_farewell_bow";
    public static final String FAREWELL_WAVE = "social_farewell_wave";
    public static final String REBUFF = "social_rebuff";
    /** 指路的手势族，后接 {@link WayRules.Side} 的键。 */
    public static final String POINT = "social_point_";
    /** 换另一只手做的版本接在名字后面。 */
    public static final String OFF = "_off";
    /** 那只手的力气不到平常的这么多，就换另一只手做。 */
    public static final double WEAK = 0.5;
    /** 手势做完以后再留这么多刻才放他迈步，免得手还没落下人就走了。 */
    public static final int SETTLE = 6;
    /** 没登记刻数的手势按这么长算。 */
    private static final int USUAL = 30;
    /** 每段多少刻（动画交付时写明的）。 */
    private static final Map<String, Integer> TICKS = Map.ofEntries(
            Map.entry(GREET_NOD, 24), Map.entry(GREET_PALM, 28), Map.entry(GREET_WARY, 28), Map.entry(FLINCH, 24),
            Map.entry(FAREWELL_BOW, 28), Map.entry(FAREWELL_WAVE, 30), Map.entry(REBUFF, 24),
            Map.entry(POINT + "front", 32), Map.entry(POINT + "front_left", 32), Map.entry(POINT + "front_right", 32),
            Map.entry(POINT + "left", 32), Map.entry(POINT + "right", 32));
    /** 平常用左手做的。 */
    private static final Set<String> LEFT_HANDED = Set.of(POINT + "front_left", POINT + "left");
    /** 两手都用、或者不抬手的：没有换手的版本。 */
    private static final Set<String> BOTH_HANDS = Set.of(GREET_WARY, FLINCH, FAREWELL_BOW);

    private GestureRules() { }

    /**
     * 被搭话时的招呼。
     *
     * @param flinch 他胆小、对方手里亮着兵器
     * @param pick   任意数；亲近平常的两段招呼按它轮着来
     */
    public static String greet(Attitude attitude, boolean flinch, int pick) {
        if (flinch) {
            return FLINCH;
        }
        if (attitude == Attitude.WARY || attitude == Attitude.REFUSE) {
            return GREET_WARY;
        }
        return Math.floorMod(pick, 2) == 0 ? GREET_NOD : GREET_PALM;
    }

    /** 告辞。提防着的人不欠身，只摆摆手。 */
    public static String farewell(Attitude attitude, int pick) {
        if (attitude == Attitude.WARY || attitude == Attitude.REFUSE) {
            return FAREWELL_WAVE;
        }
        return Math.floorMod(pick, 2) == 0 ? FAREWELL_BOW : FAREWELL_WAVE;
    }

    /** 这段手势多少刻。 */
    public static int ticks(String gesture) {
        String plain = gesture.endsWith(OFF) ? gesture.substring(0, gesture.length() - OFF.length()) : gesture;
        return TICKS.getOrDefault(plain, USUAL);
    }

    /**
     * 这段手势此刻该用哪一版：平常做它的那只手伤了、乏了，另一只手还好些，就换手做。
     *
     * @param left  左臂此刻的力气比平常，1 是完好
     * @param right 右臂的
     */
    public static String handed(String gesture, double left, double right) {
        if (BOTH_HANDS.contains(gesture) || !TICKS.containsKey(gesture)) {
            return gesture;
        }
        boolean usesLeft = LEFT_HANDED.contains(gesture);
        double usual = usesLeft ? left : right;
        double other = usesLeft ? right : left;
        return usual < WEAK && other > usual ? gesture + OFF : gesture;
    }
}
