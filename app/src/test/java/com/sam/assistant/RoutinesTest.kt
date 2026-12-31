package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class RoutinesTest {
    @Test fun triggers() {
        assertEquals(Routines.Trigger.Time(7, 0), Routines.trigger("roz 7 am"))
        assertEquals(Routines.Trigger.Plugged, Routines.trigger("charger lage"))
        assertEquals(Routines.Trigger.Unplugged, Routines.trigger("charger nikle"))
        assertEquals(Routines.Trigger.Full, Routines.trigger("battery full"))
        assertEquals(Routines.Trigger.Below(20), Routines.trigger("battery 20"))
        assertEquals(Routines.Trigger.Phrase("study mode"), Routines.trigger("jab main study mode bolu"))
        assertEquals(Routines.Trigger.Phrase("good night"), Routines.trigger("Good night"))
    }

    @Test fun actions() {
        assertEquals(listOf(Routines.Step(false, "torch off"), Routines.Step(true, "शुभ रात्रि")),
            Routines.steps("torch off, bolo शुभ रात्रि"))
    }
}
