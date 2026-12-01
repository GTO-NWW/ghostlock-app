package com.mmbox.xbrowser.sensor

import android.content.Context
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import com.google.gson.Gson
import com.mmbox.xbrowser.util.DeviceUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SensorCollectionManager {
    private const val TAG = "SensorCollect"
    private const val MAX_BATCH_BYTES = 100 * 1024L
    private const val MAX_BATCH_DURATION_MS = 30_000L
    private const val CHECK_INTERVAL_MS = 1_000L
    private const val MAX_FAILURE_COUNT = 10
    private const val MAX_UPLOAD_DURATION_SECONDS = 60 * 60

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var appContext: Context? = null
    private var sensorManager: SensorManager? = null
    private var sensorEventListener: SensorEventListener? = null
    private var currentWriter: BufferedWriter? = null
    private var currentFile: File? = null
    private var currentMetaFile: File? = null
    private var currentMeta: SensorBatchMeta? = null
    private var currentBytes = 0L
    private var currentSamples = 0
    private var collecting = false
    private var batchSequence = 0
    private var monitorJob: Job? = null
    private var pendingUploadFile: File? = null
    private var pendingUploadMetaFile: File? = null
    private var pendingUploadMeta: SensorBatchMeta? = null
    private val uploadMutex = Mutex()

    private val uploadRepository = SensorUploadRepository()

    fun initialize(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        ensureBatchDir().mkdirs()
        synchronized(lock) {
            clearCollectedFilesLocked()
        }
    }

    fun onAppForeground() {
//        startCollecting()
    }

    fun onAppBackground() {
//        stopCollecting()
    }

    private fun startCollecting() {
        val context = appContext ?: return
        val started = synchronized(lock) {
            if (collecting) {
                false
            } else {
                val sm = context.getSystemService(SensorManager::class.java)
                if (sm == null) {
                    false
                } else {
                    sensorManager = sm
                    sensorEventListener = createListener()
                    val registered = registerSensorsLocked(sm, sensorEventListener)
                    if (registered) {
                        collecting = true
                        startMonitorJobLocked()
                    } else {
                        sensorEventListener = null
                        sensorManager = null
                    }
                    registered
                }
            }
        }

        if (started) {
        }
    }

    private fun stopCollecting() {
        val batch = synchronized(lock) {
            if (!collecting) {
                return
            }
            monitorJob?.cancel()
            monitorJob = null
            sensorEventListener?.let { listener ->
                sensorManager?.unregisterListener(listener)
            }
            sensorEventListener = null
            sensorManager = null
            collecting = false
            finalizeCurrentBatchLocked(System.currentTimeMillis())
        }

        if (batch != null) {
            scope.launch { handleFinalizedBatch(batch) }
        }

    }

    private fun createListener(): SensorEventListener {
        return object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                try {
                    val shouldRotate = appendEvent(event)
                    if (shouldRotate) {
                        scope.launch { rotateCurrentBatchAndUpload("size") }
                    }
                } catch (e: Exception) {
                }

            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                // 不额外处理
            }
        }
    }

    private fun registerSensorsLocked(
        sensorManager: SensorManager,
        listener: SensorEventListener?
    ): Boolean {
        if (listener == null) return false

        val sensors = listOfNotNull(
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE),
            sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        )

        if (sensors.isEmpty()) {
            return false
        }

        var registeredCount = 0
        sensors.forEach { sensor ->
            val ok = sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            if (ok) {
                registeredCount++
            }
        }

        return registeredCount > 0
    }

    private fun startMonitorJobLocked() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive) {
                delay(CHECK_INTERVAL_MS)
                val shouldRotate = synchronized(lock) {
                    val meta = currentMeta ?: return@synchronized false
                    val hasActiveBatch = currentFile != null && currentWriter != null && currentSamples > 0
                    if (!hasActiveBatch) {
                        false
                    } else {
                        System.currentTimeMillis() - meta.startAtMillis >= MAX_BATCH_DURATION_MS
                    }
                }

                if (shouldRotate) {
                    rotateCurrentBatchAndUpload("duration")
                }
            }
        }
    }

    private fun appendEvent(event: SensorEvent): Boolean {
        return synchronized(lock) {
            if (!collecting) return false
            if (isLandscape()) return false

            if (currentWriter == null || currentFile == null || currentMeta == null) {
                createNewBatchLocked(System.currentTimeMillis())
            }

            currentFile ?: return false
            if (currentWriter == null) return false
            val sensorType = when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> "acceleration"
                Sensor.TYPE_GYROSCOPE -> "gyroscope"
                Sensor.TYPE_GRAVITY -> "gravity"
                else -> return false
            }

            val x = event.values.getOrNull(0) ?: 0f
            val y = event.values.getOrNull(1) ?: 0f
            val z = event.values.getOrNull(2) ?: 0f
            val jsonLine = """{"x":$x,"y":$y,"z":$z,"type":"sdkSensor","sensorType":"$sensorType"}"""
            val lineBytes = (jsonLine + "\n").toByteArray(Charsets.UTF_8).size.toLong()

            if (currentBytes > 0 && currentBytes + lineBytes > MAX_BATCH_BYTES) {
                finalizeCurrentBatchLocked(System.currentTimeMillis())
                createNewBatchLocked(System.currentTimeMillis())
            }

            val writer = currentWriter ?: return false
            if (currentFile == null) return false

            writer.write(jsonLine)
            writer.newLine()
            writer.flush()
            currentBytes += lineBytes
            currentSamples += 1

            currentBytes >= MAX_BATCH_BYTES
        }
    }

    private fun createNewBatchLocked(now: Long) {
        val dir = ensureBatchDir()
        batchSequence += 1
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date(now))
        val suffix = String.format(Locale.getDefault(), "%03d", batchSequence)
        val fileName = "sensor_data_${timestamp}_${now}_$suffix.txt"

        currentFile = File(dir, fileName)
        currentMetaFile = File(dir, fileName.replace(".txt", ".meta.json"))
        currentWriter = BufferedWriter(FileWriter(currentFile, true))
        currentBytes = 0L
        currentSamples = 0
        currentMeta = SensorBatchMeta(
            fileName = fileName,
            brand = DeviceUtil.getDeviceBrand(),
            model = DeviceUtil.getDeviceModel(),
            startAtMillis = now,
            endAtMillis = 0L,
            sampleCount = 0
        )
        persistMetaLocked(currentMeta!!)
    }

    private data class FinalizedBatch(
        val file: File,
        val meta: SensorBatchMeta
    )

    private fun finalizeCurrentBatchLocked(endAtMillis: Long): FinalizedBatch? {
        val file = currentFile ?: return null
        val metaFile = currentMetaFile
        val meta = currentMeta ?: return null

        try {
            currentWriter?.flush()
            currentWriter?.close()
        } catch (e: Exception) {
        }

        currentWriter = null

        if (currentSamples <= 0 || !file.exists()) {
            file.delete()
            metaFile?.delete()
            currentFile = null
            currentMetaFile = null
            currentMeta = null
            currentBytes = 0L
            currentSamples = 0
            return null
        }

        val finalMeta = meta.copy(
            endAtMillis = endAtMillis,
            sampleCount = currentSamples
        )
        currentMeta = finalMeta
        persistMetaLocked(finalMeta)

        currentFile = null
        currentMetaFile = null
        currentBytes = 0L
        currentSamples = 0
        return FinalizedBatch(file, finalMeta)
    }

    private fun persistMetaLocked(meta: SensorBatchMeta) {
        persistMetaFile(currentMetaFile ?: return, meta)
    }

    private fun rotateCurrentBatchAndUpload(reason: String) {
        val batch = synchronized(lock) {
            val hasBatch = currentFile != null && currentWriter != null && currentMeta != null
            if (!hasBatch) {
                null
            } else {
                finalizeCurrentBatchLocked(System.currentTimeMillis())
            }
        }

        if (batch != null) {
            scope.launch { handleFinalizedBatch(batch) }
        }
    }

    private suspend fun handleFinalizedBatch(batch: FinalizedBatch) {
        uploadMutex.withLock {
            val pendingSnapshot = synchronized(lock) {
                mergeFinalizedBatchIntoPendingLocked(batch)
            }

            if (pendingSnapshot == null) {
                return@withLock
            }

            if (pendingSnapshot.meta.durationSeconds() > MAX_UPLOAD_DURATION_SECONDS) {
                synchronized(lock) {
                    deletePendingBatchLocked()
                }
                return@withLock
            }

            val result = uploadRepository.upload(pendingSnapshot.file, pendingSnapshot.meta)
            if (result.isSuccess) {
                synchronized(lock) {
                    deletePendingBatchLocked()
                }
            } else {
                val failureMessage = result.exceptionOrNull()
                synchronized(lock) {
                    val currentMeta = pendingUploadMeta ?: return@synchronized
                    val updatedMeta = currentMeta.copy(failureCount = currentMeta.failureCount + 1)
                    if (updatedMeta.failureCount >= MAX_FAILURE_COUNT) {
                        deletePendingBatchLocked()
                    } else {
                        pendingUploadMeta = updatedMeta
                        persistPendingMetaLocked(updatedMeta)
                    }
                }
            }
        }
    }

    private data class PendingBatchSnapshot(
        val file: File,
        val meta: SensorBatchMeta
    )

    private fun mergeFinalizedBatchIntoPendingLocked(batch: FinalizedBatch): PendingBatchSnapshot? {
        val pendingFile = pendingUploadFile
        val pendingMeta = pendingUploadMeta
        val pendingMetaFile = pendingUploadMetaFile

        return if (pendingFile == null || pendingMeta == null || pendingMetaFile == null || !pendingFile.exists()) {
            if (pendingMetaFile != null && pendingMetaFile.exists()) {
                pendingMetaFile.delete()
            }
            promoteBatchToPendingLocked(batch)
        } else {
            appendFileContents(batch.file, pendingFile)
            val mergedMeta = pendingMeta.copy(
                endAtMillis = batch.meta.endAtMillis,
                sampleCount = pendingMeta.sampleCount + batch.meta.sampleCount,
                failureCount = pendingMeta.failureCount
            )
            pendingUploadMeta = mergedMeta
            persistMetaFile(pendingMetaFile, mergedMeta)
            batch.file.delete()
            File(batch.file.parentFile, batch.file.name.replace(".txt", ".meta.json")).delete()
            PendingBatchSnapshot(pendingFile, mergedMeta)
        }
    }

    private fun promoteBatchToPendingLocked(batch: FinalizedBatch): PendingBatchSnapshot {
        val metaFile = File(batch.file.parentFile, batch.file.name.replace(".txt", ".meta.json"))
        pendingUploadFile = batch.file
        pendingUploadMetaFile = metaFile
        pendingUploadMeta = batch.meta
        persistMetaFile(metaFile, batch.meta)
        return PendingBatchSnapshot(batch.file, batch.meta)
    }

    private fun deletePendingBatchLocked() {
        pendingUploadFile?.delete()
        pendingUploadMetaFile?.delete()
        pendingUploadFile = null
        pendingUploadMetaFile = null
        pendingUploadMeta = null
    }

    private fun persistPendingMetaLocked(meta: SensorBatchMeta) {
        val metaFile = pendingUploadMetaFile ?: return
        persistMetaFile(metaFile, meta)
    }

    private fun persistMetaFile(metaFile: File, meta: SensorBatchMeta) {
        try {
            metaFile.writeText(gson.toJson(meta), Charsets.UTF_8)
        } catch (e: Exception) {
        }
    }

    private fun appendFileContents(source: File, target: File) {
        FileInputStream(source).use { input ->
            FileOutputStream(target, true).use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun ensureBatchDir(): File {
        val context = appContext ?: throw IllegalStateException("SensorCollectionManager 未初始化")
        return File(context.filesDir, "sensor_collect").also {
            if (!it.exists()) {
                it.mkdirs()
            }
        }
    }

    private fun clearCollectedFilesLocked() {
        val dir = ensureBatchDir()
        dir.listFiles { file ->
            file.isFile && (file.name.endsWith(".txt") || file.name.endsWith(".meta.json"))
        }?.forEach { file ->
            file.delete()
        }
        pendingUploadFile = null
        pendingUploadMetaFile = null
        pendingUploadMeta = null
    }

    private fun recoverPendingBatchLocked() {
        if (pendingUploadFile != null || pendingUploadMeta != null || pendingUploadMetaFile != null) {
            return
        }

        val dir = ensureBatchDir()
        val pendingFiles = dir.listFiles { file ->
            file.isFile && file.name.endsWith(".txt")
        }?.sortedBy { it.name } ?: emptyList()

        if (pendingFiles.isEmpty()) {
            return
        }

        val firstFile = pendingFiles.first()
        val firstMeta = readMetaForFile(firstFile)
        var aggregateMeta = firstMeta
        val metaFile = File(firstFile.parentFile, firstFile.name.replace(".txt", ".meta.json"))

        pendingFiles.drop(1).forEach { file ->
            val fileMeta = readMetaForFile(file)
            appendFileContents(file, firstFile)
            aggregateMeta = aggregateMeta.copy(
                endAtMillis = maxOf(aggregateMeta.endAtMillis, fileMeta.endAtMillis),
                sampleCount = aggregateMeta.sampleCount + fileMeta.sampleCount,
                failureCount = maxOf(aggregateMeta.failureCount, fileMeta.failureCount)
            )
            file.delete()
            File(file.parentFile, file.name.replace(".txt", ".meta.json")).delete()
        }

        pendingUploadFile = firstFile
        pendingUploadMetaFile = metaFile
        pendingUploadMeta = aggregateMeta
        persistMetaFile(metaFile, aggregateMeta)
    }

    private fun readMetaForFile(file: File): SensorBatchMeta {
        val metaFile = File(file.parentFile, file.name.replace(".txt", ".meta.json"))
        val now = System.currentTimeMillis()
        return runCatching {
            if (metaFile.exists()) {
                gson.fromJson(metaFile.readText(Charsets.UTF_8), SensorBatchMeta::class.java)
            } else {
                SensorBatchMeta(
                    fileName = file.name,
                    brand = DeviceUtil.getDeviceBrand(),
                    model = DeviceUtil.getDeviceModel(),
                    startAtMillis = parseStartAtFromName(file.name) ?: now,
                    endAtMillis = now,
                    sampleCount = 0
                )
            }
        }.getOrElse {
            SensorBatchMeta(
                fileName = file.name,
                brand = DeviceUtil.getDeviceBrand(),
                model = DeviceUtil.getDeviceModel(),
                startAtMillis = parseStartAtFromName(file.name) ?: now,
                endAtMillis = now,
                sampleCount = 0
            )
        }
    }

    private fun parseStartAtFromName(name: String): Long? {
        val timestamp = name
            .substringAfter("sensor_data_")
            .take(15)
        val parser = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        return runCatching {
            parser.parse(timestamp)?.time
        }.getOrNull()
    }

    private fun isLandscape(): Boolean {
        val context = appContext ?: return false
        return context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    fun shutdown() {
        stopCollecting()
        scope.cancel()
    }
}
