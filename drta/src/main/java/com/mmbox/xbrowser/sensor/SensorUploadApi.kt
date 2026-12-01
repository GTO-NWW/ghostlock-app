package com.mmbox.xbrowser.sensor

import com.mmbox.xbrowser.user.data.model.ApiResponse
import okhttp3.MultipartBody
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

interface SensorUploadApi {
    @Multipart
    @POST("/api/consumer/sensorDataCollect")
    suspend fun uploadSensorData(
        @Query("brand") brand: String,
        @Query("model") model: String,
        @Query("duration") duration: Int,
        @Query("virtual") virtual: String? = null,
        @Part file: MultipartBody.Part
    ): ApiResponse<String>
}
