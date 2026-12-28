package com.sam.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicNewsTest {
    @Test fun namedApp() {
        val song = Phrases.music("samsung music se guru k gaane chalao")!!
        assertEquals("com.sec.android.app.music", song.app)
        assertEquals("guru", song.query)
        assertEquals("com.google.android.youtube", Phrases.music("youtube pe arijit singh chalao")!!.app)
        assertEquals("arijit singh", Phrases.music("youtube pe arijit singh chalao")!!.query)
        assertEquals("com.spotify.music", Phrases.music("spotify se gaana chalao")!!.app)
        assertEquals("", Phrases.music("spotify se gaana chalao")!!.query)
        assertEquals("", Phrases.music("kesariya gaana chalao")!!.app)
        assertEquals(null, Phrases.music("youtube kholo"))
    }

    @Test fun newestHeadlinesFirst() {
        val rss = "<rss><item><title>Old &amp; gone</title><pubDate>Mon, 05 Jan 2026 10:00:00 GMT</pubDate></item>" +
            "<item><title>New</title><pubDate>Sun, 27 Dec 2026 10:00:00 GMT</pubDate></item></rss>"
        assertEquals(listOf("27 Dec 2026 | New", "5 Jan 2026 | Old & gone"), WebInfo.headlines(rss))
    }
}
