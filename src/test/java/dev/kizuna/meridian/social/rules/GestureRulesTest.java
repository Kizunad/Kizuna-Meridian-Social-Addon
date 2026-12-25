package dev.kizuna.meridian.social.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public final class GestureRulesTest {
    @Test
    public void greetingFollowsHisAttitude() {
        assertEquals(GestureRules.GREET_NOD, GestureRules.greet(Attitude.PLAIN, false, 0));
        assertEquals(GestureRules.GREET_PALM, GestureRules.greet(Attitude.WARM, false, 1));
        assertNotEquals(GestureRules.greet(Attitude.KINDRED, false, 6), GestureRules.greet(Attitude.KINDRED, false, 7));
        assertEquals(GestureRules.GREET_WARY, GestureRules.greet(Attitude.WARY, false, 0));
        assertEquals(GestureRules.GREET_WARY, GestureRules.greet(Attitude.REFUSE, false, 1));
        // 见了兵器往后缩的，不管态度都是那一缩。
        assertEquals(GestureRules.FLINCH, GestureRules.greet(Attitude.WARY, true, 0));
        assertEquals(GestureRules.FLINCH, GestureRules.greet(Attitude.PLAIN, true, 1));
    }

    @Test
    public void waryPeopleDoNotBowOut() {
        assertEquals(GestureRules.FAREWELL_BOW, GestureRules.farewell(Attitude.PLAIN, 0));
        assertEquals(GestureRules.FAREWELL_WAVE, GestureRules.farewell(Attitude.PLAIN, 1));
        assertEquals(GestureRules.FAREWELL_WAVE, GestureRules.farewell(Attitude.WARY, 0));
        assertEquals(GestureRules.FAREWELL_WAVE, GestureRules.farewell(Attitude.REFUSE, 0));
    }

    @Test
    public void aHurtArmHandsTheGestureToTheOtherOne() {
        assertEquals("social_greet_palm", GestureRules.handed(GestureRules.GREET_PALM, 1, 1));
        assertEquals("social_greet_palm_off", GestureRules.handed(GestureRules.GREET_PALM, 1, 0.3));
        // 两只都伤了、右手还好些：不换。
        assertEquals("social_greet_palm", GestureRules.handed(GestureRules.GREET_PALM, 0.1, 0.3));
        // 往左指平常用左手，左臂伤了换右手指同一个方向。
        assertEquals("social_point_left_off", GestureRules.handed("social_point_left", 0.2, 1));
        assertEquals("social_point_left", GestureRules.handed("social_point_left", 1, 0.2));
        assertEquals("social_point_front_off", GestureRules.handed("social_point_front", 1, 0.2));
        // 欠身用两只手，打量和一缩不分手：没有换手的版本。
        assertEquals(GestureRules.FAREWELL_BOW, GestureRules.handed(GestureRules.FAREWELL_BOW, 1, 0));
        assertEquals(GestureRules.GREET_WARY, GestureRules.handed(GestureRules.GREET_WARY, 1, 0));
        assertEquals(GestureRules.FLINCH, GestureRules.handed(GestureRules.FLINCH, 1, 0));
        // 池外的手势名原样交回去。
        assertEquals("talk_nod", GestureRules.handed("talk_nod", 1, 0));
    }

    @Test
    public void lengthsAreTheDeliveredOnes() {
        assertEquals(24, GestureRules.ticks(GestureRules.GREET_NOD));
        assertEquals(30, GestureRules.ticks(GestureRules.FAREWELL_WAVE));
        assertEquals(30, GestureRules.ticks(GestureRules.FAREWELL_WAVE + GestureRules.OFF));
        assertEquals(32, GestureRules.ticks("social_point_front_right"));
        for (WayRules.Side side : WayRules.Side.values()) {
            assertEquals(32, GestureRules.ticks(GestureRules.POINT + side.key()));
        }
    }
}
