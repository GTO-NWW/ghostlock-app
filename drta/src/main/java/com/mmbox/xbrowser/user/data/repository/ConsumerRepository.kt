package com.mmbox.xbrowser.user.data.repository

import android.content.Context
import android.content.Intent
import android.util.Log
import android.util.Xml
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.mmbox.xbrowser.data.model.FuelRecordItem
import com.mmbox.xbrowser.data.model.FuelRecordResponse
import com.mmbox.xbrowser.data.model.FuelRecordRows
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.user.data.local.TokenManager
import com.mmbox.xbrowser.user.data.model.ActivateCardRequest
import com.mmbox.xbrowser.user.data.model.FuelBillingPolicyRow
import com.mmbox.xbrowser.user.data.model.FuelRecordSumData
import com.mmbox.xbrowser.user.data.model.GameLineItem
import com.mmbox.xbrowser.user.data.model.GamePlatformRow
import com.mmbox.xbrowser.user.data.model.MainData
import com.mmbox.xbrowser.user.data.model.MyGameAccountData
import com.mmbox.xbrowser.user.data.model.MyGameAccountItem
import com.mmbox.xbrowser.user.data.model.PilotLineItem
import com.mmbox.xbrowser.user.data.model.PilotLineRow
import com.mmbox.xbrowser.user.data.model.RechargeRecordItem
import com.mmbox.xbrowser.user.data.model.VersionInfo
import com.mmbox.xbrowser.user.data.remote.ApiClient
import com.mmbox.xbrowser.utils.CacheUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

class ConsumerRepository(
    private val token: TokenManager,
    private val applicationContext: Context
) {
    companion object {
        const val ACTION_BANNER_UPDATED = "com.mmbox.xbrowser.ACTION_BANNER_UPDATED"
    }

    private val api = ApiClient.createAuthApi(token)
    private val baseHandle = Base()
    private val bannerRefreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var bannerRefreshJob: Job? = null
    private val bannerClickTimes = mutableMapOf<Long, Long>()

    fun startBannerAutoRefresh(context: Context) {
        if (bannerRefreshJob != null) {
            return
        }
        val appContext = context.applicationContext
        bannerRefreshJob = bannerRefreshScope.launch {
            while (isActive) {
                delay(180_000)
                fetchAndCacheBanner(appContext)
            }
        }
    }

    suspend fun fetchAndCacheBanner(context: Context): Result<Unit> {
        return runCatching {
            val cache = CacheUtils.getInstance(context)
            val rawResponse = api.getBannerList().string()
            val data = parseBannerResponse(rawResponse)
            cache.set("banner", data, 0)
            context.sendBroadcast(Intent(ACTION_BANNER_UPDATED).setPackage(context.packageName))
        }
    }

    private fun parseBannerResponse(rawResponse: String): List<BannerCacheItem> {
        val content = rawResponse.trim()
        if (content.isEmpty()) {
            throw IllegalStateException("banner 数据为空")
        }
        return when (content.first()) {
            '{', '[' -> parseBannerJson(content)
            '<' -> parseBannerXml(content)
            else -> throw IllegalStateException("无法识别 banner 响应格式")
        }
    }

    private fun parseBannerJson(content: String): List<BannerCacheItem> {
        val root = Gson().fromJson(content, JsonElement::class.java)
        if (root.isJsonArray) {
            return Gson().fromJson(root, Array<BannerCacheItem>::class.java).toList()
        }
        val obj = root.asJsonObject
        val code = obj.get("code")?.asInt
            ?: throw IllegalStateException("banner 响应缺少状态码")
        if (code != 0 && code != 200) {
            val message = obj.get("message")?.asString ?: "获取 banner 失败"
            throw IllegalStateException(message)
        }
        val data = obj.getAsJsonArray("data")
            ?: throw IllegalStateException("banner 数据为空")
        return Gson().fromJson(data, Array<BannerCacheItem>::class.java).toList()
    }

    private fun parseBannerXml(content: String): List<BannerCacheItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(content))

        var code: Int? = null
        var message: String? = null
        var currentItem: MutableMap<String, String>? = null
        val items = mutableListOf<BannerCacheItem>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = parser.name
                if (name == "data") {
                    currentItem = mutableMapOf()
                } else if (name in BANNER_XML_FIELDS || name == "code" || name == "message") {
                    val value = parser.nextText()
                    when {
                        name == "code" -> code = value.toIntOrNull()
                        name == "message" -> message = value
                        currentItem != null -> currentItem[name] = value
                    }
                }
            } else if (event == XmlPullParser.END_TAG && parser.name == "data") {
                currentItem?.let { item ->
                    items.add(
                        BannerCacheItem(
                            id = item["id"]?.toLongOrNull() ?: 0L,
                            name = item["name"].orEmpty(),
                            picUrl = item["picUrl"].orEmpty(),
                            position = item["position"].orEmpty(),
                            orderNum = item["orderNum"]?.toIntOrNull(),
                            redirectType = item["redirectType"].orEmpty(),
                            redirectAddress = item["redirectAddress"].orEmpty(),
                            content = item["content"].orEmpty()
                        )
                    )
                }
                currentItem = null
            }
            event = parser.next()
        }

        if (code != 0 && code != 200) {
            throw IllegalStateException(message ?: "获取 banner 失败")
        }
        return items
    }

    suspend fun clickBanner(bannerId: Long): Result<Unit> {
        return runCatching {
            val body = mapOf("bannerId" to bannerId)
            api.clickBanner(body)
        }.map { }
    }

    fun clickBannerAsync(bannerId: Long) {
        val now = System.currentTimeMillis()
        synchronized(bannerClickTimes) {
            val lastClickTime = bannerClickTimes[bannerId]
            if (lastClickTime != null && now - lastClickTime < 30_000) {
                return
            }
            bannerClickTimes[bannerId] = now
        }
        bannerRefreshScope.launch {
            clickBanner(bannerId)
        }
    }

    suspend fun activateCard(
        activateCode: String,
    ): Result<String> {
        return runCatching {
            val resp = api.activateCard(
                ActivateCardRequest(
                    activateCode = activateCode
                )
            )
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "卡密激活失败")
            }
            resp.messageOrNull() ?: "激活成功"
        }
    }


    // 获取首页数据
    suspend fun getMainData(): Result<MainData> {
        return runCatching {
            val rsp = api.getMain()
            val ok = baseHandle.isOK(rsp)
            if (!ok) {
                throw IllegalStateException(rsp.messageOrNull() ?: "获取统计数据失败")
            }

            val gson = Gson()
            val jsonString = gson.toJson(rsp.data)
            val mainData = gson.fromJson(jsonString, MainData::class.java)


            mainData ?: throw IllegalStateException("解析数据为空")
        }
    }

    suspend fun getPilotLines(): Result<List<PilotLineItem>> {
        return runCatching {
            val rsp = api.getPilotLine()
            if (rsp.code != 0 && rsp.code != 200) {
                throw IllegalStateException(rsp.messageOrNull() ?: "获取线路失败")
            }
            flattenPilotPlatformRows(rsp.data)
        }
    }


    suspend fun getGameEntrance(): Result<Map<String, List<GameLineItem>>> {
        return runCatching {
            val rsp = api.getGameEntrance(AppLanguageStore.getLanguageTag(applicationContext))
            if (rsp.code != 0 && rsp.code != 200) {
                throw IllegalStateException(rsp.messageOrNull() ?: "获取线路失败")
            }
            flattenGamePlatformRows(rsp.data)
        }
    }

    suspend fun getGamePlatforms(): Result<List<GamePlatformRow>> {
        return runCatching {
            val rsp = api.getGameEntrance(AppLanguageStore.getLanguageTag(applicationContext))
            if (rsp.code != 0 && rsp.code != 200) {
                throw IllegalStateException(rsp.messageOrNull() ?: "获取游戏平台失败")
            }
            rsp.data.orEmpty()
        }
    }

    private fun flattenPilotPlatformRows(rows: List<PilotLineRow>?): List<PilotLineItem> {
        if (rows.isNullOrEmpty()) return emptyList()
        val multiplePlatforms = rows.size > 1
        val out = mutableListOf<PilotLineItem>()
        var idx = 0
        for (row in rows) {
            var host = row.host ?: continue
            val protocols = row.protocols ?: continue
            val firstProtocol = protocols.firstOrNull()?.trim().orEmpty()
            val wsProtocol = protocols.getOrNull(1)?.trim().orEmpty()
            var urlHttp = if (firstProtocol.isNotEmpty()) "$firstProtocol://$host" else ""
            var urlWs = if (wsProtocol.isNotEmpty()) "$wsProtocol://$host" else ""

            idx++
            val title = lineOrdinalChinese(idx)
            out.add(
                PilotLineItem(
                    baseUrl = urlHttp.trim().trimEnd('/'),
                    baseWsUrl = urlWs.trim().trimEnd('/'),
                    displayTitle = title,
                )
            )
        }
        return out
    }


    private fun flattenGamePlatformRows(rows: List<GamePlatformRow>?): Map<String, List<GameLineItem>> {
        if (rows.isNullOrEmpty()) return emptyMap()
        val out = mutableMapOf<String, MutableList<GameLineItem>>()
        for (row in rows) {
            val entrance = row.entrance ?: continue

            entrance.forEach { item ->
                val title = item["name"] ?: "线路"
                val url = item["url"] ?: continue
                val platform = row.platform ?: continue
                if (!out.containsKey(platform)) {
                    out[platform] = mutableListOf()
                }
                out[platform]?.add(
                    GameLineItem(
                        baseUrl = url.trim().trimEnd('/'),
                        displayTitle = title,
                        platform = row.platform.orEmpty(),
                        platformName = row.platformName.orEmpty()
                    )
                )
            }
        }
        return out
    }


    private fun lineKeySortOrder(key: String): Int {
        val digits = key.filter { it.isDigit() }
        return digits.toIntOrNull() ?: Int.MAX_VALUE
    }

    private fun lineOrdinalChinese(indexFrom1: Int): String {
        if (AppLanguageStore.getLanguageTag(applicationContext) == "en") {
            return "Route $indexFrom1"
        }
        val ch = when (indexFrom1) {
            1 -> "一"
            2 -> "二"
            3 -> "三"
            4 -> "四"
            5 -> "五"
            6 -> "六"
            7 -> "七"
            8 -> "八"
            9 -> "九"
            10 -> "十"
            else -> indexFrom1.toString()
        }
        return "线路$ch"
    }

    // 获取激活记录
    suspend fun getRechargeHistory(): Result<List<RechargeRecordItem>> {
        return runCatching {
            // 固定仅显示前100条记录
            val page = 1
            val size = 100
            val params = mutableMapOf<String, Any>(
                "pageNum" to page,
                "pageSize" to size
            )
            val response = api.getRechargeHistory()


            if (response.code == 0 || response.code == 200) {
                response.data?.rows ?: emptyList()
            } else {
                throw Exception(response.message ?: "获取充值记录失败")
            }
        }
    }

    // 获取最新版本信息
    suspend fun getAppVersion(): Result<VersionInfo> {
        return runCatching {
            val rsp = api.getVersion()
            val ok = baseHandle.isOK(rsp)
            if (!ok) {
                throw IllegalStateException(rsp.messageOrNull() ?: "获取版本信息失败")
            }
            rsp.data?.firstOrNull()
                ?: throw IllegalStateException("版本信息为空")
        }
    }

    // 获取燃油战绩
    suspend fun getFuelRecords(
        page: Int,
        size: Int,
        keyword: String? = null,
        tableId: Long? = null,
        playerId: String? = null,
        platform: String? = null
    ): Result<FuelRecordResponse> {
        return runCatching {
            val params = mutableMapOf<String, Any>(
                "pageNum" to page,
                "pageSize" to size
            )
            if (tableId != null && tableId > 0L) {
                params["tableId"] = tableId
            }
            if (!platform.isNullOrBlank()) {
                params["platform"] = platform
            }
            if (!playerId.isNullOrBlank()) {
                params["playerId"] = playerId
            } else if (!keyword.isNullOrBlank()) {
                params["keyword"] = keyword
            }
            val response = api.getFuelRecords(params)
            if (response.code == 0 || response.code == 200) {
                response.data ?: throw Exception("服务器返回数据为空")
            } else {
                throw Exception(response.message ?: "获取战绩失败")
            }
        }
    }

    suspend fun getFuelRecordsByTable(
        page: Int,
        size: Int,
        keyword: String?,
        platform: String? = null
    ): Result<FuelRecordResponse> {
        return runCatching {
            val params = mutableMapOf<String, Any>(
                "pageNum" to page,
                "pageSize" to size,
                "keyword" to (keyword ?: "")
            )
            if (!platform.isNullOrBlank()) {
                params["platform"] = platform
            }

            val response = api.getFuelRecordsByTable(params)
            if (response.code == 0 || response.code == 200) {
                parseFuelRecordByTableData(response.data)
            } else {
                throw Exception(response.message ?: "获取按桌战绩失败")
            }
        }
    }

    suspend fun getFuelRecordSum(
        start: String?,
        end: String?
    ): Result<FuelRecordSumData> {
        return runCatching {
            val params = mutableMapOf<String, Any>()
            if (!start.isNullOrBlank()) {
                params["beginDate"] = start
            }
            if (!end.isNullOrBlank()) {
                params["endDate"] = end
            }

            val resp = api.getFuelRecordSum(params)
            if (resp.code != 0 && resp.code != 200) {
                throw IllegalStateException(resp.messageOrNull() ?: "获取战绩总计失败")
            }

            val root = gson.toJsonTree(resp.data)
            if (root == null || root.isJsonNull || !root.isJsonObject) {
                return@runCatching FuelRecordSumData(
                    profitTotal = 0.0,
                    fuelCostTotal = 0.0
                )
            }

            val obj = root.asJsonObject
            val profitTotal = obj.getAsDoubleSafe("profitTotal")
                ?: obj.getAsDoubleSafe("profit")
                ?: obj.getAsDoubleSafe("totalProfit")
                ?: 0.0
            val fuelCostTotal = obj.getAsDoubleSafe("fuelCostTotal")
                ?: obj.getAsDoubleSafe("fuelTotal")
                ?: obj.getAsDoubleSafe("totalFuel")
                ?: 0.0

            FuelRecordSumData(
                profitTotal = profitTotal,
                fuelCostTotal = fuelCostTotal
            )
        }
    }

    suspend fun getFuelBillingPolicies(platform: String = "we_poker_js"): Result<List<FuelBillingPolicyRow>> {
        return runCatching {
            val rsp = api.getFuelBillingPolicies(platform)
            val ok = baseHandle.isOK(rsp)
            if (!ok) {
                throw IllegalStateException(rsp.messageOrNull() ?: "获取燃油计费说明失败")
            }

            val root = gson.toJsonTree(rsp.data)
            if (root == null || root.isJsonNull || !root.isJsonObject) {
                return@runCatching emptyList()
            }

            val type = root.asJsonObject.getAsStringSafe("type")
            val rules = root.asJsonObject.get("rules")

            parseFuelBillingRules(type, rules)
        }
    }

    suspend fun getMyGameAccount(platform: String? = null): Result<MyGameAccountData> {
        return runCatching {
            val resp = if (platform.isNullOrBlank()) {
                api.myGameAccountAll()
            } else {
                api.myGameAccountByPlatform(platform = platform)
            }
            if (resp.code != 0 && resp.code != 200) {
                throw IllegalStateException(resp.messageOrNull() ?: "获取游戏账号失败")
            }
            val parsed = parseMyGameAccountData(resp.data)
            parsed
        }
    }

    private val gson = Gson()

    private fun parseMyGameAccountData(data: Any?): MyGameAccountData {
        val root = gson.toJsonTree(data)
        if (root == null || root.isJsonNull) {
            return MyGameAccountData(0, 0, emptyList())
        }
        // 兼容两类返回：
        // 1) data 是对象：{ totalAccount, bannedAccount, rows/list/... }
        // 2) data 直接是数组：[{...}, {...}]
        if (root.isJsonArray) {
            val rows = parseMyGameAccountRows(root.asJsonArray)
            return MyGameAccountData(
                totalAccount = rows.size,
                bannedAccount = 0,
                rows = rows
            )
        }

        if (!root.isJsonObject) {
            return MyGameAccountData(0, 0, emptyList())
        }

        val obj = root.asJsonObject
        val totalAccount = obj.getAsIntSafe("totalAccount")
            ?: obj.getAsIntSafe("total")
            ?: obj.getAsIntSafe("accountTotal")
            ?: 0
        val bannedAccount = obj.getAsIntSafe("bannedAccount")
            ?: obj.getAsIntSafe("banCount")
            ?: obj.getAsIntSafe("sealedCount")
            ?: obj.getAsIntSafe("disableCount")
            ?: 0
        val rowsElement = obj.get("rows")
            ?: obj.get("list")
            ?: obj.get("accounts")
            ?: obj.get("items")
        val rows = if (rowsElement != null && rowsElement.isJsonArray) {
            parseMyGameAccountRows(rowsElement.asJsonArray)
        } else {
            emptyList()
        }

        return MyGameAccountData(
            totalAccount = if (totalAccount == 0 && rows.isNotEmpty()) rows.size else totalAccount,
            bannedAccount = bannedAccount,
            rows = rows
        )
    }

    private fun parseMyGameAccountRows(rowsArray: JsonArray): List<MyGameAccountItem> {
        return rowsArray.mapNotNull { item ->
            if (!item.isJsonObject) return@mapNotNull null
            val row = item.asJsonObject
            val id = row.getAsLongSafe("id")
                ?: row.getAsLongSafe("uid")
                ?: row.getAsLongSafe("playerId")
                ?: 0L
            val nickName = row.getAsStringSafe("nickName")
                ?: row.getAsStringSafe("nickname")
                ?: row.getAsStringSafe("name")
                ?: "-"
            val playerId = row.getAsStringSafe("playerId")
                ?: row.getAsStringSafe("uid")
                ?: row.getAsStringSafe("id")
                ?: "-"
            val platform = row.getAsStringSafe("platform")
                ?: row.getAsStringSafe("gamePlatform")
                ?: "-"
            val platformName = row.getAsStringSafe("platformName")
                ?: mapPlatformName(platform)
                ?: "-"
            val gameAccount = row.getAsStringSafe("gameAccount")
                ?: row.getAsStringSafe("account")
                ?: row.getAsStringSafe("email")
                ?: row.getAsStringSafe("loginName")
                ?: "-"
            val avatarUrl = row.getAsStringSafe("avatar")
                ?: row.getAsStringSafe("avatarUrl")
                ?: row.getAsStringSafe("headImg")

            MyGameAccountItem(
                id = id,
                nickName = nickName,
                playerId = playerId,
                platform = platform,
                platformName = platformName,
                gameAccount = gameAccount,
                avatarUrl = avatarUrl
            )
        }
    }

    private fun mapPlatformName(platform: String?): String? {
        return when (platform?.trim()?.lowercase()) {
            "we_poker_js", "wepoker", "we_poker" -> "WePoker"
            "poker_star", "deput", "pokerstar" -> "德扑之星"
            else -> null
        }
    }

    private fun parseFuelBillingRules(
        type: String?,
        rules: JsonElement?
    ): List<FuelBillingPolicyRow> {
        if (rules == null || rules.isJsonNull) {
            return emptyList()
        }

        if (rules.isJsonArray) {
            return groupBillingRowsByGameType(parseRuleArray(type, rules.asJsonArray, null))
        }

        if (!rules.isJsonObject) {
            return emptyList()
        }

        val rulesObj = rules.asJsonObject

        if (type.equals("RevenueShare", ignoreCase = true)) {
            val rate = rulesObj.getAsDoubleSafe("rate")
            if (rate != null) {
                return listOf(
                    FuelBillingPolicyRow(
                        gameType = "收益分成",
                        limit = "-",
                        price = trimTrailingZero(rate)
                    )
                )
            }
        }

        val nestedArrayKeys = listOf("rules", "items", "list", "handBillingRules")
        for (key in nestedArrayKeys) {
            val value = rulesObj.get(key)
            if (value != null && value.isJsonArray) {
                return groupBillingRowsByGameType(parseRuleArray(type, value.asJsonArray, null))
            }
        }

        val mappedRows = mutableListOf<FuelBillingPolicyRow>()
        rulesObj.entrySet().forEach { (gameType, value) ->
            if (value != null && value.isJsonArray) {
                mappedRows.addAll(parseRuleArray(type, value.asJsonArray, gameType))
            }
        }
        if (mappedRows.isNotEmpty()) {
            return groupBillingRowsByGameType(mappedRows)
        }

        return emptyList()
    }

    private fun parseFuelRecordByTableData(data: Any?): FuelRecordResponse {
        val root = gson.toJsonTree(data)
        if (root == null || root.isJsonNull) {
            return FuelRecordResponse(
                fuelCostTotal = 0.0,
                profitTotal = 0.0,
                fuelRecordDetails = FuelRecordRows(total = 0, rows = emptyList())
            )
        }

        if (root.isJsonArray) {
            val rows = parseFuelRecordRows(root.asJsonArray)
            return FuelRecordResponse(
                fuelCostTotal = 0.0,
                profitTotal = 0.0,
                fuelRecordDetails = FuelRecordRows(total = rows.size, rows = rows)
            )
        }

        if (!root.isJsonObject) {
            return FuelRecordResponse(
                fuelCostTotal = 0.0,
                profitTotal = 0.0,
                fuelRecordDetails = FuelRecordRows(total = 0, rows = emptyList())
            )
        }

        val obj = root.asJsonObject
        val fuelCostTotal = obj.getAsDoubleSafe("fuelCostTotal")
            ?: obj.getAsDoubleSafe("fuelTotal")
            ?: obj.getAsDoubleSafe("totalFuel")
            ?: 0.0
        val profitTotal = obj.getAsDoubleSafe("profitTotal")
            ?: obj.getAsDoubleSafe("profit")
            ?: obj.getAsDoubleSafe("totalProfit")
            ?: 0.0

        val detailsObj = when {
            obj.get("fuelRecordDetails")?.isJsonObject == true -> obj.getAsJsonObject("fuelRecordDetails")
            obj.get("details")?.isJsonObject == true -> obj.getAsJsonObject("details")
            else -> obj
        }

        val rowsElement = detailsObj.get("rows")
            ?: detailsObj.get("list")
            ?: detailsObj.get("items")
        val parsedRows = if (rowsElement != null && rowsElement.isJsonArray) {
            parseFuelRecordRows(rowsElement.asJsonArray)
        } else {
            emptyList()
        }
        val sharedNickName = parseNickNameSafe(obj).ifBlank { parseNickNameSafe(detailsObj) }
        val sharedTableName = parseTableNameSafe(obj).ifBlank { parseTableNameSafe(detailsObj) }
        val rows = if (sharedNickName.isNotBlank() || sharedTableName.isNotBlank()) {
            parsedRows.map { row ->
                var fixedRow = row
                if (sharedNickName.isNotBlank() && fixedRow.nickName.isBlank()) {
                    fixedRow = fixedRow.copy(nickName = sharedNickName)
                }
                if (sharedTableName.isNotBlank() && fixedRow.tableName.isBlank()) {
                    fixedRow = fixedRow.copy(tableName = sharedTableName)
                }
                fixedRow
            }
        } else {
            parsedRows
        }
        val total = detailsObj.getAsIntSafe("total")
            ?: detailsObj.getAsIntSafe("count")
            ?: if (rows.isNotEmpty()) rows.size else 0

        return FuelRecordResponse(
            fuelCostTotal = fuelCostTotal,
            profitTotal = profitTotal,
            playerNickname = sharedNickName.ifBlank { null },
            fuelRecordDetails = FuelRecordRows(total = total, rows = rows)
        )
    }

    private fun parseFuelRecordRows(rowsArray: JsonArray): List<FuelRecordItem> {
        val rows = mutableListOf<FuelRecordItem>()
        rowsArray.forEach { element ->
            if (!element.isJsonObject) return@forEach
            val obj = element.asJsonObject
            val fallbackBigBlind = parseBigBlindSafe(obj)
            val fallbackNickName = parseNickNameSafe(obj)
            val fallbackTableName = parseTableNameSafe(obj)
            val parsed = runCatching { gson.fromJson(obj, FuelRecordItem::class.java) }.getOrNull()

            if (parsed != null) {
                val fixedBigBlind = if (parsed.bigBlind > 0) parsed.bigBlind else fallbackBigBlind
                val fixedNickName = parsed.nickName.takeIf { it.isNotBlank() } ?: fallbackNickName
                val fixedTableName =
                    parsed.tableName.takeIf { it.isNotBlank() } ?: fallbackTableName
                rows.add(
                    parsed.copy(
                        bigBlind = fixedBigBlind,
                        nickName = fixedNickName,
                        tableName = fixedTableName
                    )
                )
                return@forEach
            }

            rows.add(
                FuelRecordItem(
                    id = obj.getAsLongSafe("id") ?: 0L,
                    platform = obj.getAsStringSafe("platform").orEmpty(),
                    platformName = obj.getAsStringSafe("platformName").orEmpty(),
                    deviceId = obj.getAsStringSafe("deviceId").orEmpty(),
                    playerId = obj.getAsStringSafe("playerId").orEmpty(),
                    nickName = fallbackNickName,
                    clubId = obj.getAsIntSafe("clubId") ?: 0,
                    clubName = obj.getAsStringSafe("clubName").orEmpty(),
                    tableName = fallbackTableName,
                    tableId = obj.getAsLongSafe("tableId") ?: 0L,
                    handNumber = obj.getAsIntSafe("handNumber")
                        ?: obj.getAsIntSafe("handCount")
                        ?: 0,
                    profit = obj.getAsDoubleSafe("profit") ?: 0.0,
                    bigBlind = fallbackBigBlind,
                    fuelCost = obj.getAsDoubleSafe("fuelCost") ?: 0.0,
                    createTime = obj.getAsStringSafe("createTime").orEmpty(),
                    gameTypeName = obj.getAsStringSafe("gameTypeName").orEmpty()
                )
            )
        }
        return rows
    }

    private fun groupBillingRowsByGameType(rows: List<FuelBillingPolicyRow>): List<FuelBillingPolicyRow> {
        if (rows.isEmpty()) return emptyList()

        val groups = linkedMapOf<String, MutableList<FuelBillingPolicyRow>>()
        rows.filter { !it.isSection }.forEach { row ->
            val gameType = row.gameType.trim().ifBlank { "-" }
            groups.getOrPut(gameType) { mutableListOf() }.add(
                row.copy(gameType = gameType, isSection = false)
            )
        }

        val result = mutableListOf<FuelBillingPolicyRow>()
        groups.forEach { (gameType, groupRows) ->
            result.add(
                FuelBillingPolicyRow(
                    gameType = gameType,
                    limit = "",
                    price = "",
                    isSection = true
                )
            )
            result.addAll(groupRows)
        }
        return result
    }

    private fun parseRuleArray(
        type: String?,
        rules: JsonArray,
        defaultGameType: String?
    ): List<FuelBillingPolicyRow> {
        val rows = mutableListOf<FuelBillingPolicyRow>()
        rules.forEach { item ->
            if (!item.isJsonObject) return@forEach
            val obj = item.asJsonObject

            val gameType = obj.getAsStringSafe("gameType")
                ?: obj.getAsStringSafe("game_type")
                ?: obj.getAsStringSafe("name")
                ?: obj.getAsStringSafe("type")
                ?: defaultGameType
                ?: if (type.equals("HandBilling", ignoreCase = true)) "手数计费" else (type ?: "-")

            val bigBlind = obj.getAsDoubleSafe("bigBlind")
                ?: obj.getAsDoubleSafe("big_blind")
                ?: obj.getAsDoubleSafe("blind")

            val limit = obj.getAsStringSafe("limit")
                ?: bigBlind?.let { toLimitText(it) }
                ?: "-"

            val price = obj.getAsDoubleSafe("price")
                ?.toString()
                ?: obj.getAsStringSafe("price")
                ?: "-"

            rows.add(
                FuelBillingPolicyRow(
                    gameType = gameType,
                    limit = limit,
                    price = price
                )
            )
        }
        return rows
    }

    suspend fun putAccountBlocked(
        id: String,
        body: Map<String, @JvmSuppressWildcards Any>
    ): Result<String> {
        return runCatching {
            val resp = api.putAccountBlocked(id, body)
            val ok = baseHandle.isOK(resp)
            if (!ok) {
                throw IllegalStateException(resp.messageOrNull() ?: "卡密激活失败")
            }
            resp.messageOrNull() ?: "激活成功"
        }
    }

    private fun toLimitText(bigBlind: Double): String {
        val smallBlind = bigBlind / 2.0
        return "${trimTrailingZero(smallBlind)} / ${trimTrailingZero(bigBlind)}"
    }

    private fun trimTrailingZero(value: Double): String {
        val longValue = value.toLong()
        return if (value == longValue.toDouble()) {
            longValue.toString()
        } else {
            value.toString()
        }
    }

    private fun JsonObject.getAsStringSafe(name: String): String? {
        val v = get(name) ?: return null
        if (v.isJsonNull) return null
        return runCatching { v.asString }.getOrNull()
    }

    private fun JsonObject.getAsDoubleSafe(name: String): Double? {
        val v = get(name) ?: return null
        if (v.isJsonNull) return null
        return runCatching { v.asDouble }.getOrNull()
    }

    private fun JsonObject.getAsIntSafe(name: String): Int? {
        val v = get(name) ?: return null
        if (v.isJsonNull) return null
        return runCatching { v.asInt }.getOrNull()
    }

    private fun JsonObject.getAsLongSafe(name: String): Long? {
        val v = get(name) ?: return null
        if (v.isJsonNull) return null
        return runCatching { v.asLong }.getOrNull()
    }

    private fun parseBigBlindSafe(obj: JsonObject): Int {
        val candidates = listOf("bigBlind", "big_blind", "blind", "bigBlindLevel")
        for (name in candidates) {
            val v = obj.get(name) ?: continue
            val parsed = parseIntLoose(v)
            if (parsed != null && parsed > 0) return parsed
        }
        return 0
    }

    private fun parseNickNameSafe(obj: JsonObject): String {
        val candidates = listOf(
            "nickName",
            "nickname",
            "playerNickname",
            "playerNickName",
            "nick_name",
            "name",
            "displayId",
            "userName",
            "username",
            "userNickname",
            "gameNickname",
            "playerName"
        )
        for (name in candidates) {
            val raw = obj.getAsStringSafe(name) ?: continue
            val normalized = raw.trim()
            if (normalized.isNotEmpty()
                && !normalized.equals("null", ignoreCase = true)
                && !normalized.equals("undefined", ignoreCase = true)
            ) {
                return normalized
            }
        }
        return ""
    }

    private fun parseTableNameSafe(obj: JsonObject): String {
        val candidates = listOf(
            "tableName",
            "deskName",
            "table_name",
            "desk_no",
            "deskNo",
            "tableNo",
            "table_no",
            "tableNum",
            "deskNum",
            "tableTitle",
            "deskTitle",
            "tableDisplayName"
        )
        for (name in candidates) {
            val raw = obj.getAsStringSafe(name) ?: continue
            val normalized = raw.trim()
            if (normalized.isNotEmpty()
                && !normalized.equals("null", ignoreCase = true)
                && !normalized.equals("undefined", ignoreCase = true)
            ) {
                return normalized
            }
        }
        return ""
    }

    private fun parseIntLoose(element: JsonElement): Int? {
        if (element.isJsonNull) return null
        runCatching { element.asInt }.getOrNull()?.let { return it }
        runCatching { element.asDouble.toInt() }.getOrNull()?.let { return it }
        val text = runCatching { element.asString.trim() }.getOrNull().orEmpty()
        if (text.isBlank()) return null
        text.toIntOrNull()?.let { return it }
        text.toDoubleOrNull()?.let { return it.toInt() }
        if ("/" in text) {
            val right = text.substringAfterLast("/").trim()
            right.toIntOrNull()?.let { return it }
            right.toDoubleOrNull()?.let { return it.toInt() }
        }
        return null
    }
}

private val BANNER_XML_FIELDS = setOf(
    "id",
    "name",
    "picUrl",
    "position",
    "orderNum",
    "redirectType",
    "redirectAddress",
    "content"
)

private data class BannerCacheItem(
    val id: Long = 0L,
    val name: String = "",
    val picUrl: String = "",
    val position: String = "",
    val orderNum: Int? = null,
    val redirectType: String = "",
    val redirectAddress: String = "",
    val content: String = ""
)
