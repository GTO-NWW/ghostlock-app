package com.mmbox.xbrowser.user.data.remote

import com.mmbox.xbrowser.user.data.local.TokenManager
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import com.mmbox.xbrowser.user.data.model.LoginRequest
import com.google.gson.Gson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.TimeZone

class TokenAuthenticator(
    private val tokenManager: TokenManager
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.url.encodedPath.endsWith("/api/consumer/login")) {
            return null
        }

        if (response.responseCount >= 2) {
            handleLoginExpiry()
            return null
        }

        val newToken = runBlocking {
            refreshAndGetNewToken()
        }

        return if (!newToken.isNullOrBlank()) {
            response.request.newBuilder()
                .header("Authorization", "Bearer $newToken")
                .build()
        } else {
            handleLoginExpiry()
            null
        }
    }

    private suspend fun refreshAndGetNewToken(): String? {
        val username = tokenManager.usernameFlow.first()
        val password = tokenManager.passwordFlow.first()

        if (username.isNullOrBlank() || password.isNullOrBlank()) return null

        var finalToken: String? = null

        try {
            val loginClient = OkHttpClient()
            val gson = Gson()
            val loginRequestJson = gson.toJson(
                LoginRequest(
                    email = username,
                    password = password,
                    timeZone = currentGmtTimeZone()
                )
            )
            val body = loginRequestJson.toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url("${PilotApiBaseUrlStore.normalizedApiBaseUrl().trimEnd('/')}/88888888/api/consumer/login")
                .post(body)
                .build()

            val loginResponse = loginClient.newCall(request).execute()

            loginResponse.use { resp ->
                if (resp.isSuccessful) {
                    val responseBody = resp.body?.string()
                    if (!responseBody.isNullOrBlank()) {
                        val resultMap = gson.fromJson(responseBody, Map::class.java)
                        val dataMap = resultMap["data"] as? Map<*, *>
                        val tokenValue = dataMap?.get("token") as? String

                        if (!tokenValue.isNullOrBlank()) {
                            finalToken = tokenValue
                            tokenManager.setToken(tokenValue)
                        }
                    }
                }
            }
        } catch (e: Exception) {}

        return finalToken
    }

    private fun handleLoginExpiry() {
        runBlocking { tokenManager.clearToken() }
    }

    private fun currentGmtTimeZone(): String {
        val offsetMillis = TimeZone.getDefault().getOffset(System.currentTimeMillis())
        val totalMinutes = offsetMillis / 60000
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMinutes = kotlin.math.abs(totalMinutes)
        val hours = absMinutes / 60
        val minutes = absMinutes % 60
        return String.format("GMT%s%02d:%02d", sign, hours, minutes)
    }
}

private val Response.responseCount: Int
    get() {
        var result = 1
        var previousResponse = priorResponse
        while (previousResponse != null) {
            result++
            previousResponse = previousResponse.priorResponse
        }
        return result
    }
