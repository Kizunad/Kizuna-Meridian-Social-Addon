package dev.kizuna.meridian.social.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AttitudeRulesTest {
    @Test
    public void timidCoolsOneStepAtDrawnWeapon() {
        assertEquals(Attitude.WARY, AttitudeRules.settle(Attitude.PLAIN, Temper.TIMID, true));
        assertEquals(Attitude.WARM, AttitudeRules.settle(Attitude.KINDRED, Temper.TIMID, true));
        assertEquals(Attitude.REFUSE, AttitudeRules.settle(Attitude.WARY, Temper.TIMID, true));
        assertEquals(Attitude.REFUSE, AttitudeRules.settle(Attitude.REFUSE, Temper.TIMID, true));
    }

    @Test
    public void othersDoNotMindAWeapon() {
        for (Attitude base : Attitude.values()) {
            assertEquals(base, AttitudeRules.settle(base, Temper.PLAIN, true));
            assertEquals(base, AttitudeRules.settle(base, Temper.BOLD, true));
            assertEquals(base, AttitudeRules.settle(base, Temper.TIMID, false));
        }
    }

    @Test
    public void onlyRefusalStopsBusiness() {
        for (Attitude attitude : Attitude.values()) {
            assertEquals(attitude != Attitude.REFUSE, attitude.obliging());
        }
    }

    @Test
    public void grudgeLastsOneGameDay() {
        assertFalse("没打过", AttitudeRules.grudging(-1, 5_000));
        assertTrue(AttitudeRules.grudging(1_000, 1_000));
        assertTrue(AttitudeRules.grudging(1_000, 1_000 + AttitudeRules.GRUDGE_TICKS - 1));
        assertFalse(AttitudeRules.grudging(1_000, 1_000 + AttitudeRules.GRUDGE_TICKS));
    }
}
