package com.mmbox.xbrowser.sensor

import android.util.Log
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import com.mmbox.xbrowser.util.VirtualMachineUtils
import java.io.File

class SensorUploadRepository {
    private val api = SensorUploadClient.api()

    suspend fun upload(file: File, meta: SensorBatchMeta): Result<Unit> {
        return runCatching {
            val endpoint = SensorUploadClient.uploadEndpoint()
            val duration = meta.durationSeconds()
            val requestBody = file.asRequestBody("text/plain".toMediaTypeOrNull())
            val part = MultipartBody.Part.createFormData("file", file.name, requestBody)

            val resp = api.uploadSensorData(
                brand = meta.brand,
                model = meta.model,
                duration = duration,
                virtual = if (VirtualMachineUtils.isVirtualMachine()) "y" else "n",
                file = part
            )

            if (resp.code != 0 && resp.code != 200) {
                throw IllegalStateException(resp.messageOrNull() ?: "传感器数据上传失败")
            }
        }
    }
}
