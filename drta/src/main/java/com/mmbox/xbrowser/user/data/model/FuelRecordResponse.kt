package com.mmbox.xbrowser.data.model

import com.google.gson.annotations.SerializedName

data class FuelRecordResponse(
    @SerializedName("fuelCostTotal")
    val fuelCostTotal: Double = 0.0,

    @SerializedName("profitTotal")
    val profitTotal: Double = 0.0,

    @SerializedName(value = "handCount", alternate = ["handNumber"])
    val handCount: Int? = null,

    @SerializedName("bigBlindLevel")
    val bigBlindLevel: String? = null,

    @SerializedName("playerId")
    val playerId: String? = null,

    @SerializedName("playerNickname")
    val playerNickname: String? = null,

    @SerializedName("clubId")
    val clubId: Int? = null,

    @SerializedName("clubName")
    val clubName: String? = null,

    @SerializedName("tableId")
    val tableId: Long? = null,

    @SerializedName("tableName")
    val tableName: String? = null,

    @SerializedName("gameTypeName")
    val gameTypeName: String? = null,

    @SerializedName("fuelRecordDetails")
    val fuelRecordDetails: FuelRecordRows = FuelRecordRows(total = 0, rows = emptyList())
)

data class FuelRecordRows(
    val total: Int,
    val rows: List<FuelRecordItem>
)

data class FuelRecordItem(
    @SerializedName("id")
    val id: Long = 0L,
    @SerializedName("platform")
    val platform: String = "",
    @SerializedName("platformName")
    val platformName: String = "",
    @SerializedName("deviceId")
    val deviceId: String = "",
    @SerializedName("playerId")
    val playerId: String = "",
    @SerializedName(
        value = "nickName",
        alternate = [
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
        ]
    )
    val nickName: String = "",
    @SerializedName("clubId")
    val clubId: Int = 0,
    @SerializedName("clubName")
    val clubName: String = "",
    @SerializedName(
        value = "tableName",
        alternate = [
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
        ]
    )
    val tableName: String = "",
    @SerializedName("tableId")
    val tableId: Long = 0L,
    @SerializedName(value = "handNumber", alternate = ["handCount"])
    val handNumber: Int = 0,
    @SerializedName("profit")
    val profit: Double = 0.0,
    @SerializedName("bigBlind")
    val bigBlind: Int = 0,
    @SerializedName("fuelCost")
    val fuelCost: Double = 0.0,
    @SerializedName("createTime")
    val createTime: String = "",
    @SerializedName("gameTypeName")
    val gameTypeName: String = ""
)
