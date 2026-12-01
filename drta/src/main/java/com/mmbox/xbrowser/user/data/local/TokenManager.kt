package com.mmbox.xbrowser.user.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "eladmin_auth")

class TokenManager(val context: Context) {
    companion object {
        private val tokenKey = stringPreferencesKey("token")
        private val tokenExpire = longPreferencesKey("token_expire")

        // 定义过期时间，16 小时 (16 * 60 * 60 * 1000 毫秒)
        private const val TOKEN_TTL = 57600000L
    }

    // --- 新增：保存账密的 Key ---
    private val usernameKey = stringPreferencesKey("email")
    private val profileEmailKey = stringPreferencesKey("profile_email")
    private val passwordKey = stringPreferencesKey("password")
    private val nickNameKey = stringPreferencesKey("nick_name")
    private val userIdKey = stringPreferencesKey("user_id")

    // --- 新增：读取账密的 Flow ---
    val usernameFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[usernameKey]
    }

    val passwordFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[passwordKey]
    }

    val profileEmailFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[profileEmailKey]
    }

    val nickNameFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[nickNameKey]
    }

    val userIdFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[userIdKey]
    }

    // --- 新增：保存和清除账密的方法 ---
    suspend fun saveCredentials(username: String, password: String) {
        context.dataStore.edit { prefs ->
            prefs[usernameKey] = username
            prefs[passwordKey] = password
        }
    }

    suspend fun clearCredentials() {
        context.dataStore.edit { prefs ->
            prefs.remove(usernameKey)
            prefs.remove(profileEmailKey)
            prefs.remove(passwordKey)
            prefs.remove(nickNameKey)
            prefs.remove(userIdKey)
        }
    }

    suspend fun saveProfile(userId: String?, email: String?, nickName: String?) {
        context.dataStore.edit { prefs ->
            if (userId.isNullOrBlank()) {
                prefs.remove(userIdKey)
            } else {
                prefs[userIdKey] = userId
            }
            if (email.isNullOrBlank()) {
                prefs.remove(profileEmailKey)
            } else {
                prefs[profileEmailKey] = email
            }
            if (nickName.isNullOrBlank()) {
                prefs.remove(nickNameKey)
            } else {
                prefs[nickNameKey] = nickName
            }
        }
    }

    val tokenFlow: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[tokenKey]
    }

    suspend fun currentToken(): String? {
        return tokenFlow.first()
    }

    suspend fun currentUserName(): String? {
        return usernameFlow.first()
    }

    suspend fun currentUserId(): String? {
        return userIdFlow.first()
    }

    suspend fun setToken(token: String?) {
        context.dataStore.edit { prefs ->
            if (token.isNullOrBlank()) {
                prefs.remove(tokenKey)
                prefs.remove(tokenExpire)
            } else {
                prefs[tokenKey] = token
                prefs[tokenExpire] = System.currentTimeMillis()
            }
        }
    }

    // 是否过期
    suspend fun isTokenExpired(): Boolean {
        val prefs = context.dataStore.data.first()
        val timestamp = prefs[tokenExpire] ?: 0L
//      当前时间减去存入时间，如果大于 TTL 则过期
        return (System.currentTimeMillis() - timestamp) > TOKEN_TTL
    }

    // 清除 token
    suspend fun clearToken() {
        context.dataStore.edit { prefs ->
            prefs.remove(tokenKey)
            prefs.remove(tokenExpire)
        }
    }
}
