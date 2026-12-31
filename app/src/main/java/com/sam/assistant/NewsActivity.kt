package com.sam.assistant

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

data class NewsStory(val label: String, val title: String, val link: String)

/** The news from the notifications, read without leaving the app. */
class NewsActivity : Activity() {
    private var reader: WebView? = null

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Look.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(getColor(color))
    }

    private fun list() {
        reader?.destroy()
        reader = null
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(32)) }
        page.addView(text("News", 26f, R.color.primary_text).apply { setTypeface(typeface, Typeface.BOLD) })
        val stories = Auto.stories(this)
        if (stories.isEmpty()) page.addView(text("अभी कोई खबर नहीं है।", 16f, R.color.secondary_text))
        stories.forEach { story ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setBackgroundResource(R.drawable.bg_message_composer)
                isClickable = true
                setOnClickListener { open(story.link) }
            }
            card.addView(text(story.label, 13f, R.color.home_accent))
            card.addView(text(story.title, 16f, R.color.primary_text))
            page.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(page) })
    }

    private fun open(link: String) {
        val view = WebView(this)
        // Google News links move to the newspaper's page with a script.
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.webViewClient = object : WebViewClient() {
            // Web pages stay here; links that would start other apps are ignored.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.url.scheme !in setOf("http", "https")
        }
        reader = view
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(text("‹  News", 18f, R.color.home_accent).apply {
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setOnClickListener { list() }
            })
            addView(view as View, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        view.loadUrl(link)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = reader
        when {
            view == null -> @Suppress("DEPRECATION") super.onBackPressed()
            view.canGoBack() -> view.goBack()
            else -> list()
        }
    }

    override fun onDestroy() { reader?.destroy(); reader = null; super.onDestroy() }
}
