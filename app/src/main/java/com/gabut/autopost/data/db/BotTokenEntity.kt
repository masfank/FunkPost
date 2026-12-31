package com.gabut.autopost.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One Discord bot configuration.
 *
 * Secrets are stored ONLY as ciphertext produced by the crypto layer (todo 4):
 * [encryptedToken] and [encryptedWebhookUrl] are never plaintext column names on purpose.
 */
@Entity(tableName = "bot_tokens")
data class BotTokenEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val encryptedToken: String,
    val useWebhook: Boolean = false,
    val encryptedWebhookUrl: String = "",
    val running: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Serialized [com.gabut.autopost.network.PresenceConfig]; empty means defaults. */
    val presenceJson: String = "",
    /** True while a gateway presence session is supposed to be alive. Reset on cold start. */
    val presenceActive: Boolean = false
)
