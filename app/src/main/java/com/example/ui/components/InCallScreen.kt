package com.example.ui.components

import android.telecom.Call
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.brilliant.ActiveVoipCall
import com.example.brilliant.BrilliantApiClient
import com.example.brilliant.VoipCallPhase
import com.example.telecom.SystemCallUiModel
import com.example.ui.theme.BrilliantTeal
import com.example.ui.theme.CallGreenBright
import com.example.ui.theme.CallRedBright
import com.example.ui.theme.InCallBgBottom
import com.example.ui.theme.InCallBgTop
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun InCallScreen(
    voipCall: ActiveVoipCall?,
    systemCall: SystemCallUiModel?,
    onAccept: () -> Unit,
    onDeclineOrHangup: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleHold: () -> Unit,
    onSendDtmf: (Char) -> Unit
) {
    val isBrilliant = voipCall != null
    val rawNumber = voipCall?.number ?: systemCall?.number.orEmpty()
    val displayName = voipCall?.displayName ?: systemCall?.displayName
    val isIncomingRinging = when {
        voipCall != null -> voipCall.phase == VoipCallPhase.INCOMING
        systemCall != null -> systemCall.state == Call.STATE_RINGING
        else -> false
    }
    val connectedAtMs = voipCall?.connectedAtMs ?: systemCall?.connectedAtMs
    val isMuted = voipCall?.isMuted ?: systemCall?.isMuted ?: false
    val isSpeaker = voipCall?.isSpeakerOn ?: systemCall?.isSpeakerOn ?: false
    val isOnHold = voipCall?.isOnHold ?: systemCall?.isOnHold ?: false

    var elapsedSec by remember(connectedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(connectedAtMs) {
        if (connectedAtMs != null) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - connectedAtMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    var showDtmfPad by remember { mutableStateOf(false) }

    val pulse = rememberInfiniteTransition(label = "incoming_pulse")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    val subtitleText = when {
        voipCall != null -> when (voipCall.phase) {
            VoipCallPhase.INCOMING -> "Incoming Brilliant Out call"
            VoipCallPhase.DIALING -> voipCall.statusNote.ifBlank { "Calling via Brilliant Out..." }
            VoipCallPhase.RINGING -> "Ringing..."
            VoipCallPhase.ACTIVE -> if (isOnHold) "On hold" else formatCallTimer(elapsedSec)
            VoipCallPhase.ENDED -> voipCall.statusNote.ifBlank { "Call ended" }
        }
        systemCall != null -> when (systemCall.state) {
            Call.STATE_RINGING -> "Incoming mobile call"
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "Dialing..."
            Call.STATE_HOLDING -> "On hold"
            Call.STATE_ACTIVE -> formatCallTimer(elapsedSec)
            else -> "Connected"
        }
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(InCallBgTop, if (isBrilliant) InCallBgBottom else Color(0xFF141E30))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Source Badge
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isBrilliant) BrilliantTeal.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (isBrilliant) Icons.Default.PhoneInTalk else Icons.Default.SimCard,
                        contentDescription = null,
                        tint = if (isBrilliant) Color(0xFF80CBC4) else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBrilliant) "Brilliant Out • VoIP" else "Mobile SIM Call",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Caller Avatar with pulsing halo when ringing
            Box(contentAlignment = Alignment.Center) {
                if (isIncomingRinging) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .scale(ringScale)
                            .clip(CircleShape)
                            .background(BrilliantTeal.copy(alpha = 0.25f))
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    val ch = (displayName ?: rawNumber).firstOrNull { it.isLetterOrDigit() }?.uppercaseChar() ?: '?'
                    Text(
                        text = ch.toString(),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = displayName ?: BrilliantApiClient.formatDisplayNumber(rawNumber),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            if (displayName != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = BrilliantApiClient.formatDisplayNumber(rawNumber),
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = MonoFontFamily),
                    color = Color.White.copy(alpha = 0.75f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = if (connectedAtMs != null) MonoFontFamily else MaterialTheme.typography.titleMedium.fontFamily
                ),
                color = Color(0xFFA8F5E8),
                textAlign = TextAlign.Center
            )

            voipCall?.rateNote?.let { rate ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Rate: $rate",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = Color.White.copy(alpha = 0.65f)
                )
            }

            voipCall?.audioDiagnostic?.takeIf { it.isNotBlank() }?.let { diag ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = diag,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (isIncomingRinging) {
                // Google Phone Incoming Call Answer / Decline Controls
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 32.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = onDeclineOrHangup,
                            containerColor = CallRedBright,
                            contentColor = Color.White,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(72.dp)
                                .testTag("incoming_decline_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = "Decline call",
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Decline", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FloatingActionButton(
                            onClick = onAccept,
                            containerColor = CallGreenBright,
                            contentColor = Color.White,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(72.dp)
                                .testTag("incoming_answer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Answer call",
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Answer", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            } else {
                // Inline DTMF Keypad if toggled
                AnimatedVisibility(visible = showDtmfPad) {
                    DtmfMiniPad(
                        onDigit = onSendDtmf,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                }

                // Active Call Controls (Google Phone style pill/circle buttons)
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    InCallActionButton(
                        icon = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        label = if (isMuted) "Unmute" else "Mute",
                        selected = isMuted,
                        onClick = onToggleMute,
                        tag = "incall_mute_button"
                    )
                    InCallActionButton(
                        icon = Icons.Default.Dialpad,
                        label = "Keypad",
                        selected = showDtmfPad,
                        onClick = { showDtmfPad = !showDtmfPad },
                        tag = "incall_keypad_button"
                    )
                    InCallActionButton(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        label = "Speaker",
                        selected = isSpeaker,
                        onClick = onToggleSpeaker,
                        tag = "incall_speaker_button"
                    )
                    InCallActionButton(
                        icon = if (isOnHold) Icons.Default.PlayArrow else Icons.Default.Pause,
                        label = if (isOnHold) "Resume" else "Hold",
                        selected = isOnHold,
                        onClick = onToggleHold,
                        tag = "incall_hold_button"
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))

                FloatingActionButton(
                    onClick = onDeclineOrHangup,
                    containerColor = CallRedBright,
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(72.dp)
                        .testTag("incall_hangup_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = "End call",
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun InCallActionButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.14f),
            modifier = Modifier
                .size(60.dp)
                .testTag(tag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (selected) InCallBgTop else Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.9f)
        )
    }
}

@Composable
private fun DtmfMiniPad(
    onDigit: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#')
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.White.copy(alpha = 0.10f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    row.forEach { ch ->
                        Surface(
                            onClick = { onDigit(ch) },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = ch.toString(),
                                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCallTimer(sec: Long): String {
    val m = sec / 60
    val s = sec % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}
