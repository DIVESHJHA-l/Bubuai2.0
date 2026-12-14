package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ScreenNodeInfo
import com.example.data.ScreenSnapshot
import com.example.data.SystemReadiness
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ArcCyanSoft
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianContainerHigh

@Composable
fun VisionInspectorScreen(
    snapshot: ScreenSnapshot,
    readiness: SystemReadiness,
    onInspectScreenNow: () -> Unit,
    onGrantProjection: () -> Unit,
    onStopProjection: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            item {
                Text(
                    text = "Screen Vision & UI Inspector",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Real-time Accessibility hierarchy, ML Kit OCR, MediaProjection capture, and Gemini multimodal screen understanding.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onInspectScreenNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("inspect_screen_button")
                    ) {
                        Icon(Icons.Rounded.RemoveRedEye, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.action_inspect_screen))
                    }

                    if (!readiness.mediaProjectionActive) {
                        FilledTonalButton(
                            onClick = onGrantProjection,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ArcCyanSoft,
                                contentColor = ArcCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("grant_projection_button")
                        ) {
                            Icon(Icons.Rounded.ScreenShare, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_grant_projection))
                        }
                    } else {
                        OutlinedButton(
                            onClick = onStopProjection,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralAlert),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("stop_projection_button")
                        ) {
                            Icon(Icons.Rounded.StopScreenShare, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_stop_projection))
                        }
                    }
                }
            }

            if (!readiness.accessibilityEnabled) {
                item {
                    Surface(
                        color = AmberSoft,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "ACCESSIBILITY SERVICE DISABLED",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberPulse
                            )
                            Text(
                                text = "Enable BUBU in Android Accessibility Settings so it can read other apps' text, locate buttons/inputs, and perform voice-commanded taps or typing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FilledTonalButton(
                                onClick = onOpenAccessibilitySettings,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("vision_open_accessibility_button")
                            ) {
                                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.action_open_accessibility))
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    color = ObsidianContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Text(
                            text = "ACTIVE WINDOW TELEMETRY",
                            style = MaterialTheme.typography.labelMedium,
                            color = ArcCyan
                        )
                        Text(
                            text = "App: ${snapshot.appLabel.ifBlank { "No active capture yet" }} (${snapshot.packageName.ifBlank { "-" }})",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Source: ${snapshot.visualCaptureSource}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldVerified
                        )
                        snapshot.limitationNote?.let { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberPulse
                            )
                        }
                    }
                }
            }

            snapshot.screenshotBitmap?.let { bmp ->
                item {
                    Surface(
                        color = ObsidianContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "CAPTURED FRAME PREVIEW (${bmp.width}x${bmp.height})",
                                style = MaterialTheme.typography.labelMedium,
                                color = ArcCyan
                            )
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Captured screen preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(MaterialTheme.shapes.small)
                            )
                        }
                    }
                }
            }

            if (snapshot.ocrText.isNotBlank()) {
                item {
                    Surface(
                        color = ObsidianContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = ArcCyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "ML KIT OCR EXTRACTED TEXT",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ArcCyan
                                )
                            }
                            Text(
                                text = snapshot.ocrText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "EXTRACTED UI NODES (${snapshot.nodes.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (snapshot.nodes.isEmpty()) {
                item {
                    Surface(
                        color = ObsidianContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Tap \"Inspect Active Screen\" or ask BUBU \"Screen par kya likha hai?\" to extract live controls and text.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(snapshot.nodes, key = { it.id }) { node ->
                    ScreenNodeRow(node = node)
                }
            }
        }
    }
}

@Composable
private fun ScreenNodeRow(node: ScreenNodeInfo) {
    Surface(
        color = ObsidianContainerHigh,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = ArcCyanSoft, shape = MaterialTheme.shapes.extraSmall) {
                    Text(
                        text = node.id,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcCyan,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = node.className.substringAfterLast('.'),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (node.isClickable) {
                    Surface(color = EmeraldSoft, shape = MaterialTheme.shapes.extraSmall) {
                        Text(
                            text = "CLICKABLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldVerified,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (node.isEditable) {
                    Surface(color = AmberSoft, shape = MaterialTheme.shapes.extraSmall) {
                        Text(
                            text = "INPUT",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberPulse,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = node.displayLabel(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
