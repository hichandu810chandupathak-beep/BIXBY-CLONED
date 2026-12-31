package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class WordsTest {
    @Test fun torchOff() {
        listOf("turn off torch", "turn of torch", "टर्न ऑफ टॉर्च", "टॉर्च बन्द करो", "torch bandh karo",
            "टार्च बुझाओ", "torch bujha do").forEach { said ->
            val words = Words.command(said).split(' ')
            assertEquals(said, true, words.any { it in setOf("off", "band", "बंद") })
        }
    }

    @Test fun others() {
        assertEquals("torch on करो", Words.command("टॉर्च चालू करो").replace("टॉर्च", "torch"))
        assertEquals("gaana chalu karo", Words.command("gaana chalu karo"))
        assertEquals("photo of taj mahal", Words.command("photo of taj mahal"))
        assertEquals("youtube", Words.app("यूट्यूब"))
        assertEquals("whatsapp खोलो", Words.app(Words.command("व्हाट्सएप खोलिए")))
    }
}
