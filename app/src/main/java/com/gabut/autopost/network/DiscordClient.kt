package com.gabut.autopost.network

import android.util.Log
import com.gabut.autopost.crypto.MaskedPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Discord REST calls used by the posting loop.
 *
 * The client owns no retry policy on purpose: the scheduler decides when to try again, because a
 * blind retry is what turns a 429 into a revoked token. Every request for a bot token first takes
 * a permit from [rateLimiter].
 */
class DiscordClient(
    private val http: OkHttpClient = defaultClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val rateLimiter: PerTokenRateLimiter = PerTokenRateLimiter(),
    private val now: () -> Long = System::currentTimeMillis
) {

    private enum class AuthShape { BOT, USER }

    /** token -> the shape Discord accepted, so the probe below happens once per token per process. */
    private val acceptedShape = ConcurrentHashMap<String, AuthShape>()

    /**
     * Posts [content] to [channelId] as the account behind [token].
     *
     * Discord accepts two auth shapes and only one matches a given token:
     * - bot token: `Bot <token>` with a `DiscordBot (url, version)` User-Agent;
     * - user token: the raw token with the browser User-Agent [VerifierClient] already uses.
     *
     * A user token sent as `Bot <token>` is answered with 401 `Unauthorized`, so the first call for
     * a token tries the bot shape and falls back to the user shape on that 401. Whichever works is
     * remembered for the rest of the process.
     */
    suspend fun sendMessage(token: String, channelId: String, content: String): SendResult {
        val key = rawAuthorization(token)
        acceptedShape[key]?.let { shape -> return post(key, channelId, content, shape) }

        val asBot = post(key, channelId, content, AuthShape.BOT)
        if (asBot !is SendResult.AuthFailed || asBot.code != 401) {
            if (asBot !is SendResult.AuthFailed) acceptedShape[key] = AuthShape.BOT
            return asBot
        }
        val asUser = post(key, channelId, content, AuthShape.USER)
        if (asUser !is SendResult.AuthFailed) acceptedShape[key] = AuthShape.USER
        return asUser
    }

    private suspend fun post(
        rawToken: String,
        channelId: String,
        content: String,
        shape: AuthShape
    ): SendResult {
        val authorization = when (shape) {
            AuthShape.BOT -> botAuthorization(rawToken)
            AuthShape.USER -> rawToken
        }
        rateLimiter.acquire("token:$authorization")
        val body = JSONObject().put("content", content).toString()
        val request = Request.Builder()
            .url("$baseUrl/channels/$channelId/messages")
            .header("Authorization", authorization)
            .headersFor(shape)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return execute(request)
    }

    /**
     * Sends the reference's logging embed to [webhookUrl] (shape copied from `autopost.py:70-89`).
     *
     * [success] only switches the colour and the status field; the rest of the embed is identical,
     * which is what makes the two messages comparable in Discord.
     */
    suspend fun sendWebhookLog(
        webhookUrl: String,
        channelId: String?,
        message: String,
        success: Boolean
    ): SendResult {
        val embed = buildEmbed(channelId, message, success)
        val payload = JSONObject().put("embeds", JSONArray().put(embed)).toString()
        val request = Request.Builder()
            .url(webhookUrl)
            .discordHeaders()
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return execute(request)
    }

    /**
     * Clears (or sets) the account's custom status text via `PATCH /users/@me/settings`.
     *
     * [status] is optional on purpose: sending `"online"` used to force the account online again
     * when the user stopped presence. Live presence (dot, custom status, RPC) is carried by the
     * gateway session; this endpoint is only used to clear a custom status left over from older
     * builds. A bot token has no /settings and answers 403, which the caller can report.
     */
    suspend fun updateUserStatus(
        token: String,
        status: String?,
        customText: String?
    ): SendResult {
        val authorization = rawAuthorization(token)
        val body = JSONObject().apply {
            if (!status.isNullOrBlank()) put("status", status)
            if (customText.isNullOrBlank()) {
                put("custom_status", JSONObject.NULL)
            } else {
                put("custom_status", JSONObject().put("text", customText.take(MAX_CUSTOM_STATUS_LENGTH)))
            }
        }
        val request = Request.Builder()
            .url("$baseUrl/users/@me/settings")
            .header("Authorization", authorization)
            .headersFor(AuthShape.USER)
            .patch(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return execute(request)
    }

    internal fun buildEmbed(channelId: String?, message: String, success: Boolean): JSONObject {
        val statusText = if (success) "> Success" else "> Failed"
        val timestamp = SimpleDateFormat("dd MMMM yyyy  hh:mm:ss a", Locale.ENGLISH)
            .format(Date(now()))

        return JSONObject()
            .put(
                "title", "\u003ca:ms_discord:1129069176917610619\u003e FunkPost Discord" +
                        "\u003ca:ms_discord:1129069176917610619\u003e"
            )
            .put("description", "> **Details Info**")
            .put("color", if (success) COLOUR_SUCCESS else COLOUR_FAILURE)
            .put("fields", JSONArray().apply {
                put(field("<a:live:1247888274161143878> Status Log", statusText))
                put(field("<:BS_Time:1182386606661972099> Date Time", "> $timestamp"))
                put(
                    field(
                        "<:discord:1263889532688797727> Channel Target",
                        if (channelId.isNullOrBlank()) "> Unknown" else "> <#$channelId>"
                    )
                )
                put(field("<a:ki_verify:1193420850511224913> Status Message", "> $message"))
            })
            .put("footer", JSONObject().put("text", FOOTER))
            .put("timestamp", isoNow())
    }

    private fun field(name: String, value: String): JSONObject =
        JSONObject().put("name", name).put("value", value).put("inline", false)

    private fun isoNow(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return format.format(Date(now()))
    }

    private suspend fun execute(request: Request): SendResult = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(request).execute()
        } catch (failure: IOException) {
            Log.w(
                TAG,
                "transport failure for ${MaskedPreview.of(request.header("Authorization") ?: request.url.toString())}"
            )
            return@withContext SendResult.NetworkError
        }
        response.use { it.toResult() }
    }

    private fun Response.toResult(): SendResult {
        val status = code
        return when {
            status in 200..299 -> SendResult.Success(status, nextAllowedAtMillis())
            status == 429 -> parseRateLimited()
            status == 401 || status == 403 -> classifyAuthFailure(status, body?.string().orEmpty())
            else -> SendResult.Other(status)
        }
    }

    /**
     * Discord puts the real reason in the JSON body. A 403 with `Missing Permissions` (50013) or
     * `Missing Access` (50001) is this channel refusing the bot, not a dead token, so it must stay
     * a per-channel failure and never stop the token's other channels.
     */
    private fun classifyAuthFailure(status: Int, rawBody: String): SendResult {
        val error = parseDiscordError(rawBody)
        if (status == 403 && error.code in PERMISSION_ERROR_CODES) {
            return SendResult.Other(status, error.message)
        }
        return SendResult.AuthFailed(status, error.message)
    }

    private data class DiscordError(val code: Int?, val message: String?)

    /** Best-effort read of Discord's `{"code": ..., "message": ...}`; nulls when the body is not JSON. */
    private fun parseDiscordError(rawBody: String): DiscordError {
        if (rawBody.isBlank()) return DiscordError(null, null)
        return try {
            val json = JSONObject(rawBody)
            DiscordError(
                code = if (json.has("code")) json.optInt("code") else null,
                message = json.optString("message")
                    .takeIf { it.isNotBlank() }
                    ?.take(MAX_DETAIL_LENGTH)
            )
        } catch (ignored: org.json.JSONException) {
            // Cloudflare and friends answer with HTML; no structured reason to carry.
            DiscordError(null, null)
        }
    }

    /**
     * Bot-API headers: Discord's edge answers a bot request with a browser UA (or a bare library
     * UA) with `40333 internal network error` (discord-api-docs#6473), so a bot call has to identify
     * itself as `DiscordBot (url, version)`.
     */
    private fun Request.Builder.discordHeaders(): Request.Builder = this
        .header("User-Agent", BOT_USER_AGENT)
        .header("Content-Type", JSON_MEDIA_TYPE.toString())

    /** User-token calls keep the browser-shaped headers [VerifierClient] uses. */
    private fun Request.Builder.headersFor(shape: AuthShape): Request.Builder = when (shape) {
        AuthShape.BOT -> discordHeaders()
        AuthShape.USER -> this
            .header("User-Agent", GatewayPayloads.USER_AGENT)
            .header("X-Discord-Locale", "en-US")
            .header("Content-Type", JSON_MEDIA_TYPE.toString())
    }

    /** Turns `X-RateLimit-Remaining: 0` + `X-RateLimit-Reset-After` into an absolute deadline. */
    private fun Response.nextAllowedAtMillis(): Long? {
        val remaining = header("X-RateLimit-Remaining")?.toIntOrNull() ?: return null
        if (remaining > 0) return null
        val resetAfter = header("X-RateLimit-Reset-After")?.toDoubleOrNull() ?: return null
        return now() + (resetAfter * 1000.0).toLong()
    }

    private fun Response.parseRateLimited(): SendResult {
        val rawBody = body?.string().orEmpty()
        var retryAfterMs = 1000L
        var global = false

        if (rawBody.isNotBlank()) {
            try {
                val json = JSONObject(rawBody)
                if (json.has("retry_after")) {
                    retryAfterMs = (json.getDouble("retry_after") * 1000.0).toLong()
                }
                global = json.optBoolean("global", false)
            } catch (ignored: org.json.JSONException) {
                // Keep the defaults; a malformed 429 is still a 429.
            }
        }

        header("Retry-After")?.toDoubleOrNull()?.let { retryAfterMs = (it * 1000.0).toLong() }
        return SendResult.RateLimited(retryAfterMs.coerceAtLeast(0L), global)
    }

    companion object {
        private const val TAG = "DiscordClient"
        private const val DEFAULT_BASE_URL = "https://discord.com/api/v10"

        /** Bot REST auth is `Bot <token>`; tolerate a token pasted with the prefix already attached. */
        internal fun botAuthorization(token: String): String = "Bot ${rawAuthorization(token)}"

        /** The token without any `Bot ` prefix, i.e. the form a user token is sent in. */
        internal fun rawAuthorization(token: String): String {
            val trimmed = token.trim()
            return if (trimmed.startsWith("Bot ", ignoreCase = true)) {
                trimmed.substring(4).trim()
            } else {
                trimmed
            }
        }

        /** Discord error codes meaning "this bot may not post in this channel", not "token dead". */
        private val PERMISSION_ERROR_CODES = setOf(50001, 50013)
        private const val MAX_DETAIL_LENGTH = 120

        /** Discord rejects a custom status longer than 128 characters, so clip before sending. */
        private const val MAX_CUSTOM_STATUS_LENGTH = 128
        private const val BOT_USER_AGENT =
            "DiscordBot (https://tako.id/anrizz, ${com.gabut.autopost.BuildConfig.VERSION_NAME})"
        private const val COLOUR_SUCCESS = 65280
        private const val COLOUR_FAILURE = 16711680
        private const val FOOTER = "FunkPost By Lantas Continental. design By Void_String"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
