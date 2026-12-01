package com.mmbox.xbrowser.bridge

import android.text.TextUtils
import com.alibaba.fastjson.JSON
import com.mmbox.xbrowser.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * Created by pugq on 3/24/26.
 */
class Reporter {
    fun reportUserLoginResponse(user: String, data: String) {
        if (TextUtils.isEmpty(user) || TextUtils.isEmpty(data)){
            return
        }
        GlobalScope.launch(Dispatchers.IO) {
            try {
                val userNode = JSON.parseObject(user)
                val userId = userNode.getString("userId")
                if (TextUtils.isEmpty(userId)){
                    return@launch
                }
                val api = App.instance().consumerRepository
                val responseData = JSON.parseObject(data)
                val resp = api.putAccountBlocked(userId, responseData)
            } catch (e: Exception) {
            }
        }
    }
}
