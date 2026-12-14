package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BubuSettings
import com.example.data.SystemReadiness
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianContainer
import kotlin.math.roundToInt

@Composable
fun SystemSettingsScreen(
    settings: BubuSettings,
    readiness: SystemReadiness,
    onUpdateOwnerName: (String) -> Unit,
    onUpdateWakePhrases: (String) -> Unit,
    onSetActivationSound: (Boolean) -> Unit,
    onSetBackgroundListening: (Boolean) -> Unit,
    onSetEndOfSpeechMs: (Long) -> Unit,
    onSetIdleTimeoutSec: (Int) -> Unit,
    onSetBargeInEnabled: (Boolean) -> Unit,
    onSetBargeInSensitivity: (Float) -> Unit,
    onSetSpeechLocale: (String) -> Unit,
    onSetCloudVisionEnabled: (Boolean) -> Unit,
    onSetTtsRate: (Float) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var ownerDraft by remember(settings.ownerName) { mutableStateOf(settings.ownerName) }
    var wakeDraft by remember(settings.wakePhrases) { mutableStateOf(settings.wakePhrases) }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            item {
                Text(
                    text = "Voice, Session & System Policy",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Owner Identity & Wake Phrases
            item {
                SettingsSectionCard(title = "OWNER & WAKE-WORD") {
                    OutlinedTextField(
                        value = ownerDraft,
                        onValueChange = {
                            ownerDraft = it
                            onUpdateOwnerName(it)
                        },
                        label = { Text("Owner Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_name_input")
                    )
                    OutlinedTextField(
                        value = wakeDraft,
                        onValueChange = {
                            wakeDraft = it
                            onUpdateWakePhrases(it)
                        },
                        label = { Text("Wake Phrases (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wake_phrases_input")
                    )
                }
            }

            // Silent Audio Policy (Default OFF)
            item {
                SettingsSectionCard(title = "SILENT AUDIO & BEEP POLICY") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.VolumeOff, contentDescription = null, tint = EmeraldVerified)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Optional Activation Sound",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Default OFF. Standby wake-word listening uses silent local VAD with zero repeated ting-ting beeps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.activationSoundEnabled,
                            onCheckedChange = onSetActivationSound,
                            modifier = Modifier.testTag("toggle_activation_sound")
                        )
                    }
                }
            }

            // Continuous Session & Smart Barge-In
            item {
                SettingsSectionCard(title = "CONTINUOUS SESSION & BARGE-IN") {
                    ToggleRow(
                        title = "Background Foreground Standby",
                        subtitle = "Keep BUBU alive while using Chrome, WhatsApp, YouTube, or Settings.",
                        checked = settings.backgroundListeningEnabled,
                        onCheckedChange = onSetBackgroundListening,
                        tag = "toggle_background_listening"
                    )

                    ToggleRow(
                        title = "Smart Voice Interruption (AEC Barge-In)",
                        subtitle = "Stop BUBU's voice immediately when you start speaking over it.",
                        checked = settings.bargeInEnabled,
                        onCheckedChange = onSetBargeInEnabled,
                        tag = "toggle_barge_in"
                    )

                    if (settings.bargeInEnabled) {
                        Text(
                            text = "Barge-In Sensitivity: ${(settings.bargeInSensitivity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = ArcCyan
                        )
                        Slider(
                            value = settings.bargeInSensitivity,
                            onValueChange = onSetBargeInSensitivity,
                            valueRange = 0.25f..0.95f
                        )
                    }

                    Text(
                        text = "End-of-Speech Silence Timeout: ${settings.endOfSpeechSilenceMs} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = ArcCyan
                    )
                    Slider(
                        value = settings.endOfSpeechSilenceMs.toFloat(),
                        onValueChange = { onSetEndOfSpeechMs(it.roundToInt().toLong()) },
                        valueRange = 700f..3500f
                    )

                    Text(
                        text = "Conversation Idle Timeout: ${settings.sessionIdleTimeoutSec} sec",
                        style = MaterialTheme.typography.labelMedium,
                        color = ArcCyan
                    )
                    Slider(
                        value = settings.sessionIdleTimeoutSec.toFloat(),
                        onValueChange = { onSetIdleTimeoutSec(it.roundToInt()) },
                        valueRange = 15f..180f
                    )

                    Text(
                        text = "Speech Rate: ${String.format("%.2fx", settings.ttsSpeechRate)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ArcCyan
                    )
                    Slider(
                        value = settings.ttsSpeechRate,
                        onValueChange = onSetTtsRate,
                        valueRange = 0.75f..1.45f
                    )
                }
            }

            // Language & Cloud Vision
            item {
                SettingsSectionCard(title = "LANGUAGE & MULTIMODAL VISION") {
                    Text(
                        text = "Recognition Language",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "en-IN" to "English + Hinglish",
                            "en-US" to "English (US)",
                            "hi-IN" to "Hindi"
                        ).forEach { (code, label) ->
                            FilterChip(
                                selected = settings.speechLocale == code,
                                onClick = { onSetSpeechLocale(code) },
                                label = { Text(label) }
                            )
                        }
                    }

                    ToggleRow(
                        title = "Gemini Cloud Vision",
                        subtitle = "Send downscaled screen capture to Gemini alongside Accessibility + OCR for visual understanding.",
                        checked = settings.cloudVisionEnabled,
                        onCheckedChange = onSetCloudVisionEnabled,
                        tag = "toggle_cloud_vision"
                    )
                }
            }

            // Permissions & Diagnostics
            item {
                SettingsSectionCard(title = "PERMISSIONS & SERVICE DIAGNOSTICS") {
                    DiagnosticRow("Microphone (AudioRecord + STT)", readiness.microphoneGranted) {
                        FilledTonalButton(onClick = onRequestMicPermission) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Grant")
                        }
                    }
                    DiagnosticRow("Foreground Notification", readiness.notificationsGranted) {
                        FilledTonalButton(onClick = onRequestNotificationPermission) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Grant")
                        }
                    }
                    DiagnosticRow("Accessibility Screen & Action Service", readiness.accessibilityEnabled) {
                        FilledTonalButton(onClick = onOpenAccessibilitySettings) {
                            Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Settings")
                        }
                    }
                    DiagnosticRow("Unrestricted Battery (OEM Background)", readiness.batteryOptimizationIgnored) {
                        FilledTonalButton(onClick = onOpenBatterySettings) {
                            Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Optimize")
                        }
                    }
                    Text(
                        text = "On-Device Speech Engine: ${if (readiness.onDeviceSpeechAvailable) "Available (offline wake check supported)" else "Using device SpeechRecognizer"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Android 16 & OEM Restrictions Guide
            item {
                SettingsSectionCard(title = "ANDROID 15/16 & OEM RESTRICTIONS") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = ArcCyan, modifier = Modifier.size(18.dp))
                        Text(
                            text = "• Microphone FGS (Android 14/15/16): A microphone foreground service must be started from the visible app or notification action (cannot cold-start from killed background).\n" +
                                "• MediaProjection Chip & Lock Screen (Android 15+): Visual screen projection shows a system status bar chip and automatically stops when you lock the screen; Accessibility reading remains active.\n" +
                                "• Protected Apps (FLAG_SECURE): Banking apps, incognito tabs, and DRM video block screenshots and accessibility inspection by Android security policy.\n" +
                                "• OEM Battery Savers (Xiaomi/Samsung/OnePlus): Set BUBU Battery usage to 'Unrestricted' so standby isn't killed after screen-off.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = ObsidianContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = ArcCyan
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    ready: Boolean,
    actionButton: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (ready) EmeraldVerified else AmberPulse,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!ready) {
            actionButton()
        } else {
            Text(
                text = "ACTIVE",
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldVerified
            )
        }
    }
}
