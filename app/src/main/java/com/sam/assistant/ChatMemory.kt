package com.sam.assistant

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Conversations, kept only in the app's private storage until the user clears them. */
object ChatMemory {
    private const val LIMIT = 2000
    private fun file(context: Context) = File(context.filesDir, "chat_memory.jsonl")

    private fun read(context: Context): List<Recall.Entry> = runCatching {
        file(context).readLines().mapNotNull { line ->
            runCatching { JSONObject(line).let { Recall.Entry(it.getString("q"), it.getString("a")) } }.getOrNull()
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun add(context: Context, question: String, answer: String) {
        runCatching {
            val line = JSONObject().put("q", question).put("a", answer).put("t", System.currentTimeMillis()).toString()
            file(context).appendText(line + "\n")
            val lines = file(context).readLines()
            if (lines.size > LIMIT) file(context).writeText(lines.takeLast(LIMIT).joinToString("\n") + "\n")
        }
    }

    @Synchronized
    fun recall(context: Context, question: String, online: Boolean): String? =
        Recall.find(read(context), question, online)

    @Synchronized fun count(context: Context) = read(context).size
    @Synchronized fun clear(context: Context) { file(context).delete() }
}
