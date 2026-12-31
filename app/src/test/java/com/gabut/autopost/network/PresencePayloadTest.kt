package com.gabut.autopost.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class PresencePayloadTest {

    @Test
    fun configRoundTripsThroughJson() {
        val original = PresenceConfig(
            status = PresenceStatus.DND,
            customStatusText = "Busy building",
            rpcEnabled = true,
            rpcType = RpcActivityType.WATCHING,
            rpcName = "FunkPost",
            rpcDetails = "Details",
            rpcState = "State",
            rpcLargeImage = "large_key",
            rpcLargeText = "Large text",
            rpcSmallImage = "small_key",
            rpcSmallText = "Small text",
            rpcShowElapsed = true,
            rpcApplicationId = "123456789012345678",
            rpcStreamUrl = "https://example.test/stream"
        )

        assertEquals(original, PresenceConfig.decode(original.encode()))
    }

    @Test
    fun malformedOrLegacyJsonDecodesToDefaults() {
        assertEquals(PresenceConfig(), PresenceConfig.decode(""))
        assertEquals(PresenceConfig(), PresenceConfig.decode("not-json"))
        assertEquals(
            PresenceStatus.ONLINE,
            PresenceConfig.decode("""{"status":"weird"}""").status
        )
    }

    @Test
    fun payloadCarriesStatusCustomStatusAndRpcActivity() {
        val config = PresenceConfig(
            status = PresenceStatus.IDLE,
            customStatusText = "Chilling",
            rpcEnabled = true,
            rpcType = RpcActivityType.PLAYING,
            rpcName = "FunkPost",
            rpcDetails = "Auto posting",
            rpcState = "In channels",
            rpcLargeImage = "app_icon",
            rpcLargeText = "FunkPost icon",
            rpcSmallImage = "dot",
            rpcSmallText = "live",
            rpcShowElapsed = true,
            rpcApplicationId = "123456789012345678"
        )

        val payload = GatewayPayloads.presencePayload(config, startedAtMs = 1_700_000_000_000L)

        assertEquals("idle", payload.getString("status"))
        assertEquals(1_700_000_000_000L, payload.getLong("since"))
        assertFalse(payload.getBoolean("afk"))

        val activities = payload.getJSONArray("activities")
        assertEquals(2, activities.length())

        val custom = activities.getJSONObject(0)
        assertEquals("Custom Status", custom.getString("name"))
        assertEquals(4, custom.getInt("type"))
        assertEquals("Chilling", custom.getString("state"))

        val rpc = activities.getJSONObject(1)
        assertEquals("FunkPost", rpc.getString("name"))
        assertEquals(0, rpc.getInt("type"))
        assertEquals("Auto posting", rpc.getString("details"))
        assertEquals("In channels", rpc.getString("state"))
        assertEquals("123456789012345678", rpc.getString("application_id"))
        assertEquals(
            1_700_000_000_000L,
            rpc.getJSONObject("timestamps").getLong("start")
        )
        val assets = rpc.getJSONObject("assets")
        assertEquals("app_icon", assets.getString("large_image"))
        assertEquals("FunkPost icon", assets.getString("large_text"))
        assertEquals("dot", assets.getString("small_image"))
        assertEquals("live", assets.getString("small_text"))
    }

    @Test
    fun streamingUrlIsOnlyIncludedForStreamingType() {
        val streaming = PresenceConfig(
            rpcEnabled = true,
            rpcType = RpcActivityType.STREAMING,
            rpcName = "Live",
            rpcStreamUrl = "https://twitch.tv/test"
        )
        val streamingActivity = GatewayPayloads.presencePayload(streaming, 1L)
            .getJSONArray("activities").getJSONObject(0)
        assertEquals("https://twitch.tv/test", streamingActivity.getString("url"))

        val playing = streaming.copy(rpcType = RpcActivityType.PLAYING)
        val playingActivity = GatewayPayloads.presencePayload(playing, 1L)
            .getJSONArray("activities").getJSONObject(0)
        assertFalse(playingActivity.has("url"))
    }

    @Test
    fun longFieldsAreClippedToDiscordLimits() {
        val config = PresenceConfig(
            customStatusText = "x".repeat(300),
            rpcEnabled = true,
            rpcName = "n".repeat(300)
        )
        val activities = GatewayPayloads.presencePayload(config, 1L)
            .getJSONArray("activities")
        assertEquals(128, activities.getJSONObject(0).getString("state").length)
        assertEquals(128, activities.getJSONObject(1).getString("name").length)
    }

    @Test
    fun identifyUsesProvidedPresenceAndFallsBackToEmpty() {
        val present = JSONObject().put("status", "dnd")
            .put("since", 0)
            .put("activities", org.json.JSONArray())
            .put("afk", false)
        val withPresence = JSONObject(
            GatewayPayloads.identify("token", 123, present)
        )
        assertEquals(
            "dnd",
            withPresence.getJSONObject("d")
                .getJSONObject("presence")
                .getString("status")
        )

        val fallback = JSONObject(
            GatewayPayloads.identify("token", 123)
        )
        assertEquals(
            "online",
            fallback.getJSONObject("d")
                .getJSONObject("presence")
                .getString("status")
        )
    }

    @Test
    fun presetApplicationIdsAreUniqueSnowflakes() {
        assertTrue(RpcPresets.size >= 10)
        val ids = RpcPresets.map { it.applicationId }
        assertEquals("preset application IDs must be unique", ids.size, ids.toSet().size)
        val keys = RpcPresets.map { it.key }
        assertEquals("preset keys must be unique", keys.size, keys.toSet().size)
        RpcPresets.forEach { preset ->
            assertTrue("${preset.key} id must be digits", preset.applicationId.all(Char::isDigit))
            assertTrue("${preset.key} name must not be blank", preset.name.isNotBlank())
        }
        val idsUsed = RpcPresets.associate { it.applicationId to it.name }
        assertEquals("Minecraft", idsUsed["1402418491272986635"])
        assertEquals("Visual Studio Code", idsUsed["383226320970055681"])
        assertEquals("VALORANT", idsUsed["700136079562375258"])
    }

    @Test
    fun requiresConnectionReflectsMeaningfulPresence() {
        assertFalse(PresenceConfig().requiresConnection())
        assertTrue(PresenceConfig(status = PresenceStatus.INVISIBLE).requiresConnection())
        assertTrue(PresenceConfig(customStatusText = "hi").requiresConnection())
        assertTrue(
            PresenceConfig(rpcEnabled = true, rpcName = "FunkPost").requiresConnection()
        )
        assertFalse(PresenceConfig(rpcEnabled = true, rpcName = " ").requiresConnection())
    }
}
