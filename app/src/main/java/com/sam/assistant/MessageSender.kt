package com.sam.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony

/** Opens the chosen app with a confirmed message, and presses Send when accessibility allows it. */
object MessageSender {
    private val NAMES = linkedMapOf(Messaging.SMS to "SMS", Messaging.GOOGLE to "Google Messages",
        Messaging.WHATSAPP to "WhatsApp", Messaging.INSTAGRAM to "Instagram", Messaging.MESSENGER to "Messenger")

    fun label(app: String) = NAMES[app] ?: app

    private fun installed(context: Context, app: String) =
        app == Messaging.SMS || context.packageManager.getLaunchIntentForPackage(app) != null

    fun choices(context: Context) = NAMES.keys.filter { installed(context, it) }.map { label(it) }

    fun needsNumber(app: String) = app != Messaging.INSTAGRAM && app != Messaging.MESSENGER

    fun send(context: Context, app: String, number: String, body: String, hindi: Boolean): String {
        fun say(hi: String, en: String) = if (hindi) hi else en
        if (!installed(context, app)) return say("${label(app)} फोन में नहीं मिला।", "${label(app)} isn't installed.")
        if (!needsNumber(app)) {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("Sam message", body))
            context.startActivity(context.packageManager.getLaunchIntentForPackage(app)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return say("मैसेज कॉपी कर दिया है। ${label(app)} में सही व्यक्ति चुनकर पेस्ट करके भेजिए।",
                "I copied the message. Choose the person in ${label(app)}, paste and send.")
        }
        val target = if (app == Messaging.SMS) Telephony.Sms.getDefaultSmsPackage(context) else app
        val intent = if (app == Messaging.WHATSAPP)
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${Messaging.international(number)}?text=${Uri.encode(body)}"))
        else Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", body)
        if (target != null) intent.setPackage(target)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure)
            return say("${label(app)} नहीं खुल पाया।", "I couldn't open ${label(app)}.")
        val service = AssistantAccessibilityService.instance
        if (service == null || target == null)
            return say("मैसेज लिख दिया है, Send आप दबाइए।", "The message is typed; please press Send.")
        pressSend(target, body, 0)
        return say("भेज रहा हूँ। अगर न जाए तो Send दबा दीजिए।", "Sending. If it stays there, press Send.")
    }

    private fun pressSend(app: String, body: String, attempt: Int) {
        Handler(Looper.getMainLooper()).postDelayed({
            val sent = AssistantAccessibilityService.instance?.pressSend(app, body) == true
            if (!sent && attempt < 2) pressSend(app, body, attempt + 1)
        }, 2000L)
    }
}
