package com.mmbox.xbrowser.user.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore

/**
 * 启动页和登录页共用的语言选择弹窗。
 */
object LanguagePickerDialog {
    fun show(activity: AppCompatActivity) {
        val dialog = Dialog(activity, R.style.BottomDialogStyle)
        val content = activity.layoutInflater.inflate(R.layout.dialog_language_picker, null, false)
        val languageGroup = content.findViewById<RadioGroup>(R.id.radio_language_group)
        val chineseOption = content.findViewById<RadioButton>(R.id.radio_simplified_chinese)
        val englishOption = content.findViewById<RadioButton>(R.id.radio_english)

        if (AppLanguageStore.getLanguageTag(activity) == AppLanguageStore.ENGLISH) {
            englishOption.isChecked = true
        } else {
            chineseOption.isChecked = true
        }

        content.findViewById<View>(R.id.btn_save_language).setOnClickListener {
            val languageTag = when (languageGroup.checkedRadioButtonId) {
                R.id.radio_english -> AppLanguageStore.ENGLISH
                else -> AppLanguageStore.SIMPLIFIED_CHINESE
            }
            dialog.dismiss()
            AppLanguageStore.saveLanguage(activity, languageTag)
        }
        content.findViewById<TextView>(R.id.btn_back_to_login).setOnClickListener {
            dialog.dismiss()
        }

        dialog.setContentView(content)
        dialog.window?.apply {
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }
        dialog.show()
    }
}
