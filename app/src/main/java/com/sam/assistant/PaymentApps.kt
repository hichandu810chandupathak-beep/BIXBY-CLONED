package com.sam.assistant

/** UPI and banking apps. Sam switches itself off when one of them comes to the front. */
object PaymentApps {
    private val packages = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", // PhonePe, Paytm, BHIM
        "com.dreamplug.androidapp", "com.mobikwik_new", "com.freecharge.android", "com.naviapp",
        "com.samsung.android.spay", // Samsung Wallet
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.sbi.upi", // SBI
        "com.snapwork.hdfc", "com.csam.icici.bank.imobile", "com.axis.mobile", "com.msf.kbank.mobile",
        "com.bankofbaroda.mconnect", "com.Version1", "com.canarabank.mobility"
    )

    fun isPaymentApp(name: String?): Boolean = name in packages
}
