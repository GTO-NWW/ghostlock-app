package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import com.mmbox.xbrowser.R

class ContactUsActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_contact_us)
        findViewById<View>(R.id.btnBack).setOnClickListener {
            finish() // 关闭当前页面
        }
        webView = findViewById(R.id.webView)
        setupWebView()

        webView.loadUrl("https://axon.drta.ai/isoha/contactus/contact_us.html")
    }

    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                // Telegram 唤起逻辑 (t.me 或 tg://)
                if (url.startsWith("tg:") || url.contains("t.me")) {
                    return try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        startActivity(intent)
                        true
                    } catch (e: Exception) {
                        // 如果唤起失败（没装TG），则强制跳转到下载页，走下方的浏览器逻辑
                        openInSystemBrowser("https://telegram.org/dl")
                        true
                    }
                }
                // 这里判断如果包含 telegram.org/dl
                if (url.contains("telegram.org/dl") || url.contains("download")) {
                    openInSystemBrowser(url)
                    return true
                }
                if (url.startsWith("http")) {
                    return false
                }

                return true
            }
        }
    }

    private fun openInSystemBrowser(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            // 确保通过系统浏览器打开，而不是在当前 App 内部
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            startActivity(intent)
        } catch (e: Exception) {
        }
    }

}
