package dev.kizuna.meridian.social.rules;

import java.util.List;
import java.util.OptionalInt;
import java.util.function.IntPredicate;

/** 问路的规矩：他说哪一处、说成哪个方位和远近、手往哪边指。纯算，不碰世界。 */
public final class WayRules {
    /** 比这近的就是脚下这一处，不当成要指的路。 */
    public static final double HERE = 40;
    /** 一场搭话里他至多指这么多处，再问就说不上了。 */
    public static final int TOLD = 3;
    private static final double NEAR = 200;
    private static final double MIDDLE = 900;
    private static final double SECTOR = 45;

    private WayRules() { }

    /** 八个方位；东是 x 增大，南是 z 增大。 */
    public enum Bearing {
        EAST, SOUTH_EAST, SOUTH, SOUTH_WEST, WEST, NORTH_WEST, NORTH, NORTH_EAST;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** 远近只分三档，话里不出格数；顺着路去的另算一档，只说沿路走，不说远近。 */
    public enum Reach {
        NEAR, MIDDLE, FAR, ROAD;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** 他面朝玩家不转身，手往哪边指；身后的归到左右两边。 */
    public enum Side {
        FRONT, FRONT_LEFT, FRONT_RIGHT, LEFT, RIGHT;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static Bearing bearing(double dx, double dz) {
        double degrees = Math.toDegrees(Math.atan2(dz, dx));
        return Bearing.values()[Math.floorMod((int) Math.round(degrees / SECTOR), Bearing.values().length)];
    }

    public static Reach reach(double distance) {
        return distance < NEAR ? Reach.NEAR : distance < MIDDLE ? Reach.MIDDLE : Reach.FAR;
    }

    /** 顺着路去的那一处他说不出远近，只说沿路走。 */
    public static Reach reach(double distance, boolean byRoad) {
        return byRoad ? Reach.ROAD : reach(distance);
    }

    /**
     * 一段路的两头，拿来定「往哪头走」。
     *
     * @param points 沿路的点，每点两个数 x、z，从起头往尽头排
     * @return 两个点：起头那边的、尽头那边的
     */
    public static int[][] heads(List<int[]> points) {
        return new int[][] {points.getFirst().clone(), points.getLast().clone()};
    }

    /**
     * @param facing 他身子的朝向，原版的偏航角（0 朝南，90 朝西）
     */
    public static Side side(float facing, double dx, double dz) {
        double toward = Math.toDegrees(Math.atan2(dz, dx)) - 90;
        double turn = toward - facing;
        turn -= 360 * Math.floor((turn + 180) / 360);
        double off = Math.abs(turn);
        if (off <= SECTOR / 2) {
            return Side.FRONT;
        }
        // 偏航角增大是往右转。
        if (off <= SECTOR * 1.5) {
            return turn > 0 ? Side.FRONT_RIGHT : Side.FRONT_LEFT;
        }
        return turn > 0 ? Side.RIGHT : Side.LEFT;
    }

    /**
     * 这回指哪一处：还没说过的、不在脚下的里头最近的一处。
     *
     * @param distances 各处离他多远
     * @param told      第几处这场搭话里已经说过
     * @return 第几处；都说过了、说够了、没有可说的为空
     */
    public static OptionalInt next(List<Double> distances, IntPredicate told) {
        int best = -1;
        int already = 0;
        for (int index = 0; index < distances.size(); index++) {
            if (told.test(index)) {
                already++;
            } else if (distances.get(index) > HERE && (best < 0 || distances.get(index) < distances.get(best))) {
                best = index;
            }
        }
        return best < 0 || already >= TOLD ? OptionalInt.empty() : OptionalInt.of(best);
    }
}
