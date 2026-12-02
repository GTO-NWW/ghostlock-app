package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.kmxs.reader.sdk.Shiply.Companion.checkupdate
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.user.data.local.TokenManager
import com.mmbox.xbrowser.user.dialog.SwitchLineDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 我的 Tab：账号信息 / 游戏账号 / 燃油账户 / 充值记录 / 设置 / 退出登录。
 */
class ProfileFragment : Fragment() {

    private lateinit var tvNickName: TextView
    private lateinit var tvDrtaId: TextView
    private lateinit var tvAvatarLetter: TextView
    private lateinit var tvCurrentLanguage: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_profile, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvNickName = view.findViewById(R.id.tvNickName)
        tvDrtaId = view.findViewById(R.id.tvDrtaId)
        tvAvatarLetter = view.findViewById(R.id.tvAvatarLetter)

        bindMenuRow(view, R.id.itemGameAccount, R.string.my_game_account, R.drawable.ic_nav_user) {
            startActivity(Intent(requireContext(), MyGameAccountActivity::class.java))
        }
        bindMenuRow(view, R.id.itemFuelAccount, R.string.fuel_account, R.drawable.ic_drta_wallet) {
            startActivity(Intent(requireContext(), RechargeActivity::class.java))
        }
        bindMenuRow(view, R.id.itemRechargeHistory, R.string.recharge_records, R.drawable.ic_drta_card) {
            startActivity(Intent(requireContext(), RechargeHistoryActivity::class.java))
        }
        bindMenuRow(view, R.id.itemLineSwitch, R.string.change_line, R.drawable.ic_drta_line) {
            openSwitchLine()
        }
        bindMenuRow(view, R.id.itemResetPassword, R.string.change_password, R.drawable.ic_drta_lock) {
            startActivity(Intent(requireContext(), ChangePasswordActivity::class.java))
        }
        tvCurrentLanguage = bindMenuRow(
            view,
            R.id.itemLanguageSwitch,
            R.string.language_switch,
            R.drawable.ic_drta_language
        ) {
            LanguagePickerDialog.show(requireActivity() as androidx.appcompat.app.AppCompatActivity)
        }
        bindMenuRow(view, R.id.appUpgrade, R.string.version_update, R.drawable.ic_drta_download) {
//            startActivity(Intent(requireContext(), UpdateActivity::class.java))
            checkupdate(true)
        }

        view.findViewById<View>(R.id.itemLogout).setOnClickListener {
            logout()
        }

        bindUserInfo()
    }

    override fun onResume() {
        super.onResume()
        if (!isAdded) {
            return
        }
        bindUserInfo()
        tvCurrentLanguage.text = if (
            AppLanguageStore.getLanguageTag(requireContext()) == AppLanguageStore.ENGLISH
        ) {
            "English"
        } else {
            "简体中文"
        }
    }

    fun onTabShown() {
        if (!isAdded) {
            return
        }
        bindUserInfo()
    }

    private fun bindMenuRow(
        root: View,
        includeId: Int,
        titleRes: Int,
        iconRes: Int,
        onClick: () -> Unit
    ): TextView {
        val row = root.findViewById<View>(includeId)
        row.findViewById<TextView>(R.id.menuTitle).text = getString(titleRes)
        row.findViewById<ImageView>(R.id.menuIcon).setImageResource(iconRes)
        row.setOnClickListener { onClick() }
        return row.findViewById(R.id.menuValue)
    }

    private fun bindUserInfo() {
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val tokenManager = TokenManager(context.applicationContext)
            val profileEmail = tokenManager.profileEmailFlow.first().orEmpty()
            val email = if (profileEmail.isNotBlank()) {
                profileEmail
            } else {
                tokenManager.usernameFlow.first().orEmpty()
            }
            val nickName = tokenManager.nickNameFlow.first().orEmpty()
            val userId = tokenManager.userIdFlow.first().orEmpty()
            val displayName = when {
                nickName.isNotBlank() -> nickName
                email.contains("@") -> email.substringBefore("@")
                email.isNotBlank() -> email
                else -> context.getString(R.string.default_nickname)
            }
            if (!isAdded) {
                return@launch
            }
            tvNickName.text = displayName
            val drtaId = userId.ifBlank { email }
            tvDrtaId.text = if (drtaId.isBlank()) {
                getString(R.string.drta_id_empty)
            } else {
                getString(R.string.drta_id_format, drtaId)
            }
            if (displayName.isNotEmpty()) {
                tvAvatarLetter.text = displayName.first().uppercase(Locale.getDefault())
            }
        }
    }

    private fun openSwitchLine() {
        SwitchLineDialog(
            activity = requireActivity() as androidx.appcompat.app.AppCompatActivity,
            scope = viewLifecycleOwner.lifecycleScope,
            consumerRepository = App.instance().consumerRepository,
            onLineSwitched = { }
        ).show()
    }

    private fun logout() {
        viewLifecycleOwner.lifecycleScope.launch {
            val repo = App.instance().getAuthRepository()
            val result = repo.logout()
            result.onSuccess {
                val intent = Intent(requireContext(), LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                requireActivity().finish()
            }.onFailure { e ->
                Toast.makeText(
                    requireContext(),
                    e.message ?: getString(R.string.logout_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
