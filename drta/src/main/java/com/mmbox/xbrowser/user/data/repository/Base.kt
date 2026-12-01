package com.mmbox.xbrowser.user.data.repository

import com.mmbox.xbrowser.user.data.model.ApiResponse
import com.mmbox.xbrowser.user.data.remote.ApiClient
import okhttp3.OkHttpClient

class Base {

    fun <T> isOK(resp: ApiResponse<T>): Boolean {
        return resp.code == 0
    }
}
