package com.mmbox.xbrowser.sensor

import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object SensorUploadClient {
    private const val TAG = "SensorUploadHttp"
    private const val API_PATH_PREFIX = "/88888888"
    private const val SENSOR_UPLOAD_PATH = "/api/consumer/sensorDataCollect"

    private val api: SensorUploadApi by lazy {
        createApi()
    }

    fun api(): SensorUploadApi = api

    fun uploadEndpoint(): String {
        return normalizedBaseUrl().trimEnd('/') + API_PATH_PREFIX + SENSOR_UPLOAD_PATH
    }

    private fun createApi(): SensorUploadApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(ApiBaseUrlInterceptor())
            .build()

        return Retrofit.Builder()
            .baseUrl(normalizedBaseUrl())
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SensorUploadApi::class.java)
    }

    private fun normalizedBaseUrl(): String {
        return PilotApiBaseUrlStore.normalizedApiBaseUrl()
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
