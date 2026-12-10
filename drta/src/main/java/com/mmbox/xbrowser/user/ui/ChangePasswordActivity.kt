package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.TokenManager
import com.mmbox.xbrowser.util.DeviceUtil
import kotlinx.coroutines.launch

class ChangePasswordActivity : AppCompatActivity() {

    private lateinit var etOldPassword: TextInputEditText
    private lateinit var etNewPassword: TextInputEditText
    private lateinit var etConfirmPassword: TextInputEditText
    private lateinit var tvError: TextView
    private lateinit var btnSubmit: TextView
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_change_password)

        initViews()
        setupListeners()
    }

    private fun initViews() {
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        etOldPassword = findViewById(R.id.etOldPassword)
        etNewPassword = findViewById(R.id.etNewPassword)
        etConfirmPassword = findViewById(R.id.etConfirmPassword)
        tvError = findViewById(R.id.tvError)
        btnSubmit = findViewById(R.id.btnSubmit)
        progress = findViewById(R.id.progress)
    }

    private fun setupListeners() {
        btnSubmit.setOnClickListener {
            tvError.text = ""
            val oldPassword = etOldPassword.text?.toString().orEmpty()
            val newPassword = etNewPassword.text?.toString().orEmpty()
            val confirmPassword = etConfirmPassword.text?.toString().orEmpty()

            val message = validateInput(oldPassword, newPassword, confirmPassword)
            if (message != null) {
                tvError.text = message
                return@setOnClickListener
            }

            showConfirmDialog(oldPassword, newPassword)
        }
    }

    private fun validateInput(oldPassword: String, newPassword: String, confirmPassword: String): String? {
        if (oldPassword.isBlank()) return getString(R.string.old_password_required)
        if (newPassword.length !in 6..16) return getString(R.string.new_password_length_invalid)
        if (newPassword.any { it.isWhitespace() }) return getString(R.string.new_password_no_spaces)
        if (oldPassword == newPassword) return getString(R.string.new_password_same_as_old)
        if (!hasAtLeastTwoTypes(newPassword)) return getString(R.string.new_password_type_invalid)
        if (newPassword != confirmPassword) return getString(R.string.new_password_mismatch)
        return null
    }

    private fun hasAtLeastTwoTypes(password: String): Boolean {
        var types = 0
        if (password.any { it.isDigit() }) types++
        if (password.any { it.isLetter() }) types++
        if (password.any { !it.isLetterOrDigit() }) types++
        return types >= 2
    }

    private fun showConfirmDialog(oldPassword: String, newPassword: String) {
        AlertDialog.Builder(this, R.style.DrtaDialog)
            .setTitle(R.string.change_password_confirm_title)
            .setMessage(R.string.change_password_confirm_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ ->
                submitChange(oldPassword, newPassword)
            }
            .show()
    }

    private fun submitChange(oldPassword: String, newPassword: String) {
        setLoading(true)
        lifecycleScope.launch {
            val repo = App.instance().getAuthRepository()
            val result = repo.changePassword(
                oldPassword = DeviceUtil.md5(oldPassword),
                newPassword = DeviceUtil.md5(newPassword)
            )
            setLoading(false)

            result.onSuccess {
                showSuccessDialogAndRelogin()
            }.onFailure { e ->
                tvError.text = e.message ?: getString(R.string.change_password_failed)
            }
        }
    }

    private fun showSuccessDialogAndRelogin() {
        AlertDialog.Builder(this, R.style.DrtaDialog)
            .setTitle(R.string.change_password_success_title)
            .setMessage(R.string.change_password_success_message)
            .setCancelable(false)
            .setPositiveButton(R.string.confirm) { _, _ ->
                lifecycleScope.launch {
                    val tokenManager = TokenManager(this@ChangePasswordActivity)
                    tokenManager.clearToken()
                    tokenManager.clearCredentials()
                    val intent = Intent(this@ChangePasswordActivity, LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            }
            .show()
    }

    private fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
        btnSubmit.isEnabled = !loading
        btnSubmit.alpha = if (loading) 0.35f else 1f
    }
}
