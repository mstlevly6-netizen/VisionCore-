package com.visioncore.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.visioncore.app.data.model.BrainModelCatalog
import com.visioncore.app.data.model.SidebarDestination
import com.visioncore.app.security.PinVerifyResult
import com.visioncore.app.ui.components.ModelSelectorSheet
import com.visioncore.app.ui.components.SidebarDrawerContent
import com.visioncore.app.ui.screens.AttackerChainLockScreen
import com.visioncore.app.ui.screens.ExploreScreen
import com.visioncore.app.ui.screens.HomeAndChatScreen
import com.visioncore.app.ui.screens.ImagesScreen
import com.visioncore.app.ui.screens.LibraryScreen
import com.visioncore.app.ui.screens.LoginScreen
import com.visioncore.app.ui.screens.ProjectsScreen
import com.visioncore.app.ui.screens.SearchChatsScreen
import com.visioncore.app.ui.screens.SettingsScreen
import com.visioncore.app.ui.screens.VoiceModeScreen
import com.visioncore.app.ui.theme.VisionCoreTheme
import com.visioncore.app.viewmodel.VisionCoreViewModel
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val vm: VisionCoreViewModel = viewModel()
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val securityLevel by vm.securityLevel.collectAsStateWithLifecycle()
            val isAttackerBlocked by vm.isAttackerBlocked.collectAsStateWithLifecycle()
            val chainLockState by vm.chainLockState.collectAsStateWithLifecycle()
            val auditLog by vm.auditLog.collectAsStateWithLifecycle()
            val keyRotationVersion by vm.keyRotationVersion.collectAsStateWithLifecycle()

            val voiceState by vm.voiceState.collectAsStateWithLifecycle()
            val voiceTranscript by vm.voiceTranscript.collectAsStateWithLifecycle()
            val voiceAmplitude by vm.voiceAmplitude.collectAsStateWithLifecycle()
            val voiceError by vm.voiceError.collectAsStateWithLifecycle()

            val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            var showModelSheet by remember { mutableStateOf(false) }

            VisionCoreTheme(themeMode = uiState.themeMode) {
                when {
                    // Attacker-only 5-Level Chain Lock (normal users never see this)
                    isAttackerBlocked && chainLockState.isActive -> {
                        AttackerChainLockScreen(
                            chainLockState = chainLockState,
                            onSubmitBlock = { answer -> vm.submitAttackerChainBlock(answer) }
                        )
                    }

                    // Login Screen First
                    !uiState.isLoggedIn -> {
                        LoginScreen(
                            isOnline = uiState.isOnline,
                            isLoading = uiState.authLoading,
                            errorMessage = uiState.authError,
                            firebaseConfigured = uiState.userProfile.firebaseConfigured,
                            onContinueWithEmailSignIn = { email, pass -> vm.signInWithEmail(email, pass) },
                            onContinueWithEmailSignUp = { email, pass -> vm.signUpWithEmail(email, pass) },
                            onContinueWithGoogleToken = { token -> vm.signInWithGoogleToken(token) },
                            onGoogleError = { err -> vm.reportAuthError(err) }
                        )
                    }

                    // Voice Mode Screen (Blue Circle)
                    uiState.isVoiceModeOpen -> {
                        VoiceModeScreen(
                            activeBrain = uiState.activeBrain,
                            voiceState = voiceState,
                            transcript = voiceTranscript,
                            lastReply = uiState.voiceLastReply,
                            amplitude = voiceAmplitude,
                            voiceError = voiceError,
                            selectedPersona = uiState.selectedVoicePersona,
                            selectedLanguage = uiState.selectedVoiceLanguage,
                            selectedAudioRoute = uiState.selectedAudioRoute,
                            onSelectPersona = vm::updateVoicePersona,
                            onSelectLanguage = vm::updateVoiceLanguage,
                            onSelectAudioRoute = vm::updateAudioOutputRoute,
                            onStartListening = vm::startVoiceListening,
                            onInterruptAndListen = vm::interruptVoiceAndListen,
                            onStopVoice = vm.voiceAssistantManager::stopAll,
                            onClose = vm::closeVoiceMode
                        )
                    }

                    // Logged-in App with Left Sidebar Drawer
                    else -> {
                        val openDrawer: () -> Unit = {
                            scope.launch { drawerState.open() }
                        }

                        ModalNavigationDrawer(
                            drawerState = drawerState,
                            drawerContent = {
                                SidebarDrawerContent(
                                    activeDestination = uiState.activeDestination,
                                    activeSessionId = uiState.activeSession.id,
                                    chatHistory = uiState.chatHistory,
                                    onSelectDestination = { dest ->
                                        scope.launch { drawerState.close() }
                                        vm.navigateTo(dest)
                                    },
                                    onSelectChatSession = { session ->
                                        scope.launch { drawerState.close() }
                                        vm.openChatSession(session)
                                    }
                                )
                            }
                        ) {
                            when (uiState.activeDestination) {
                                SidebarDestination.NEW_CHAT -> {
                                    val activeModel = uiState.brainConfigs[uiState.activeBrain]?.selectedModel
                                        ?: BrainModelCatalog.defaultModelFor(uiState.activeBrain)
                                    HomeAndChatScreen(
                                        userProfile = uiState.userProfile,
                                        activeSession = uiState.activeSession,
                                        activeBrain = uiState.activeBrain,
                                        activeModelName = activeModel,
                                        isOnline = uiState.isOnline,
                                        isStreaming = uiState.isStreaming,
                                        chatError = uiState.chatError,
                                        onOpenDrawer = openDrawer,
                                        onOpenModelSelector = { showModelSheet = true },
                                        onOpenVoiceMode = vm::openVoiceMode,
                                        onOpenSettings = { vm.navigateTo(SidebarDestination.SETTINGS) },
                                        onLogout = vm::logout,
                                        onSendMessage = { msg -> vm.sendChatMessage(msg) },
                                        onVoteMessage = vm::setMessageFeedback,
                                        onRegenerateMessage = vm::regenerateMessage,
                                        onSaveToLibrary = vm::saveMessageToLibrary,
                                        onReadAloud = { text -> vm.voiceAssistantManager.speakReply(text) },
                                        onDismissError = vm::clearError
                                    )
                                }

                                SidebarDestination.SEARCH_CHATS -> {
                                    SearchChatsScreen(
                                        query = uiState.searchQuery,
                                        chatHistory = uiState.chatHistory,
                                        onQueryChange = vm::updateSearchQuery,
                                        onOpenDrawer = openDrawer,
                                        onSelectChat = vm::openChatSession
                                    )
                                }

                                SidebarDestination.IMAGES -> {
                                    ImagesScreen(
                                        imagePrompts = uiState.imagePrompts,
                                        onOpenDrawer = openDrawer,
                                        onAddPrompt = vm::addImagePrompt,
                                        onSendPromptToChat = { prompt ->
                                            vm.startNewChat()
                                            vm.sendChatMessage(prompt)
                                        }
                                    )
                                }

                                SidebarDestination.LIBRARY -> {
                                    LibraryScreen(
                                        itemsList = uiState.libraryItems,
                                        onOpenDrawer = openDrawer,
                                        onContinueInChat = { prompt ->
                                            vm.startNewChat()
                                            vm.sendChatMessage(prompt)
                                        }
                                    )
                                }

                                SidebarDestination.PROJECTS -> {
                                    ProjectsScreen(
                                        projects = uiState.projects,
                                        onOpenDrawer = openDrawer,
                                        onCreateProject = vm::createProject,
                                        onOpenProjectChat = { project ->
                                            vm.selectBrainAndModel(
                                                project.preferredBrain,
                                                BrainModelCatalog.defaultModelFor(project.preferredBrain)
                                            )
                                            vm.startNewChat(projectId = project.id)
                                        }
                                    )
                                }

                                SidebarDestination.EXPLORE -> {
                                    ExploreScreen(
                                        onOpenDrawer = openDrawer,
                                        onLaunchPreset = { brain, model, prompt ->
                                            vm.selectBrainAndModel(brain, model)
                                            vm.startNewChat()
                                            vm.sendChatMessage(prompt)
                                        }
                                    )
                                }

                                SidebarDestination.SETTINGS -> {
                                    SettingsScreen(
                                        userProfile = uiState.userProfile,
                                        themeMode = uiState.themeMode,
                                        brainConfigs = uiState.brainConfigs,
                                        selectedVoicePersona = uiState.selectedVoicePersona,
                                        selectedVoiceLanguage = uiState.selectedVoiceLanguage,
                                        selectedAudioRoute = uiState.selectedAudioRoute,
                                        securityLevel = securityLevel,
                                        keyRotationVersion = keyRotationVersion,
                                        auditLog = auditLog,
                                        hasPinConfigured = uiState.hasPinConfigured,
                                        revealedKeyPreview = uiState.revealedKeyPreview,
                                        pinFeedbackMessage = uiState.pinFeedbackMessage,
                                        onOpenDrawer = openDrawer,
                                        onSetThemeMode = vm::setThemeMode,
                                        onSaveBrainConfig = vm::saveBrainSettings,
                                        onClearBrainKey = vm::clearBrainKey,
                                        onSetupPin = vm::setupPin,
                                        onVerifyPinReveal = { brain, pin ->
                                            vm.revealKeyWithPin(brain, pin) is PinVerifyResult.Success
                                        },
                                        onBiometricReveal = vm::revealKeyAfterBiometricSuccess,
                                        onHideRevealedKey = vm::hideRevealedKey,
                                        onRotateMasterKey = { vm.triggerManualKeyRotation() },
                                        onSelectVoicePersona = vm::updateVoicePersona,
                                        onSelectVoiceLanguage = vm::updateVoiceLanguage,
                                        onSelectAudioRoute = vm::updateAudioOutputRoute,
                                        onLogout = vm::logout
                                    )
                                }
                            }

                            if (showModelSheet) {
                                ModelSelectorSheet(
                                    activeBrain = uiState.activeBrain,
                                    brainConfigs = uiState.brainConfigs,
                                    onSelectBrainAndModel = vm::selectBrainAndModel,
                                    onOpenSettings = { vm.navigateTo(SidebarDestination.SETTINGS) },
                                    onDismiss = { showModelSheet = false }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
