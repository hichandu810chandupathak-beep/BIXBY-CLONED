package com.sam.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecallTest {
    private val saved = listOf(
        Recall.Entry("mera favourite colour neela hai", "अच्छा रंग है।"),
        Recall.Entry("taj mahal kisne banwaya tha", "शाहजहाँ ने।"))

    @Test fun recalls() {
        assertNotNull(Recall.find(saved, "yaad hai mera favourite colour kya hai", true))
        assertEquals("शाहजहाँ ने।", Recall.find(saved, "taj mahal kisne banwaya", false))
        assertNull(Recall.find(saved, "qutub minar kisne banwaya", false))
        assertNull(Recall.find(saved, "aaj taj mahal kisne banwaya", true))
        assertNull(Recall.find(saved, "aur batao", false))
    }

    @Test fun questionsAreNotCommands() {
        listOf("tumhari awaaz itni badli hui kyun lag rahi hai", "तुम्हारी आवाज़ ऐसी क्यों है",
            "bluetooth kya hota hai", "how does a torch work").forEach { assertTrue(it, Phrases.isQuestion(it)) }
        listOf("volume badhao", "awaaz kam karo", "how much battery", "torch on kar sakte ho kya")
            .forEach { assertFalse(it, Phrases.isQuestion(it)) }
    }
}
