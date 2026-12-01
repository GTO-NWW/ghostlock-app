package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import com.mmbox.xbrowser.R

class RechargeSuccessActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recharge_success)

        supportActionBar?.hide()

        // 返回按钮
        findViewById<View>(R.id.btnBack).setOnClickListener {
            finish()
        }

        // 继续充值按钮
        findViewById<Button>(R.id.btnContinue).setOnClickListener {
            val intent = Intent(this, RechargeActivity::class.java)
            startActivity(intent)
            finish()
        }

        // 返回首页按钮
        findViewById<Button>(R.id.btnBackHome).setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
            finish()
        }
    }
}