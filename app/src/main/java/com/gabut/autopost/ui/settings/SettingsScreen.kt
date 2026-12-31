package com.gabut.autopost.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.gabut.autopost.network.PresenceConfig
import com.gabut.autopost.network.PresenceStatus
import com.gabut.autopost.network.RpcActivityType
import com.gabut.autopost.network.RpcPresets
import com.gabut.autopost.ui.AutoPostViewModel
import com.gabut.autopost.ui.components.EmptyState
import com.gabut.autopost.ui.components.InitialAvatar
import com.gabut.autopost.ui.components.MessageBanner
import com.gabut.autopost.ui.components.SectionHeader
import com.gabut.autopost.ui.components.Tone
import com.gabut.autopost.ui.components.pluralT
import com.gabut.autopost.ui.i18n.AppLanguage
import com.gabut.autopost.ui.i18n.t
import com.gabut.autopost.ui.theme.LocalAutoPostColors

/** Settings tab: rename the active bot, rotate its token, test nothing, write nothing to disk. */
@Composable
fun SettingsScreen(viewModel: AutoPostViewModel, modifier: Modifier = Modifier) {
    val tokens by viewModel.tokens.collectAsState()
    val activeId by viewModel.activeTokenId.collectAsState()
    val error by viewModel.error.collectAsState()
    val info by viewModel.info.collectAsState()
    val selected = tokens.firstOrNull { it.id == (activeId ?: tokens.firstOrNull()?.id) }

    if (selected == null) {
        // Same scroll + spacing treatment as the configured view: on short screens the language,
        // permissions and tutorial cards overflow, and without a scroll they were clipped under
        // the navigation bar with no gap between them.
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            EmptyState(
                title = t("Nothing to configure", "Belum ada yang bisa diatur"),
                hint = t(
                    "Add a bot on the Bots tab first, then come back here.",
                    "Tambahkan bot di tab Bot dulu, lalu kembali ke sini."
                ),
                icon = Icons.Filled.Settings,
                modifier = Modifier.testTag("settings_empty")
            )
            LanguageCard(viewModel)
            PermissionsCard()
            TutorialsCard()
        }
        return
    }

    var name by remember(selected.id) { mutableStateOf(selected.name) }
    var token by remember(selected.id) { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    val storedPresence = remember(selected.id) { selected.presence }
    var statusType by remember(selected.id) { mutableStateOf(storedPresence.status) }
    var customStatusText by remember(selected.id) { mutableStateOf(storedPresence.customStatusText) }
    var rpcEnabled by remember(selected.id) { mutableStateOf(storedPresence.rpcEnabled) }
    var rpcType by remember(selected.id) { mutableStateOf(storedPresence.rpcType) }
    var rpcName by remember(selected.id) { mutableStateOf(storedPresence.rpcName) }
    var rpcDetails by remember(selected.id) { mutableStateOf(storedPresence.rpcDetails) }
    var rpcState by remember(selected.id) { mutableStateOf(storedPresence.rpcState) }
    var rpcLargeImage by remember(selected.id) { mutableStateOf(storedPresence.rpcLargeImage) }
    var rpcLargeText by remember(selected.id) { mutableStateOf(storedPresence.rpcLargeText) }
    var rpcSmallImage by remember(selected.id) { mutableStateOf(storedPresence.rpcSmallImage) }
    var rpcSmallText by remember(selected.id) { mutableStateOf(storedPresence.rpcSmallText) }
    var rpcApplicationId by remember(selected.id) { mutableStateOf(storedPresence.rpcApplicationId) }
    var rpcStreamUrl by remember(selected.id) { mutableStateOf(storedPresence.rpcStreamUrl) }
    var rpcShowElapsed by remember(selected.id) { mutableStateOf(storedPresence.rpcShowElapsed) }
    var presetMenuOpen by remember(selected.id) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Identity header: who am I editing.
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialAvatar(name = selected.name, selected = true)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = selected.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${selected.maskedToken}  •  " +
                            pluralT(selected.channelCount, "channel", "channels"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Bot identity card.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader(title = t("Bot identity", "Identitas bot"))

                OutlinedTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_name_field"),
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(t("Bot name", "Nama bot")) },
                    singleLine = true
                )

                OutlinedTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_token_field"),
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(t("New token", "Token baru")) },
                    placeholder = {
                        Text(t("Leave blank to keep current", "Kosongkan untuk pakai yang sekarang"))
                    },
                    singleLine = true,
                    visualTransformation = if (reveal) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        // A word instead of an icon: the app has no eye glyph and "Show/Hide"
                        // needs no explanation.
                        TextButton(
                            modifier = Modifier.testTag("settings_reveal_toggle"),
                            onClick = { reveal = !reveal }
                        ) {
                            Text(
                                text = if (reveal) t("Hide", "Sembunyi") else t("Show", "Lihat"),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    },
                    supportingText = {
                        Text(
                            t(
                                "The token is replaced only when you type a new one.",
                                "Token hanya diganti kalau kamu mengetik token baru."
                            )
                        )
                    }
                )
            }
        }

        // Discord status card: the dot (online/idle/dnd/invisible) and the custom text.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader(
                    title = t("Discord status", "Status Discord"),
                    subtitle = if (selected.presenceActive) {
                        t(
                            "Presence is active while FunkPost is running",
                            "Presence aktif selama FunkPost berjalan"
                        )
                    } else {
                        t(
                            "Applied to the account behind this token",
                            "Diterapkan ke akun di balik token ini"
                        )
                    },
                    trailing = if (selected.presenceActive) {
                        {
                            TextButton(
                                modifier = Modifier.testTag("settings_stop_presence"),
                                onClick = { viewModel.stopPresence(selected.id) }
                            ) {
                                Text(t("Stop", "Hentikan"))
                            }
                        }
                    } else null
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PresenceStatus.entries.forEach { option ->
                        val selectedStatus = statusType == option
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { statusType = option }
                                .testTag("settings_status_${option.apiValue}"),
                            shape = MaterialTheme.shapes.medium,
                            color = if (selectedStatus) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selectedStatus) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(presenceDotColor(option))
                                )
                                Text(
                                    text = presenceStatusLabel(option),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_custom_status_field"),
                    value = customStatusText,
                    onValueChange = { customStatusText = it.take(128) },
                    label = { Text(t("Custom status text", "Teks status kustom")) },
                    placeholder = {
                        Text(
                            t(
                                "Leave blank to only set the dot",
                                "Kosongkan untuk hanya atur titik status"
                            )
                        )
                    },
                    singleLine = true
                )
            }
        }

        // Rich Presence (RPC) card.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = t("Rich Presence (RPC)", "Rich Presence (RPC)"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = t(
                                "Show an activity on this account",
                                "Tampilkan aktivitas di akun ini"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        modifier = Modifier.testTag("settings_rpc_toggle"),
                        checked = rpcEnabled,
                        onCheckedChange = { rpcEnabled = it }
                    )
                }

                if (rpcEnabled) {
                    Text(
                        text = t("Activity type", "Jenis aktivitas"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RpcActivityType.entries.forEach { type ->
                            val chosen = rpcType == type
                            Surface(
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { rpcType = type }
                                    .testTag("settings_rpc_type_${type.apiValue}"),
                                shape = MaterialTheme.shapes.medium,
                                color = if (chosen) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (chosen) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                )
                            ) {
                                Text(
                                    text = rpcTypeLabel(type),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Preset picker: fills the Application ID and activity name of a famous
                    // game/app from Discord's public detectable-applications list.
                    Box {
                        OutlinedButton(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_rpc_presets"),
                            onClick = { presetMenuOpen = true }
                        ) {
                            Text(t("Pick game/app template", "Pilih template game/app"))
                        }
                        DropdownMenu(
                            expanded = presetMenuOpen,
                            onDismissRequest = { presetMenuOpen = false }
                        ) {
                            RpcPresets.forEach { preset ->
                                DropdownMenuItem(
                                    modifier = Modifier.testTag("settings_rpc_preset_${preset.key}"),
                                    text = {
                                        Column {
                                            Text(
                                                text = preset.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = preset.applicationId,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        rpcApplicationId = preset.applicationId
                                        rpcName = preset.name
                                        rpcType = RpcActivityType.PLAYING
                                        presetMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_name_field"),
                        value = rpcName,
                        onValueChange = { rpcName = it.take(128) },
                        label = { Text(t("Activity name", "Nama aktivitas")) },
                        placeholder = { Text(t("Required, e.g. FunkPost", "Wajib, contoh: FunkPost")) },
                        singleLine = true
                    )

                    if (rpcType == RpcActivityType.STREAMING) {
                        OutlinedTextField(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_rpc_stream_url_field"),
                            value = rpcStreamUrl,
                            onValueChange = { rpcStreamUrl = it },
                            label = { Text(t("Stream URL", "URL stream")) },
                            placeholder = { Text("https://twitch.tv/...") },
                            singleLine = true
                        )
                    }

                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_details_field"),
                        value = rpcDetails,
                        onValueChange = { rpcDetails = it.take(128) },
                        label = { Text(t("Details", "Detail")) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_state_field"),
                        value = rpcState,
                        onValueChange = { rpcState = it.take(128) },
                        label = { Text(t("State", "Status aktivitas")) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_application_id_field"),
                        value = rpcApplicationId,
                        onValueChange = { rpcApplicationId = it.filter(Char::isDigit).take(32) },
                        label = { Text(t("Application ID (optional)", "Application ID (opsional)")) },
                        supportingText = {
                            Text(
                                t(
                                    "Needed for Rich Presence images/assets",
                                    "Dibutuhkan untuk gambar/aset Rich Presence"
                                )
                            )
                        },
                        singleLine = true
                    )
                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_large_image_field"),
                        value = rpcLargeImage,
                        onValueChange = { rpcLargeImage = it.take(256) },
                        label = { Text(t("Large image key / URL", "Key / URL gambar besar")) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_large_text_field"),
                        value = rpcLargeText,
                        onValueChange = { rpcLargeText = it.take(128) },
                        label = { Text(t("Large image text", "Teks gambar besar")) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_small_image_field"),
                        value = rpcSmallImage,
                        onValueChange = { rpcSmallImage = it.take(256) },
                        label = { Text(t("Small image key / URL", "Key / URL gambar kecil")) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_rpc_small_text_field"),
                        value = rpcSmallText,
                        onValueChange = { rpcSmallText = it.take(128) },
                        label = { Text(t("Small image text", "Teks gambar kecil")) },
                        singleLine = true
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = t("Show elapsed time", "Tampilkan waktu berjalan"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = t(
                                    "Counts up from when presence starts",
                                    "Dihitung sejak presence dimulai"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            modifier = Modifier.testTag("settings_rpc_elapsed_toggle"),
                            checked = rpcShowElapsed,
                            onCheckedChange = { rpcShowElapsed = it }
                        )
                    }
                }
            }
        }

        val presenceConfig = PresenceConfig(
            status = statusType,
            customStatusText = customStatusText,
            rpcEnabled = rpcEnabled,
            rpcType = rpcType,
            rpcName = rpcName,
            rpcDetails = rpcDetails,
            rpcState = rpcState,
            rpcLargeImage = rpcLargeImage,
            rpcLargeText = rpcLargeText,
            rpcSmallImage = rpcSmallImage,
            rpcSmallText = rpcSmallText,
            rpcShowElapsed = rpcShowElapsed,
            rpcApplicationId = rpcApplicationId,
            rpcStreamUrl = rpcStreamUrl
        )
        val dirty = name.trim() != selected.name || token.isNotBlank() ||
            presenceConfig != selected.presence
        Button(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_save_button"),
            enabled = dirty,
            onClick = {
                viewModel.saveTokenSettings(
                    selected.id,
                    name,
                    token.ifBlank { null },
                    presenceConfig
                ) {
                    // Normalise the fields so the "saved" state is visibly clean again.
                    token = ""
                    name = if (name.isBlank()) selected.name else name.trim()
                }
            }
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(t("Save changes", "Simpan perubahan"))
        }

        error?.let {
            MessageBanner(
                message = it,
                tone = Tone.ERROR,
                modifier = Modifier.testTag("settings_error")
            )
        }
        info?.let {
            MessageBanner(
                message = it,
                tone = Tone.SUCCESS,
                modifier = Modifier.testTag("settings_info")
            )
        }

        LanguageCard(viewModel)
        PermissionsCard()
        TutorialsCard()
    }
}

private const val TUTORIAL_PC_URL = "https://youtu.be/LnBnm_tZlyU?si=J3wSpuRaXqI5ycUj"
private const val TUTORIAL_ANDROID_URL = "https://youtu.be/OvOKuKZwuwQ?si=LCoqhtTlKJv74VxG"

@Composable
fun TutorialsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader(
                title = t("Tutorials", "Tutorial"),
                subtitle = t(
                    "Videos on how to get a token for this app.",
                    "Video cara mendapatkan token untuk dipakai di app ini."
                ),
            )
            TutorialLink(
                tag = "tutorial_link_pc",
                title = t("PC setup", "Lewat PC"),
                subtitle = t(
                    "How to get a token on a PC or laptop",
                    "Cara mendapatkan token lewat PC atau laptop"
                ),
                url = TUTORIAL_PC_URL,
                onClick = { openUrl(context, it) }
            )
            TutorialLink(
                tag = "tutorial_link_android",
                title = t("Android setup", "Lewat Android"),
                subtitle = t(
                    "How to get a token on an Android phone",
                    "Cara mendapatkan token lewat HP Android"
                ),
                url = TUTORIAL_ANDROID_URL,
                onClick = { openUrl(context, it) }
            )
        }
    }
}

@Composable
private fun TutorialLink(
    tag: String,
    title: String,
    subtitle: String,
    url: String,
    onClick: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable { onClick(url) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = t("Watch", "Tonton"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, url.toUri())
        )
    }
}

private fun presenceDotColor(status: PresenceStatus): Color = when (status) {
    PresenceStatus.ONLINE -> Color(0xFF23A55A)
    PresenceStatus.IDLE -> Color(0xFFF0B232)
    PresenceStatus.DND -> Color(0xFFF23F43)
    PresenceStatus.INVISIBLE -> Color(0xFF80848E)
}

private fun presenceStatusLabel(status: PresenceStatus): String = when (status) {
    PresenceStatus.ONLINE -> "Online"
    PresenceStatus.IDLE -> "Idle"
    PresenceStatus.DND -> "DND"
    PresenceStatus.INVISIBLE -> "Invisible"
}

private fun rpcTypeLabel(type: RpcActivityType): String = when (type) {
    RpcActivityType.PLAYING -> t("Playing", "Main")
    RpcActivityType.STREAMING -> "Streaming"
    RpcActivityType.LISTENING -> t("Listening", "Mendengar")
    RpcActivityType.WATCHING -> t("Watching", "Menonton")
    RpcActivityType.COMPETING -> t("Competing", "Bersaing")
}

/**
 * Language switch. The two options are written in their own language ("English", "Bahasa
 * Indonesia") so the choice stays readable no matter which one is active.
 */
@Composable
fun LanguageCard(viewModel: AutoPostViewModel, modifier: Modifier = Modifier) {
    val current by viewModel.language.collectAsState()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeader(
                title = t("Language", "Bahasa"),
                subtitle = t(
                    "Applies to every screen and notification",
                    "Berlaku untuk semua layar dan notifikasi"
                )
            )
            AppLanguage.entries.forEach { language ->
                val selected = current == language
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { viewModel.setLanguage(language) }
                        .testTag("language_${language.code}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = language.nativeName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = language.englishName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
