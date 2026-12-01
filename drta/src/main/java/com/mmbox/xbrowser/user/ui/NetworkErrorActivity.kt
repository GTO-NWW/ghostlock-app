package com.mmbox.xbrowser.user.ui

import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.widget.Button
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.util.NetworkUtils
import android.content.Intent
import android.widget.Toast

class NetworkErrorActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_network_error)

        findViewById<Button>(R.id.btnRetry).setOnClickListener {
            if (NetworkUtils.isNetworkAvailable(this)) {
                // 有网了，回首页
                startActivity(Intent(this, DRTAMainActivity::class.java))
                finish()
            } else {
                // 依然没网络,弹出提示框提醒
                Toast.makeText(this, getString(R.string.network_unavailable), Toast.LENGTH_SHORT).show()
            }
        }
    }
}
