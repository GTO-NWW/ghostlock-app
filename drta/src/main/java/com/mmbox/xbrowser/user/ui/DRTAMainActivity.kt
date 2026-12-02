package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import coil.load
import com.kmxs.reader.sdk.Shiply.Companion.checkupdate
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.RouterUtil
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import com.mmbox.xbrowser.user.util.PilotLineResolver
import com.mmbox.xbrowser.util.NetworkUtils
import com.mmbox.xbrowser.utils.CacheUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest

/**
 * 首页容器：首页 / 战绩 / 我的 三个 Tab。
 * 其他页面保持原有实现，暂不改动。
 */
class DRTAMainActivity : AppCompatActivity() {

    companion object {
        private const val TAG_HOME = "tab_home"
        private const val TAG_RECORDS = "tab_records"
        private const val TAG_PROFILE = "tab_profile"
        private const val STATE_TAB = "state_current_tab"

        // 静态变量，控制 App 启动后只自动弹一次
        private var hasCheckedUpdate = false
        private var dialogBannerShownAccount: String? = null

        const val TAB_HOME = 0
        const val TAB_RECORDS = 1
        const val TAB_PROFILE = 2
    }

    private val tabTags = listOf(TAG_HOME, TAG_RECORDS, TAG_PROFILE)
    private var currentTab = TAB_HOME

    private lateinit var tabViews: List<LinearLayoutTab>
    private lateinit var cardHome: HomeFragment
    private lateinit var cardRecords: RecordsFragment
    private lateinit var cardProfile: ProfileFragment

    private var currentDialogBanner: DialogBannerItem? = null

    private class LinearLayoutTab(
        val container: View,
        val icon: ImageView,
        val label: TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. 检查网络状态
        if (!NetworkUtils.isNetworkAvailable(this)) {
            startActivity(Intent(this, NetworkErrorActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        applyWindowInsets()
        setupTabs()
        setupFragments(savedInstanceState)

        // 2. 弹窗横幅
        lifecycleScope.launch {
            setupDialogBanner()
        }

        // 3. 自动检查更新（带防重复控制）
        if (!hasCheckedUpdate) {
            autoCheckUpdate()
        }

        // 4. 线路择优
        refreshLine()
    }

    /** 深色沉浸式：内容避开状态栏，底部导航避开手势条 */
    private fun applyWindowInsets() {
        val root = findViewById<View>(R.id.mainRoot)
        val bottomNav = findViewById<View>(R.id.bottomNav)
        val baseBottomPadding = (9 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            root.setPadding(0, bars.top, 0, 0)
            bottomNav.setPadding(0, baseBottomPadding, 0, baseBottomPadding + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun setupTabs() {
        tabViews = listOf(
            LinearLayoutTab(
                findViewById(R.id.tabHome),
                findViewById(R.id.ivTabHome),
                findViewById(R.id.tvTabHome)
            ),
            LinearLayoutTab(
                findViewById(R.id.tabRecords),
                findViewById(R.id.ivTabRecords),
                findViewById(R.id.tvTabRecords)
            ),
            LinearLayoutTab(
                findViewById(R.id.tabProfile),
                findViewById(R.id.ivTabProfile),
                findViewById(R.id.tvTabProfile)
            )
        )

        tabViews.forEachIndexed { index, tab ->
            tab.container.setOnClickListener { selectTab(index) }
        }
    }

    private fun setupFragments(savedInstanceState: Bundle?) {
        val fm = supportFragmentManager
        cardHome = fm.findFragmentByTag(TAG_HOME) as? HomeFragment ?: HomeFragment()
        cardRecords = fm.findFragmentByTag(TAG_RECORDS) as? RecordsFragment ?: RecordsFragment()
        cardProfile = fm.findFragmentByTag(TAG_PROFILE) as? ProfileFragment ?: ProfileFragment()

        val tab = savedInstanceState?.getInt(STATE_TAB, TAB_HOME) ?: TAB_HOME

        if (savedInstanceState == null) {
            fm.beginTransaction()
                .add(R.id.mainFragmentContainer, cardHome, TAG_HOME)
                .add(R.id.mainFragmentContainer, cardRecords, TAG_RECORDS)
                .add(R.id.mainFragmentContainer, cardProfile, TAG_PROFILE)
                .hide(cardRecords)
                .hide(cardProfile)
                .commitNow()
            currentTab = TAB_HOME
            updateTabVisuals()
        } else {
            currentTab = tab
            applyTabVisibility()
        }
    }

    override fun onStart() {
        super.onStart()
        notifyTabShown()
    }

    /** 供子页面切换到指定 Tab：0 首页 / 1 战绩 / 2 我的 */
    fun selectTab(index: Int) {
        val target = index.coerceIn(TAB_HOME, TAB_PROFILE)
        currentTab = target
        applyTabVisibility()
        updateTabVisuals()
        notifyTabShown()
    }

    private fun notifyTabShown() {
        when (currentTab) {
            TAB_HOME -> cardHome.onTabShown()
            TAB_RECORDS -> cardRecords.onTabShown()
            TAB_PROFILE -> cardProfile.onTabShown()
        }
    }

    private fun applyTabVisibility() {
        val fm = supportFragmentManager
        val fragments: List<Fragment> = listOf(cardHome, cardRecords, cardProfile)
        fm.beginTransaction().apply {
            fragments.forEach { fragment ->
                if (fragments.indexOf(fragment) == currentTab) show(fragment) else hide(fragment)
            }
        }.commitAllowingStateLoss()
    }

    private fun updateTabVisuals() {
        val selectedColor = Color.parseColor("#D6B778")
        val normalColor = Color.parseColor("#85878A")
        tabViews.forEachIndexed { index, tab ->
            val selected = index == currentTab
            val color = if (selected) selectedColor else normalColor
            tab.icon.imageTintList = ColorStateList.valueOf(color)
            tab.label.setTextColor(color)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_TAB, currentTab)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val platform = intent.getStringExtra("platform") ?: return
        if (platform.isEmpty()) {
            return
        }
        lifecycleScope.launch {
            delay(2000)
            RouterUtil.startPokerH5(platform)
        }
    }

    private fun refreshLine() {
        val exist = PilotApiBaseUrlStore.getSavedPilotBaseUrl()
        if (exist.isNullOrEmpty()) {
            return
        }
        lifecycleScope.launch {
            PilotLineResolver.syncBestLine(App.instance().consumerRepository)
        }
    }

    /**
     * 自动检查更新：仅比对版本号，有新版则跳转
     */
    private fun autoCheckUpdate() {
//        lifecycleScope.launch(Dispatchers.IO) {
//            val repository = App.instance().consumerRepository
//            repository.getAppVersion().onSuccess { versionInfo ->
//                val remoteVersionCode = versionInfo.version
//                    ?.replace(".", "")
//                    ?.toIntOrNull()
//                    ?: 0
//                val localVersionCode = getAppVersionCode()
//
//                if (remoteVersionCode > localVersionCode) {
//                    // 标记已检查，防止本次生命周期内再次弹出
//                    hasCheckedUpdate = true
//                    withContext(Dispatchers.Main) {
//                        startActivity(Intent(this@DRTAMainActivity, UpdateActivity::class.java))
//                    }
//                }
//            }
//        }
        checkupdate(false)
    }

    private fun getAppVersionCode(): Int {
        return try {
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode
            }
        } catch (e: Exception) {
            0
        }
    }

    // ---------------- 弹窗横幅 ----------------

    private suspend fun setupDialogBanner() {
        val account = currentAccountIdentifier()
        if (account.isBlank() || dialogBannerShownAccount == account) {
            return
        }
        val banners = readDialogBanners()
        val selected = banners.randomOrNull() ?: return
        val imageFile = prepareDialogBannerImage(selected, banners.map { it.picUrl }) ?: return
        dialogBannerShownAccount = account
        currentDialogBanner = selected

        val overlay = findViewById<View>(R.id.dialogBannerOverlay)
        val imageView = findViewById<ImageView>(R.id.ivDialogBanner)
        val closeButton = findViewById<View>(R.id.btnCloseDialogBanner)
        imageView.load(imageFile)
        imageView.setOnClickListener {
            currentDialogBanner?.let { item -> openDialogBannerLink(item) }
        }
        closeButton.setOnClickListener {
            overlay.visibility = View.GONE
        }
        overlay.visibility = View.VISIBLE
    }

    private suspend fun currentAccountIdentifier(): String {
        val tokenManager = com.mmbox.xbrowser.user.data.local.TokenManager(this)
        val profileEmail = tokenManager.profileEmailFlow.first().orEmpty()
        if (profileEmail.isNotBlank()) {
            return profileEmail
        }
        return tokenManager.usernameFlow.first().orEmpty()
    }

    private fun readDialogBanners(): List<DialogBannerItem> {
        val cache = CacheUtils.getInstance(this)
        val banners = cache.get<Array<DialogBannerItem>>("banner")?.toList().orEmpty()
        return banners.filter { it.position == "dialog" && it.picUrl.isNotBlank() }
    }

    private suspend fun prepareDialogBannerImage(
        selected: DialogBannerItem,
        picUrls: List<String>
    ): File? {
        return withContext(Dispatchers.IO) {
            val dir = File(cacheDir, "banner_dialog")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val expectedNames = picUrls.map { bannerImageFileName(it) }.toSet()
            dir.listFiles()?.forEach { file ->
                if (file.name !in expectedNames) {
                    file.delete()
                }
            }
            val file = File(dir, bannerImageFileName(selected.picUrl))
            if (file.exists() || downloadDialogBannerImage(selected.picUrl, file)) {
                file
            } else {
                null
            }
        }
    }

    private fun downloadDialogBannerImage(url: String, file: File): Boolean {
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

    private fun openDialogBannerLink(item: DialogBannerItem) {
        App.instance().consumerRepository.clickBannerAsync(item.id)
        openDialogBannerTarget(item)
    }

    private fun openDialogBannerTarget(item: DialogBannerItem) {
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
}

internal data class DialogBannerItem(
    val id: Long = 0L,
    val name: String = "",
    val picUrl: String = "",
    val position: String = "",
    val orderNum: Int? = null,
    val redirectType: String = "",
    val redirectAddress: String = "",
    val content: String = ""
)
