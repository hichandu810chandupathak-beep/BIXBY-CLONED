package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LevelsTest {
    @Test fun percentages() {
        assertEquals(255, Levels.target("brightness 100 karo", 10, 255))
        assertEquals(131, Levels.target("brightness 1 percent badhao", 128, 255))
        assertEquals(123, Levels.target("brightness 2 percent kam karo", 128, 255))
        assertEquals(8, Levels.target("volume 1 percent badhao", 7, 15))
        assertEquals(15, Levels.target("volume 100 percent karo", 3, 15))
        assertNull(Levels.target("volume badhao", 7, 15))
    }

    @Test fun interrupting() {
        assertEquals("bixby stop", WakeRule.interrupting(listOf("[unk]" to 1.0, "bixby" to 0.9, "stop" to 0.95)))
        assertNull(WakeRule.interrupting(listOf("stop" to 1.0)))
        assertNull(WakeRule.interrupting(listOf("hey" to 0.5, "bixby" to 0.9)))
    }
}
