package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AssistantMode
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IceTextMuted
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid

@Composable
fun JarvisCoreOrb(
    mode: AssistantMode,
    micAmplitude: Float,
    statusDetail: String,
    partialTranscript: String,
    onOrbClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor by animateColorAsState(
        targetValue = when (mode) {
            AssistantMode.IDLE -> IceTextMuted
            AssistantMode.STANDBY_WAKE_WORD -> ArcCyan.copy(alpha = 0.78f)
            AssistantMode.LISTENING_COMMAND -> ArcCyan
            AssistantMode.THINKING_PLANNING -> AmberPulse
            AssistantMode.EXECUTING_ACTION -> EmeraldVerified
            AssistantMode.SPEAKING -> ArcCyan
            AssistantMode.AWAITING_CONFIRMATION -> AmberPulse
        },
        animationSpec = tween(260),
        label = "orbAccent"
    )

    val smoothAmp by animateFloatAsState(
        targetValue = micAmplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 500f),
        label = "amp"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "hudPulse")
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitRotation"
    )
    val breatheScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    val modeLabel = when (mode) {
        AssistantMode.IDLE -> stringResource(R.string.status_idle)
        AssistantMode.STANDBY_WAKE_WORD -> stringResource(R.string.status_standby)
        AssistantMode.LISTENING_COMMAND -> stringResource(R.string.status_listening)
        AssistantMode.THINKING_PLANNING -> stringResource(R.string.status_thinking)
        AssistantMode.EXECUTING_ACTION -> stringResource(R.string.status_acting)
        AssistantMode.SPEAKING -> stringResource(R.string.status_speaking)
        AssistantMode.AWAITING_CONFIRMATION -> stringResource(R.string.status_confirm)
    }

    val centerIcon = when (mode) {
        AssistantMode.IDLE -> Icons.Rounded.MicOff
        AssistantMode.STANDBY_WAKE_WORD -> Icons.Rounded.Hearing
        AssistantMode.LISTENING_COMMAND -> Icons.Rounded.Mic
        AssistantMode.THINKING_PLANNING -> Icons.Rounded.Psychology
        AssistantMode.EXECUTING_ACTION -> Icons.Rounded.TouchApp
        AssistantMode.SPEAKING -> Icons.Rounded.GraphicEq
        AssistantMode.AWAITING_CONFIRMATION -> Icons.Rounded.Hearing
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = ObsidianSurface,
        tonalElevation = 4.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_hud_backdrop_1797223833483),
                contentDescription = stringResource(R.string.cd_hud_backdrop),
                contentScale = ContentScale.Crop,
                alpha = 0.28f,
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.large)
            )

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianVoid.copy(alpha = 0.25f),
                                ObsidianSurface.copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accentColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val coreCd = stringResource(R.string.cd_voice_core)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(144.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOrbClick)
                        .testTag("voice_core_orb")
                        .semantics { contentDescription = coreCd }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val baseRadius = (size.minDimension / 2f) * 0.72f
                        val dynamicPulse = if (mode == AssistantMode.IDLE) 1f else breatheScale + (smoothAmp * 0.18f)

                        // Ambient core glow
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.30f + smoothAmp * 0.25f),
                                    Color.Transparent
                                ),
                                center = Offset(cx, cy),
                                radius = baseRadius * 1.35f
                            ),
                            radius = baseRadius * 1.35f,
                            center = Offset(cx, cy)
                        )

                        // Outer telemetry segmented arc
                        val arcSize = baseRadius * 2.15f
                        drawArc(
                            color = accentColor.copy(alpha = 0.55f),
                            startAngle = rotationAngle,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(cx - arcSize / 2f, cy - arcSize / 2f),
                            size = Size(arcSize, arcSize),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = accentColor.copy(alpha = 0.35f),
                            startAngle = rotationAngle + 180f,
                            sweepAngle = 95f,
                            useCenter = false,
                            topLeft = Offset(cx - arcSize / 2f, cy - arcSize / 2f),
                            size = Size(arcSize, arcSize),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Reactive inner ring
                        drawCircle(
                            color = accentColor.copy(alpha = 0.85f),
                            radius = baseRadius * 0.76f * dynamicPulse,
                            center = Offset(cx, cy),
                            style = Stroke(width = 3.5.dp.toPx())
                        )

                        // Core disc
                        drawCircle(
                            color = ObsidianVoid.copy(alpha = 0.88f),
                            radius = baseRadius * 0.64f,
                            center = Offset(cx, cy)
                        )
                    }

                    Icon(
                        imageVector = centerIcon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (partialTranscript.isNotBlank()) "\"$partialTranscript\"" else statusDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (partialTranscript.isNotBlank()) ArcCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
