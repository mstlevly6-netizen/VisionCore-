package com.visioncore.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.visioncore.app.data.ai.LanguageDetector
import com.visioncore.app.data.model.AudioOutputRoute
import com.visioncore.app.data.model.VoiceLanguageOption
import com.visioncore.app.data.model.VoicePersona
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

enum class VoiceUiState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

class VoiceAssistantManager(
    private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _voiceState = MutableStateFlow(VoiceUiState.IDLE)
    val voiceState: StateFlow<VoiceUiState> = _voiceState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _amplitudeLevel = MutableStateFlow(0f)
    val amplitudeLevel: StateFlow<Float> = _amplitudeLevel.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private var activePersona: VoicePersona = VoicePersona.JUNIPER
    private var activeLanguage: VoiceLanguageOption = VoiceLanguageOption.AUTO
    private var activeAudioRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER
    private var onFinalUserSpeech: ((String) -> Unit)? = null

    init {
        initTts()
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                textToSpeech?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _voiceState.value = VoiceUiState.SPEAKING
                    }

                    override fun onDone(utteranceId: String?) {
                        _voiceState.value = VoiceUiState.IDLE
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _voiceState.value = VoiceUiState.IDLE
                    }
                })
            }
        }
    }

    fun updateSettings(
        persona: VoicePersona,
        language: VoiceLanguageOption,
        audioRoute: AudioOutputRoute
    ) {
        activePersona = persona
        activeLanguage = language
        activeAudioRoute = audioRoute
        applyAudioOutputRoute(audioRoute)
    }

    fun applyAudioOutputRoute(route: AudioOutputRoute) {
        activeAudioRoute = route
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = when (route) {
                    AudioOutputRoute.SPEAKER -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    AudioOutputRoute.EARPIECE -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    AudioOutputRoute.BLUETOOTH -> AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                }
                val devices = audioManager.availableCommunicationDevices
                val matched = devices.firstOrNull { it.type == targetType }
                    ?: if (route == AudioOutputRoute.BLUETOOTH) {
                        devices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        }
                    } else null

                if (matched != null) {
                    audioManager.setCommunicationDevice(matched)
                } else if (route == AudioOutputRoute.SPEAKER) {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    AudioOutputRoute.SPEAKER -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                    AudioOutputRoute.EARPIECE -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = false
                    }
                    AudioOutputRoute.BLUETOOTH -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                }
            }
        }
    }

    fun startListening(onResult: (String) -> Unit) {
        onFinalUserSpeech = onResult
        _voiceError.value = null
        mainHandler.post {
            stopSpeakingInternal()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _voiceError.value = "Speech recognition service is unavailable on this device."
                _voiceState.value = VoiceUiState.IDLE
                return@post
            }

            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _voiceState.value = VoiceUiState.LISTENING
                        _partialTranscript.value = ""
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {
                        _amplitudeLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        _amplitudeLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        _amplitudeLevel.value = 0f
                        _voiceState.value = VoiceUiState.IDLE
                        if (error != SpeechRecognizer.ERROR_CLIENT && error != SpeechRecognizer.ERROR_NO_MATCH) {
                            _voiceError.value = "Voice capture paused (code $error). Tap the blue circle to talk."
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        _amplitudeLevel.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val spoken = matches?.firstOrNull()?.trim().orEmpty()
                        if (spoken.isNotEmpty()) {
                            _partialTranscript.value = spoken
                            _voiceState.value = VoiceUiState.THINKING
                            onFinalUserSpeech?.invoke(spoken)
                        } else {
                            _voiceState.value = VoiceUiState.IDLE
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                val langTag = if (activeLanguage == VoiceLanguageOption.AUTO) {
                    Locale.getDefault().toLanguageTag()
                } else {
                    activeLanguage.bcp47Tag
                }
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }

            speechRecognizer?.startListening(intent)
        }
    }

    fun speakReply(text: String) {
        val cleanText = stripMarkdownForSpeech(text)
        if (cleanText.isBlank()) {
            _voiceState.value = VoiceUiState.IDLE
            return
        }

        mainHandler.post {
            applyAudioOutputRoute(activeAudioRoute)
            if (!ttsReady) {
                _voiceState.value = VoiceUiState.IDLE
                return@post
            }

            val targetLocale = resolveLocaleForText(cleanText)
            textToSpeech?.language = targetLocale
            textToSpeech?.setPitch(activePersona.pitch)
            textToSpeech?.setSpeechRate(activePersona.speechRate)

            // Try matching an available platform voice that approximates persona tone
            val availableVoices = runCatching { textToSpeech?.voices }.getOrNull()
            if (availableVoices != null) {
                val matchingVoice = availableVoices.firstOrNull {
                    it.locale.language == targetLocale.language && !it.isNetworkConnectionRequired
                } ?: availableVoices.firstOrNull { it.locale.language == targetLocale.language }
                if (matchingVoice != null) {
                    textToSpeech?.voice = matchingVoice
                }
            }

            _voiceState.value = VoiceUiState.SPEAKING
            val utteranceId = UUID.randomUUID().toString()
            textToSpeech?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    /**
     * Allows the user to interrupt Vision Core mid-speech and immediately start talking.
     */
    fun interruptAndListen(onResult: (String) -> Unit) {
        mainHandler.post {
            stopSpeakingInternal()
            startListening(onResult)
        }
    }

    fun stopAll() {
        mainHandler.post {
            stopSpeakingInternal()
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
            _voiceState.value = VoiceUiState.IDLE
            _amplitudeLevel.value = 0f
        }
    }

    fun release() {
        mainHandler.post {
            stopSpeakingInternal()
            speechRecognizer?.destroy()
            speechRecognizer = null
            textToSpeech?.shutdown()
            textToSpeech = null
        }
    }

    private fun stopSpeakingInternal() {
        if (textToSpeech?.isSpeaking == true) {
            textToSpeech?.stop()
        }
        if (_voiceState.value == VoiceUiState.SPEAKING) {
            _voiceState.value = VoiceUiState.IDLE
        }
    }

    private fun resolveLocaleForText(text: String): Locale {
        if (activeLanguage != VoiceLanguageOption.AUTO) {
            return Locale.forLanguageTag(activeLanguage.bcp47Tag)
        }
        return when (LanguageDetector.detectLanguage(text)) {
            "Bangla" -> Locale.forLanguageTag("bn-BD")
            "Hindi" -> Locale.forLanguageTag("hi-IN")
            "Tamil" -> Locale.forLanguageTag("ta-IN")
            "Arabic" -> Locale.forLanguageTag("ar-SA")
            "Japanese" -> Locale.JAPANESE
            "Chinese" -> Locale.SIMPLIFIED_CHINESE
            "Korean" -> Locale.KOREAN
            else -> Locale.US
        }
    }

    private fun stripMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " Code snippet provided on screen. ")
            .replace(Regex("[`*_#>]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
