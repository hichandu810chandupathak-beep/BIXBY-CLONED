package com.sam.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentAppsTest {
    @Test fun upiAndBankAppsPauseSam() {
        listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "com.sbi.lotusintouch")
            .forEach { assertTrue(it, PaymentApps.isPaymentApp(it)) }
    }

    @Test fun anyUpiHandlerCountsExceptWhatsApp() {
        val handlers = setOf("com.some.upi", "com.whatsapp")
        assertTrue(PaymentApps.isPaymentApp("com.some.upi", handlers))
        assertFalse(PaymentApps.isPaymentApp("com.whatsapp", handlers))
    }

    @Test fun otherAppsDoNot() {
        listOf("com.whatsapp", "com.google.android.youtube", "com.sam.assistant", null)
            .forEach { assertFalse(PaymentApps.isPaymentApp(it)) }
    }
}
