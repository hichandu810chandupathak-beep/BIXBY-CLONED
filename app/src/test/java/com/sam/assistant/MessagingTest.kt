package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagingTest {
    @Test fun camera() {
        assertEquals(Messaging.Camera(true, false), Messaging.camera("front camera kholo"))
        assertEquals(Messaging.Camera(false, false), Messaging.camera("camera open karo"))
        assertEquals(Messaging.Camera(true, true), Messaging.camera("front camera open karke photo click karo"))
        assertEquals(Messaging.Camera(false, true), Messaging.camera("photo click karo"))
        assertEquals(Messaging.Camera(true, true), Messaging.camera("take selfie"))
        assertEquals(null, Messaging.camera("photo dikhao"))
        assertEquals(null, Messaging.camera("camera band karo"))
    }

    @Test fun messages() {
        assertEquals(Messaging.Request("rohit", "kaisa h bhaii", ""), Messaging.request("text karo rohit ko kaisa h bhaii"))
        assertEquals(Messaging.Request("rohit", "main aa raha hu", Messaging.WHATSAPP),
            Messaging.request("rohit ko whatsapp pe message bhejo ki main aa raha hu"))
        assertEquals(Messaging.Request("rohit", "i am late", ""), Messaging.request("send message to rohit saying i am late"))
        assertEquals(null, Messaging.request("rohit ko call karo"))
        assertEquals(null, Messaging.request("messages kholo"))
        assertEquals(null, Messaging.request("gaana chalao"))
    }

    @Test fun onlyAClearYesSends() {
        for (said in listOf("haan", "haan bhej do", "yes", "हाँ")) assertTrue(said, Messaging.agreed(said))
        for (said in listOf("do", "rohit", "torch on karo", "nahi")) assertFalse(said, Messaging.agreed(said))
        assertEquals("919876543210", Messaging.international("9876543210"))
    }
}
