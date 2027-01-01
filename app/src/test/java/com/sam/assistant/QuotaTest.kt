package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class QuotaTest {
    @Test fun fiveADay() {
        assertEquals(5, Quota.left("", 0, "2027-01-01"))
        assertEquals(2, Quota.left("2027-01-01", 3, "2027-01-01"))
        assertEquals(0, Quota.left("2027-01-01", 9, "2027-01-01"))
        assertEquals(5, Quota.left("2027-01-01", 5, "2027-01-02"))
    }
}
