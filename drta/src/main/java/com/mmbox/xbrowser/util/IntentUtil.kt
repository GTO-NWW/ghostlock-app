package com.mmbox.xbrowser.util

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Created by pugq on 4/23/26.
 */
class IntentUtil {

    companion object {
        fun openBrowser(context: Context, url: String?) {
            if (url.isNullOrEmpty()) {
                return
            }
            val webPage = Uri.parse(url)
            val intent = Intent(Intent.ACTION_VIEW, webPage)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(intent)
            }
        }
    }

}