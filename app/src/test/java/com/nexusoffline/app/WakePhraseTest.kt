package com.nexusoffline.app

import org.junit.Assert.*
import org.junit.Test

class WakePhraseTest {
    @Test fun matchesOnlyExpectedPhrases() {
        assertTrue(WakePhrase.matches("hey nexus", .92))
        assertTrue(WakePhrase.matches("OK Nexus", .90))
        assertTrue(WakePhrase.matches("  Okay  Nexus ", .75))
        assertFalse(WakePhrase.matches("hey", 1.0))
        assertFalse(WakePhrase.matches("nexus", 1.0))
        assertFalse(WakePhrase.matches("hey nexus what time is it", 1.0))
        assertFalse(WakePhrase.matches("[unk] hey nexus", 1.0))
        assertFalse(WakePhrase.matches("okay nexus", .64))
        assertFalse(WakePhrase.matches("hey nexus", Double.NaN))
    }
}
