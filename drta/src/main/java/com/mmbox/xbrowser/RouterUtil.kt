package com.mmbox.xbrowser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.mmbox.xbrowser.api.Launchers
import com.mmbox.xbrowser.poker.PokerPlatform
import com.mmbox.xbrowser.user.ui.DRTAMainActivity

/**
 * Created by pugq on 2/24/26.
 */
class RouterUtil {
    companion object {
        @SuppressLint("StaticFieldLeak")
        var context: Context? = null
        fun startPokerH5(platform: String) {
            val gps = BaiduLocationManager.instance().startLocation()
            if (!gps) {
                val application = App.instance().application()
                Toast.makeText(application, application.getString(R.string.gps_permission_disabled), Toast.LENGTH_SHORT).show()
                return
            }

            /* WPK 通道的会话启动交给 :shell：这里只说「启动 WPK」，不碰二进制名、
             * 参数、提权与日志。Launchers 是异步入口，结果在主线程回来后再提示。 */
            if (PokerPlatform.WE == platform) {
                val application = App.instance().application()
                Launchers.startWpk { _, message ->
                    Toast.makeText(application, message, Toast.LENGTH_SHORT).show()
                }
            }

//            val intent = Intent(context, PokerH5Activity::class.java)
//            intent.addFlags(
//                Intent.FLAG_ACTIVITY_NEW_TASK
//                        or Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT
//            )
//            intent.putExtra("platform", platform)
//            context?.startActivity(intent)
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
