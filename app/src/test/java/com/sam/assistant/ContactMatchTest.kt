package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatchTest {
    private val one = listOf("rahul sharma")
    private val two = listOf("rahul sharma", "rahul verma")

    @Test fun howClose() {
        assertEquals(3, ContactMatch.level("rahul", "rahul"))
        assertEquals(2, ContactMatch.level("rahul sharma", "rahul"))
        assertEquals(1, ContactMatch.level("rahulji", "rahul"))
        assertEquals(0, ContactMatch.level("ravi", "rahul"))
    }

    @Test fun answers() {
        for (said in listOf("haan", "yes", "haan call karo", "kar do", "हाँ"))
            assertEquals(said, ContactMatch.Answer.Pick(0), ContactMatch.read(said, one))
        for (said in listOf("nahi", "no", "mat karo", "rehne do", "नहीं"))
            assertEquals(said, ContactMatch.Answer.Cancel, ContactMatch.read(said, one))
        assertEquals(ContactMatch.Answer.Pick(1), ContactMatch.read("verma", two))
        assertEquals(ContactMatch.Answer.Pick(1), ContactMatch.read("dusra wala", two))
        assertEquals(ContactMatch.Answer.Other, ContactMatch.read("torch on karo", one))
        assertEquals(ContactMatch.Answer.Other, ContactMatch.read("haan", two))
    }

    @Test fun creating() {
        assertEquals("image", Phrases.creation("ek sher ki photo banao"))
        assertEquals("video", Phrases.creation("ek video banao"))
        assertEquals(null, Phrases.creation("photo lo"))
        assertEquals(null, Phrases.creation("chai kaise banao"))
    }

    @Test fun showOrTell() {
        assertTrue(Phrases.wantsToSee("cricket score search karke dikhao"))
        assertFalse(Phrases.wantsToSee("cricket score search karke batao"))
        assertEquals("cricket score", Phrases.searchQuery("cricket score search karke dikhao"))
    }
}
