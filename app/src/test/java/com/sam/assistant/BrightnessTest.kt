package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class BrightnessTest {
    @Test fun levels() {
        assertEquals(188, Brightness.next("brightness badhao", 128))
        assertEquals(68, Brightness.next("brightness kam karo", 128))
        assertEquals(128, Brightness.next("brightness 50 karo", 10))
        assertEquals(255, Brightness.next("brightness full karo", 10))
        assertEquals(1, Brightness.next("brightness down", 20))
    }
}
