package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeRuleTest {
    @Test fun onlyARealHeySam() {
        val sure = listOf(1.0, 0.97)
        assertTrue(WakeRule.accepts("hey bixby", sure, 3000))
        assertTrue(WakeRule.accepts("hey bixby [unk]", sure, 3000))
        assertFalse(WakeRule.accepts("hey big", sure, 3000))
        assertTrue(WakeRule.accepts("[unk] hey bixby", sure, 400))
        assertFalse(WakeRule.accepts("hey bixby", listOf(1.0, 0.4), 3000))
        assertFalse(WakeRule.accepts("hey bixby", sure, 60))
    }

    @Test fun nameAlone() {
        assertTrue(WakeRule.acceptsSolo("bixby", listOf(0.95), 2000))
        assertFalse(WakeRule.acceptsSolo("bixby", listOf(0.7), 2000))
        assertFalse(WakeRule.acceptsSolo("[unk] bixby", listOf(1.0, 1.0), 2000))
        assertFalse(WakeRule.acceptsSolo("big", listOf(1.0), 2000))
    }

    @Test fun voiceDistance() {
        assertEquals(0f, WakeRule.distance(floatArrayOf(1f, 2f), floatArrayOf(2f, 4f)), 0.001f)
        assertEquals(1f, WakeRule.distance(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 0.001f)
    }

    @Test fun mediaAndDeveloper() {
        assertEquals("pause", Phrases.mediaControl("gaana band karo"))
        assertEquals("pause", Phrases.mediaControl("music stop karo"))
        assertEquals("next", Phrases.mediaControl("next song"))
        assertEquals(null, Phrases.mediaControl("kesariya gaana bajao"))
        assertTrue(Phrases.asksDeveloper("bixby ka developer kaun hai"))
        assertTrue(Phrases.asksDeveloper("tumhe kisne banaya"))
        assertFalse(Phrases.asksDeveloper("taj mahal kisne banaya"))
    }

    @Test fun loudSurroundings() {
        assertTrue(WakeRule.noisy(List(30) { 4000 }))
        assertFalse(WakeRule.noisy(List(20) { 200 } + List(10) { 9000 }))
        assertFalse(WakeRule.noisy(List(5) { 9000 }))
        assertTrue(WakeRule.noisyHit("[unk] hey bixby [unk]"))
        assertTrue(WakeRule.noisyHit("bixby"))
        assertFalse(WakeRule.noisyHit("hey big bix"))
    }
}
