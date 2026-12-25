package dev.kizuna.meridian.social.rules;

import static org.junit.Assert.assertEquals;

import dev.kizuna.meridian.social.rules.WayRules.Bearing;
import dev.kizuna.meridian.social.rules.WayRules.Reach;
import dev.kizuna.meridian.social.rules.WayRules.Side;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.Test;

public class WayRulesTest {
    @Test
    public void bearingFollowsTheMapWithEastAsXAndSouthAsZ() {
        assertEquals(Bearing.EAST, WayRules.bearing(100, 0));
        assertEquals(Bearing.SOUTH, WayRules.bearing(0, 100));
        assertEquals(Bearing.WEST, WayRules.bearing(-100, 0));
        assertEquals(Bearing.NORTH, WayRules.bearing(0, -100));
        assertEquals(Bearing.NORTH_EAST, WayRules.bearing(70, -80));
        assertEquals(Bearing.SOUTH_WEST, WayRules.bearing(-70, 80));
        // 偏得不多的归正方位。
        assertEquals(Bearing.EAST, WayRules.bearing(100, 30));
        assertEquals(Bearing.WEST, WayRules.bearing(-100, -30));
    }

    @Test
    public void aPlaceDownTheRoadHasNoDistanceGrade() {
        assertEquals(Reach.ROAD, WayRules.reach(60, true));
        assertEquals(Reach.ROAD, WayRules.reach(5000, true));
        assertEquals(Reach.NEAR, WayRules.reach(60, false));
        assertEquals(Reach.FAR, WayRules.reach(5000, false));
    }

    @Test
    public void headsAreTheTwoEndsOfTheStretchInRoadOrder() {
        List<int[]> points = List.of(new int[] {10, 4}, new int[] {12, 4}, new int[] {14, 6});
        int[][] heads = WayRules.heads(points);
        assertEquals(10, heads[0][0]);
        assertEquals(4, heads[0][1]);
        assertEquals(14, heads[1][0]);
        assertEquals(6, heads[1][1]);
        // 只有一个点的路两头是同一处。
        int[][] single = WayRules.heads(List.of(new int[] {3, 7}));
        assertEquals(3, single[1][0]);
        assertEquals(7, single[0][1]);
    }

    @Test
    public void reachHasThreeGrades() {
        assertEquals(Reach.NEAR, WayRules.reach(60));
        assertEquals(Reach.MIDDLE, WayRules.reach(200));
        assertEquals(Reach.MIDDLE, WayRules.reach(899));
        assertEquals(Reach.FAR, WayRules.reach(900));
    }

    @Test
    public void handPointsRelativeToWhereHeFaces() {
        // 朝南站（偏航 0）：南在正前，西在右手，东在左手。
        assertEquals(Side.FRONT, WayRules.side(0, 0, 100));
        assertEquals(Side.RIGHT, WayRules.side(0, -100, 0));
        assertEquals(Side.LEFT, WayRules.side(0, 100, 0));
        assertEquals(Side.FRONT_RIGHT, WayRules.side(0, -100, 100));
        assertEquals(Side.FRONT_LEFT, WayRules.side(0, 100, 100));
        // 身后的归到近的那一边。
        assertEquals(Side.RIGHT, WayRules.side(0, -30, -100));
        assertEquals(Side.LEFT, WayRules.side(0, 30, -100));
        // 朝西站（偏航 90）：西在正前，北在右手；偏航角绕过一圈也一样。
        assertEquals(Side.FRONT, WayRules.side(90, -100, 0));
        assertEquals(Side.RIGHT, WayRules.side(90, 0, -100));
        assertEquals(Side.RIGHT, WayRules.side(450, 0, -100));
        assertEquals(Side.LEFT, WayRules.side(-270, 0, 100));
    }

    @Test
    public void nextIsTheNearestPlaceNotYetToldAndNotUnderfoot() {
        List<Double> distances = List.of(10.0, 500.0, 120.0, 2000.0, 700.0);
        assertEquals(OptionalInt.of(2), WayRules.next(distances, Set.<Integer>of()::contains));
        assertEquals(OptionalInt.of(1), WayRules.next(distances, Set.of(2)::contains));
        assertEquals(OptionalInt.of(4), WayRules.next(distances, Set.of(2, 1)::contains));
        // 说够了三处就不再说。
        assertEquals(OptionalInt.empty(), WayRules.next(distances, Set.of(2, 1, 4)::contains));
        // 只有脚下这一处，没有可指的。
        assertEquals(OptionalInt.empty(), WayRules.next(List.of(10.0), Set.<Integer>of()::contains));
        assertEquals(OptionalInt.empty(), WayRules.next(List.of(), Set.<Integer>of()::contains));
    }
}
