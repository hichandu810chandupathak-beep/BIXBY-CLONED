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
        assertEquals("आवाज़ 40 प्रतिशत है।", Lang.localize("Volume 40% hai.", true))
        assertEquals("रोज़ 09:00 का रिमाइंडर लगा दिया।", Lang.localize("Roz 09:00 ka reminder laga diya.", true))
        assertEquals("कैमरा नहीं खुल पाया।", Lang.localize("Camera nahi khul paya.", true))
        assertEquals("YouTube खोल रहा हूँ।", Lang.localize("Opening YouTube.", true))
        assertEquals("Battery is at 40 percent.", Lang.localize("Battery 40% hai.", false))
        assertEquals("Mummy को कॉल कर रहा हूँ।", Lang.localize("Mummy ko call kar raha hoon.", true))
    }
}
