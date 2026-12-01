package com.mmbox.xbrowser.user.data.local

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mmbox.xbrowser.BuildConfig
import com.mmbox.xbrowser.user.data.model.GameLineItem
import com.mmbox.xbrowser.user.data.model.PilotLineItem
import com.mmbox.xbrowser.util.UserAgentUtil
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object PilotApiBaseUrlStore {
    private const val PREFS_NAME = "api_endpoint_prefs"
    private const val KEY_SAVED_PILOT_BASE_URL = "pilot_base_url"
    private const val KEY_SAVED_PILOT_PROBE_BASE_URL = "pilot_probe_base_url"
    private const val KEY_PILOT_LINES_CACHE = "pilot_lines_cache"
    private const val KEY_PILOT_LINES_CACHE_TIME = "pilot_lines_cache_time"
    private const val PILOT_LINES_CACHE_DURATION_MS = 30 * 60 * 1000L

    private const val UA_LAST = "ua_last"
    private const val UA_TIME = "ua_time"

    private const val KEY_USER_CLICKER = "user_click";


    private lateinit var prefs: SharedPreferences
    private lateinit var gson: Gson
    private var runtimePilotBaseUrl: String? = null
    private var runtimePilotProbeBaseUrl: String? = null

    private val savedLineProbeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    @JvmStatic
    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        gson = Gson()
        runtimePilotBaseUrl = prefs.getString(KEY_SAVED_PILOT_BASE_URL, null)
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }
        runtimePilotProbeBaseUrl = prefs.getString(KEY_SAVED_PILOT_PROBE_BASE_URL, null)
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }
    }

    private fun requirePrefs(): SharedPreferences {
        check(::prefs.isInitialized) { "ApiBaseUrlStore.init must be called from Application" }
        return prefs
    }

    /** 本次启动用户选择的线路根 URL，无则 null */
    fun getSavedPilotBaseUrl(): String? {
        runtimePilotBaseUrl?.let { return it }
        return requirePrefs().getString(KEY_SAVED_PILOT_BASE_URL, null)
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }
    }

    fun setSavedPilotBaseUrl(baseUrl: String, probeBaseUrl: String? = null) {
        val normalized = baseUrl.trim().trimEnd('/')
        val normalizedProbe = probeBaseUrl?.trim()?.trimEnd('/').orEmpty()
        runtimePilotBaseUrl = normalized.takeIf { it.isNotEmpty() }
        runtimePilotProbeBaseUrl = normalizedProbe.takeIf { it.isNotEmpty() }

        requirePrefs().edit().apply {
            if (runtimePilotBaseUrl == null) {
                remove(KEY_SAVED_PILOT_BASE_URL)
                remove(KEY_SAVED_PILOT_PROBE_BASE_URL)
            } else {
                putString(KEY_SAVED_PILOT_BASE_URL, runtimePilotBaseUrl)
                if (runtimePilotProbeBaseUrl == null) {
                    remove(KEY_SAVED_PILOT_PROBE_BASE_URL)
                } else {
                    putString(KEY_SAVED_PILOT_PROBE_BASE_URL, runtimePilotProbeBaseUrl)
                }
            }
        }.apply()
    }

    fun clearSavedPilotBaseUrl() {
        runtimePilotBaseUrl = null
        runtimePilotProbeBaseUrl = null
        requirePrefs().edit()
            .remove(KEY_SAVED_PILOT_BASE_URL)
            .remove(KEY_SAVED_PILOT_PROBE_BASE_URL)
            .apply()
    }

    @JvmStatic
    fun validateSavedPilotBaseUrlAsync() {
        val probeBaseUrl = getSavedPilotProbeBaseUrl() ?: getSavedPilotBaseUrl() ?: return
        Thread {
            if (!isRootReachable(probeBaseUrl)) {
                clearSavedPilotBaseUrl()
            }
        }.start()
    }

    private fun getSavedPilotProbeBaseUrl(): String? {
        runtimePilotProbeBaseUrl?.let { return it }
        return requirePrefs().getString(KEY_SAVED_PILOT_PROBE_BASE_URL, null)
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() }
    }

    private fun isRootReachable(baseUrl: String): Boolean {
        val root = baseUrl.trim().trimEnd('/')
        if (root.isEmpty()) return false
        return try {
            val request = Request.Builder().url("$root/").get().build()
            savedLineProbeClient.newCall(request).execute().use {
                it.code in 200..499
            }
        } catch (_: Exception) {
            false
        }
    }

    fun getCachedPilotLines(): List<PilotLineItem>? {
        val sp = requirePrefs()
        val cachedAt = sp.getLong(KEY_PILOT_LINES_CACHE_TIME, 0L)
        if (cachedAt <= 0L || System.currentTimeMillis() - cachedAt >= PILOT_LINES_CACHE_DURATION_MS) {
            return null
        }
        val data = sp.getString(KEY_PILOT_LINES_CACHE, null) ?: return null
        val listType = object : TypeToken<List<PilotLineItem>>() {}.type
        return gson.fromJson(data, listType)
    }

    fun savePilotLinesCache(lines: List<PilotLineItem>) {
        requirePrefs().edit()
            .putString(KEY_PILOT_LINES_CACHE, gson.toJson(lines))
            .putLong(KEY_PILOT_LINES_CACHE_TIME, System.currentTimeMillis())
            .apply()
    }

    /** 与 BuildConfig 一致：无尾部斜杠的根 */
    fun effectiveBaseRoot(): String {
        val saved = getSavedPilotBaseUrl()
        return if (saved.isNullOrBlank()) {
            ""
        } else {
            saved
        }
    }

    /** Retrofit 要求的 baseUrl，必须以 / 结尾 */
    fun normalizedRetrofitBaseUrl(): String = effectiveBaseRoot().trimEnd('/') + "/"

    fun effectiveApiBaseRoot(): String {
        return apiBaseRootFromPilot(getSavedPilotBaseUrl()) ?: BuildConfig.API.trimEnd('/')
    }

    fun normalizedApiBaseUrl(): String = effectiveApiBaseRoot().trimEnd('/') + "/"

    private fun apiBaseRootFromPilot(pilotBaseUrl: String?): String? {
        var host = pilotBaseUrl?.trim()?.trimEnd('/') ?: return null
        val schemeIndex = host.indexOf("://")
        if (schemeIndex >= 0) {
            host = host.substring(schemeIndex + 3)
        }
        val slashIndex = host.indexOf('/')
        if (slashIndex >= 0) {
            host = host.substring(0, slashIndex)
        }
        if (host.isBlank()) return null
        return "https://$host"
    }


    fun saveAllGameEntrance(map: Map<String, List<GameLineItem>>?) {
        val saveMap = map ?: return
        val sp = requirePrefs().edit()
        saveMap.forEach { (platform, data) ->
            sp.putString(platform, gson.toJson(data))
        }
        sp.apply()
    }

    fun getGameEntrance(platform: String): List<GameLineItem>? {
        val data = requirePrefs().getString(platform, "[]")
        val listType = object : TypeToken<List<GameLineItem>>() {}.type
        val array: List<GameLineItem> = gson.fromJson(data, listType)
        return array;
    }

    fun getGameEntranceDefault(platform: String): String {
        return requirePrefs().getString("default_${platform}", "") ?: ""
    }

    fun saveGameEntrance(platform: String, data: List<GameLineItem>) {
        requirePrefs().edit().putString(platform, gson.toJson(data)).apply()
    }

    fun saveGameEntranceDefault(platform: String, url: String) {
        requirePrefs().edit().putString("default_${platform}", url).apply()
    }

    fun getUserAgent(): String {
        val sp = requirePrefs()
        val uaTime = sp.getLong(UA_TIME, 0)
        val now = System.currentTimeMillis()
        var ua = sp.getString(UA_LAST, "") ?: ""
        if (now - uaTime >= 10 * 86400_00 || ua.isEmpty()) {
            ua = UserAgentUtil.generate()
            sp.edit().putString(UA_LAST, ua).putLong(UA_TIME, now).apply()
        }
        return ua
    }

    fun saveUserClicker(clicker: Boolean) {
        val sp = requirePrefs()
        sp.edit().putBoolean(KEY_USER_CLICKER, clicker).apply()
    }

    fun getUserClicker(): Boolean {
        val sp = requirePrefs()
        return sp.getBoolean(KEY_USER_CLICKER, false)
    }

}
