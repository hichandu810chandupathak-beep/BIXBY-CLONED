package com.sam.assistant

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Offline device commands: torch, timer, alarm, time, date, battery, volume and camera. */
class DeviceActions(private val context: Context) {

    /** Returns true if the command was handled. [command] must already be normalized. */
    fun handle(raw: String, command: String, respond: (String) -> Unit): Boolean {
        val words = command.split(' ').toSet()
        fun has(vararg options: String) = options.any { it in words }

        if (Phrases.isQuestion(command)) return false
        // Volume and brightness change only when a change was asked for.
        val change = Levels.percent(command) != null || Levels.direction(command) != 0 || words.size <= 2 ||
            has("mute", "unmute", "band", "बंद", "full", "max", "maximum", "minimum", "min", "half", "poori", "puri", "फुल", "पूरी", "aadhi", "आधी")

        when {
            change && has("brightness", "ब्राइटनेस", "roshni", "रोशनी") -> changeBrightness(command, respond)
            has("torch", "flashlight", "टॉर्च") -> when {
                has("off", "band", "बंद") -> setTorch(false, respond)
                has("on") || words.size <= 2 -> setTorch(true, respond)
                // Never guess: a word that was not understood may have meant "off".
                else -> respond("Torch on karni hai ya off? Dobara boliye.")
            }
            has("timer", "टाइमर") && Phrases.asksToSet(command) -> setTimer(command, words, respond)
            has("alarm", "अलार्म") && Phrases.asksToSet(command) -> setAlarm(raw, words, respond)
            change && has("volume", "awaaz", "आवाज़", "आवाज", "वॉल्यूम") -> changeVolume(command, words, respond)
            has("battery", "बैटरी") -> battery(respond)
            command in setOf("time", "what time is it", "what is the time", "time kya hai",
                "time kya hua hai", "kitne baje hain", "kitne baje hai", "समय क्या है") ->
                respond("Abhi " + format("h:mm a") + " baje hain.")
            command in setOf("date", "what is the date", "what is today s date", "today s date",
                "aaj ki date", "aaj ki date kya hai", "aaj kya tarikh hai", "आज की तारीख क्या है") ->
                respond("Aaj " + format("d MMMM yyyy, EEEE") + " hai.")
            command in setOf("camera", "open camera", "camera kholo", "camera khol do",
                "take a photo", "photo lo", "कैमरा खोलो") ->
                start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Opening Camera.", respond)
            else -> return false
        }
        return true
    }

    private fun setTorch(on: Boolean, respond: (String) -> Unit) {
        runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.first {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            manager.setTorchMode(id, on)
        }.onSuccess { respond(if (on) "Torch on." else "Torch off.") }
            .onFailure { respond("Torch is not available right now.") }
    }

    private fun setTimer(command: String, words: Set<String>, respond: (String) -> Unit) {
        val amount = Regex("\\d+").find(command)?.value?.toIntOrNull()
        val unit = when {
            words.any { it in setOf("second", "seconds", "sec", "सेकंड") } -> 1
            words.any { it in setOf("hour", "hours", "ghanta", "ghante", "घंटा", "घंटे") } -> 3600
            else -> 60
        }
        if (amount == null || amount < 1 || amount > 86400 / unit) {
            respond("Say the timer length, for example: 5 minute timer."); return
        }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, amount * unit)
        start(intent, "Setting the timer.", respond)
    }

    private fun setAlarm(raw: String, words: Set<String>, respond: (String) -> Unit) {
        val text = raw.lowercase(Locale.ROOT)
        val match = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?").find(text)
        var hour = match?.groupValues?.get(1)?.toIntOrNull()
        val minute = match?.groupValues?.get(2)?.toIntOrNull() ?: 0
        if (hour == null || hour > 23 || minute > 59) {
            respond("Say the alarm time, for example: alarm 6:30 am."); return
        }
        val half = match?.groupValues?.get(3).orEmpty()
        val night = "raat" in words || "रात" in words
        val evening = words.any { it in setOf("shaam", "sham", "dopahar", "evening", "शाम", "दोपहर") }
        hour = when {
            half.startsWith("p") && hour < 12 -> hour + 12
            half.startsWith("a") && hour == 12 -> 0
            night && hour == 12 -> 0
            night && hour in 6..11 -> hour + 12
            evening && hour < 12 -> hour + 12
            else -> hour
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
        start(intent, "Setting an alarm for %02d:%02d.".format(hour, minute), respond)
    }

    private fun changeVolume(command: String, words: Set<String>, respond: (String) -> Unit) {
        if (Levels.percent(command) != null) { setVolume(command, respond); return }
        fun has(vararg options: String) = options.any { it in words }
        val direction = when {
            has("unmute") -> AudioManager.ADJUST_UNMUTE
            has("mute", "band", "बंद") -> AudioManager.ADJUST_MUTE
            Levels.direction(command) > 0 -> AudioManager.ADJUST_RAISE
            Levels.direction(command) < 0 -> AudioManager.ADJUST_LOWER
            else -> AudioManager.ADJUST_SAME
        }
        runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        }.onSuccess { respond("Media volume updated.") }
            .onFailure { respond("Couldn't change the volume.") }
    }

    /** The phone has only a few volume steps, so the percentage is rounded to the nearest one. */
    private fun setVolume(command: String, respond: (String) -> Unit) {
        runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val next = Levels.target(command, audio.getStreamVolume(AudioManager.STREAM_MUSIC), max) ?: return
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, AudioManager.FLAG_SHOW_UI)
            Math.round(next * 100f / max)
        }.onSuccess { respond("Volume $it% hai.") }
            .onFailure { respond("Couldn't change the volume.") }
    }

    private fun changeBrightness(command: String, respond: (String) -> Unit) {
        if (!Settings.System.canWrite(context)) {
            start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)),
                "Ek baar Bixby ko \"Modify system settings\" ki permission dijiye, phir dobara boliye.", respond)
            return
        }
        runCatching {
            val resolver = context.contentResolver
            val now = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val next = Brightness.next(command, now)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, next))
            Math.round(next * 100f / 255)
        }.onSuccess { respond("Brightness $it% hai.") }
            .onFailure { respond("Brightness nahi badal payi.") }
    }

    private fun battery(respond: (String) -> Unit) {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        respond("Battery $level% hai.")
    }

    private fun format(pattern: String) = SimpleDateFormat(pattern, Locale.getDefault()).format(Date())

    private fun start(intent: Intent, message: String, respond: (String) -> Unit) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onSuccess { Acted.screen = true; respond(message) }
            .onFailure { respond("No app on this phone can do that.") }
    }
}
