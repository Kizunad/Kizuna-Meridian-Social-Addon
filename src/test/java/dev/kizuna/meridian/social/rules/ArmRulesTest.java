package dev.kizuna.meridian.social.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class ArmRulesTest {
    @Test
    public void tiredOrHurtArmsMoveSlowerButNeverFasterThanNormal() {
        assertEquals(1F, ArmRules.rate(ArmRules.Arms.SOUND), 0);
        assertEquals(0.75F, ArmRules.rate(new ArmRules.Arms(1, 0.5)), 1e-6);
        assertEquals(ArmRules.SLOWEST, ArmRules.rate(new ArmRules.Arms(0.1, 0.2)), 0);
        assertEquals(1F, ArmRules.rate(new ArmRules.Arms(1.4, 1.3)), 0);
        assertEquals(1F, ArmRules.rate(new ArmRules.Arms(Double.NaN, Double.NaN)), 0);
    }

    @Test
    public void theLeftHandLeadsOnlyWhenTheRightIsWorseOff() {
        assertFalse(ArmRules.leftLeads(ArmRules.Arms.SOUND));
        assertTrue(ArmRules.leftLeads(new ArmRules.Arms(1, 0.3)));
        assertFalse(ArmRules.leftLeads(new ArmRules.Arms(0.2, 0.3)));
        assertFalse(ArmRules.leftLeads(new ArmRules.Arms(0.3, 1)));
    }

    @Test
    public void aHandHoldingSomethingDoesNotTurnItsWrist() {
        assertEquals(ArmRules.Hail.PLAIN, ArmRules.hail(false, false, true));
        assertEquals(ArmRules.Hail.HELD, ArmRules.hail(false, true, false));
        assertEquals(ArmRules.Hail.OFF, ArmRules.hail(true, true, false));
        assertEquals(ArmRules.Hail.HELD_OFF, ArmRules.hail(true, false, true));
    }

    @Test
    public void onlyEmptyHandsMakeAProperSalute() {
        assertEquals(ArmRules.Part.PLAIN, ArmRules.part(false, false, false));
        assertEquals(ArmRules.Part.OFF, ArmRules.part(true, false, false));
        assertEquals(ArmRules.Part.HELD, ArmRules.part(false, true, false));
        assertEquals(ArmRules.Part.HELD, ArmRules.part(true, true, true));
        assertEquals(ArmRules.Part.HELD_OFF, ArmRules.part(false, false, true));
    }
}
