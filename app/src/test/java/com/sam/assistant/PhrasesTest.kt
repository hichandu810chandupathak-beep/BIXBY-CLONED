package com.sam.assistant

import org.junit.Assert.assertFalse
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

    @Test fun searchAndWeather() {
        assertEquals("delhi", Phrases.weatherCity("delhi ka mausam kaisa hai"))
        assertEquals("", Phrases.weatherCity("aaj ka weather batao"))
        assertNull(Phrases.weatherCity("weather app kholo"))
        assertEquals("chandrayaan", Phrases.searchQuery("google pe search karke chandrayaan ke batao"))
        assertNull(Phrases.searchQuery("google kholo"))
        assertEquals("arijit", Phrases.music("arijit ke gaana search karke sunao")?.query)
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

    @Test fun questionsAreNotCommands() {
        listOf("tumhari awaaz itni badli hui kyun lag rahi hai", "तुम्हारी आवाज़ ऐसी क्यों है",
            "bluetooth kya hota hai", "how does a torch work").forEach { assertTrue(it, Phrases.isQuestion(it)) }
        listOf("volume badhao", "awaaz kam karo", "how much battery", "torch on kar sakte ho kya")
            .forEach { assertFalse(it, Phrases.isQuestion(it)) }
    }

    @Test fun talkIsNotACommand() {
        listOf("maine alarm lagane ko nahi bola tha", "मैंने अलार्म के लिए नहीं कहा था",
            "tumhe alarm sunai deta hai").forEach { assertTrue(it, !Phrases.asksToSet(it)) }
        listOf("alarm lagao", "5 minute timer", "alarm").forEach { assertTrue(it, Phrases.asksToSet(it)) }
    }
}
