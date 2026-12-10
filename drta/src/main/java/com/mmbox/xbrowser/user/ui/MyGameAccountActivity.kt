package com.mmbox.xbrowser.user.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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

    private val allPlatformOption by lazy { PlatformOption(getString(R.string.all), null) }
    private var platformOptions: List<PlatformOption> = emptyList()

    private val adapter = MyGameAccountAdapter(emptyList())
    private var allRows: List<MyGameAccountItem> = emptyList()
    private lateinit var selectedPlatform: PlatformOption
    private lateinit var platformTabContainer: LinearLayout
    private lateinit var tvLinkedTotal: TextView
    private lateinit var tvPlatformTotal: TextView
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

        tvLinkedTotal = findViewById(R.id.tvLinkedTotal)
        tvPlatformTotal = findViewById(R.id.tvPlatformTotal)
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
                textSize = 13f
                setBackgroundResource(R.drawable.bg_drta_segment_item)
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
            tv.setTextColor(Color.parseColor(if (selected) "#EFD8AA" else "#95959B"))
        }
    }

    private fun updateSummary(rows: List<MyGameAccountItem>) {
        tvLinkedTotal.text = rows.size.toString()
        val platformCount = rows
            .map { it.platform.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .size
        tvPlatformTotal.text = getString(R.string.platform_count_format, platformCount)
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
            val repo = App.instance().consumerRepository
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

}