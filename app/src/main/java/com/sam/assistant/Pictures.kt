package com.sam.assistant

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/** Makes a picture with the AI, saves it in the gallery and opens it. Blocking. */
object Pictures {
    fun create(context: Context, prompt: String, mime: String? = null, data: ByteArray? = null): String {
        if (SamSettings.apiKey(context).isBlank()) return "Pehle Settings me Gemini key daalo."
        if (Build.VERSION.SDK_INT < 29) return "Photo banana Android 10 ya naye phone par hi chalta hai."
        val picture = SamBrain.image(context, prompt, mime, data)
        val bytes = picture.data ?: return picture.error
        val uri = save(context, bytes, picture.mime) ?: return "Photo save nahi ho payi."
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, picture.mime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
        return "Photo ban gayi. Gallery ke Bixby folder me save hai."
    }

    @androidx.annotation.RequiresApi(29)
    private fun save(context: Context, bytes: ByteArray, mime: String): Uri? = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Sam_" + System.currentTimeMillis())
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Sam")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        uri
    }.getOrNull()
}
