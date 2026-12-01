package com.mmbox.xbrowser.user.ui

import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.user.data.model.FuelBillingPolicyRow
import kotlinx.coroutines.launch

class FuelBillingPolicyActivity : AppCompatActivity() {

    private data class PlatformOption(val label: String, val value: String)

    private var platformOptions = emptyList<PlatformOption>()

    private val adapter = FuelBillingPolicyAdapter(emptyList())
    private lateinit var platformScrollView: HorizontalScrollView
    private lateinit var tabContainer: LinearLayout
    private var selectedPlatform: PlatformOption? = null
    private val platformCache = mutableMapOf<String, List<FuelBillingPolicyRow>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fuel_billing_policy)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        val rvPolicies = findViewById<RecyclerView>(R.id.rvPolicies)
        rvPolicies.layoutManager = LinearLayoutManager(this)
        rvPolicies.adapter = adapter

        platformScrollView = findViewById(R.id.svPlatform)
        tabContainer = findViewById(R.id.llPlatformTabs)
        loadPlatformOptions()
    }

    private fun renderPlatformTabs() {
        tabContainer.removeAllViews()
        platformOptions.forEachIndexed { index, option ->
            tabContainer.addView(buildPlatformTab(option, isLast = index == platformOptions.lastIndex))
            if (index != platformOptions.lastIndex) {
                tabContainer.addView(buildDivider())
            }
        }
        platformScrollView.post {
            val contentWidth = platformScrollView.width - platformScrollView.paddingLeft - platformScrollView.paddingRight
            if (contentWidth > 0) {
                tabContainer.minimumWidth = contentWidth
            }
        }
        updateTabStyles()
    }

    private fun buildPlatformTab(option: PlatformOption, isLast: Boolean): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply {
                marginEnd = if (isLast) 0 else dp(16)
            }
            setOnClickListener {
                if (selectedPlatform == option) return@setOnClickListener
                selectedPlatform = option
                updateTabStyles()
                loadData(option.value)
            }
            tag = option.value
        }

        val title = TextView(this).apply {
            text = option.label
            textSize = 16f
            setTextColor(Color.parseColor("#959AA7"))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            tag = "title"
        }
        val titleWidth = title.paint.measureText(option.label).toInt() + dp(12) + 1
        (root.layoutParams as LinearLayout.LayoutParams).width = maxOf(dp(52), titleWidth)

        val underline = View(this).apply {
            setBackgroundColor(Color.parseColor("#E9BD20"))
            alpha = 0f
            val params = LinearLayout.LayoutParams(dp(52), dp(3))
            params.topMargin = dp(7)
            layoutParams = params
            tag = "underline"
        }

        root.addView(title)
        root.addView(underline)
        return root
    }

    private fun buildDivider(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(24)).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            setBackgroundColor(Color.parseColor("#DBDEE6"))
        }
    }

    private fun updateTabStyles() {
        for (index in 0 until tabContainer.childCount) {
            val tab = tabContainer.getChildAt(index) as? LinearLayout ?: continue
            val isSelected = tab.tag == selectedPlatform?.value
            val title = tab.findViewWithTag<TextView>("title")
            val underline = tab.findViewWithTag<View>("underline")
            title?.setTextColor(Color.parseColor(if (isSelected) "#2A2E39" else "#9CA2AF"))
            underline?.alpha = if (isSelected) 1f else 0f
        }
    }

    private fun loadData(platform: String) {
        val progress = findViewById<View>(R.id.progress)
        val tableCard = findViewById<View>(R.id.layoutTableCard)
        val tableHeader = findViewById<View>(R.id.layoutTableHeader)
        val rvPolicies = findViewById<View>(R.id.rvPolicies)
        val tvNoData = findViewById<TextView>(R.id.tvNoDataCenter)

        val cachedRows = platformCache[platform]
        if (cachedRows != null) {
            adapter.updateData(cachedRows)
            val hasData = cachedRows.isNotEmpty()
            progress.visibility = View.GONE
            tableHeader.visibility = View.VISIBLE
            rvPolicies.visibility = if (hasData) View.VISIBLE else View.GONE
            tvNoData.visibility = if (hasData) View.GONE else View.VISIBLE
            if (hasData) {
                tableCard.setBackgroundResource(R.drawable.bg_fuel_billing_table_card)
            } else {
                tableCard.setBackgroundColor(Color.TRANSPARENT)
            }
            return
        }

        progress.visibility = View.VISIBLE
        tableCard.setBackgroundResource(R.drawable.bg_fuel_billing_table_card)
        tvNoData.visibility = View.GONE
        tableHeader.visibility = View.VISIBLE
        rvPolicies.visibility = View.VISIBLE
        adapter.updateData(emptyList())

        lifecycleScope.launch {
            val repo = (application as App).consumerRepository
            val result = repo.getFuelBillingPolicies(platform)

            progress.visibility = View.GONE

            result.onSuccess { rows ->
                platformCache[platform] = rows
                adapter.updateData(rows)
                val hasData = rows.isNotEmpty()
                tableHeader.visibility = View.VISIBLE
                rvPolicies.visibility = if (hasData) View.VISIBLE else View.GONE
                tvNoData.visibility = if (hasData) View.GONE else View.VISIBLE
                if (hasData) {
                    tableCard.setBackgroundResource(R.drawable.bg_fuel_billing_table_card)
                } else {
                    tableCard.setBackgroundColor(Color.TRANSPARENT)
                }
            }.onFailure { e ->
                adapter.updateData(emptyList())
                tableHeader.visibility = View.VISIBLE
                rvPolicies.visibility = View.GONE
                tvNoData.visibility = View.VISIBLE
                tableCard.setBackgroundColor(Color.TRANSPARENT)
                val errorMsg = e.message ?: getString(R.string.load_failed)
                if (!errorMsg.contains("计费策略不存在")) {
                    Toast.makeText(this@FuelBillingPolicyActivity, errorMsg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadPlatformOptions() {
        lifecycleScope.launch {
            val repo = (application as App).consumerRepository
            val result = repo.getGamePlatforms()
            result.onSuccess { platforms ->
                platformOptions = platforms.mapNotNull { platform ->
                    val value = platform.platform?.trim().orEmpty()
                    val originalLabel = platform.platformName?.trim().orEmpty()
                    val label = localizedPlatformName(originalLabel)
                    if (value.isEmpty() || label.isEmpty()) null else PlatformOption(label, value)
                }.distinctBy { it.value }
                selectedPlatform = platformOptions.firstOrNull()
                renderPlatformTabs()
                selectedPlatform?.let { loadData(it.value) } ?: showNoData()
            }.onFailure { e ->
                Toast.makeText(this@FuelBillingPolicyActivity, e.message ?: getString(R.string.get_game_platform_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun localizedPlatformName(platformName: String): String {
        if (platformName == "WePoker-H5") return "WePoker"
        if (AppLanguageStore.getLanguageTag(this) != AppLanguageStore.ENGLISH) {
            return platformName
        }
        return when (platformName) {
            "德扑之星" -> "DPZX"
            "红龙扑克" -> "RedDragon"
            else -> platformName
        }
    }

    private fun showNoData() {
        findViewById<View>(R.id.progress).visibility = View.GONE
        findViewById<View>(R.id.layoutTableCard).setBackgroundColor(Color.TRANSPARENT)
        findViewById<View>(R.id.layoutTableHeader).visibility = View.VISIBLE
        findViewById<View>(R.id.rvPolicies).visibility = View.GONE
        findViewById<TextView>(R.id.tvNoDataCenter).visibility = View.VISIBLE
        adapter.updateData(emptyList())
    }

    override fun onDestroy() {
        super.onDestroy()
        platformCache.clear()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
