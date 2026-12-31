package com.gabut.autopost.network

import org.json.JSONObject

/** The four presence dots Discord accepts in a gateway presence payload. */
enum class PresenceStatus(val apiValue: String) {
    ONLINE("online"),
    IDLE("idle"),
    DND("dnd"),
    INVISIBLE("invisible");

    companion object {
        fun fromApiValue(value: String?): PresenceStatus =
            entries.firstOrNull { it.apiValue == value } ?: ONLINE
    }
}

/**
 * A ready-made Application ID for a well-known game or app, taken from Discord's public
 * detectable-applications list (plus the long-standing Visual Studio Code RPC app).
 *
 * Picking one fills the Application ID and activity name; the name can still be edited.
 */
data class RpcPreset(
    val key: String,
    val name: String,
    val applicationId: String
)

val RpcPresets = listOf(
    RpcPreset("minecraft", "Minecraft", "1402418491272986635"),
    RpcPreset("roblox", "Roblox", "363445589247131668"),
    RpcPreset("gta_v", "Grand Theft Auto V", "1402418714716143646"),
    RpcPreset("valorant", "VALORANT", "700136079562375258"),
    RpcPreset("lol", "League of Legends", "1402418696126992445"),
    RpcPreset("cs2", "Counter-Strike 2", "1158877933042143272"),
    RpcPreset("fortnite", "Fortnite", "1402418703554842694"),
    RpcPreset("genshin", "Genshin Impact", "762434991303950386"),
    RpcPreset("apex", "Apex Legends", "542075586886107149"),
    RpcPreset("dota2", "Dota 2", "356875988589740042"),
    RpcPreset("overwatch", "Overwatch", "356875221078245376"),
    RpcPreset("rocket_league", "Rocket League", "356877880938070016"),
    RpcPreset("among_us", "Among Us", "1402418440685486130"),
    RpcPreset("stardew", "Stardew Valley", "359509387670192128"),
    RpcPreset("cyberpunk", "Cyberpunk 2077", "787443973538971748"),
    RpcPreset("elden_ring", "ELDEN RING", "1402418436809953330"),
    RpcPreset("osu", "osu!", "1402418239342120960"),
    RpcPreset("pubg", "PUBG: BATTLEGROUNDS", "1402418717781921935"),
    RpcPreset("mlbb", "Mobile Legends: Bang Bang", "1441992389232165056"),
    RpcPreset("vscode", "Visual Studio Code", "383226320970055681")
)

/** Activity types Discord shows as "<verb> <name>" in Rich Presence. Type 4 is Custom Status. */
enum class RpcActivityType(val apiValue: Int) {
    PLAYING(0),
    STREAMING(1),
    LISTENING(2),
    WATCHING(3),
    COMPETING(5);

    companion object {
        fun fromApiValue(value: Int?): RpcActivityType =
            entries.firstOrNull { it.apiValue == value } ?: PLAYING
    }
}

/**
 * Everything needed to render one account's Discord presence.
 *
 * Stored as JSON in `bot_tokens.presenceJson`, so adding another RPC field later is a payload
 * change rather than another database migration. Unknown or malformed JSON decodes to defaults,
 * which also clears legacy/empty rows safely.
 */
data class PresenceConfig(
    val status: PresenceStatus = PresenceStatus.ONLINE,
    val customStatusText: String = "",
    val rpcEnabled: Boolean = false,
    val rpcType: RpcActivityType = RpcActivityType.PLAYING,
    val rpcName: String = "",
    val rpcDetails: String = "",
    val rpcState: String = "",
    val rpcLargeImage: String = "",
    val rpcLargeText: String = "",
    val rpcSmallImage: String = "",
    val rpcSmallText: String = "",
    val rpcShowElapsed: Boolean = false,
    val rpcApplicationId: String = "",
    val rpcStreamUrl: String = ""
) {

    /** True when this configuration needs a live gateway session to be visible on Discord. */
    fun requiresConnection(): Boolean =
        status != PresenceStatus.ONLINE ||
            customStatusText.isNotBlank() ||
            (rpcEnabled && rpcName.isNotBlank())

    fun encode(): String = JSONObject()
        .put(KEY_STATUS, status.apiValue)
        .put(KEY_CUSTOM_TEXT, customStatusText)
        .put(KEY_RPC_ENABLED, rpcEnabled)
        .put(KEY_RPC_TYPE, rpcType.apiValue)
        .put(KEY_RPC_NAME, rpcName)
        .put(KEY_RPC_DETAILS, rpcDetails)
        .put(KEY_RPC_STATE, rpcState)
        .put(KEY_RPC_LARGE_IMAGE, rpcLargeImage)
        .put(KEY_RPC_LARGE_TEXT, rpcLargeText)
        .put(KEY_RPC_SMALL_IMAGE, rpcSmallImage)
        .put(KEY_RPC_SMALL_TEXT, rpcSmallText)
        .put(KEY_RPC_ELAPSED, rpcShowElapsed)
        .put(KEY_RPC_APPLICATION_ID, rpcApplicationId)
        .put(KEY_RPC_STREAM_URL, rpcStreamUrl)
        .toString()

    companion object {
        private const val KEY_STATUS = "status"
        private const val KEY_CUSTOM_TEXT = "customText"
        private const val KEY_RPC_ENABLED = "rpcEnabled"
        private const val KEY_RPC_TYPE = "rpcType"
        private const val KEY_RPC_NAME = "rpcName"
        private const val KEY_RPC_DETAILS = "rpcDetails"
        private const val KEY_RPC_STATE = "rpcState"
        private const val KEY_RPC_LARGE_IMAGE = "rpcLargeImage"
        private const val KEY_RPC_LARGE_TEXT = "rpcLargeText"
        private const val KEY_RPC_SMALL_IMAGE = "rpcSmallImage"
        private const val KEY_RPC_SMALL_TEXT = "rpcSmallText"
        private const val KEY_RPC_ELAPSED = "rpcElapsed"
        private const val KEY_RPC_APPLICATION_ID = "rpcApplicationId"
        private const val KEY_RPC_STREAM_URL = "rpcStreamUrl"

        fun decode(raw: String?): PresenceConfig {
            if (raw.isNullOrBlank()) return PresenceConfig()
            return try {
                val json = JSONObject(raw)
                PresenceConfig(
                    status = PresenceStatus.fromApiValue(json.optString(KEY_STATUS)),
                    customStatusText = json.optString(KEY_CUSTOM_TEXT),
                    rpcEnabled = json.optBoolean(KEY_RPC_ENABLED, false),
                    rpcType = RpcActivityType.fromApiValue(
                        if (json.has(KEY_RPC_TYPE)) json.optInt(KEY_RPC_TYPE) else null
                    ),
                    rpcName = json.optString(KEY_RPC_NAME),
                    rpcDetails = json.optString(KEY_RPC_DETAILS),
                    rpcState = json.optString(KEY_RPC_STATE),
                    rpcLargeImage = json.optString(KEY_RPC_LARGE_IMAGE),
                    rpcLargeText = json.optString(KEY_RPC_LARGE_TEXT),
                    rpcSmallImage = json.optString(KEY_RPC_SMALL_IMAGE),
                    rpcSmallText = json.optString(KEY_RPC_SMALL_TEXT),
                    rpcShowElapsed = json.optBoolean(KEY_RPC_ELAPSED, false),
                    rpcApplicationId = json.optString(KEY_RPC_APPLICATION_ID),
                    rpcStreamUrl = json.optString(KEY_RPC_STREAM_URL)
                )
            } catch (ignored: Exception) {
                PresenceConfig()
            }
        }
    }
}
