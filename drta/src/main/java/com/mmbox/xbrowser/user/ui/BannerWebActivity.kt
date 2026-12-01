package com.mmbox.xbrowser.user.ui

import android.graphics.Color
import android.os.Bundle
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import com.mmbox.xbrowser.R
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

class BannerWebActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val url = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
        val encodedHtml = intent.getStringExtra(EXTRA_HTML)?.trim().orEmpty()
        val pageTitle = intent.getStringExtra(EXTRA_TITLE)?.trim().orEmpty()
        val html = if (encodedHtml.isNotEmpty()) {
            runCatching {
                val bytes = Base64.decode(encodedHtml, Base64.DEFAULT)
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrNull()
        } else {
            null
        }
        if (encodedHtml.isNotEmpty() && html.isNullOrEmpty()) {
            finish()
            return
        }
        if (html == null && !url.startsWith("http://") && !url.startsWith("https://")) {
            finish()
            return
        }

        val webView = WebView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true
        }
        val topBar = RelativeLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            )
        }
        val backButton = ImageView(this).apply {
            id = android.R.id.button1
            setImageResource(R.drawable.ic_back)
            contentDescription = getString(R.string.back)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            val selectableBackground = TypedValue()
            theme.resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless,
                selectableBackground,
                true
            )
            setBackgroundResource(selectableBackground.resourceId)
            layoutParams = RelativeLayout.LayoutParams(dp(40), dp(40)).apply {
                addRule(RelativeLayout.CENTER_VERTICAL)
                addRule(RelativeLayout.ALIGN_PARENT_START)
            }
            setOnClickListener {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        }
        val titleView = TextView(this).apply {
            text = pageTitle
            setTextColor(Color.rgb(51, 51, 51))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                addRule(RelativeLayout.CENTER_IN_PARENT)
            }
        }
        topBar.addView(backButton)
        topBar.addView(titleView)
        root.addView(topBar)
        root.addView(
            webView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        setContentView(root)

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true

        webView.webViewClient = WebViewClient()
        if (html != null) {
            val styledHtml = """
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    body { font-size: 14px; padding: 15px; }
                    img { max-width: 100%; height: auto; }
                </style>
                $html
            """.trimIndent()
            webView.loadDataWithBaseURL(null, styledHtml, "text/html", "UTF-8", null)
        } else {
            webView.loadUrl(url)
        }
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_HTML = "extra_html"
        const val EXTRA_TITLE = "extra_title"
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
