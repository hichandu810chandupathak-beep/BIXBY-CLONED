package com.sam.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyTest {
    @Test fun phrases() {
        listOf("emergency", "Bixby emergency contacts", "emergency numbers dikhao", "इमरजेंसी नंबर दिखाओ")
            .forEach { assertTrue(it, Phrases.wantsEmergency(it)) }
        listOf("emergency fund kya hota hai", "call emergency ward").forEach { assertFalse(it, Phrases.wantsEmergency(it)) }
    }

    @Test fun staleMic() {
        assertFalse(WakeRule.stale(20_000, 1_000, 19_900, 19_900, 2000))
        assertTrue(WakeRule.stale(20_000, 1_000, 2_000, 2_000, 2000))
        assertTrue(WakeRule.stale(40_000, 1_000, 39_900, 3_000, 0))
        assertTrue(WakeRule.stale(200_000, 1_000, 199_900, 199_900, 200))
    }
}
