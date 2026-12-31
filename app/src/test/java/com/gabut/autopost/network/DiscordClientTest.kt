package com.gabut.autopost.network

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/**
 * Guards the cause of the wall of 403s on the posting path: Discord's edge answers a bot request
 * that carries a browser UA (or a bare library UA) with `40333 internal network error`, and bot
 * REST auth must be `Authorization: Bot <token>`. Both only apply to bot calls - user-token calls
 * such as [VerifierClient] keep the browser UA.
 *
 * Plus the classification rule: a 403 `Missing Permissions` is a channel failure, not a dead token.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DiscordClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client() = DiscordClient(
        baseUrl = server.url("/api/v10").toString().trimEnd('/')
    )

    @Test
    fun sendMessageSendsBotPrefixAndDiscordBotUserAgent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val result = client().sendMessage("raw-token", "123", "hello")

        assertTrue(result is SendResult.Success)
        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/v10/channels/123/messages", recorded.path)
        assertEquals("Bot raw-token", recorded.getHeader("Authorization"))
        val userAgent = recorded.getHeader("User-Agent")
        assertNotNull(userAgent)
        assertTrue(userAgent!!.startsWith("DiscordBot ("))
        assertFalse(userAgent.contains("Mozilla"))
    }

    @Test
    fun tokenAlreadyCarryingBotPrefixIsNotDoubled() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        client().sendMessage("Bot raw-token", "123", "hello")

        assertEquals("Bot raw-token", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun missingPermissions403IsAChannelFailureNotTokenDeath() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"message":"Missing Permissions","code":50013}""")
        )

        val result = client().sendMessage("raw-token", "123", "hello")

        assertEquals(SendResult.Other(403, "Missing Permissions"), result)
    }

    @Test
    fun unauthorized401IsAuthFailedWithDiscordReason() = runBlocking {
        val unauthorized = MockResponse().setResponseCode(401)
            .setBody("""{"message":"401: Unauthorized","code":0}""")
        server.enqueue(unauthorized)
        server.enqueue(unauthorized)

        val result = client().sendMessage("raw-token", "123", "hello")

        assertEquals(SendResult.AuthFailed(401, "401: Unauthorized"), result)
    }

    @Test
    fun userTokenFallsBackToRawAuthorizationAndBrowserUserAgent() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"message":"401: Unauthorized","code":0}""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val result = client().sendMessage("user-token", "123", "hello")

        assertTrue(result is SendResult.Success)
        val asBot = server.takeRequest()
        assertEquals("Bot user-token", asBot.getHeader("Authorization"))
        val asUser = server.takeRequest()
        assertEquals("user-token", asUser.getHeader("Authorization"))
        assertTrue(asUser.getHeader("User-Agent")!!.contains("Chrome/"))
    }

    @Test
    fun acceptedShapeIsRememberedForTheToken() = runBlocking {
        val client = client()
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"message":"401: Unauthorized","code":0}""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        client.sendMessage("user-token", "123", "hello")
        server.takeRequest()
        server.takeRequest()

        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        client.sendMessage("user-token", "123", "hello")

        assertEquals("user-token", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun cloudflare403WithHtmlIsStillAuthFailed() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("<html><body>You are being blocked</body></html>")
        )

        val result = client().sendMessage("raw-token", "123", "hello")

        assertEquals(SendResult.AuthFailed(403, null), result)
    }

    @Test
    fun updateUserStatusPatchesSettingsWithRawTokenAndBrowserUserAgent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val result = client().updateUserStatus("user-token", "dnd", "Busy")

        assertTrue(result is SendResult.Success)
        val recorded = server.takeRequest()
        assertEquals("PATCH", recorded.method)
        assertEquals("/api/v10/users/@me/settings", recorded.path)
        assertEquals("user-token", recorded.getHeader("Authorization"))
        assertTrue(recorded.getHeader("User-Agent")!!.contains("Chrome/"))
        val body = org.json.JSONObject(recorded.body.readUtf8())
        assertEquals("dnd", body.getString("status"))
        assertEquals("Busy", body.getJSONObject("custom_status").getString("text"))
    }

    @Test
    fun updateUserStatusClearsCustomStatusAndClipsLongText() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        client().updateUserStatus("user-token", "invisible", null)
        val cleared = org.json.JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("invisible", cleared.getString("status"))
        assertTrue(cleared.isNull("custom_status"))

        client().updateUserStatus("user-token", "online", "z".repeat(200))
        val clipped = org.json.JSONObject(server.takeRequest().body.readUtf8())
        assertEquals(128, clipped.getJSONObject("custom_status").getString("text").length)
    }

    @Test
    fun clearingCustomStatusDoesNotForceTheAccountOnline() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        val result = client().updateUserStatus("user-token", null, null)

        assertTrue(result is SendResult.Success)
        val body = org.json.JSONObject(server.takeRequest().body.readUtf8())
        assertFalse("status must be omitted so the account is not forced online", body.has("status"))
        assertTrue(body.isNull("custom_status"))
    }

    @Test
    fun botAuthorizationNormalisesBothShapes() {
        assertEquals("Bot abc", DiscordClient.botAuthorization("abc"))
        assertEquals("Bot abc", DiscordClient.botAuthorization("  abc  "))
        assertEquals("Bot abc", DiscordClient.botAuthorization("Bot abc"))
        assertEquals("Bot abc", DiscordClient.botAuthorization("bot abc"))
    }
}
