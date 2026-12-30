package com.sam.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SamOffTest {
    @Test fun serviceOffPhrases() {
        listOf("service band karo", "Bixby apni service band kar do", "service off", "stop your service",
            "सर्विस बंद करो", "अपनी सर्विस बंद कर दो").forEach { assertTrue(it, Phrases.wantsSamOff(it)) }
    }

    @Test fun otherSentencesDoNot() {
        listOf("stop", "gaana band karo", "torch off", "internet service band hai kya",
            "send message service band karo").forEach { assertFalse(it, Phrases.wantsSamOff(it)) }
    }
}
