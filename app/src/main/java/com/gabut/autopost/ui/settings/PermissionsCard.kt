package com.gabut.autopost.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gabut.autopost.service.PostingService
import com.gabut.autopost.ui.components.SectionHeader
import com.gabut.autopost.ui.components.SoftDivider
import com.gabut.autopost.ui.components.StatusPill
import com.gabut.autopost.ui.components.Tone
import com.gabut.autopost.ui.i18n.t

/**
 * Shows what the app is allowed to do and why, so "it stops posting when the screen is off" is
 * never a mystery.
 *
 * Every row states its purpose, its live status, and - when it is not granted - the exact action
 * that fixes it. Status is re-read on resume, because the user grants these on a system screen and
 * comes straight back.
 */
@Composable
fun PermissionsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current

    var notificationsOn by remember { mutableStateOf(notificationsAllowed(context)) }
    var batteryUnrestricted by remember {
        mutableStateOf(PostingService.isIgnoringBatteryOptimizations(context))
    }

    // The system settings screens are a different task, so ON_RESUME is the moment the answer can
    // have changed. Without this the card would keep showing a stale "not allowed".
    LifecycleResumeEffect(Unit) {
        notificationsOn = notificationsAllowed(context)
        batteryUnrestricted = PostingService.isIgnoringBatteryOptimizations(context)
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsOn = granted && notificationsAllowed(context) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(
                title = t("Permissions", "Izin aplikasi"),
                subtitle = t(
                    "What FunkPost needs, and whether it is active",
                    "Apa yang dibutuhkan FunkPost, dan apakah sudah aktif"
                )
            )

            PermissionRow(
                icon = Icons.Filled.Notifications,
                title = t("Notifications", "Notifikasi"),
                body = t(
                    "Shows the posting status and warns you when a token is rejected.",
                    "Menampilkan status posting dan memberi tahu saat token ditolak."
                ),
                granted = notificationsOn,
                grantedLabel = t("Active", "Aktif"),
                missingLabel = t("Off", "Mati"),
                actionLabel = t("Enable", "Aktifkan"),
                onAction = {
                    if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        // Permanently denied or disabled in system settings: only the OS screen
                        // can turn it back on, so send the user straight there.
                        openNotificationSettings(context)
                    }
                },
                tag = "permission_notifications"
            )

            SoftDivider()

            PermissionRow(
                icon = Icons.Filled.Warning,
                title = t("Battery optimisation", "Optimasi baterai"),
                body = t(
                    "Android pauses background posting when the screen is off unless FunkPost " +
                        "is exempt.",
                    "Android menjeda posting latar belakang saat layar mati kecuali FunkPost " +
                        "dikecualikan."
                ),
                granted = batteryUnrestricted,
                grantedLabel = t("Unrestricted", "Tanpa batas"),
                missingLabel = t("Restricted", "Dibatasi"),
                actionLabel = t("Allow", "Izinkan"),
                onAction = {
                    runCatching {
                        context.startActivity(PostingService.buildBatteryOptimizationIntent(context))
                    }
                },
                tag = "permission_battery"
            )

            SoftDivider()

            PermissionRow(
                icon = Icons.Filled.CheckCircle,
                title = t("Internet", "Internet"),
                body = t(
                    "The only permission that reaches the network, used solely for discord.com.",
                    "Satu-satunya izin yang memakai jaringan, hanya untuk discord.com."
                ),
                granted = true,
                grantedLabel = t("Always on", "Selalu aktif"),
                missingLabel = "",
                actionLabel = null,
                onAction = {},
                tag = "permission_internet"
            )

            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(15.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = t(
                        "FunkPost never asks for contacts, storage, location or the microphone.",
                        "FunkPost tidak pernah meminta kontak, penyimpanan, lokasi, atau mikrofon."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    body: String,
    granted: Boolean,
    grantedLabel: String,
    missingLabel: String,
    actionLabel: String?,
    onAction: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = if (granted) grantedLabel else missingLabel,
                    tone = if (granted) Tone.SUCCESS else Tone.WARNING,
                    modifier = Modifier.testTag("${tag}_status")
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!granted && actionLabel != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.testTag("${tag}_action"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 0.dp,
                        vertical = 2.dp
                    )
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun notificationsAllowed(context: Context): Boolean {
    val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    if (!enabled) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra("android.provider.extra.APP_PACKAGE", context.packageName)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }
}
