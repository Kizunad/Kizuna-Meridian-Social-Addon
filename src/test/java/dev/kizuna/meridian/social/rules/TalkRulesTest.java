package dev.kizuna.meridian.social.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.social.rules.TalkRules.End;
import java.util.Optional;
import org.junit.Test;

public class TalkRulesTest {
    @Test
    public void goesOnWhileCloseAndRecentlyTouched() {
        assertEquals(Optional.empty(), TalkRules.ending(true, false, TalkRules.APART, TalkRules.IDLE_TICKS - 1));
    }

    @Test
    public void endsWhenApartOrIdle() {
        assertEquals(Optional.of(End.APART), TalkRules.ending(true, false, TalkRules.APART + 0.1, 0));
        assertEquals(Optional.of(End.IDLE), TalkRules.ending(true, false, 1, TalkRules.IDLE_TICKS));
    }

    @Test
    public void goneAndTroubleComeFirst() {
        assertEquals(Optional.of(End.GONE), TalkRules.ending(false, true, 99, TalkRules.IDLE_TICKS));
        assertEquals(Optional.of(End.TROUBLE), TalkRules.ending(true, true, 99, TalkRules.IDLE_TICKS));
    }

    @Test
    public void onlyCalmEndingsGetAFarewell() {
        assertTrue(End.LEFT.parting());
        assertTrue(End.APART.parting());
        assertTrue(End.IDLE.parting());
        assertFalse(End.TROUBLE.parting());
        assertFalse(End.GONE.parting());
    }
}
