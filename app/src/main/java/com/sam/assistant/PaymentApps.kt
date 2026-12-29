package com.sam.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri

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

    /** Chat apps that can also pay. Sam needs accessibility to send messages in them. */
    private val chatApps = setOf("com.whatsapp", "com.whatsapp.w4b")

    @Volatile private var upi: Set<String> = emptySet()
    @Volatile private var readAt = 0L

    fun isPaymentApp(name: String?, upiApps: Set<String> = emptySet()): Boolean =
        name != null && name !in chatApps && (name in packages || name in upiApps)

    /** Also counts any installed app that says it can handle a UPI payment link. */
    fun isPaymentApp(context: Context, name: String?): Boolean {
        val now = System.currentTimeMillis()
        if (upi.isEmpty() || now - readAt > 60_000L) {
            readAt = now
            upi = runCatching {
                context.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")), 0)
                    .map { it.activityInfo.packageName }.toSet()
            }.getOrDefault(upi)
        }
        return isPaymentApp(name, upi)
    }
}
