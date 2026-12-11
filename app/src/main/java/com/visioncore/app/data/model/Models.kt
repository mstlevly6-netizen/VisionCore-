package com.visioncore.app.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

enum class BrainType(
    val id: String,
    val displayName: String,
    val subtitle: String
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        subtitle = "All versions including Pro"
    ),
    CLAUDE(
        id = "claude",
        displayName = "Claude AI",
        subtitle = "All versions including Pro • Complex coding"
    ),
    GROQ_LLAMA(
        id = "groq_llama",
        displayName = "Llama via Groq",
        subtitle = "All versions • Fast unlimited chat"
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom Brain",
        subtitle = "Own API key, model name & URL"
    )
}

object BrainModelCatalog {
    val geminiModels = listOf(
        "gemini-2.5-pro",
        "gemini-2.5-flash",
        "gemini-2.0-flash",
        "gemini-1.5-pro",
        "gemini-1.5-flash"
    )

    val claudeModels = listOf(
        "claude-opus-4-20250514",
        "claude-sonnet-4-20250514",
        "claude-3-7-sonnet-20250219",
        "claude-3-5-sonnet-20241022",
        "claude-3-5-haiku-20241022"
    )

    val groqLlamaModels = listOf(
        "llama-3.3-70b-versatile",
        "llama-3.1-8b-instant",
        "llama3-70b-8192",
        "meta-llama/llama-4-scout-17b-16e-instruct",
        "meta-llama/llama-4-maverick-17b-128e-instruct"
    )

    fun defaultModelFor(brain: BrainType): String = when (brain) {
        BrainType.GEMINI -> geminiModels.first()
        BrainType.CLAUDE -> claudeModels[1]
        BrainType.GROQ_LLAMA -> groqLlamaModels.first()
        BrainType.CUSTOM -> "custom-model"
    }

    fun modelsFor(brain: BrainType): List<String> = when (brain) {
        BrainType.GEMINI -> geminiModels
        BrainType.CLAUDE -> claudeModels
        BrainType.GROQ_LLAMA -> groqLlamaModels
        BrainType.CUSTOM -> emptyList()
    }
}

@Serializable
data class BrainConfig(
    val brainType: BrainType,
    val selectedModel: String = BrainModelCatalog.defaultModelFor(brainType),
    val customApiUrl: String = "",
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = ""
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light (#FAF9F5)"),
    DARK("Dark (Black)")
}

enum class VoicePersona(
    val displayName: String,
    val pitch: Float,
    val speechRate: Float,
    val description: String
) {
    JUNIPER("Juniper", 1.06f, 1.0f, "Warm, clear and natural"),
    BREEZE("Breeze", 1.12f, 1.04f, "Bright and energetic"),
    EMBER("Ember", 0.94f, 0.98f, "Calm and grounded"),
    SOL("Sol", 1.0f, 1.02f, "Balanced conversational"),
    COVE("Cove", 0.88f, 0.96f, "Deep and composed")
}

enum class AudioOutputRoute(val displayName: String) {
    SPEAKER("Speaker"),
    EARPIECE("Earpiece"),
    BLUETOOTH("Bluetooth")
}

enum class VoiceLanguageOption(
    val displayName: String,
    val bcp47Tag: String
) {
    AUTO("Auto-detect", ""),
    BANGLA("Bangla (বাংলা)", "bn-BD"),
    ENGLISH("English", "en-US"),
    HINDI("Hindi (हिन्दी)", "hi-IN"),
    TAMIL("Tamil (தமிழ்)", "ta-IN"),
    ARABIC("Arabic (العربية)", "ar-SA"),
    SPANISH("Spanish", "es-ES"),
    FRENCH("French", "fr-FR"),
    JAPANESE("Japanese", "ja-JP")
}

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class FeedbackVote {
    NONE,
    LIKE,
    DISLIKE
}

@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val content: String,
    val brainUsed: BrainType = BrainType.GEMINI,
    val modelUsed: String = "",
    val detectedLanguage: String = "English",
    val timestampMillis: Long = System.currentTimeMillis(),
    val feedback: FeedbackVote = FeedbackVote.NONE,
    val isBookmarked: Boolean = false
)

@Serializable
data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val ownerUid: String = "",
    val title: String = "New Chat",
    val brainType: BrainType = BrainType.GEMINI,
    val modelName: String = BrainModelCatalog.defaultModelFor(BrainType.GEMINI),
    val projectId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList()
)

@Serializable
data class ProjectFolder(
    val id: String = UUID.randomUUID().toString(),
    val ownerUid: String = "",
    val name: String,
    val description: String = "",
    val preferredBrain: BrainType = BrainType.CLAUDE,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class LibraryItem(
    val id: String = UUID.randomUUID().toString(),
    val ownerUid: String = "",
    val title: String,
    val content: String,
    val languageTag: String = "Multi-language",
    val savedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class ImagePromptEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val prompt: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "Vision Core User",
    val authProvider: String = "Email",
    val firebaseConfigured: Boolean = false
)

enum class SecurityLevel(val stepCount: Int, val label: String) {
    NORMAL_5_STEP(5, "Normal Security (5 Steps)"),
    DEFENSE_15_STEP(15, "Cyber Defense Active (15 Steps)")
}

enum class ChainLockDifficulty(
    val levelNumber: Int,
    val label: String,
    val blockCount: Int,
    val digitsPerBlock: Int
) {
    LEVEL_1(1, "Level 1: Hard", 1, 6),
    LEVEL_2(2, "Level 2: Hard", 1, 8),
    LEVEL_3(3, "Level 3: Hard Hard + 2 Block Chain", 2, 6),
    LEVEL_4(4, "Level 4: Extreme Hard + 3 Block Chain", 3, 6),
    LEVEL_5(5, "Level 5: Ultimate Extreme Hard + 5 Block Chain", 5, 6)
}

data class ChainBlockChallenge(
    val blockIndex: Int,
    val prevBlockHashPrefix: String,
    val targetToken: String,
    val promptHint: String
)

data class ChainLockState(
    val isActive: Boolean = false,
    val currentLevel: ChainLockDifficulty = ChainLockDifficulty.LEVEL_1,
    val currentBlockIndex: Int = 0,
    val blocksForCurrentLevel: List<ChainBlockChallenge> = emptyList(),
    val resetCount: Int = 0,
    val lastStatusMessage: String = ""
)

data class SecurityAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val securityLevel: SecurityLevel,
    val stepSummary: String,
    val blockedThreat: Boolean = false
)

enum class SidebarDestination(val label: String) {
    NEW_CHAT("New Chat"),
    SEARCH_CHATS("Search chats"),
    IMAGES("Images"),
    LIBRARY("Library"),
    PROJECTS("Projects"),
    EXPLORE("Explore"),
    SETTINGS("Settings")
}
