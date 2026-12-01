package com.mmbox.xbrowser.user.ui

import android.content.Context
import android.content.Intent
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.util.DeviceUtil
import kotlinx.coroutines.launch

class ResetPasswordActivity : AppCompatActivity() {

    private lateinit var btnSendCode: Button
    private lateinit var btnConfirm: Button

    private lateinit var etEmail: EditText
    private lateinit var etCode: EditText
    private lateinit var etPassword1: TextInputEditText
    private lateinit var etPassword2: TextInputEditText

    private lateinit var tvBack: TextView
    private lateinit var tvError: TextView
    private lateinit var progress: ProgressBar

    private var countDownTimer: CountDownTimer? = null

    private val prefs by lazy {
        getSharedPreferences("reset_verify_code_timer", Context.MODE_PRIVATE)
    }

    private val KEY_EXPIRE_TIME = "expire_time"
    private val COUNTDOWN = 60_000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reset_password)

        initViews()
        setupHeaderBlur()
        restoreTimer()
        setupListeners()
    }

    private fun initViews() {
        etEmail = findViewById(R.id.etEmail)
        etCode = findViewById(R.id.etCode)
        etPassword1 = findViewById(R.id.etPassword1)
        etPassword2 = findViewById(R.id.etPassword2)

        btnSendCode = findViewById(R.id.btnSendCode)
        btnConfirm = findViewById(R.id.btnConfirm)

        tvBack = findViewById(R.id.tvBack)
        tvError = findViewById(R.id.tvError)
        progress = findViewById(R.id.progress)
    }

    private fun setupHeaderBlur() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val imageView = findViewById<ImageView>(R.id.iv_reset_bg)
            val blurEffect = RenderEffect.createBlurEffect(
                20f,
                20f,
                Shader.TileMode.CLAMP
            )
            imageView.setRenderEffect(blurEffect)
        }
    }

    private fun setupListeners() {
        tvBack.setOnClickListener {
            finish()
        }

        btnSendCode.setOnClickListener {
            if (!btnSendCode.isEnabled) return@setOnClickListener

            val email = etEmail.text?.toString()?.trim().orEmpty()
            if (email.isBlank()) {
                tvError.text = getString(R.string.email_address_required)
                return@setOnClickListener
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                tvError.text = getString(R.string.email_address_invalid)
                return@setOnClickListener
            }

            tvError.text = ""
            lifecycleScope.launch {
                val repo = (application as App).getAuthRepository()
                val result = repo.sendCodeWhenReset(email)
                result.onSuccess {
                    tvError.text = getString(R.string.verification_code_sent_check)
                    startTimer()
                }.onFailure { e ->
                    tvError.text = e.message ?: getString(R.string.send_code_failed)
                }
            }
        }

        btnConfirm.setOnClickListener {
            tvError.text = ""

            val email = etEmail.text?.toString()?.trim().orEmpty()
            val code = etCode.text?.toString()?.trim().orEmpty()
            val pwd1 = etPassword1.text?.toString()?.trim().orEmpty()
            val pwd2 = etPassword2.text?.toString()?.trim().orEmpty()

            if (email.isBlank()) {
                tvError.text = getString(R.string.email_address_required)
                return@setOnClickListener
            }
            if (code.isBlank()) {
                tvError.text = getString(R.string.verification_code_required)
                return@setOnClickListener
            }
            if (pwd1.isBlank() || pwd2.isBlank()) {
                tvError.text = getString(R.string.new_password_required)
                return@setOnClickListener
            }
            if (pwd1 != pwd2) {
                tvError.text = getString(R.string.password_mismatch)
                return@setOnClickListener
            }

            setLoading(true)
            lifecycleScope.launch {
                val repo = (application as App).getAuthRepository()
                val result = repo.resetPassword(
                    email = email,
                    code = code,
                    password = DeviceUtil.md5(pwd1)
                )
                setLoading(false)

                result.onSuccess {
                    val data = Intent().apply {
                        putExtra("email", email)
                        putExtra("password", pwd1)
                    }
                    setResult(IntentCode.LOGIN_2_REGSITER, data)
                    finish()
                }.onFailure { e ->
                    tvError.text = e.message ?: getString(R.string.reset_password_failed)
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
        btnConfirm.isEnabled = !loading
    }

    private fun startTimer() {
        countDownTimer?.cancel()

        val expireTime = System.currentTimeMillis() + COUNTDOWN
        prefs.edit().putLong(KEY_EXPIRE_TIME, expireTime).apply()

        btnSendCode.isEnabled = false
        btnSendCode.alpha = 0.6f
        btnSendCode.setTextColor(Color.parseColor("#F1F1F1"))
        btnSendCode.text = getString(R.string.resend_verification_code, 60)

        countDownTimer = object : CountDownTimer(COUNTDOWN, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val seconds = millisUntilFinished / 1000
                btnSendCode.text = getString(R.string.resend_verification_code, seconds)
            }

            override fun onFinish() {
                btnSendCode.text = getString(R.string.send_verification_code)
                btnSendCode.isEnabled = true
                btnSendCode.alpha = 1f
                btnSendCode.setTextColor(Color.WHITE)
                prefs.edit().remove(KEY_EXPIRE_TIME).apply()
            }
        }.start()
    }

    private fun restoreTimer() {
        val expireTime = prefs.getLong(KEY_EXPIRE_TIME, 0)
        val remain = expireTime - System.currentTimeMillis()

        if (remain > 0) {
            btnSendCode.isEnabled = false
            btnSendCode.alpha = 0.6f
            btnSendCode.setTextColor(Color.parseColor("#F1F1F1"))

            countDownTimer = object : CountDownTimer(remain, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    val seconds = millisUntilFinished / 1000
                    btnSendCode.text = getString(R.string.resend_verification_code, seconds)
                }

                override fun onFinish() {
                    btnSendCode.text = getString(R.string.send_verification_code)
                    btnSendCode.isEnabled = true
                    btnSendCode.alpha = 1f
                    btnSendCode.setTextColor(Color.WHITE)
                    prefs.edit().remove(KEY_EXPIRE_TIME).apply()
                }
            }.start()
        } else {
            btnSendCode.text = getString(R.string.send_verification_code)
            btnSendCode.isEnabled = true
            btnSendCode.alpha = 1f
            btnSendCode.setTextColor(Color.WHITE)
        }
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        super.onDestroy()
    }
}
