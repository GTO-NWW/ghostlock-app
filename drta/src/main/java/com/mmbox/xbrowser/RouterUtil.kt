package com.mmbox.xbrowser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.mmbox.xbrowser.api.Launchers
import com.mmbox.xbrowser.user.ui.DRTAMainActivity

/**
 * Created by pugq on 2/24/26.
 */
class RouterUtil {
    companion object {
        @SuppressLint("StaticFieldLeak")
        var context: Context? = null
        fun startPokerH5(platform: String) {
            if (platform.isEmpty()) {
                return
            }
            val application = App.instance().application()
            if (!Launchers.isAvailable()) {
                Toast.makeText(application, "启动失败", Toast.LENGTH_SHORT).show()
                return
            }

            Launchers.start(platform) { _, message ->
                Toast.makeText(application, message, Toast.LENGTH_SHORT).show()
            }

        }

        fun startMain() {
            startMain("")
        }

        fun startMain(platform: String?) {
            val intent = Intent(context, DRTAMainActivity::class.java)
            intent.addFlags(
                (Intent.FLAG_ACTIVITY_CLEAR_TOP
                        or Intent.FLAG_ACTIVITY_NEW_TASK
                        or Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT)
            )
            intent.putExtra("platform", platform)
            context?.startActivity(intent)
        }
    }
}
