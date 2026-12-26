package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhrasesTest {
    @Test fun severalCommands() {
        assertEquals(listOf("torch on karo", "youtube kholo"), Phrases.steps("torch on karo aur youtube kholo"))
        assertEquals(listOf("open youtube", "open whatsapp"), Phrases.steps("youtube aur whatsapp kholo"))
        assertEquals(listOf("take a photo"), Phrases.steps("open camera and take a photo"))
        assertEquals(listOf("mujhe ram aur shyam ki kahani sunao"), Phrases.steps("mujhe ram aur shyam ki kahani sunao"))
    }

    @Test fun splitScreen() {
        assertEquals(listOf("youtube", "whatsapp"), Phrases.splitApps("youtube aur whatsapp ko split screen me kholo"))
        assertNull(Phrases.splitApps("youtube kholo"))
    }

    @Test fun musicAndPhoto() {
        assertEquals("kesariya", Phrases.music("kesariya gaana bajao")?.query)
        assertTrue(Phrases.music("meri gym playlist chalao")!!.playlist)
        assertNull(Phrases.music("play store kholo"))
        assertNull(Phrases.music("yt music kholo"))
        assertNull(Phrases.music("youtube chalao"))
        assertTrue(Phrases.isPhoto("camera open kar ke photo click karo"))
        assertTrue(!Phrases.isPhoto("photos kholo"))
    }
}
