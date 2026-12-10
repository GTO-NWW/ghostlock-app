package com.mmbox.xbrowser.user.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import kotlinx.coroutines.launch

class RechargeHistoryActivity : AppCompatActivity() {

    private lateinit var adapter: RechargeRecordAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recharge_history)

        findViewById<View>(R.id.btnClose).setOnClickListener { finish() }
        // 浮层外的遮罩同样可关闭
        findViewById<View>(R.id.backdrop).setOnClickListener { finish() }
        val recyclerView = findViewById<RecyclerView>(R.id.rvRecords)
        recyclerView.layoutManager = LinearLayoutManager(this)

        adapter = RechargeRecordAdapter(emptyList())
        recyclerView.adapter = adapter

        loadData()
    }

    private fun loadData() {
        val rvRecords = findViewById<RecyclerView>(R.id.rvRecords)
        val tvEmptyHint = findViewById<TextView>(R.id.tvEmptyHint)

        lifecycleScope.launch {
            tvEmptyHint.text = getString(R.string.loading_records)
            tvEmptyHint.visibility = View.VISIBLE
            try {
                val repo = App.instance().consumerRepository
                val result = repo.getRechargeHistory()

                result.onSuccess { list ->
                    if (list.isNullOrEmpty()) {
                        rvRecords.visibility = View.GONE
                        tvEmptyHint.visibility = View.VISIBLE
                        tvEmptyHint.text = getString(R.string.no_recharge_records)
                    } else {
                        tvEmptyHint.visibility = View.GONE
                        rvRecords.visibility = View.VISIBLE
                        adapter.updateData(list)
                    }
                }.onFailure { e ->
                    Toast.makeText(this@RechargeHistoryActivity, getString(R.string.recharge_records_load_failed, e.message), Toast.LENGTH_SHORT).show()
                    tvEmptyHint.text = getString(R.string.no_recharge_records)
                }
            } catch (e: Exception) {
            }
        }
    }
}
