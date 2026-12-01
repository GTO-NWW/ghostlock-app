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

        findViewById<View>(R.id.btnBack).setOnClickListener {
            finish() // 关闭当前页面
        }
        val recyclerView = findViewById<RecyclerView>(R.id.rvRecords)
        recyclerView.layoutManager = LinearLayoutManager(this)

        adapter = RechargeRecordAdapter(emptyList())
        recyclerView.adapter = adapter

        loadData()
    }

    private fun loadData() {
        val rvRecords = findViewById<RecyclerView>(R.id.rvRecords)
        val llEmpty = findViewById<View>(R.id.llEmpty)
        val tvEmptyHint = findViewById<TextView>(R.id.tvEmptyHint)

        lifecycleScope.launch {
            tvEmptyHint.text = getString(R.string.loading_records)
            try {
                val repo = (application as App).consumerRepository
                val result = repo.getRechargeHistory()

                result.onSuccess { list ->
                    if (list.isNullOrEmpty()) {
                        rvRecords.visibility = View.GONE
                        llEmpty.visibility = View.VISIBLE
                        tvEmptyHint.text = getString(R.string.no_recharge_records)
                    } else {
                        llEmpty.visibility = View.GONE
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
