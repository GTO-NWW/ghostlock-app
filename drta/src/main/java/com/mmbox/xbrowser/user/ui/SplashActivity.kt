package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import coil.load
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.util.NetworkUtils
import com.mmbox.xbrowser.utils.CacheUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest

class SplashActivity : AppCompatActivity() {
    private val bannerSwitchHandler = Handler(Looper.getMainLooper())
    private var startBannerPages: List<StartBannerPage> = emptyList()
    private var currentBannerIndex = 0
    private var bannerSwitchRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 检查网络是否正常,不正常就跳到 NetworkError 页面去
        if (!NetworkUtils.isNetworkAvailable(this)) {
            val intent = Intent(this, NetworkErrorActivity::class.java)
            startActivity(intent)
            // 关闭当前页面，防止用户进入主界面
            finish()
            return
        }

        window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        window.statusBarColor = Color.TRANSPARENT

        setContentView(R.layout.activity_splash)

        findViewById<View>(R.id.btn_login_splash)?.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }

        findViewById<View>(R.id.tv_register_link)?.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        findViewById<View>(R.id.tv_language_switch)?.setOnClickListener {
            LanguagePickerDialog.show(this)
        }

        lifecycleScope.launch {
            val app = application as App
            val bannerResult = app.consumerRepository.fetchAndCacheBanner(this@SplashActivity)
            setupStartBannerBackground()

            val silentLoginResult = app.authRepository.trySilentLoginIfNeeded()
            val loggedIn = silentLoginResult.getOrDefault(false)
            if (loggedIn) {
                // 已登录：直接去首页
//                startActivity(Intent(this@SplashActivity, MainActivity::class.java))
                startActivity(Intent(this@SplashActivity, DevicePermissionActivity::class.java))
                finish()
            }
        }
    }

    override fun onDestroy() {
        bannerSwitchRunnable?.let { bannerSwitchHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    private suspend fun setupStartBannerBackground() {
        val banners = readStartBanners()
        val bannerPages = prepareStartBannerImages(banners)
        if (bannerPages.isEmpty()) {
            return
        }

        startBannerPages = bannerPages
        currentBannerIndex = 0
        val bannerPager = findViewById<ViewPager2>(R.id.vp_start_banner)
        bannerPager.adapter = StartBannerAdapter(bannerPages) { item ->
            openBannerLink(item)
        }
        bannerPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentBannerIndex = position
            }
        })
        startBannerAutoSwitch(bannerPager)
    }

    private fun readStartBanners(): List<StartBannerItem> {
        val cache = CacheUtils.getInstance(this)
        val banners = cache.get<Array<StartBannerItem>>("banner")?.toList().orEmpty()
        return banners
            .filter { it.position == "start" && it.picUrl.isNotBlank() }
            .sortedBy { it.orderNum ?: Int.MAX_VALUE }
    }

    private suspend fun prepareStartBannerImages(banners: List<StartBannerItem>): List<StartBannerPage> {
        return withContext(Dispatchers.IO) {
            val dir = File(cacheDir, "banner_start")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val picUrls = banners.map { it.picUrl }
            val expectedNames = picUrls.map { bannerImageFileName(it) }.toSet()
            dir.listFiles()?.forEach { file ->
                if (file.name !in expectedNames) {
                    file.delete()
                }
            }
            banners.mapNotNull { item ->
                val file = File(dir, bannerImageFileName(item.picUrl))
                if (file.exists() || downloadBannerImage(item.picUrl, file)) {
                    StartBannerPage(file, item)
                } else {
                    null
                }
            }
        }
    }

    private fun downloadBannerImage(url: String, file: File): Boolean {
        return runCatching {
            val tmpFile = File(file.parentFile, "${file.name}.tmp")
            URL(url).openStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (file.exists()) {
                file.delete()
            }
            tmpFile.renameTo(file)
        }.getOrDefault(false)
    }

    private fun bannerImageFileName(url: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun openBannerLink(item: StartBannerItem) {
        (application as App).consumerRepository.clickBannerAsync(item.id)
        openBannerTarget(item)
    }

    private fun openBannerTarget(item: StartBannerItem) {
        if (item.redirectType == "externalLink") {
            val address = item.redirectAddress.trim()
            val url = if (address.startsWith("http://") || address.startsWith("https://")) {
                address
            } else {
                "https://$address"
            }
            startActivity(Intent(this, BannerWebActivity::class.java).apply {
                putExtra(BannerWebActivity.EXTRA_URL, url)
                putExtra(BannerWebActivity.EXTRA_TITLE, item.name)
            })
        }
        if (item.redirectType == "contentPage") {
            val html = item.content.trim()
            if (html.isEmpty()) {
                return
            }
            startActivity(Intent(this, BannerWebActivity::class.java).apply {
                putExtra(BannerWebActivity.EXTRA_HTML, html)
                putExtra(BannerWebActivity.EXTRA_TITLE, item.name)
            })
        }
    }

    private fun startBannerAutoSwitch(bannerPager: ViewPager2) {
        val pageCount = startBannerPages.size + 1
        if (pageCount <= 1) {
            return
        }
        bannerSwitchRunnable?.let { bannerSwitchHandler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                val nextIndex = (currentBannerIndex + 1) % pageCount
                bannerPager.setCurrentItem(nextIndex, true)
                bannerSwitchHandler.postDelayed(this, 5000)
            }
        }
        bannerSwitchRunnable = runnable
        bannerSwitchHandler.postDelayed(runnable, 5000)
    }

    private class StartBannerAdapter(
        private val pages: List<StartBannerPage>,
        private val onBannerClick: (StartBannerItem) -> Unit
    ) : RecyclerView.Adapter<StartBannerAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val imageView = ImageView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            return ViewHolder(imageView)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val imageView = holder.itemView as ImageView
            if (position == pages.size) {
                imageView.load(R.drawable.bg_splash)
                imageView.setOnClickListener(null)
            } else {
                val page = pages[position]
                imageView.load(page.imageFile)
                imageView.setOnClickListener {
                    onBannerClick(page.item)
                }
            }
        }

        override fun getItemCount(): Int = pages.size + 1
    }
}

private data class StartBannerPage(
    val imageFile: File,
    val item: StartBannerItem
)

private data class StartBannerItem(
    val id: Long = 0L,
    val name: String = "",
    val picUrl: String = "",
    val position: String = "",
    val orderNum: Int? = null,
    val redirectType: String = "",
    val redirectAddress: String = "",
    val content: String = ""
)
