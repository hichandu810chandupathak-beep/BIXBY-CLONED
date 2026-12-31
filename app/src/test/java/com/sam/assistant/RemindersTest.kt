package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemindersTest {
    @Test fun requests() {
        assertEquals(Reminders.Request.At(9, 0, true, "dawai"), Reminders.parse("roz 9 baje dawai ka reminder lagao"))
        assertEquals(Reminders.Request.At(18, 30, false, "paani"), Reminders.parse("6:30 pm paani ka reminder"))
        assertEquals(Reminders.Request.After(10, "chai"), Reminders.parse("10 minute baad chai yaad dilana"))
        assertNull(Reminders.parse("roz subah 8 baje news sunana"))
        assertEquals(Reminders.Request.Clear, Reminders.parse("saare reminder hatao"))
        assertEquals(Reminders.Request.NeedTime, Reminders.parse("reminder lagao"))
        assertNull(Reminders.parse("aaj ki news sunao"))
        assertNull(Reminders.parse("maine reminder lagane ko nahi bola tha"))
        assertNull(Reminders.parse("tum reminder ki baat kyun karte ho"))
        assertNull(Reminders.parse("yeh reminder wali cheez theek nahi chal rahi"))
        assertNull(Reminders.parse("yaad hai mera naam kya hai"))
    }
}
