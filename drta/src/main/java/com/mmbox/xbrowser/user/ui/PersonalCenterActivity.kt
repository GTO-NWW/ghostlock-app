package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.user.data.local.TokenManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PersonalCenterActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_personal_center)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        bindUserInfo()
        setupActions()
    }

    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.tvCurrentLanguage).text = if (
            AppLanguageStore.getLanguageTag(this) == AppLanguageStore.ENGLISH
        ) {
            "English"
        } else {
            "简体中文"
        }
    }

    private fun bindUserInfo() {
        val tvNickName = findViewById<TextView>(R.id.tvNickName)
        val tvAccount = findViewById<TextView>(R.id.tvAccount)

        lifecycleScope.launch {
            val tokenManager = TokenManager(this@PersonalCenterActivity)
            val profileEmail = tokenManager.profileEmailFlow.first().orEmpty()
            val email = if (profileEmail.isNotBlank()) profileEmail else tokenManager.usernameFlow.first().orEmpty()
            val nickName = tokenManager.nickNameFlow.first().orEmpty()
            tvAccount.text = if (email.isBlank()) getString(R.string.unbound_account) else email
            tvNickName.text = when {
                nickName.isNotBlank() -> nickName
                email.contains("@") -> email.substringBefore("@")
                email.isNotBlank() -> email
                else -> getString(R.string.default_nickname)
            }
        }
    }

    private fun setupActions() {
        findViewById<View>(R.id.itemGameAccount).setOnClickListener {
            startActivity(Intent(this, MyGameAccountActivity::class.java))
        }

        findViewById<View>(R.id.itemResetPassword).setOnClickListener {
            startActivity(Intent(this, ChangePasswordActivity::class.java))
        }

        findViewById<View>(R.id.itemLanguageSwitch).setOnClickListener {
            LanguagePickerDialog.show(this)
        }

        findViewById<View>(R.id.itemLogout).setOnClickListener {
            lifecycleScope.launch {
                val repo = (application as App).getAuthRepository()
                val result = repo.logout()
                result.onSuccess {
                    val intent = Intent(this@PersonalCenterActivity, LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }.onFailure { e ->
                    Toast.makeText(this@PersonalCenterActivity, e.message ?: getString(R.string.logout_failed), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
