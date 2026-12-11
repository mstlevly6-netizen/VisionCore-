package com.visioncore.app.ui.screens

import android.app.Activity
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.visioncore.app.data.model.AudioOutputRoute
import com.visioncore.app.data.model.BrainConfig
import com.visioncore.app.data.model.BrainModelCatalog
import com.visioncore.app.data.model.BrainType
import com.visioncore.app.data.model.SecurityAuditEntry
import com.visioncore.app.data.model.SecurityLevel
import com.visioncore.app.data.model.ThemeMode
import com.visioncore.app.data.model.UserProfile
import com.visioncore.app.data.model.VoiceLanguageOption
import com.visioncore.app.data.model.VoicePersona
import com.visioncore.app.security.ScreenshotGuard
import com.visioncore.app.ui.components.KeyRevealAuthDialog

@Composable
fun SettingsScreen(
    userProfile: UserProfile,
    themeMode: ThemeMode,
    brainConfigs: Map<BrainType, BrainConfig>,
    selectedVoicePersona: VoicePersona,
    selectedVoiceLanguage: VoiceLanguageOption,
    selectedAudioRoute: AudioOutputRoute,
    securityLevel: SecurityLevel,
    keyRotationVersion: Int,
    auditLog: List<SecurityAuditEntry>,
    hasPinConfigured: Boolean,
    revealedKeyPreview: Pair<BrainType, String>?,
    pinFeedbackMessage: String?,
    onOpenDrawer: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSaveBrainConfig: (BrainType, String?, String, String?) -> String?,
    onClearBrainKey: (BrainType) -> Unit,
    onSetupPin: (String) -> Boolean,
    onVerifyPinReveal: (BrainType, String) -> Boolean,
    onBiometricReveal: (BrainType) -> Unit,
    onHideRevealedKey: () -> Unit,
    onRotateMasterKey: () -> Unit,
    onSelectVoicePersona: (VoicePersona) -> Unit,
    onSelectVoiceLanguage: (VoiceLanguageOption) -> Unit,
    onSelectAudioRoute: (AudioOutputRoute) -> Unit,
    onLogout: () -> Unit
) {
    val activity = LocalContext.current as? Activity
    // Hide API keys in screenshots & recents whenever Settings is visible
    DisposableEffect(activity) {
        ScreenshotGuard.setProtected(activity, true)
        onDispose {
            ScreenshotGuard.setProtected(activity, false)
            onHideRevealedKey()
        }
    }

    var revealTargetBrain by remember { mutableStateOf<BrainType?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Outlined.Menu, contentDescription = "Open Sidebar")
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Theme Card (System + Manual ON/OFF switch)
            SettingsSectionCard(title = "Appearance & Theme") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dark Mode (Manual Switch)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Light mode: #FAF9F5 • Dark mode: Black",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = themeMode == ThemeMode.DARK,
                        onCheckedChange = { checked ->
                            onSetThemeMode(if (checked) ThemeMode.DARK else ThemeMode.LIGHT)
                        }
                    )
                }

                Spacer(Modifier.height(10.dp))

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ThemeMode.entries.size
                            )
                        ) {
                            Text(
                                text = when (mode) {
                                    ThemeMode.SYSTEM -> "System"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            // 4 Brains Configuration Cards
            Text(
                text = "AI Brains & Encrypted Keystore Vault",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            BrainType.entries.forEach { brain ->
                val config = brainConfigs[brain] ?: BrainConfig(brain)
                val revealedForThis = if (revealedKeyPreview?.first == brain) {
                    revealedKeyPreview.second
                } else {
                    null
                }
                BrainConfigCard(
                    brain = brain,
                    config = config,
                    revealedPlainKey = revealedForThis,
                    onSave = { newKey, model, url -> onSaveBrainConfig(brain, newKey, model, url) },
                    onRequestReveal = { revealTargetBrain = brain },
                    onHideReveal = onHideRevealedKey,
                    onClearKey = { onClearBrainKey(brain) }
                )
            }

            // Voice Settings Card
            SettingsSectionCard(title = "Voice Assistant") {
                SimpleDropdownRow(
                    label = "Voice Persona",
                    selectedLabel = "${selectedVoicePersona.displayName} (${selectedVoicePersona.description})",
                    options = VoicePersona.entries.map { it.displayName to it },
                    onSelect = onSelectVoicePersona
                )
                Spacer(Modifier.height(10.dp))
                SimpleDropdownRow(
                    label = "Voice Language",
                    selectedLabel = selectedVoiceLanguage.displayName,
                    options = VoiceLanguageOption.entries.map { it.displayName to it },
                    onSelect = onSelectVoiceLanguage
                )
                Spacer(Modifier.height(10.dp))
                SimpleDropdownRow(
                    label = "Audio Output",
                    selectedLabel = selectedAudioRoute.displayName,
                    options = AudioOutputRoute.entries.map { it.displayName to it },
                    onSelect = onSelectAudioRoute
                )
            }

            // Security Card
            SettingsSectionCard(title = "Security & Android Keystore") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Security, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = securityLevel.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "AES-256-GCM Keystore active (Key v$keyRotationVersion). Screenshots blocked on key screens. " +
                        "No third-party IP forwarding. Normal users have NO Fingerprint or Chain Lock on app entry.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onRotateMasterKey,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Rotate Keystore Master Key Now (v$keyRotationVersion)")
                }

                if (auditLog.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Recent Security Audit",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    auditLog.take(5).forEach { entry ->
                        Text(
                            text = "• ${entry.stepSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }

            // Account & Logout
            SettingsSectionCard(title = "Account (Online Only • Firebase Spark)") {
                Text(
                    text = userProfile.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (userProfile.email.isNotBlank()) {
                    Text(
                        text = "${userProfile.email} • ${userProfile.authProvider}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onLogout,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Logout")
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    revealTargetBrain?.let { target ->
        KeyRevealAuthDialog(
            brain = target,
            hasPinConfigured = hasPinConfigured,
            feedbackMessage = pinFeedbackMessage,
            onSetupPin = onSetupPin,
            onVerifyPin = { pin ->
                if (onVerifyPinReveal(target, pin)) {
                    revealTargetBrain = null
                }
            },
            onBiometricSuccess = {
                onBiometricReveal(target)
                revealTargetBrain = null
            },
            onDismiss = {
                revealTargetBrain = null
            }
        )
    }
}

@Composable
private fun BrainConfigCard(
    brain: BrainType,
    config: BrainConfig,
    revealedPlainKey: String?,
    onSave: (String?, String, String?) -> String?,
    onRequestReveal: () -> Unit,
    onHideReveal: () -> Unit,
    onClearKey: () -> Unit
) {
    var apiKeyDraft by remember(brain) { mutableStateOf("") }
    var modelDraft by remember(brain, config.selectedModel) { mutableStateOf(config.selectedModel) }
    var customUrlDraft by remember(brain, config.customApiUrl) { mutableStateOf(config.customApiUrl) }
    var statusMessage by remember(brain) { mutableStateOf<String?>(null) }
    var showModelMenu by remember { mutableStateOf(false) }

    SettingsSectionCard(title = brain.displayName, subtitle = brain.subtitle) {
        if (brain == BrainType.CUSTOM) {
            OutlinedTextField(
                value = customUrlDraft,
                onValueChange = { customUrlDraft = it },
                label = { Text("HTTPS API Endpoint URL") },
                placeholder = { Text("https://your-endpoint.example/v1/chat/completions") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = modelDraft,
                onValueChange = { modelDraft = it },
                label = { Text("Custom Model Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            val models = BrainModelCatalog.modelsFor(brain)
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showModelMenu = true },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Selected Model",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(text = modelDraft, style = MaterialTheme.typography.bodyMedium)
                        }
                        Icon(Icons.Outlined.ArrowDropDown, contentDescription = "Choose model")
                    }
                }
                DropdownMenu(
                    expanded = showModelMenu,
                    onDismissRequest = { showModelMenu = false }
                ) {
                    models.forEach { m ->
                        DropdownMenuItem(
                            text = { Text(m) },
                            onClick = {
                                modelDraft = m
                                showModelMenu = false
                                onSave(null, m, null)
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (config.hasApiKey) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (revealedPlainKey != null) {
                            revealedPlainKey
                        } else {
                            "Saved Key: ${config.maskedApiKey}"
                        },
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Row {
                    IconButton(
                        onClick = {
                            if (revealedPlainKey != null) onHideReveal() else onRequestReveal()
                        }
                    ) {
                        Icon(
                            imageVector = if (revealedPlainKey != null) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = "Reveal or Hide Key"
                        )
                    }
                    IconButton(onClick = onClearKey) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove Key")
                    }
                }
            }
        }

        OutlinedTextField(
            value = apiKeyDraft,
            onValueChange = {
                apiKeyDraft = it
                statusMessage = null
            },
            label = { Text(if (config.hasApiKey) "Replace API Key" else "Paste API Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = statusMessage ?: "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    val err = onSave(
                        apiKeyDraft.takeIf { it.isNotBlank() },
                        modelDraft,
                        customUrlDraft.takeIf { brain == BrainType.CUSTOM }
                    )
                    if (err != null) {
                        statusMessage = err
                    } else {
                        apiKeyDraft = ""
                        statusMessage = "Encrypted & saved"
                    }
                }
            ) {
                Text("Save")
            }
        }
    }
}

@Composable
private fun <T> SimpleDropdownRow(
    label: String,
    selectedLabel: String,
    options: List<Pair<String, T>>,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(text = selectedLabel, style = MaterialTheme.typography.bodyMedium)
                }
                Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (text, value) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
