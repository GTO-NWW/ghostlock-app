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
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.util.DeviceUtil
import kotlinx.coroutines.launch
import org.json.JSONObject

class RegisterActivity : AppCompatActivity() {

    private lateinit var btnSendCode: Button
    private lateinit var btnRegister: Button

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etNick: EditText
    private lateinit var etCode: EditText

    private lateinit var tvError: TextView
    private lateinit var progress: ProgressBar

    private var countDownTimer: CountDownTimer? = null

    private val prefs by lazy {
        getSharedPreferences("verify_code_timer", Context.MODE_PRIVATE)
    }

    private val KEY_EXPIRE_TIME = "expire_time"
    private val COUNTDOWN = 60_000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        initViews()
        setupHeaderBlur()
        restoreTimer()
        setupListeners()
    }

    private fun initViews() {

        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        etNick = findViewById(R.id.etNick)
        etCode = findViewById(R.id.etCode)

        btnRegister = findViewById(R.id.btnRegister)
        btnSendCode = findViewById(R.id.btnSendCode)

        tvError = findViewById(R.id.tvError)
        progress = findViewById(R.id.progress)

        findViewById<TextView>(R.id.tvBackToLogin).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun setupHeaderBlur() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {

            val imageView = findViewById<ImageView>(R.id.iv_reg_header)

            val blurEffect = RenderEffect.createBlurEffect(
                20f,
                20f,
                Shader.TileMode.CLAMP
            )

            imageView.setRenderEffect(blurEffect)
        }
    }

    private fun setupListeners() {

        btnSendCode.setOnClickListener {

            if (!btnSendCode.isEnabled) return@setOnClickListener

            val email = etEmail.text.toString().trim()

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
                val result = repo.sendCode(email)

                result.onSuccess {

                    tvError.text = getString(R.string.verification_code_sent)
                    startTimer()

                }.onFailure {

                    tvError.text = it.message ?: getString(R.string.send_code_failed)
                }
            }
        }

        btnRegister.setOnClickListener {

            tvError.text = ""

            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString().trim()
            val nick = etNick.text.toString().trim().ifBlank { null }
            val code = etCode.text.toString().trim()

            if (password.isBlank()) {
                tvError.text = getString(R.string.username_password_required)
                return@setOnClickListener
            }

            if (email.isBlank()) {
                tvError.text = getString(R.string.email_address_required)
                return@setOnClickListener
            }

            if (code.isBlank()) {
                tvError.text = getString(R.string.verification_code_required)
                return@setOnClickListener
            }

            setLoading(true)

            lifecycleScope.launch {

                val repo = (application as App).getAuthRepository()

                val result = repo.register(
                    password = DeviceUtil.md5(password),
                    nickName = nick,
                    email = email,
                    code = code
                )

                setLoading(false)

                result.onSuccess {
                    App.mixpanel(this@RegisterActivity)
                        .track(
                            "sign_up_completed",
                            JSONObject(
                                mapOf(
                                    "sign_up_method" to "email",
                                    "platform" to "android"
                                )
                            )
                        )

                    val data = Intent().apply {
                        putExtra("email", email)
                        putExtra("password", password)
                    }

                    setResult(IntentCode.LOGIN_2_REGSITER, data)
                    finish()

                }.onFailure {

                    tvError.text = it.message ?: getString(R.string.register_failed)
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {

        progress.visibility = if (loading) View.VISIBLE else View.GONE
        btnRegister.isEnabled = !loading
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
            btnSendCode.setTextColor(Color.WHITE)
        }
    }

    override fun onDestroy() {

        countDownTimer?.cancel()

        super.onDestroy()
    }
}
