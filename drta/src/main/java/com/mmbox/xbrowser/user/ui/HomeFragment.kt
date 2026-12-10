package com.mmbox.xbrowser.user.ui

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.cardview.widget.CardView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewpager2.widget.ViewPager2
import coil.load
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.BuildConfig
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.RouterUtil
import com.mmbox.xbrowser.poker.PokerPlatform
import com.mmbox.xbrowser.user.data.local.TokenManager
import com.mmbox.xbrowser.user.data.repository.ConsumerRepository
import com.mmbox.xbrowser.user.dialog.SwitchLineDialog
import com.mmbox.xbrowser.user.permission.DevicePermissionGate
import com.mmbox.xbrowser.utils.CacheUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest
import java.text.DecimalFormat
import java.util.Calendar
import java.util.Locale

class HomeFragment : Fragment() {

    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var tvBalanceValue: TextView
    private lateinit var tvTodayEfficiency: TextView
    private lateinit var tvTotalRecord: TextView
    private lateinit var tvGreeting: TextView
    private lateinit var tvAvatarLetter: TextView

    private val decimalFormat = DecimalFormat("#,##0.00")
    private val homeBannerSwitchHandler = Handler(Looper.getMainLooper())
    private var homeBannerPages: List<HomeBannerPage> = emptyList()
    private var currentHomeBannerIndex = 0
    private var homeBannerSwitchRunnable: Runnable? = null
    private var homeBannerPageChangeCallback: ViewPager2.OnPageChangeCallback? = null
    private var bannerReceiverRegistered = false

    private val bannerUpdatedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ConsumerRepository.ACTION_BANNER_UPDATED) {
                viewLifecycleOwner.lifecycleScope.launch {
                    setupHomeBanner()
                }
            }
        }
    }

    /**
     * 前台定位（精/粗）结果。Android 11+ 不允许和后台定位同一次申请，所以拿到前台授权后
     * 还要再起飞一次后台定位的申请。
     */
    private val foregroundLocationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onLocationPermissionResult()
        }

    /** 后台定位（「始终允许」）结果；系统在 Android 11+ 用整页 UI，回来时 [onResume] 也会兜一次。 */
    private val backgroundLocationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            onLocationPermissionResult()
        }

    private var pendingPlatform: String? = null

    /** 已发出、还没出结果的申请阶段；仅用于区分「前台刚给、该继续申请后台」和「这次被拒」。 */
    private var awaitingLocationStep: DevicePermissionGate.LocationStep? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        swipeRefreshLayout = view.findViewById(R.id.swipeRefreshLayout)
        swipeRefreshLayout.setColorSchemeColors(Color.parseColor("#D6B778"))
        swipeRefreshLayout.setProgressBackgroundColorSchemeColor(Color.parseColor("#141517"))
        swipeRefreshLayout.setOnRefreshListener { refreshDataFromApi() }

        tvBalanceValue = view.findViewById(R.id.tvBalanceValue)
        tvTodayEfficiency = view.findViewById(R.id.tvTodayEfficiency)
        tvTotalRecord = view.findViewById(R.id.tvTotalRecord)
        tvGreeting = view.findViewById(R.id.tvGreeting)
        tvAvatarLetter = view.findViewById(R.id.tvAvatarLetter)

        bindGreeting()
        setupVersionTag(view)
        setupMenus(view)
        setupGameEntries(view)

        view.findViewById<View>(R.id.ivUserAvatar).setOnClickListener {
            (activity as? DRTAMainActivity)?.selectTab(DRTAMainActivity.TAB_PROFILE)
        }
        view.findViewById<View>(R.id.cardTodayRecord).setOnClickListener {
            (activity as? DRTAMainActivity)?.selectTab(DRTAMainActivity.TAB_RECORDS)
        }
        view.findViewById<View>(R.id.cardOverallRecord).setOnClickListener {
            (activity as? DRTAMainActivity)?.selectTab(DRTAMainActivity.TAB_RECORDS)
        }
        view.findViewById<View>(R.id.btnRecharge).setOnClickListener {
            startActivity(Intent(requireContext(), RechargeActivity::class.java))
        }
        view.findViewById<View>(R.id.llBalanceLabel).setOnClickListener {
            startActivity(Intent(requireContext(), FuelBillingPolicyActivity::class.java))
        }

        val bannerFilter = IntentFilter(ConsumerRepository.ACTION_BANNER_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(
                bannerUpdatedReceiver, bannerFilter, Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            requireContext().registerReceiver(bannerUpdatedReceiver, bannerFilter)
        }
        bannerReceiverRegistered = true

        viewLifecycleOwner.lifecycleScope.launch {
            setupHomeBanner()
        }
    }

    /** Tab 被选中时刷新数据 */
    fun onTabShown() {
        if (!isAdded) {
            return
        }
        bindGreeting()
        refreshDataFromApi()
    }

    private fun bindGreeting() {
        val context = context ?: return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greetingRes = when {
            hour in 5..11 -> R.string.home_greeting_morning
            hour in 12..17 -> R.string.home_greeting_afternoon
            else -> R.string.home_greeting_evening
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val tokenManager = TokenManager(context.applicationContext)
            val profileEmail = tokenManager.profileEmailFlow.first().orEmpty()
            val email = if (profileEmail.isNotBlank()) {
                profileEmail
            } else {
                tokenManager.usernameFlow.first().orEmpty()
            }
            val nickName = tokenManager.nickNameFlow.first().orEmpty()
            val displayName = when {
                nickName.isNotBlank() -> nickName
                email.contains("@") -> email.substringBefore("@")
                email.isNotBlank() -> email
                else -> context.getString(R.string.default_nickname)
            }
            if (!isAdded) {
                return@launch
            }
            tvGreeting.text = getString(greetingRes, displayName)
            if (displayName.isNotEmpty()) {
                tvAvatarLetter.text = displayName.first().uppercase(Locale.getDefault())
            }
        }
    }

    private fun setupVersionTag(root: View) {
        root.findViewById<TextView>(R.id.tvVersionTag).text =
            getString(R.string.version_format, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

        val tvPoweredBy = root.findViewById<TextView>(R.id.tvPoweredBy)
        val poweredText = "Powered by DiorBrain"
        val spannable = SpannableString(poweredText)
        val brandStart = poweredText.indexOf("DiorBrain")
        val brandEnd = brandStart + "DiorBrain".length
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor("#C57E2F")),
            brandStart,
            brandEnd,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        tvPoweredBy.text = spannable
        tvPoweredBy.setOnClickListener { view ->
            view.animate()
                .scaleX(0.95f)
                .scaleY(0.95f)
                .setDuration(80)
                .withEndAction {
                    view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(80)
                        .start()

                    val browserIntent =
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://diorbrain.com"))
                    val chooserIntent =
                        Intent.createChooser(browserIntent, getString(R.string.choose_browser))
                    if (browserIntent.resolveActivity(requireContext().packageManager) != null) {
                        startActivity(chooserIntent)
                    } else {
                        Toast.makeText(
                            requireContext(),
                            R.string.browser_not_found,
                            Toast.LENGTH_SHORT
                        )
                            .show()
                    }
                }
                .start()
        }
    }

    private fun setupMenus(root: View) {
        bindMenuRow(
            root,
            R.id.menuDevicePermission,
            getString(R.string.device_permission),
            R.drawable.ic_drta_shield
        ) {
            startActivity(Intent(requireContext(), DevicePermissionActivity::class.java))
        }
        bindMenuRow(
            root,
            R.id.menuFuelBillingPolicy,
            getString(R.string.fuel_billing_policy),
            R.drawable.ic_drta_billing
        ) {
            startActivity(Intent(requireContext(), FuelBillingPolicyActivity::class.java))
        }
        bindMenuRow(
            root,
            R.id.menuLine,
            getString(R.string.change_line),
            R.drawable.ic_drta_line
        ) {
            openSwitchLine()
        }
    }

    private fun bindMenuRow(
        root: View,
        includeId: Int,
        title: String,
        iconRes: Int,
        onClick: () -> Unit
    ) {
        val row = root.findViewById<View>(includeId) ?: return
        row.findViewById<TextView>(R.id.menuTitle).text = title
        row.findViewById<ImageView>(R.id.menuIcon).setImageResource(iconRes)
        row.setOnClickListener { onClick() }
    }

    private fun setupGameEntries(root: View) {
        root.findViewById<View>(R.id.btnOpenWePoker).setOnClickListener {
            App.mixpanel(requireContext())
                .track(
                    "game_entry_clicked",
                    JSONObject(
                        mapOf(
                            "platform" to "android",
                            "game_platform" to PokerPlatform.WE,
                            "entry_point" to "home"
                        )
                    )
                )
            requestStartPermission(PokerPlatform.WE)
        }
        root.findViewById<View>(R.id.cardStar).setOnClickListener {
            requestStartPermission(PokerPlatform.STAR)
        }
        root.findViewById<View>(R.id.cardRd).setOnClickListener {
            requestStartPermission(PokerPlatform.RD)
        }
        root.findViewById<View>(R.id.cardAa).setOnClickListener {
            requestStartPermission(PokerPlatform.AA)
        }
    }

    /**
     * 启动前的定位门禁。定位不是一次能给全的：前台（精/粗）一次，后台（「始终允许」）再一次，
     * 申请哪一级由 [DevicePermissionGate.nextLocationStep] 回答，这里只负责起飞并在结果里接力。
     */
    private fun requestStartPermission(platform: String) {
        pendingPlatform = platform
        when (DevicePermissionGate.nextLocationStep()) {
            DevicePermissionGate.LocationStep.Granted -> startPendingGame()
            DevicePermissionGate.LocationStep.Foreground -> {
                awaitingLocationStep = DevicePermissionGate.LocationStep.Foreground
                foregroundLocationLauncher.launch(
                    DevicePermissionGate.foregroundLocationPermissions
                )
            }

            DevicePermissionGate.LocationStep.Background -> requestBackgroundLocation()
        }
    }

    private fun requestBackgroundLocation() {
        awaitingLocationStep = DevicePermissionGate.LocationStep.Background
        backgroundLocationLauncher.launch(DevicePermissionGate.backgroundLocationPermission)
    }

    /**
     * 申请结果统一在这里判定，不信任 launcher 的布尔值：Android 11+ 的后台定位弹的是系统整页，
     * 回调与回到页面（[onResume]）的先后在个别 ROM 上不一致，实际授权状态才是唯一依据。
     */
    private fun onLocationPermissionResult() {
        if (pendingPlatform.isNullOrEmpty()) {
            return
        }
        val awaited = awaitingLocationStep
        awaitingLocationStep = null
        when (DevicePermissionGate.nextLocationStep()) {
            DevicePermissionGate.LocationStep.Granted -> startPendingGame()

            /* 前台仍没给：这次就是被拒（前台对话框一次问全精/粗定位）。 */
            DevicePermissionGate.LocationStep.Foreground -> failPendingGame()

            /* 后台还缺：只有「刚给完前台」才继续递进，否则说明这次后台没给，不再原地重复弹框。 */
            DevicePermissionGate.LocationStep.Background ->
                if (awaited == DevicePermissionGate.LocationStep.Foreground) {
                    requestBackgroundLocation()
                } else {
                    failPendingGame()
                }
        }
    }

    /**
     * 后台定位的申请在 Android 11+ 是一整页系统 UI，个别 ROM 上回页面（onResume）会早于
     * 权限回调；这里只在「已经全给」时先把游戏起起来，没给全就交给回调判定，
     * 避免申请还在进行中就被误当成失败。
     */
    override fun onResume() {
        super.onResume()
        if (pendingPlatform != null && DevicePermissionGate.isLocationGranted) {
            startPendingGame()
        }
    }

    private fun startPendingGame() {
        val platform = pendingPlatform ?: return
        pendingPlatform = null
        awaitingLocationStep = null
        RouterUtil.startPokerH5(platform)
    }

    private fun failPendingGame() {
        pendingPlatform = null
        awaitingLocationStep = null
        if (!isAdded) {
            return
        }
        Toast.makeText(
            requireContext(),
            R.string.gps_permission_disabled,
            Toast.LENGTH_SHORT
        ).show()
    }


    private fun launch(componentName: String, label: String) {
        val intent = Intent().apply {
            setClassName(this@HomeFragment.context?.packageName ?: "", componentName)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this.context, "未找到 $label ($componentName)", Toast.LENGTH_LONG).show()
        }
    }

    private fun openSwitchLine() {
        SwitchLineDialog(
            activity = requireActivity() as androidx.appcompat.app.AppCompatActivity,
            scope = viewLifecycleOwner.lifecycleScope,
            consumerRepository = App.instance().consumerRepository,
            onLineSwitched = { }
        ).show()
    }

    private fun refreshDataFromApi() {
        if (!isAdded) {
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val repo = App.instance().consumerRepository
                val result = repo.getMainData()
                result.onSuccess { data ->
                    val balanceValue = data.fuelBalance ?: 0f
                    tvBalanceValue.text = decimalFormat.format(balanceValue)

                    val efficiencyValue = data.todayEfficiency ?: 0f
                    tvTodayEfficiency.text =
                        String.format(Locale.getDefault(), "%.2f", efficiencyValue)
                    tvTodayEfficiency.setTextColor(
                        colorForValue(efficiencyValue, Color.parseColor("#D6B778"))
                    )

                    val recordValue = data.overallRecord ?: 0f
                    val recordText = if (recordValue > 0) {
                        "+${String.format(Locale.getDefault(), "%.2f", recordValue)}"
                    } else {
                        String.format(Locale.getDefault(), "%.2f", recordValue)
                    }
                    tvTotalRecord.text = recordText
                    tvTotalRecord.setTextColor(
                        colorForValue(recordValue, Color.parseColor("#F1EFE9"))
                    )
                }.onFailure { e ->
                    Toast.makeText(requireContext(), e.message, Toast.LENGTH_SHORT).show()
                }

                val gameEntrance = repo.getGameEntrance()
                gameEntrance.onSuccess { data ->
                    com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore.saveAllGameEntrance(data)
                }
            } finally {
                swipeRefreshLayout.isRefreshing = false
            }
        }
    }

    private fun colorForValue(value: Float, neutralColor: Int): Int {
        return when {
            value > 0f -> Color.parseColor("#D6B778")
            value < 0f -> Color.parseColor("#8ABFAC")
            else -> neutralColor
        }
    }

    // ---------------- 首页横幅 ----------------

    private suspend fun setupHomeBanner() {
        if (!isAdded) {
            return
        }
        val context = requireContext()
        val banners = readHomeBanners(context)
        val bannerPages = prepareHomeBannerImages(banners)
        val bannerCard = view?.findViewById<CardView>(R.id.cardHomeBanner) ?: return
        val bannerPager = view?.findViewById<ViewPager2>(R.id.vpHomeBanner) ?: return
        val bannerIndicator = view?.findViewById<LinearLayout>(R.id.homeBannerIndicator) ?: return

        if (bannerPages.isEmpty()) {
            homeBannerPages = emptyList()
            currentHomeBannerIndex = 0
            homeBannerSwitchRunnable?.let { homeBannerSwitchHandler.removeCallbacks(it) }
            homeBannerSwitchRunnable = null
            bannerPager.adapter = null
            bannerIndicator.removeAllViews()
            bannerIndicator.visibility = View.GONE
            bannerCard.visibility = View.GONE
            return
        }

        homeBannerPages = bannerPages
        currentHomeBannerIndex = 0
        homeBannerSwitchRunnable?.let { homeBannerSwitchHandler.removeCallbacks(it) }
        homeBannerSwitchRunnable = null
        bannerPager.adapter = HomeBannerAdapter(bannerPages) { item -> openHomeBannerLink(item) }
        setupHomeBannerIndicator(bannerIndicator, bannerPages.size)
        homeBannerPageChangeCallback?.let { bannerPager.unregisterOnPageChangeCallback(it) }
        homeBannerPageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentHomeBannerIndex = position
                updateHomeBannerIndicator(bannerIndicator, position)
            }
        }
        bannerPager.registerOnPageChangeCallback(homeBannerPageChangeCallback!!)
        bannerCard.visibility = View.VISIBLE
        startHomeBannerAutoSwitch(bannerPager)
    }

    private fun setupHomeBannerIndicator(indicator: LinearLayout, pageCount: Int) {
        indicator.removeAllViews()
        indicator.visibility = if (pageCount > 1) View.VISIBLE else View.GONE
        if (pageCount <= 1) {
            return
        }
        repeat(pageCount) {
            indicator.addView(
                View(requireContext()),
                LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                })
        }
        updateHomeBannerIndicator(indicator, 0)
    }

    private fun updateHomeBannerIndicator(indicator: LinearLayout, selectedPosition: Int) {
        for (index in 0 until indicator.childCount) {
            indicator.getChildAt(index).background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(
                    if (index == selectedPosition) {
                        Color.WHITE
                    } else {
                        Color.argb(128, 255, 255, 255)
                    }
                )
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun readHomeBanners(context: Context): List<HomeBannerItem> {
        val cache = CacheUtils.getInstance(context)
        val banners = cache.get<Array<HomeBannerItem>>("banner")?.toList().orEmpty()
        return banners
            .filter { it.position == "home" && it.picUrl.isNotBlank() }
            .sortedBy { it.orderNum ?: Int.MAX_VALUE }
    }

    private suspend fun prepareHomeBannerImages(banners: List<HomeBannerItem>): List<HomeBannerPage> {
        val context = context ?: return emptyList()
        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "banner_home")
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
                if (file.exists() || downloadHomeBannerImage(item.picUrl, file)) {
                    HomeBannerPage(file, item)
                } else {
                    null
                }
            }
        }
    }

    private fun downloadHomeBannerImage(url: String, file: File): Boolean {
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

    private fun openHomeBannerLink(item: HomeBannerItem) {
        App.instance().consumerRepository.clickBannerAsync(item.id)
        openHomeBannerTarget(item)
    }

    private fun openHomeBannerTarget(item: HomeBannerItem) {
        if (item.redirectType == "externalLink") {
            val address = item.redirectAddress.trim()
            val url = if (address.startsWith("http://") || address.startsWith("https://")) {
                address
            } else {
                "https://$address"
            }
            startActivity(Intent(requireContext(), BannerWebActivity::class.java).apply {
                putExtra(BannerWebActivity.EXTRA_URL, url)
                putExtra(BannerWebActivity.EXTRA_TITLE, item.name)
            })
        }
        if (item.redirectType == "contentPage") {
            val html = item.content.trim()
            if (html.isEmpty()) {
                return
            }
            startActivity(Intent(requireContext(), BannerWebActivity::class.java).apply {
                putExtra(BannerWebActivity.EXTRA_HTML, html)
                putExtra(BannerWebActivity.EXTRA_TITLE, item.name)
            })
        }
    }

    private fun startHomeBannerAutoSwitch(bannerPager: ViewPager2) {
        if (homeBannerPages.size <= 1) {
            return
        }
        homeBannerSwitchRunnable?.let { homeBannerSwitchHandler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                val nextIndex = (currentHomeBannerIndex + 1) % homeBannerPages.size
                bannerPager.setCurrentItem(nextIndex, true)
                homeBannerSwitchHandler.postDelayed(this, 5000)
            }
        }
        homeBannerSwitchRunnable = runnable
        homeBannerSwitchHandler.postDelayed(runnable, 5000)
    }

    override fun onDestroyView() {
        homeBannerSwitchRunnable?.let { homeBannerSwitchHandler.removeCallbacks(it) }
        homeBannerSwitchRunnable = null
        view?.findViewById<ViewPager2>(R.id.vpHomeBanner)?.let { pager ->
            homeBannerPageChangeCallback?.let { pager.unregisterOnPageChangeCallback(it) }
        }
        homeBannerPageChangeCallback = null
        if (bannerReceiverRegistered) {
            requireContext().unregisterReceiver(bannerUpdatedReceiver)
            bannerReceiverRegistered = false
        }
        super.onDestroyView()
    }

    private class HomeBannerAdapter(
        private val pages: List<HomeBannerPage>,
        private val onBannerClick: (HomeBannerItem) -> Unit
    ) : RecyclerView.Adapter<HomeBannerAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val imageView = ImageView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.TRANSPARENT)
            }
            return ViewHolder(imageView)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val imageView = holder.itemView as ImageView
            val page = pages[position]
            imageView.load(page.imageFile)
            imageView.setOnClickListener {
                onBannerClick(page.item)
            }
        }

        override fun getItemCount(): Int = pages.size
    }
}

internal data class HomeBannerPage(
    val imageFile: File,
    val item: HomeBannerItem
)

internal data class HomeBannerItem(
    val id: Long = 0L,
    val name: String = "",
    val picUrl: String = "",
    val position: String = "",
    val orderNum: Int? = null,
    val redirectType: String = "",
    val redirectAddress: String = "",
    val content: String = ""
)
