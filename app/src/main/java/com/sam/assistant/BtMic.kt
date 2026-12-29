package com.sam.assistant

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** Uses the microphone of a connected Bluetooth headset or neckband (Android 12 and newer). */
object BtMic {
    /** Id of the headset Sam asked for, or null while the phone's own mic is used. */
    private var chosen: Int? = null
    val active get() = chosen != null

    /** Call about once a second. Returns true when the mic to record from has just changed. */
    fun update(audio: AudioManager, wanted: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        return runCatching {
            val headset = if (wanted) audio.availableCommunicationDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            } else null
            val before = chosen
            if (headset == null) {
                if (before != null) audio.clearCommunicationDevice()
                chosen = null
            } else if (audio.communicationDevice?.id != headset.id) {
                chosen = if (audio.setCommunicationDevice(headset)) headset.id else null
            } else chosen = headset.id
            before != chosen
        }.getOrDefault(false)
    }
}
