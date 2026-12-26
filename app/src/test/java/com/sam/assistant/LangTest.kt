package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LangTest {
    @Test fun detects() {
        assertTrue(Lang.isHindi("youtube kholo"))
        assertTrue(Lang.isHindi("टॉर्च चालू करो"))
        assertFalse(Lang.isHindi("open youtube please"))
        assertFalse(Lang.isHindi("tell me the time"))
    }

    @Test fun replies() {
        assertEquals("YouTube खोल रहा हूँ।", Lang.localize("Opening YouTube.", true))
        assertEquals("Battery is at 40 percent.", Lang.localize("Battery 40% hai.", false))
        assertEquals("Mummy को कॉल कर रहा हूँ।", Lang.localize("Mummy ko call kar raha hoon.", true))
    }
}
