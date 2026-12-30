package com.sam.assistant

import android.content.Context
import org.vosk.SpeakerModel
import org.vosk.android.StorageService

/** A simple on-device check that "hey bixby" was said by the owner. A convenience, not a lock. */
object VoiceId {
    /** True while Settings is recording samples, so the wake service stays off the microphone. */
    @Volatile var enrolling = false
    private var model: SpeakerModel? = null

    @Synchronized
    fun model(context: Context): SpeakerModel? {
        if (model == null) model = runCatching {
            SpeakerModel(StorageService.sync(context, "model-spk", "model"))
        }.getOrNull()
        return model
    }

    private fun prefs(context: Context) = context.getSharedPreferences("sam_setup", Context.MODE_PRIVATE)
    private fun saved(context: Context): FloatArray? = prefs(context).getString("voice_print", null)
        ?.split(',')?.map { it.toFloat() }?.toFloatArray()

    fun enrolled(context: Context) = saved(context) != null
    fun forget(context: Context) = prefs(context).edit().remove("voice_print").apply()
    /** 0.35 (strict) to 0.75 (lenient). */
    fun limit(context: Context): Float = prefs(context).getFloat("voice_limit", 0.55f)

    fun save(context: Context, samples: List<FloatArray>) {
        val average = FloatArray(samples[0].size) { i -> samples.map { it[i] }.average().toFloat() }
        prefs(context).edit().putString("voice_print", average.joinToString(",")).apply()
    }

    /** Everyone is accepted until the owner records a voice sample. */
    fun allows(context: Context, voice: FloatArray?): Boolean {
        val owner = saved(context) ?: return true
        if (voice == null) { WakeRule.last += " Voice could not be checked."; return false }
        val distance = WakeRule.distance(owner, voice)
        val allowed = distance <= limit(context)
        WakeRule.last += " Voice difference %.2f, limit %.2f: %s.".format(distance, limit(context),
            if (allowed) "accepted" else "rejected")
        return allowed
    }
}
