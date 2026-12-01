package com.mmbox.xbrowser.utils

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonElement
import android.util.Log

class CacheUtils private constructor(context: Context) {

    // 修正点：使用 @PublishedApi 使其能被 inline 函数访问
    @PublishedApi
    internal val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("app_cache_prefs", Context.MODE_PRIVATE)

    @PublishedApi
    internal val gson = Gson()

    companion object {
        @Volatile
        private var instance: CacheUtils? = null

        fun getInstance(context: Context): CacheUtils {
            return instance ?: synchronized(this) {
                instance ?: CacheUtils(context).also { instance = it }
            }
        }
    }

    /**
     * 设置数据
     */
    fun set(key: String, value: Any, ttl: Long = 0) {
        try {
            val expireTime = if (ttl > 0) System.currentTimeMillis() + (ttl * 1000) else 0L
            val dataElement: JsonElement = gson.toJsonTree(value)

            val cacheObject = JsonObject()
            cacheObject.add("data", dataElement)
            cacheObject.addProperty("expireTime", expireTime)

            prefs.edit().putString(key, cacheObject.toString()).apply()
        } catch (e: Exception) {
        }
    }

    /**
     * 获取数据 (inline 泛型实现)
     */
    inline fun <reified T> get(key: String): T? {
        val json = prefs.getString(key, null) ?: return null
        return try {
            // 注意：这里必须重新创建一个 Gson 实例或者访问 @PublishedApi 的 gson
            val cacheObject = gson.fromJson(json, JsonObject::class.java)
            val expireTime = cacheObject.get("expireTime").asLong

            if (expireTime != 0L && System.currentTimeMillis() > expireTime) {
                remove(key)
                null
            } else {
                val dataJson = cacheObject.get("data")
                gson.fromJson(dataJson, T::class.java)
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 判断数据是否存在且有效
     */
    fun has(key: String): Boolean {
        val json = prefs.getString(key, null) ?: return false
        return try {
            val cacheObject = gson.fromJson(json, JsonObject::class.java)
            val expireTime = cacheObject.get("expireTime").asLong
            if (expireTime != 0L && System.currentTimeMillis() > expireTime) {
                remove(key)
                false
            } else true
        } catch (e: Exception) {
            false
        }
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
