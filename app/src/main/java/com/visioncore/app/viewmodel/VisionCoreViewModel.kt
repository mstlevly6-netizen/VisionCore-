package com.visioncore.app.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.visioncore.app.data.ai.AiRouter
import com.visioncore.app.data.ai.LanguageDetector
import com.visioncore.app.data.firebase.AuthResult
import com.visioncore.app.data.firebase.FirebaseRepository
import com.visioncore.app.data.model.AudioOutputRoute
import com.visioncore.app.data.model.BrainConfig
import com.visioncore.app.data.model.BrainModelCatalog
import com.visioncore.app.data.model.BrainType
import com.visioncore.app.data.model.ChatMessage
import com.visioncore.app.data.model.ChatSession
import com.visioncore.app.data.model.FeedbackVote
import com.visioncore.app.data.model.ImagePromptEntry
import com.visioncore.app.data.model.LibraryItem
import com.visioncore.app.data.model.MessageRole
import com.visioncore.app.data.model.ProjectFolder
import com.visioncore.app.data.model.SidebarDestination
import com.visioncore.app.data.model.ThemeMode
import com.visioncore.app.data.model.UserProfile
import com.visioncore.app.data.model.VoiceLanguageOption
import com.visioncore.app.data.model.VoicePersona
import com.visioncore.app.data.network.NetworkMonitor
import com.visioncore.app.security.ChainStepOutcome
import com.visioncore.app.security.KeystoreManager
import com.visioncore.app.security.KeystorePinVaultStorage
import com.visioncore.app.security.PinAndLockManager
import com.visioncore.app.security.PinVerifyResult
import com.visioncore.app.security.SecurityEngine
import com.visioncore.app.voice.VoiceAssistantManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class VisionCoreUiState(
    val isLoggedIn: Boolean = false,
    val userProfile: UserProfile = UserProfile(),
    val authLoading: Boolean = false,
    val authError: String? = null,
    val isOnline: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val activeDestination: SidebarDestination = SidebarDestination.NEW_CHAT,
    val activeBrain: BrainType = BrainType.GEMINI,
    val brainConfigs: Map<BrainType, BrainConfig> = emptyMap(),
    val chatHistory: List<ChatSession> = emptyList(),
    val activeSession: ChatSession = ChatSession(),
    val searchQuery: String = "",
    val isStreaming: Boolean = false,
    val chatError: String? = null,
    val projects: List<ProjectFolder> = emptyList(),
    val libraryItems: List<LibraryItem> = emptyList(),
    val imagePrompts: List<ImagePromptEntry> = emptyList(),
    val selectedVoicePersona: VoicePersona = VoicePersona.JUNIPER,
    val selectedVoiceLanguage: VoiceLanguageOption = VoiceLanguageOption.AUTO,
    val selectedAudioRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val hasPinConfigured: Boolean = false,
    val revealedKeyPreview: Pair<BrainType, String>? = null,
    val pinFeedbackMessage: String? = null,
    val isVoiceModeOpen: Boolean = false,
    val voiceLastReply: String = ""
)

class VisionCoreViewModel(application: Application) : AndroidViewModel(application) {

    private val appPrefs = application.getSharedPreferences("vision_core_ui_prefs", Context.MODE_PRIVATE)
    val keystoreManager = KeystoreManager(application)
    val pinAndLockManager = PinAndLockManager(
        storage = KeystorePinVaultStorage(keystoreManager),
        onWipeKeysConfirmedAttack = { keystoreManager.wipeAllKeysOnConfirmedAttack() }
    )
    val securityEngine = SecurityEngine(keystoreManager, pinAndLockManager)
    val networkMonitor = NetworkMonitor(application)
    val firebaseRepository = FirebaseRepository(application)
    private val aiRouter = AiRouter(keystoreManager, securityEngine)
    val voiceAssistantManager = VoiceAssistantManager(application)

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<VisionCoreUiState> = _uiState.asStateFlow()

    val securityLevel = securityEngine.securityLevel
    val isAttackerBlocked = securityEngine.isAttackerBlocked
    val chainLockState = securityEngine.chainLockState
    val auditLog = securityEngine.auditLog
    val keyRotationVersion = securityEngine.keyRotationVersion

    val voiceState = voiceAssistantManager.voiceState
    val voiceTranscript = voiceAssistantManager.partialTranscript
    val voiceAmplitude = voiceAssistantManager.amplitudeLevel
    val voiceError = voiceAssistantManager.voiceError

    private var streamingJob: Job? = null

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
        val existingUser = firebaseRepository.getCurrentUserProfile()
        if (existingUser != null) {
            _uiState.update {
                it.copy(
                    isLoggedIn = true,
                    userProfile = existingUser,
                    activeSession = ChatSession(
                        ownerUid = existingUser.uid,
                        brainType = it.activeBrain,
                        modelName = it.brainConfigs[it.activeBrain]?.selectedModel
                            ?: BrainModelCatalog.defaultModelFor(it.activeBrain)
                    )
                )
            }
            refreshOnlineData()
        }
        voiceAssistantManager.updateSettings(
            _uiState.value.selectedVoicePersona,
            _uiState.value.selectedVoiceLanguage,
            _uiState.value.selectedAudioRoute
        )
    }

    private fun buildInitialState(): VisionCoreUiState {
        val savedTheme = runCatching {
            ThemeMode.valueOf(appPrefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)

        val savedBrain = BrainType.entries.firstOrNull {
            it.id == appPrefs.getString("active_brain", BrainType.GEMINI.id)
        } ?: BrainType.GEMINI

        val savedPersona = runCatching {
            VoicePersona.valueOf(appPrefs.getString("voice_persona", VoicePersona.JUNIPER.name) ?: VoicePersona.JUNIPER.name)
        }.getOrDefault(VoicePersona.JUNIPER)

        val savedLang = runCatching {
            VoiceLanguageOption.valueOf(appPrefs.getString("voice_lang", VoiceLanguageOption.AUTO.name) ?: VoiceLanguageOption.AUTO.name)
        }.getOrDefault(VoiceLanguageOption.AUTO)

        val savedRoute = runCatching {
            AudioOutputRoute.valueOf(appPrefs.getString("audio_route", AudioOutputRoute.SPEAKER.name) ?: AudioOutputRoute.SPEAKER.name)
        }.getOrDefault(AudioOutputRoute.SPEAKER)

        val configs = loadBrainConfigs()
        return VisionCoreUiState(
            isOnline = networkMonitor.checkCurrentlyOnline(),
            themeMode = savedTheme,
            activeBrain = savedBrain,
            brainConfigs = configs,
            userProfile = UserProfile(firebaseConfigured = firebaseRepository.isFirebaseConfigured),
            selectedVoicePersona = savedPersona,
            selectedVoiceLanguage = savedLang,
            selectedAudioRoute = savedRoute,
            hasPinConfigured = pinAndLockManager.hasPinConfigured()
        )
    }

    private fun loadBrainConfigs(): Map<BrainType, BrainConfig> {
        return BrainType.entries.associateWith { brain ->
            val defaultModel = BrainModelCatalog.defaultModelFor(brain)
            BrainConfig(
                brainType = brain,
                selectedModel = keystoreManager.getSelectedModel(brain, defaultModel),
                customApiUrl = if (brain == BrainType.CUSTOM) keystoreManager.getCustomUrl() else "",
                hasApiKey = keystoreManager.hasApiKey(brain),
                maskedApiKey = keystoreManager.getMaskedApiKey(brain)
            )
        }
    }

    fun signInWithEmail(email: String, password: String) {
        if (!_uiState.value.isOnline) {
            _uiState.update { it.copy(authError = "Vision Core is online-only. Connect to the internet to sign in.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            when (val res = firebaseRepository.signInWithEmail(email, password)) {
                is AuthResult.Success -> onAuthSuccess(res.profile)
                is AuthResult.Error -> _uiState.update {
                    it.copy(authLoading = false, authError = res.message)
                }
            }
        }
    }

    fun signUpWithEmail(email: String, password: String) {
        if (!_uiState.value.isOnline) {
            _uiState.update { it.copy(authError = "Vision Core is online-only. Connect to the internet to sign up.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            when (val res = firebaseRepository.signUpWithEmail(email, password)) {
                is AuthResult.Success -> onAuthSuccess(res.profile)
                is AuthResult.Error -> _uiState.update {
                    it.copy(authLoading = false, authError = res.message)
                }
            }
        }
    }

    fun signInWithGoogleToken(idToken: String) {
        if (!_uiState.value.isOnline) {
            _uiState.update { it.copy(authError = "Vision Core is online-only. Connect to the internet.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            when (val res = firebaseRepository.signInWithGoogleIdToken(idToken)) {
                is AuthResult.Success -> onAuthSuccess(res.profile)
                is AuthResult.Error -> _uiState.update {
                    it.copy(authLoading = false, authError = res.message)
                }
            }
        }
    }

    fun reportAuthError(message: String) {
        _uiState.update { it.copy(authLoading = false, authError = message) }
    }

    private fun onAuthSuccess(profile: UserProfile) {
        val brain = _uiState.value.activeBrain
        val model = _uiState.value.brainConfigs[brain]?.selectedModel
            ?: BrainModelCatalog.defaultModelFor(brain)
        _uiState.update {
            it.copy(
                isLoggedIn = true,
                authLoading = false,
                authError = null,
                userProfile = profile,
                activeDestination = SidebarDestination.NEW_CHAT,
                activeSession = ChatSession(
                    ownerUid = profile.uid,
                    brainType = brain,
                    modelName = model
                )
            )
        }
        refreshOnlineData()
    }

    fun logout() {
        streamingJob?.cancel()
        voiceAssistantManager.stopAll()
        firebaseRepository.signOut()
        _uiState.update {
            it.copy(
                isLoggedIn = false,
                userProfile = UserProfile(firebaseConfigured = firebaseRepository.isFirebaseConfigured),
                chatHistory = emptyList(),
                activeSession = ChatSession(),
                revealedKeyPreview = null,
                isVoiceModeOpen = false
            )
        }
    }

    private fun refreshOnlineData() {
        viewModelScope.launch {
            firebaseRepository.loadChatSessions().onSuccess { sessions ->
                _uiState.update { it.copy(chatHistory = sessions) }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        appPrefs.edit().putString("theme_mode", mode.name).apply()
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun navigateTo(destination: SidebarDestination) {
        if (destination == SidebarDestination.NEW_CHAT) {
            startNewChat()
        } else {
            _uiState.update { it.copy(activeDestination = destination, chatError = null) }
        }
    }

    fun startNewChat(projectId: String? = null) {
        streamingJob?.cancel()
        val state = _uiState.value
        val model = state.brainConfigs[state.activeBrain]?.selectedModel
            ?: BrainModelCatalog.defaultModelFor(state.activeBrain)
        _uiState.update {
            it.copy(
                activeDestination = SidebarDestination.NEW_CHAT,
                isStreaming = false,
                chatError = null,
                activeSession = ChatSession(
                    ownerUid = state.userProfile.uid,
                    brainType = state.activeBrain,
                    modelName = model,
                    projectId = projectId
                )
            )
        }
    }

    fun openChatSession(session: ChatSession) {
        streamingJob?.cancel()
        _uiState.update {
            it.copy(
                activeDestination = SidebarDestination.NEW_CHAT,
                activeSession = session,
                activeBrain = session.brainType,
                isStreaming = false,
                chatError = null
            )
        }
    }

    fun updateSearchQuery(query: String) {
        val check = securityEngine.evaluateMetadataInput(query)
        if (!check.allowed) {
            _uiState.update { it.copy(chatError = check.blockReason) }
            return
        }
        _uiState.update { it.copy(searchQuery = check.sanitizedPayload) }
    }

    fun selectBrainAndModel(brain: BrainType, model: String) {
        appPrefs.edit().putString("active_brain", brain.id).apply()
        keystoreManager.saveSelectedModel(brain, model)
        val refreshed = loadBrainConfigs()
        _uiState.update { state ->
            state.copy(
                activeBrain = brain,
                brainConfigs = refreshed,
                activeSession = state.activeSession.copy(
                    brainType = brain,
                    modelName = model
                )
            )
        }
    }

    fun saveBrainSettings(
        brain: BrainType,
        newApiKey: String?,
        modelName: String,
        customUrl: String? = null
    ): String? {
        if (brain == BrainType.CUSTOM && !customUrl.isNullOrBlank()) {
            val urlEval = securityEngine.evaluateChatRequest(
                prompt = "config_check",
                authenticatedUid = _uiState.value.userProfile.uid,
                resourceOwnerUid = _uiState.value.userProfile.uid,
                isOnline = _uiState.value.isOnline,
                customEndpointUrl = customUrl
            )
            if (!urlEval.allowed) return urlEval.blockReason
            keystoreManager.saveCustomUrl(customUrl)
        }

        if (!newApiKey.isNullOrBlank()) {
            keystoreManager.saveApiKey(brain, newApiKey)
        }
        if (modelName.isNotBlank()) {
            keystoreManager.saveSelectedModel(brain, modelName)
        }
        _uiState.update { it.copy(brainConfigs = loadBrainConfigs()) }
        return null
    }

    fun clearBrainKey(brain: BrainType) {
        keystoreManager.clearApiKey(brain)
        _uiState.update {
            it.copy(
                brainConfigs = loadBrainConfigs(),
                revealedKeyPreview = if (it.revealedKeyPreview?.first == brain) null else it.revealedKeyPreview
            )
        }
    }

    fun setupPin(pin: String): Boolean {
        val ok = pinAndLockManager.setPin(pin)
        _uiState.update {
            it.copy(
                hasPinConfigured = pinAndLockManager.hasPinConfigured(),
                pinFeedbackMessage = if (ok) "PIN saved in Android Keystore." else "PIN must be 4-16 characters."
            )
        }
        return ok
    }

    fun revealKeyWithPin(brain: BrainType, pin: String): PinVerifyResult {
        val result = pinAndLockManager.verifyPin(pin)
        when (result) {
            PinVerifyResult.Success -> {
                val plain = keystoreManager.getDecryptedApiKey(brain) ?: ""
                _uiState.update {
                    it.copy(
                        revealedKeyPreview = brain to plain,
                        pinFeedbackMessage = null
                    )
                }
            }
            is PinVerifyResult.WrongPin -> {
                val msg = if (result.lockDurationMillis > 0L) {
                    val mins = result.lockDurationMillis / 60_000L
                    "Incorrect PIN (${result.failedAttempts} attempts). Locked for $mins minutes. Keys remain safe."
                } else {
                    "Incorrect PIN (${result.failedAttempts} attempts). Keys remain safe."
                }
                _uiState.update { it.copy(pinFeedbackMessage = msg) }
            }
            is PinVerifyResult.TempLocked -> {
                val secs = (result.remainingMillis / 1000L).coerceAtLeast(1L)
                _uiState.update {
                    it.copy(pinFeedbackMessage = "Temporarily locked ($secs s remaining). Keys remain safe.")
                }
            }
        }
        return result
    }

    fun revealKeyAfterBiometricSuccess(brain: BrainType) {
        val plain = keystoreManager.getDecryptedApiKey(brain) ?: ""
        _uiState.update {
            it.copy(revealedKeyPreview = brain to plain, pinFeedbackMessage = null)
        }
    }

    fun hideRevealedKey() {
        _uiState.update { it.copy(revealedKeyPreview = null, pinFeedbackMessage = null) }
    }

    fun sendChatMessage(rawText: String, voiceMode: Boolean = false) {
        val state = _uiState.value
        val activeBrain = state.activeBrain
        val activeModel = state.brainConfigs[activeBrain]?.selectedModel
            ?: BrainModelCatalog.defaultModelFor(activeBrain)

        if (!state.isOnline) {
            val msg = "Vision Core is online-only. Connect to the internet."
            if (voiceMode) voiceAssistantManager.stopAll()
            _uiState.update { it.copy(chatError = msg, voiceLastReply = if (voiceMode) msg else it.voiceLastReply) }
            return
        }

        val uid = state.userProfile.uid
        val preCheck = securityEngine.evaluateChatRequest(
            prompt = rawText,
            authenticatedUid = uid,
            resourceOwnerUid = state.activeSession.ownerUid.ifBlank { uid },
            isOnline = state.isOnline,
            customEndpointUrl = if (activeBrain == BrainType.CUSTOM) keystoreManager.getCustomUrl() else null
        )

        if (!preCheck.allowed) {
            if (voiceMode) voiceAssistantManager.stopAll()
            _uiState.update {
                it.copy(
                    chatError = preCheck.blockReason,
                    voiceLastReply = if (voiceMode) preCheck.blockReason else it.voiceLastReply
                )
            }
            return
        }

        val detectedLang = LanguageDetector.detectLanguage(preCheck.sanitizedPayload)
        val userMsg = ChatMessage(
            role = MessageRole.USER,
            content = preCheck.sanitizedPayload,
            brainUsed = activeBrain,
            modelUsed = activeModel,
            detectedLanguage = detectedLang
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantPlaceholder = ChatMessage(
            id = assistantMsgId,
            role = MessageRole.ASSISTANT,
            content = "",
            brainUsed = activeBrain,
            modelUsed = activeModel,
            detectedLanguage = detectedLang
        )

        val currentSession = state.activeSession
        val updatedTitle = if (currentSession.messages.isEmpty()) {
            preCheck.sanitizedPayload.take(42)
        } else {
            currentSession.title
        }

        val sessionWithUser = currentSession.copy(
            ownerUid = uid,
            title = updatedTitle,
            brainType = activeBrain,
            modelName = activeModel,
            updatedAtMillis = System.currentTimeMillis(),
            messages = currentSession.messages + userMsg + assistantPlaceholder
        )

        _uiState.update {
            it.copy(
                activeSession = sessionWithUser,
                isStreaming = true,
                chatError = null,
                voiceLastReply = ""
            )
        }

        streamingJob?.cancel()
        streamingJob = viewModelScope.launch {
            val buffer = StringBuilder()
            aiRouter.streamReply(
                brain = activeBrain,
                modelName = activeModel,
                history = currentSession.messages,
                userPrompt = preCheck.sanitizedPayload,
                authenticatedUid = uid,
                resourceOwnerUid = sessionWithUser.ownerUid,
                isOnline = _uiState.value.isOnline,
                voiceMode = voiceMode
            ).catch { err ->
                val errorMessage = err.localizedMessage ?: "Request failed."
                if (voiceMode) voiceAssistantManager.stopAll()
                _uiState.update { st ->
                    val cleanedMessages = st.activeSession.messages.filterNot {
                        it.id == assistantMsgId && it.content.isBlank()
                    }
                    st.copy(
                        isStreaming = false,
                        chatError = errorMessage,
                        voiceLastReply = if (voiceMode) errorMessage else st.voiceLastReply,
                        activeSession = st.activeSession.copy(messages = cleanedMessages)
                    )
                }
            }.collect { chunk ->
                buffer.append(chunk)
                val accumulated = buffer.toString()
                _uiState.update { st ->
                    val updatedMessages = st.activeSession.messages.map { msg ->
                        if (msg.id == assistantMsgId) msg.copy(content = accumulated) else msg
                    }
                    st.copy(
                        activeSession = st.activeSession.copy(
                            messages = updatedMessages,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }

            // Finalize stream and sync to Firestore Spark DB
            val finalState = _uiState.value
            val finalReply = buffer.toString()
            val finalizedSession = finalState.activeSession
            val updatedHistory = listOf(finalizedSession) +
                finalState.chatHistory.filterNot { it.id == finalizedSession.id }

            _uiState.update {
                it.copy(
                    isStreaming = false,
                    chatHistory = updatedHistory,
                    voiceLastReply = if (voiceMode) finalReply else it.voiceLastReply
                )
            }

            if (voiceMode && finalReply.isNotBlank() && finalState.isVoiceModeOpen) {
                voiceAssistantManager.speakReply(finalReply)
            }

            firebaseRepository.saveChatSession(finalizedSession)
        }
    }

    fun regenerateMessage(assistantMessageId: String) {
        val messages = _uiState.value.activeSession.messages
        val idx = messages.indexOfFirst { it.id == assistantMessageId }
        if (idx <= 0) return
        val priorUserMsg = messages.subList(0, idx).lastOrNull { it.role == MessageRole.USER } ?: return
        val trimmedHistory = messages.subList(0, messages.indexOf(priorUserMsg))
        _uiState.update {
            it.copy(activeSession = it.activeSession.copy(messages = trimmedHistory))
        }
        sendChatMessage(priorUserMsg.content)
    }

    fun setMessageFeedback(messageId: String, vote: FeedbackVote) {
        _uiState.update { state ->
            val updated = state.activeSession.messages.map { msg ->
                if (msg.id == messageId) {
                    val nextVote = if (msg.feedback == vote) FeedbackVote.NONE else vote
                    msg.copy(feedback = nextVote)
                } else msg
            }
            state.copy(activeSession = state.activeSession.copy(messages = updated))
        }
    }

    fun saveMessageToLibrary(message: ChatMessage) {
        val uid = _uiState.value.userProfile.uid
        val item = LibraryItem(
            ownerUid = uid,
            title = message.content.lineSequence().firstOrNull()?.take(48) ?: "Saved Response",
            content = message.content,
            languageTag = message.detectedLanguage
        )
        _uiState.update { state ->
            val updatedMessages = state.activeSession.messages.map {
                if (it.id == message.id) it.copy(isBookmarked = true) else it
            }
            state.copy(
                libraryItems = listOf(item) + state.libraryItems,
                activeSession = state.activeSession.copy(messages = updatedMessages)
            )
        }
        viewModelScope.launch {
            firebaseRepository.saveLibraryItem(item)
        }
    }

    fun createProject(name: String, description: String, brain: BrainType) {
        val check = securityEngine.evaluateMetadataInput(name)
        if (!check.allowed) {
            _uiState.update { it.copy(chatError = check.blockReason) }
            return
        }
        val project = ProjectFolder(
            ownerUid = _uiState.value.userProfile.uid,
            name = check.sanitizedPayload,
            description = description.trim(),
            preferredBrain = brain
        )
        _uiState.update { it.copy(projects = listOf(project) + it.projects) }
        viewModelScope.launch {
            firebaseRepository.saveProject(project)
        }
    }

    fun addImagePrompt(title: String, prompt: String) {
        val check = securityEngine.evaluateMetadataInput(title)
        if (!check.allowed) return
        val entry = ImagePromptEntry(title = check.sanitizedPayload, prompt = prompt.trim())
        _uiState.update { it.copy(imagePrompts = listOf(entry) + it.imagePrompts) }
    }

    fun openVoiceMode() {
        _uiState.update { it.copy(isVoiceModeOpen = true) }
        startVoiceListening()
    }

    fun closeVoiceMode() {
        voiceAssistantManager.stopAll()
        _uiState.update { it.copy(isVoiceModeOpen = false) }
    }

    fun startVoiceListening() {
        voiceAssistantManager.startListening { spokenText ->
            sendChatMessage(spokenText, voiceMode = true)
        }
    }

    fun interruptVoiceAndListen() {
        voiceAssistantManager.interruptAndListen { spokenText ->
            sendChatMessage(spokenText, voiceMode = true)
        }
    }

    fun updateVoicePersona(persona: VoicePersona) {
        appPrefs.edit().putString("voice_persona", persona.name).apply()
        _uiState.update { it.copy(selectedVoicePersona = persona) }
        voiceAssistantManager.updateSettings(
            persona,
            _uiState.value.selectedVoiceLanguage,
            _uiState.value.selectedAudioRoute
        )
    }

    fun updateVoiceLanguage(language: VoiceLanguageOption) {
        appPrefs.edit().putString("voice_lang", language.name).apply()
        _uiState.update { it.copy(selectedVoiceLanguage = language) }
        voiceAssistantManager.updateSettings(
            _uiState.value.selectedVoicePersona,
            language,
            _uiState.value.selectedAudioRoute
        )
    }

    fun updateAudioOutputRoute(route: AudioOutputRoute) {
        appPrefs.edit().putString("audio_route", route.name).apply()
        _uiState.update { it.copy(selectedAudioRoute = route) }
        voiceAssistantManager.updateSettings(
            _uiState.value.selectedVoicePersona,
            _uiState.value.selectedVoiceLanguage,
            route
        )
    }

    fun submitAttackerChainBlock(answer: String): ChainStepOutcome {
        return securityEngine.submitAttackerChainBlock(answer)
    }

    fun triggerManualKeyRotation(): Int {
        return securityEngine.triggerManualKeyRotation()
    }

    fun clearError() {
        _uiState.update { it.copy(chatError = null, authError = null) }
    }

    override fun onCleared() {
        super.onCleared()
        voiceAssistantManager.release()
    }
}
