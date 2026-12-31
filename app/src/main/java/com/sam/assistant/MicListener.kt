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
import org.vosk.SpeakerModel
import kotlin.math.abs

/** Wake-word loop. Strict by default: a finished, confident and audible "hey bixby" from the owner. */
class MicListener(
    private val model: Model,
    private val onWake: (String, FloatArray?) -> Unit,
    private val onError: () -> Unit,
    /** Whether the phone was playing sound when this listener started; only noted in the diagnostics. */
    val echoCancel: Boolean = false,
    /** Set to stop Sam while it talks: these react at once, without the strict checks. */
    private val interrupts: List<String> = emptyList(),
    private val speaker: SpeakerModel? = null,
    /** Also wake on just "Bixby". */
    private val soloName: Boolean = false,
    /** Record through the connected Bluetooth headset. */
    private val headset: Boolean = false
) {
    @Volatile private var running = true
    private val main = Handler(Looper.getMainLooper())
    val started = System.nanoTime() / 1_000_000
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
        var solo: Recognizer? = null
        try {
            val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            // The call source re-routes the phone's sound (a cut in videos, a lost first word), so only a headset uses it.
            val source = if (headset) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC
            val mic = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, RATE))
            recorder = mic
            check(mic.state == AudioRecord.STATE_INITIALIZED)
            if (echoCancel && AcousticEchoCanceler.isAvailable()) {
                canceler = AcousticEchoCanceler.create(mic.audioSessionId)?.apply { enabled = true }
            }
            // Similar sounding phrases are listed so they are recognised as themselves, not as "hey bixby".
            val grammar = (listOf("hey bixby") + interrupts + WakeRule.DECOYS + "[unk]")
                .joinToString(prefix = "[", postfix = "]") { "\"$it\"" }
            val speech = Recognizer(model, RATE.toFloat(), grammar)
            recognizer = speech
            speech.setWords(true)
            speaker?.let { speech.setSpeakerModel(it) }
            // A separate listener, so that "hey bixby" is recognised exactly as before.
            if (soloName) {
                solo = Recognizer(model, RATE.toFloat(), (WakeRule.SOLO_GRAMMAR + "[unk]")
                    .joinToString(prefix = "[", postfix = "]") { "\"$it\"" }).apply {
                    setWords(true)
                    speaker?.let { setSpeakerModel(it) }
                }
            }
            mic.startRecording()
            val buffer = ShortArray(RATE / 10)
            var gain = 1f
            var loudest = 0
            var soloLoudest = 0
            // The last three seconds, to tell loud surroundings from a quiet room.
            val recent = ArrayDeque<Int>()
            var hits = 0
            while (running) {
                val count = mic.read(buffer, 0, buffer.size)
                if (count < 0) error("Microphone read failed")
                if (count == 0) continue
                var peak = 1
                for (i in 0 until count) peak = maxOf(peak, abs(buffer[i].toInt()))
                WakeRule.level = peak
                WakeRule.readAt = System.nanoTime() / 1_000_000
                if (peak > 30) WakeRule.soundAt = WakeRule.readAt
                loudest = maxOf(loudest, peak)
                recent.addLast(peak)
                if (recent.size > 30) recent.removeFirst()
                // Boost quiet speech only; room noise stays as it is.
                val wanted = if (peak > WakeRule.MIN_PEAK) (14000f / peak).coerceIn(1f, 12f) else 1f
                gain += (wanted - gain) * if (wanted < gain) 1f else 0.3f
                for (i in 0 until count) buffer[i] = (buffer[i] * gain).toInt().coerceIn(-32768, 32767).toShort()

                val finished = speech.acceptWaveForm(buffer, count)
                val json = JSONObject(if (finished) speech.result else speech.partialResult)
                var phrase: String? = null
                var voice: FloatArray? = null
                if (interrupts.isNotEmpty()) {
                    val heard = json.optString("text") + " " + json.optString("partial")
                    val hit = (listOf("hey bixby") + interrupts).firstOrNull { it in heard }
                    if (headset) phrase = hit
                    else if (hit != null || finished) {
                        // On the speaker Sam hears itself, so only a sure, two-word call may cut it off.
                        val checked = if (finished) json else JSONObject(speech.finalResult)
                        val words = checked.optJSONArray("result")
                        phrase = WakeRule.interrupting((0 until (words?.length() ?: 0)).map {
                            val word = words!!.getJSONObject(it)
                            word.optString("word") to word.optDouble("conf", 0.0)
                        })
                    }
                    if (phrase != null) WakeRule.last = "Stopped while speaking: heard \"$phrase\"."
                } else if (finished) {
                    val words = json.optJSONArray("result")
                    val confidences = (0 until (words?.length() ?: 0)).map { words!!.getJSONObject(it) }
                        .filter { it.optString("word") != "[unk]" }.map { it.optDouble("conf", 0.0) }
                    val text = json.optString("text")
                    if (text.replace("[unk]", "").isNotBlank()) {
                        WakeRule.last = "Heard \"$text\", sure ${confidences.map { (it * 100).toInt() }}%, loudness $loudest${if (echoCancel) ", music on" else ""}."
                    }
                    if (WakeRule.accepts(text, confidences, loudest)) {
                        phrase = "hey bixby"
                        voice = speakerPrint(json)
                    }
                }
                if (finished) loudest = 0
                soloLoudest = maxOf(soloLoudest, peak)
                val alone = solo
                val soloDone = alone != null && alone.acceptWaveForm(buffer, count)
                if (alone != null && soloDone) {
                    val said = JSONObject(alone.result)
                    val words = said.optJSONArray("result")
                    val confidences = (0 until (words?.length() ?: 0))
                        .map { words!!.getJSONObject(it).optDouble("conf", 0.0) }
                    if (phrase == null && WakeRule.acceptsSolo(said.optString("text"), confidences, soloLoudest)) {
                        phrase = "bixby"
                        voice = speakerPrint(said)
                        WakeRule.last = "Heard \"bixby\", loudness $soloLoudest."
                    }
                    soloLoudest = 0
                }
                // Extra, only in loud surroundings: there is no pause to end a sentence, so react
                // while it is still being heard. The checks above are unchanged for a quiet room.
                if (phrase == null && interrupts.isEmpty() && alone != null && WakeRule.noisy(recent)) {
                    val other = if (soloDone) null else JSONObject(alone.partialResult)
                    val main1 = WakeRule.noisyHit(json.optString(if (finished) "text" else "partial"))
                    val second = other != null && WakeRule.noisyHit(other.optString("partial"))
                    hits = if (main1 || second) hits + 1 else 0
                    // Heard twice in a row, so that a single stray guess does not wake it.
                    if (hits >= 2 || (finished && main1)) {
                        phrase = "bixby"
                        if (speaker != null) voice = speakerPrint(
                            if (main1 && finished) json else JSONObject((if (main1) speech else alone).finalResult))
                        WakeRule.last = "Heard \"bixby\" in loud surroundings."
                    }
                } else hits = 0
                if (phrase != null) {
                    val found = phrase
                    val print = voice
                    if (running) main.post { if (running) onWake(found, print) }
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
            solo?.close()
        }
    }

    private fun speakerPrint(json: JSONObject): FloatArray? =
        json.optJSONArray("spk")?.let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } }

    private companion object { const val RATE = 16000 }
}
