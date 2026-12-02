package com.mmbox.xbrowser.user.data.remote

import android.content.Context
import android.util.Log
import com.mmbox.xbrowser.BuildConfig
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import com.mmbox.xbrowser.user.data.local.TokenManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.logging.LoggingEventListener
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {
    private const val API_PATH_PREFIX = "/88888888"
    private lateinit var mClient: OkHttpClient

    private fun normalizedBaseUrl(): String {
        return BuildConfig.API.trimEnd('/') + "/"
    }

    fun getClient(): OkHttpClient {
        return mClient
    }

    fun createWebSocketClient(tokenManager: TokenManager): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(0, TimeUnit.SECONDS)
            .authenticator(TokenAuthenticator(tokenManager))
            .addInterceptor(AuthHeaderInterceptor(tokenManager))
            .addInterceptor(HttpLoggingInterceptor { msg -> Log.d("OKHTTP", msg) }.apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BODY
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            })
            .build()
    }

    fun createAuthApi(tokenManager: TokenManager): EladminAuthApi {
        //启动pilot比较耗时
        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(0, TimeUnit.SECONDS) // 禁用 OkHttp 默认心跳
            .authenticator(TokenAuthenticator(tokenManager))
            .addInterceptor(ApiBaseUrlInterceptor())
            .addInterceptor(AuthHeaderInterceptor(tokenManager))
            .addInterceptor(HttpLoggingInterceptor { msg -> Log.d("myTag", msg) }.apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BODY
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            })
            .build()
        this.mClient = client

        return Retrofit.Builder()
            .baseUrl(normalizedBaseUrl())
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(EladminAuthApi::class.java)
    }

    private class AuthHeaderInterceptor(
        private val tokenManager: TokenManager
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val token = runBlocking { tokenManager.tokenFlow.first() }
            val req = if (token.isNullOrBlank()) {
                chain.request()
            } else {
                chain.request().newBuilder()
                    // eladmin 常见：Authorization: Bearer <token>
                    .header("Authorization", "Bearer $token")
                    .build()
            }
            return chain.proceed(req)
        }
    }

    private class ApiBaseUrlInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val targetBase = PilotApiBaseUrlStore.normalizedApiBaseUrl().toHttpUrl()
            val requestPath = request.url.encodedPath
            val targetPath = if (requestPath.startsWith("$API_PATH_PREFIX/")) {
                requestPath
            } else {
                API_PATH_PREFIX + requestPath
            }
            val newUrl = request.url.newBuilder()
                .scheme(targetBase.scheme)
                .host(targetBase.host)
                .port(targetBase.port)
                .encodedPath(targetPath)
                .build()
            return chain.proceed(request.newBuilder().url(newUrl).build())
        }
    }
}
