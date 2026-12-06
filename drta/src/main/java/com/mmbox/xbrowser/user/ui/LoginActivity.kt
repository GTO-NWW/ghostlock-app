package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.dialog.SwitchLineDialog
import com.mmbox.xbrowser.util.DeviceUtil
import kotlinx.coroutines.launch


class LoginActivity : AppCompatActivity() {
    private val etPassword by lazy { findViewById<TextInputEditText>(R.id.etPassword) }
    private val etUsername by lazy { findViewById<TextInputEditText>(R.id.etUsername) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
//        BallManager.instance().setFloatPermission(this)
        setContentView(R.layout.activity_login)

        supportActionBar?.let {
            it.setDisplayHomeAsUpEnabled(true) // 显示返回箭头
            it.title = getString(R.string.login)
        }

        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvGoRegister = findViewById<TextView>(R.id.tvGoRegister)
        val tvLanguageSwitch = findViewById<TextView>(R.id.tvLanguageSwitch)
        val tvForgotPassword = findViewById<TextView>(R.id.tvForgotPassword)
        val tvSwitchLine = findViewById<TextView>(R.id.tvSwitchLine)
        val tvError = findViewById<TextView>(R.id.tvError)
        val progress = findViewById<ProgressBar>(R.id.progress)

        fun setLoading(loading: Boolean) {
            progress.visibility = if (loading) View.VISIBLE else View.GONE
            btnLogin.isEnabled = !loading
        }

        // 修改：移除显式的 <Intent?, ActivityResult?>，并简化写法
        val resultLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result: ActivityResult ->
            // result 本身就是非空的，通过 ResultCode 判断
            val code = result.resultCode
            val data = result.data ?: return@registerForActivityResult

            when (code) {
                IntentCode.LOGIN_2_FORGET,
                IntentCode.LOGIN_2_REGSITER -> {
                    onHandleActivityResult(data)
                }
            }
        }

        tvGoRegister.setOnClickListener {
            resultLauncher.launch(Intent(this, RegisterActivity::class.java))
        }

        tvLanguageSwitch.setOnClickListener {
            LanguagePickerDialog.show(this)
        }

        tvForgotPassword.setOnClickListener {
            resultLauncher.launch(Intent(this, ResetPasswordActivity::class.java))
        }

        tvSwitchLine.setOnClickListener {
            SwitchLineDialog(
                activity = this,
                scope = lifecycleScope,
                consumerRepository = App.instance().consumerRepository,
                onLineSwitched = { }
            ).show()
        }

        btnLogin.setOnClickListener {
            tvError.text = ""
            val email = etUsername.text?.toString()?.trim().orEmpty()
            val password = etPassword.text?.toString().orEmpty()

            if (email.isBlank() || password.isBlank()) {
                tvError.text = getString(R.string.username_password_required)
                return@setOnClickListener
            }

            setLoading(true)
            lifecycleScope.launch {
                val repo = App.instance().getAuthRepository()
                val result = repo.login(email, DeviceUtil.md5(password))
                setLoading(false)
                result.onSuccess {
                    // 保存登录的账号密码
                    startActivity(Intent(this@LoginActivity, DRTAMainActivity::class.java))
                    finish()
                }.onFailure { e ->
                    e.printStackTrace()
                    tvError.text = e.message ?: getString(R.string.login_failed)
                }
            }
        }
    }

    // 响应返回箭头的点击事件
    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun onHandleActivityResult(intent: Intent) {
        val email = intent.getStringExtra("email") ?: ""
        val password = intent.getStringExtra("password") ?: ""
        etUsername.setText(email)
        etPassword.setText(password)
    }
}
