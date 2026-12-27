package com.sam.assistant

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.math.abs

/** Wake-word loop with software gain so that a quiet voice is still heard. */
class MicListener(
    private val model: Model,
    private val onWake: (String) -> Unit,
    private val onError: () -> Unit,
    /** True while the phone is playing sound, to remove that sound from the microphone. */
    val echoCancel: Boolean = false,
    private val phrases: List<String> = listOf("hey sam")
) {
    @Volatile private var running = true
    private val main = Handler(Looper.getMainLooper())
    private val thread = Thread { loop() }.apply { start() }

    fun stop() {
        running = false
        runCatching { thread.join(500) }
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        var recorder: AudioRecord? = null
        var recognizer: Recognizer? = null
        var canceler: AcousticEchoCanceler? = null
        try {
            val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val source = if (echoCancel) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
            val mic = AudioRecord(source, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, RATE))
            recorder = mic
            check(mic.state == AudioRecord.STATE_INITIALIZED)
            if (echoCancel && AcousticEchoCanceler.isAvailable()) {
                canceler = AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true }
            }
            val grammar = (phrases + "[unk]").joinToString(prefix = "[", postfix = "]") { "\"$it\"" }
            val speech = Recognizer(model, RATE.toFloat(), grammar)
            recognizer = speech
            mic.startRecording()
            val buffer = ShortArray(RATE / 10)
            var gain = 1f
            while (running) {
                val count = mic.read(buffer, 0, buffer.size)
                if (count < 0) error("Microphone read failed")
                if (count == 0) continue
                var peak = 1
                for (i in 0 until count) peak = maxOf(peak, abs(buffer[i].toInt()))
                // Boost quiet speech, but leave near-silence alone.
                val wanted = if (peak > 250) (16000f / peak).coerceIn(1f, 8f) else 1f
                gain += (wanted - gain) * if (wanted < gain) 1f else 0.3f
                for (i in 0 until count) buffer[i] = (buffer[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
                val json = if (speech.acceptWaveForm(buffer, count)) speech.result else speech.partialResult
                val parsed = JSONObject(json)
                val heard = parsed.optString("text") + " " + parsed.optString("partial")
                val phrase = phrases.firstOrNull { it in heard }
                if (phrase != null) {
                    if (running) main.post { if (running) onWake(phrase) }
                    break
                }
            }
        } catch (_: Exception) {
            main.post { if (running) onError() }
        } finally {
            runCatching { recorder?.stop() }
            canceler?.release()
            recorder?.release()
            recognizer?.close()
        }
    }

    private companion object { const val RATE = 16000 }
}
