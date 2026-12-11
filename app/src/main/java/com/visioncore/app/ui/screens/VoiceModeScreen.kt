package com.visioncore.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.visioncore.app.data.model.AudioOutputRoute
import com.visioncore.app.data.model.BrainType
import com.visioncore.app.data.model.VoiceLanguageOption
import com.visioncore.app.data.model.VoicePersona
import com.visioncore.app.ui.theme.VisionEyeBlue
import com.visioncore.app.ui.theme.VisionEyeBlueLight
import com.visioncore.app.voice.VoiceUiState

@Composable
fun VoiceModeScreen(
    activeBrain: BrainType,
    voiceState: VoiceUiState,
    transcript: String,
    lastReply: String,
    amplitude: Float,
    voiceError: String?,
    selectedPersona: VoicePersona,
    selectedLanguage: VoiceLanguageOption,
    selectedAudioRoute: AudioOutputRoute,
    onSelectPersona: (VoicePersona) -> Unit,
    onSelectLanguage: (VoiceLanguageOption) -> Unit,
    onSelectAudioRoute: (AudioOutputRoute) -> Unit,
    onStartListening: () -> Unit,
    onInterruptAndListen: () -> Unit,
    onStopVoice: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            onStartListening()
        }
    }

    LaunchedEffect(hasMicPermission) {
        if (!hasMicPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    var showPersonaMenu by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }

    val pulseTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val dynamicScale = when (voiceState) {
        VoiceUiState.LISTENING -> 1f + amplitude * 0.22f
        VoiceUiState.SPEAKING -> pulseScale
        VoiceUiState.THINKING -> 1.04f
        VoiceUiState.IDLE -> 1f
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top controls: Voice selector, Language, Audio Output, Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Voice • ${activeBrain.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close Voice Mode")
                }
            }

            // Quick selectors row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                Box {
                    Surface(
                        modifier = Modifier.clickable { showPersonaMenu = true },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(selectedPersona.displayName, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    DropdownMenu(
                        expanded = showPersonaMenu,
                        onDismissRequest = { showPersonaMenu = false }
                    ) {
                        VoicePersona.entries.forEach { persona ->
                            DropdownMenuItem(
                                text = { Text("${persona.displayName} • ${persona.description}") },
                                onClick = {
                                    showPersonaMenu = false
                                    onSelectPersona(persona)
                                }
                            )
                        }
                    }
                }

                Box {
                    Surface(
                        modifier = Modifier.clickable { showLangMenu = true },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(selectedLanguage.displayName, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    DropdownMenu(
                        expanded = showLangMenu,
                        onDismissRequest = { showLangMenu = false }
                    ) {
                        VoiceLanguageOption.entries.forEach { lang ->
                            DropdownMenuItem(
                                text = { Text(lang.displayName) },
                                onClick = {
                                    showLangMenu = false
                                    onSelectLanguage(lang)
                                }
                            )
                        }
                    }
                }

                Box {
                    Surface(
                        modifier = Modifier.clickable { showAudioMenu = true },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val audioIcon = when (selectedAudioRoute) {
                                AudioOutputRoute.SPEAKER -> Icons.Outlined.VolumeUp
                                AudioOutputRoute.EARPIECE -> Icons.Outlined.Hearing
                                AudioOutputRoute.BLUETOOTH -> Icons.Outlined.BluetoothAudio
                            }
                            Icon(audioIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(selectedAudioRoute.displayName, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    DropdownMenu(
                        expanded = showAudioMenu,
                        onDismissRequest = { showAudioMenu = false }
                    ) {
                        AudioOutputRoute.entries.forEach { route ->
                            DropdownMenuItem(
                                text = { Text(route.displayName) },
                                onClick = {
                                    showAudioMenu = false
                                    onSelectAudioRoute(route)
                                }
                            )
                        }
                    }
                }
            }

            // Center Blue Circle (ONLY appears in Voice Mode)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .scale(dynamicScale)
                        .clip(CircleShape)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(VisionEyeBlueLight, VisionEyeBlue)
                            )
                        )
                        .clickable {
                            if (!hasMicPermission) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (voiceState == VoiceUiState.SPEAKING) {
                                onInterruptAndListen()
                            } else if (voiceState == VoiceUiState.LISTENING) {
                                onStopVoice()
                            } else {
                                onStartListening()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (voiceState) {
                            VoiceUiState.SPEAKING -> Icons.Outlined.GraphicEq
                            else -> Icons.Outlined.Mic
                        },
                        contentDescription = "Voice Circle",
                        tint = Color.White,
                        modifier = Modifier.size(56.dp)
                    )
                }

                Spacer(Modifier.height(24.dp))

                val statusTitle = when {
                    !hasMicPermission -> "Microphone permission required"
                    voiceState == VoiceUiState.LISTENING -> "Listening..."
                    voiceState == VoiceUiState.THINKING -> "Thinking..."
                    voiceState == VoiceUiState.SPEAKING -> "Speaking • Tap blue circle to interrupt"
                    else -> "Tap blue circle to speak"
                }

                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )

                if (transcript.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "\"$transcript\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                if (lastReply.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = lastReply.take(220) + if (lastReply.length > 220) "…" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                if (!voiceError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = voiceError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Bottom action buttons (Interrupt & Speak / Stop / Close)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
            ) {
                OutlinedButton(
                    onClick = {
                        if (voiceState == VoiceUiState.SPEAKING) {
                            onInterruptAndListen()
                        } else if (hasMicPermission) {
                            onStartListening()
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (voiceState == VoiceUiState.SPEAKING) "Interrupt AI" else "Talk")
                }

                OutlinedButton(
                    onClick = onStopVoice,
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
            }
        }
    }
}
