package com.mmbox.xbrowser.user.ui

import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.user.data.model.MyGameAccountItem
import kotlinx.coroutines.launch

class MyGameAccountActivity : AppCompatActivity() {

    private data class PlatformOption(val label: String, val value: String?)

    private data class SummaryItem(
        val label: String,
        val count: Int,
        val isTotal: Boolean = false
    )

    private val allPlatformOption by lazy { PlatformOption(getString(R.string.all), null) }
    private var platformOptions: List<PlatformOption> = emptyList()

    private val adapter = MyGameAccountAdapter(emptyList())
    private var allRows: List<MyGameAccountItem> = emptyList()
    private lateinit var selectedPlatform: PlatformOption
    private lateinit var platformTabContainer: LinearLayout
    private lateinit var summaryScrollView: View
    private lateinit var summaryItemContainer: LinearLayout
    private val platformTabViews = mutableListOf<TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_my_game_account)
        selectedPlatform = allPlatformOption
        platformOptions = listOf(allPlatformOption)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<RecyclerView>(R.id.rvAccounts).apply {
            layoutManager = LinearLayoutManager(this@MyGameAccountActivity)
            adapter = this@MyGameAccountActivity.adapter
        }

        summaryScrollView = findViewById(R.id.summaryScrollView)
        summaryItemContainer = findViewById(R.id.layoutSummaryItems)
        updateSummary(emptyList())
        setupPlatformTabs()
        loadData()
    }

    private fun setupPlatformTabs() {
        platformTabContainer = findViewById(R.id.layoutPlatformTabs)
        renderPlatformTabs()
    }

    private fun renderPlatformTabs() {
        platformTabContainer.removeAllViews()
        platformTabViews.clear()
        platformOptions.forEach { option ->
            val tab = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1f
                )
                gravity = android.view.Gravity.CENTER
                text = option.label
                textSize = 15f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setOnClickListener {
                if (selectedPlatform == option) return@setOnClickListener
                selectedPlatform = option
                updatePlatformTabSelection()
                applyFilter()
            }
            }
            platformTabContainer.addView(tab)
            platformTabViews.add(tab)
        }
        updatePlatformTabSelection()
    }

    private fun updatePlatformTabSelection() {
        platformTabViews.forEachIndexed { index, tv ->
            val selected = platformOptions[index] == selectedPlatform
            tv.isSelected = selected
            tv.setTextColor(Color.parseColor(if (selected) "#2C2C2C" else "#5A5A66"))
            tv.setBackgroundResource(
                if (selected) R.drawable.bg_platform_tab_selected else R.drawable.bg_platform_tab_unselected
            )
        }
    }

    private fun updateSummary(rows: List<MyGameAccountItem>) {
        val items = mutableListOf(SummaryItem(label = getString(R.string.total_account), count = rows.size, isTotal = true))
        platformOptions.drop(1).forEach { platform ->
            val value = platform.value ?: return@forEach
            items.add(
                SummaryItem(
                    label = platform.label,
                    count = rows.count { it.platform.equals(value, ignoreCase = true) }
                )
            )
        }
        renderSummary(items)
    }

    private fun renderSummary(items: List<SummaryItem>) {
        summaryItemContainer.removeAllViews()
        // 平台超过 3 个时使用固定宽度项，让顶部统计区域横向滚动。
        val scrollable = items.count { !it.isTotal } > 3
        summaryScrollView.isHorizontalScrollBarEnabled = false
        summaryItemContainer.layoutParams = summaryItemContainer.layoutParams.apply {
            width = if (scrollable) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        }

        items.forEachIndexed { index, item ->
            summaryItemContainer.addView(createSummaryItem(item, scrollable))
            if (index != items.lastIndex) {
                summaryItemContainer.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(1), dp(58))
                    setBackgroundColor(Color.parseColor("#6D7180"))
                })
            }
        }
    }

    private fun createSummaryItem(item: SummaryItem, scrollable: Boolean): View {
        return LinearLayout(this).apply {
            gravity = if (item.isTotal) android.view.Gravity.CENTER_VERTICAL else android.view.Gravity.CENTER
            orientation = LinearLayout.VERTICAL
            layoutParams = if (scrollable) {
                LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.MATCH_PARENT)
            } else {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            }
            setPadding(dp(6), 0, dp(6), 0)

            addView(TextView(this@MyGameAccountActivity).apply {
                text = item.count.toString()
                setTextColor(Color.parseColor(if (item.isTotal) "#F8CE36" else "#F5F5F7"))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = if (item.isTotal) android.view.Gravity.START else android.view.Gravity.CENTER
                maxLines = 1
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 18, 36, 1, TypedValue.COMPLEX_UNIT_SP)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            addView(TextView(this@MyGameAccountActivity).apply {
                text = item.label
                setTextColor(Color.parseColor("#E5E5E7"))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = if (item.isTotal) android.view.Gravity.START else android.view.Gravity.CENTER
                maxLines = 1
                TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(3)
                }
            })
        }
    }

    private fun applyFilter() {
        val filtered = if (selectedPlatform.value == null) {
            allRows
        } else {
            allRows.filter { row ->
                row.platform.equals(selectedPlatform.value, ignoreCase = true)
            }
        }
        adapter.updateData(filtered)
        findViewById<TextView>(R.id.tvNoDataCenter).visibility =
            if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun loadData() {
        val progress = findViewById<View>(R.id.progress)
        progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val repo = (application as App).consumerRepository
            repo.getGamePlatforms().onSuccess { platforms ->
                platformOptions = listOf(allPlatformOption) + platforms.mapNotNull { platform ->
                    val value = platform.platform?.trim().orEmpty()
                    val originalLabel = platform.platformName?.trim().orEmpty()
                    val label = localizedPlatformName(originalLabel)
                    if (value.isEmpty() || label.isEmpty()) null else PlatformOption(label, value)
                }.distinctBy { it.value }
                if (platformOptions.none { it == selectedPlatform }) {
                    selectedPlatform = allPlatformOption
                }
                renderPlatformTabs()
                updateSummary(allRows)
            }.onFailure { e ->
                Toast.makeText(this@MyGameAccountActivity, e.message ?: getString(R.string.get_game_platform_failed), Toast.LENGTH_SHORT).show()
            }
            val allResult = repo.getMyGameAccount(platform = null)
            progress.visibility = View.GONE

            allResult.onSuccess { data ->
                allRows = data.rows
                updateSummary(allRows)
                applyFilter()
            }.onFailure { e ->
                allRows = emptyList()
                updateSummary(allRows)
                applyFilter()
                Toast.makeText(this@MyGameAccountActivity, e.message ?: getString(R.string.load_failed), Toast.LENGTH_SHORT).show()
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

    override fun onDestroy() {
        super.onDestroy()
        allRows = emptyList()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
