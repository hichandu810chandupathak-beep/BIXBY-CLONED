package com.sam.assistant

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import kotlin.math.abs

/** Wake-word loop with software gain so that a quiet voice is still heard. */
class MicListener(private val model: Model, private val onWake: () -> Unit, private val onError: () -> Unit) {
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
        try {
            val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, RATE))
            recorder = mic
            check(mic.state == AudioRecord.STATE_INITIALIZED)
            val speech = Recognizer(model, RATE.toFloat(), "[\"hey sam\", \"[unk]\"]")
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
                if ("hey sam" in parsed.optString("text") || "hey sam" in parsed.optString("partial")) {
                    if (running) main.post { if (running) onWake() }
                    break
                }
            }
        } catch (_: Exception) {
            main.post { if (running) onError() }
        } finally {
            runCatching { recorder?.stop() }
            recorder?.release()
            recognizer?.close()
        }
    }

    private companion object { const val RATE = 16000 }
}
