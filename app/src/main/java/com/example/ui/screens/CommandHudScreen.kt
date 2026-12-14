package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AgentStepTrace
import com.example.data.AssistantMode
import com.example.data.ConversationEntry
import com.example.data.ConversationRole
import com.example.data.PendingConfirmation
import com.example.data.SystemReadiness
import com.example.ui.components.JarvisCoreOrb
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ArcCyanSoft
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralSoft
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianContainerHigh

@Composable
fun CommandHudScreen(
    mode: AssistantMode,
    micAmplitude: Float,
    statusDetail: String,
    partialTranscript: String,
    readiness: SystemReadiness,
    conversation: List<ConversationEntry>,
    liveTraces: List<AgentStepTrace>,
    pendingConfirmation: PendingConfirmation?,
    errorBanner: String?,
    onStartBackground: () -> Unit,
    onStopBackground: () -> Unit,
    onStartVoiceSession: () -> Unit,
    onEndSessionToStandby: () -> Unit,
    onInterruptSpeech: () -> Unit,
    onSubmitTextCommand: (String) -> Unit,
    onConfirmAction: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestVisualCapture: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(conversation.size) {
        if (conversation.isNotEmpty()) {
            listState.animateScrollToItem(conversation.size - 1)
        }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Readiness / missing permissions strip
            if (!readiness.microphoneGranted ||
                !readiness.notificationsGranted ||
                !readiness.accessibilityEnabled ||
                !readiness.mediaProjectionActive
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    if (!readiness.microphoneGranted) {
                        AssistChip(
                            onClick = onRequestMicPermission,
                            label = { Text(stringResource(R.string.action_request_mic)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = CoralSoft,
                                labelColor = CoralAlert,
                                leadingIconContentColor = CoralAlert
                            ),
                            modifier = Modifier.testTag("chip_grant_mic")
                        )
                    }
                    if (!readiness.notificationsGranted) {
                        AssistChip(
                            onClick = onRequestNotificationPermission,
                            label = { Text(stringResource(R.string.action_request_notifications)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = AmberSoft,
                                labelColor = AmberPulse,
                                leadingIconContentColor = AmberPulse
                            ),
                            modifier = Modifier.testTag("chip_grant_notifications")
                        )
                    }
                    if (!readiness.accessibilityEnabled) {
                        AssistChip(
                            onClick = onOpenAccessibilitySettings,
                            label = { Text("Enable Accessibility") },
                            leadingIcon = {
                                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = AmberSoft,
                                labelColor = AmberPulse,
                                leadingIconContentColor = AmberPulse
                            ),
                            modifier = Modifier.testTag("chip_enable_accessibility")
                        )
                    }
                    if (!readiness.mediaProjectionActive) {
                        AssistChip(
                            onClick = onRequestVisualCapture,
                            label = { Text("Grant Screen Vision") },
                            leadingIcon = {
                                Icon(Icons.Rounded.ScreenShare, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = ObsidianContainerHigh,
                                labelColor = ArcCyan,
                                leadingIconContentColor = ArcCyan
                            ),
                            modifier = Modifier.testTag("chip_grant_projection")
                        )
                    }
                }
            }

            // Error notice banner
            AnimatedVisibility(visible = !errorBanner.isNullOrBlank()) {
                Surface(
                    color = CoralSoft,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CoralAlert)
                        Text(
                            text = errorBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss error", tint = CoralAlert)
                        }
                    }
                }
            }

            // Hero JARVIS Voice Core
            JarvisCoreOrb(
                mode = mode,
                micAmplitude = micAmplitude,
                statusDetail = statusDetail,
                partialTranscript = partialTranscript,
                onOrbClick = {
                    when (mode) {
                        AssistantMode.IDLE -> onStartVoiceSession()
                        AssistantMode.STANDBY_WAKE_WORD -> onStartVoiceSession()
                        AssistantMode.SPEAKING -> onInterruptSpeech()
                        else -> onEndSessionToStandby()
                    }
                }
            )

            // Primary Controls Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!readiness.foregroundServiceRunning) {
                    Button(
                        onClick = onStartBackground,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("start_background_button")
                    ) {
                        Icon(Icons.Rounded.Hearing, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.action_start_background))
                    }
                } else {
                    OutlinedButton(
                        onClick = onStopBackground,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralAlert),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("stop_background_button")
                    ) {
                        Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Stop Standby")
                    }
                }

                when (mode) {
                    AssistantMode.SPEAKING -> {
                        FilledTonalButton(
                            onClick = onInterruptSpeech,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AmberSoft,
                                contentColor = AmberPulse
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("interrupt_button")
                        ) {
                            Icon(Icons.Rounded.PauseCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_interrupt))
                        }
                    }
                    AssistantMode.LISTENING_COMMAND,
                    AssistantMode.THINKING_PLANNING,
                    AssistantMode.EXECUTING_ACTION,
                    AssistantMode.AWAITING_CONFIRMATION -> {
                        FilledTonalButton(
                            onClick = onEndSessionToStandby,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("end_session_button")
                        ) {
                            Icon(Icons.Rounded.PauseCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_end_session))
                        }
                    }
                    else -> {
                        FilledTonalButton(
                            onClick = onStartVoiceSession,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ArcCyanSoft,
                                contentColor = ArcCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("wake_session_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_wake_now))
                        }
                    }
                }
            }

            // Safety Confirmation Gate Card
            AnimatedVisibility(visible = pendingConfirmation != null) {
                pendingConfirmation?.let { pending ->
                    Surface(
                        color = AmberSoft,
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "ACTION CONFIRMATION REQUIRED",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberPulse
                            )
                            Text(
                                text = pending.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { onConfirmAction(false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("confirm_no_button")
                                ) {
                                    Text(stringResource(R.string.action_confirm_no))
                                }
                                Button(
                                    onClick = { onConfirmAction(true) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AmberPulse,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("confirm_yes_button")
                                ) {
                                    Text(stringResource(R.string.action_confirm_yes))
                                }
                            }
                        }
                    }
                }
            }

            // Live Tool Step Trace Strip while agent is executing
            AnimatedVisibility(visible = liveTraces.isNotEmpty() && (mode == AssistantMode.THINKING_PLANNING || mode == AssistantMode.EXECUTING_ACTION)) {
                Surface(
                    color = ObsidianContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Text(
                            text = "AGENT EXECUTION LOOP",
                            style = MaterialTheme.typography.labelSmall,
                            color = ArcCyan
                        )
                        liveTraces.takeLast(3).forEach { trace ->
                            TraceRow(trace = trace)
                        }
                    }
                }
            }

            // Conversation & Verified Action Log
            if (conversation.isEmpty()) {
                Surface(
                    color = ObsidianContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hearing,
                            contentDescription = null,
                            tint = ArcCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Silent Wake-Word & Continuous Session",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Start Background Standby to say \"Hey Bubu\" across any app without beeps, or type a command below. Example: \"Open YouTube\", \"Screen par kya likha hai?\", or \"Reply likh do\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(conversation, key = { it.id }) { entry ->
                        ConversationBubble(entry = entry)
                    }
                }
            }

            // Text Command Input Fallback
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(stringResource(R.string.hint_command_input)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotBlank()) {
                                onSubmitTextCommand(inputText)
                                inputText = ""
                            }
                        }
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_text_input")
                )
                FilledIconButton(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            onSubmitTextCommand(inputText)
                            inputText = ""
                        }
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("send_command_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.cd_send_command)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationBubble(entry: ConversationEntry) {
    val isOwner = entry.role == ConversationRole.OWNER
    val isSystem = entry.role == ConversationRole.SYSTEM

    val containerColor = when {
        entry.isError -> CoralSoft
        isOwner -> ArcCyanSoft
        isSystem -> ObsidianContainerHigh
        else -> ObsidianContainer
    }
    val alignment = if (isOwner) Alignment.End else Alignment.Start

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            color = containerColor,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = when (entry.role) {
                        ConversationRole.OWNER -> "OWNER"
                        ConversationRole.BUBU -> "BUBU"
                        ConversationRole.SYSTEM -> "SYSTEM"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        entry.isError -> CoralAlert
                        isOwner -> ArcCyan
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (entry.steps.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    entry.steps.forEach { trace ->
                        TraceRow(trace = trace)
                    }
                }
            }
        }
    }
}

@Composable
private fun TraceRow(trace: AgentStepTrace) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = if (trace.verified) Icons.Rounded.Verified else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (trace.succeeded) EmeraldVerified else CoralAlert,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = "${trace.stepNumber}. ${trace.toolName}${if (trace.argumentsSummary.isNotBlank()) "(${trace.argumentsSummary})" else ""} → ${trace.resultSummary}",
            style = MaterialTheme.typography.labelSmall,
            color = if (trace.succeeded) EmeraldVerified.copy(alpha = 0.9f) else CoralAlert
        )
    }
}
