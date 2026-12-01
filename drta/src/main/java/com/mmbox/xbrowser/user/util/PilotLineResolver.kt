package com.mmbox.xbrowser.user.util

import android.view.View
import android.widget.Toast
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import com.mmbox.xbrowser.user.data.model.PilotLineItem
import com.mmbox.xbrowser.user.data.repository.ConsumerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class PilotLineProbeResult(
    val items: List<PilotLineItem>,
    val latencyByBaseUrl: Map<String, Long?>
) {
    val rankByBaseUrl: Map<String, Int> by lazy {
        items.mapNotNull { line ->
            val latency = latencyByBaseUrl[line.baseUrl] ?: return@mapNotNull null
            line.baseUrl to latency
        }
            .sortedBy { it.second }
            .mapIndexed { index, pair -> pair.first to index }
            .toMap()
    }

    val bestLine: PilotLineItem? by lazy {
        val bestBaseUrl = rankByBaseUrl.entries.minByOrNull { it.value }?.key ?: return@lazy null
        items.firstOrNull { it.baseUrl == bestBaseUrl }
    }
}

object PilotLineResolver {
    suspend fun loadAndProbeLines(consumerRepository: ConsumerRepository): PilotLineProbeResult {
        val items = loadLines(consumerRepository)
        if (items.isEmpty()) {
            return PilotLineProbeResult(emptyList(), emptyMap())
        }

        val result = probeLines(items)
        if (!allLinesUnreachable(result)) {
            return result
        }

        val refreshedItems = loadLines(consumerRepository, forceRefresh = true)
        if (refreshedItems.isEmpty()) {
            return result
        }
        return probeLines(refreshedItems)
    }

    suspend fun syncBestLine(consumerRepository: ConsumerRepository) {
        val probeResult = PilotLineResolver.loadAndProbeLines(consumerRepository)
        val items = probeResult.items
        if (items.isEmpty()) {
            return
        }
        val bestLine = probeResult.bestLine ?: return
        PilotApiBaseUrlStore.setSavedPilotBaseUrl(bestLine.baseWsUrl, bestLine.baseUrl)
    }

    suspend fun loadLines(
        consumerRepository: ConsumerRepository,
        forceRefresh: Boolean = false
    ): List<PilotLineItem> {
        val itemsResult = withContext(Dispatchers.IO) { consumerRepository.getPilotLines() }
        return itemsResult.getOrNull() ?: emptyList()
    }

    suspend fun probeLines(items: List<PilotLineItem>): PilotLineProbeResult {
        val latencyByBaseUrl = coroutineScope {
            items.map { line ->
                async(Dispatchers.IO) {
                    line.baseUrl to LineLatencyMeasurer.measureLatencyMs(line.baseUrl)
                }
            }.awaitAll().toMap()
        }
        return PilotLineProbeResult(items, latencyByBaseUrl)
    }

    private fun allLinesUnreachable(result: PilotLineProbeResult): Boolean {
        return result.items.isNotEmpty() && result.items.all { line ->
            result.latencyByBaseUrl[line.baseUrl] == null
        }
    }

    fun pickDefaultBaseWsUrl(
        items: List<PilotLineItem>,
        savedBaseWsUrl: String?,
        bestBaseWsUrl: String?
    ): String? {
        val savedNormalized = normalize(savedBaseWsUrl)
        val savedMatched = items.firstOrNull { normalize(it.baseWsUrl) == savedNormalized }?.baseWsUrl
        if (!savedMatched.isNullOrBlank()) return savedMatched

        val bestNormalized = normalize(bestBaseWsUrl)
        val bestMatched = items.firstOrNull { normalize(it.baseWsUrl) == bestNormalized }?.baseWsUrl
        if (!bestMatched.isNullOrBlank()) return bestMatched

        return items.firstOrNull()?.baseWsUrl
    }

    fun normalize(url: String?): String {
        return url.orEmpty().trim().trimEnd('/')
    }
}
