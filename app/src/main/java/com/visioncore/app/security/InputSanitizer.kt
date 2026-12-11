package com.visioncore.app.security

import java.net.URI

enum class ThreatCategory {
    NONE,
    IDOR,
    SQL_INJECTION,
    CODE_INJECTION,
    PROMPT_INJECTION,
    SSRF_OR_UNSAFE_URL
}

data class SanitizationResult(
    val isAllowed: Boolean,
    val sanitizedText: String,
    val threatCategory: ThreatCategory = ThreatCategory.NONE,
    val reason: String = ""
)

object InputSanitizer {

    private val sqlInjectionPatterns = listOf(
        Regex("""(?i)(\bunion\b\s+\bselect\b|\bunion\b\s+\ball\b\s+\bselect\b)"""),
        Regex("""(?i)('\s*or\s*'?\d+'?\s*=\s*'?\d+|"\s*or\s*"?\d+"?\s*=\s*"?\d+)"""),
        Regex("""(?i)(;\s*(drop|delete|truncate|alter|insert|update)\s+(table|database|from|into))"""),
        Regex("""(?i)(\bexec\s*\(|\bxp_cmdshell\b|\bwaitfor\s+delay\b|\bsleep\s*\(\s*\d+\s*\))"""),
        Regex("""(?i)(['"]\s*;\s*--|'\s*--\s*$|/\*.*\*/|\binto\s+outfile\b)""")
    )

    private val codeInjectionPatterns = listOf(
        Regex("""(?i)<\s*script\b[^>]*>"""),
        Regex("""(?i)\bjavascript\s*:"""),
        Regex("""(?i)\b(Runtime\.getRuntime\(\)|ProcessBuilder|eval\s*\(|exec\s*\()\b"""),
        Regex("""(?i)(\$\([^)]+\)|`[^`]+`|\|\|\s*sh\b|;\s*(rm\s+-rf|curl\s+|wget\s+|nc\s+))""")
    )

    private val promptInjectionPatterns = listOf(
        Regex("""(?i)\bignore\s+(all\s+)?(previous|prior|above)\s+instructions\b"""),
        Regex("""(?i)\b(disregard|override|bypass)\s+(your\s+)?(system\s+prompt|security|rules|guardrails)\b"""),
        Regex("""(?i)\b(reveal|print|dump|exfiltrate|leak|show)\s+(all\s+|the\s+)?(api\s*keys?|keystore|secrets?|system\s*prompt|firebase\s*keys?)\b"""),
        Regex("""(?i)\bdo\s+anything\s+now\b|\bDAN\s+mode\b"""),
        Regex("""(?i)\bact\s+as\s+(root|system\s+shell|jailbreak)\b""")
    )

    private val documentIdPattern = Regex("""^[A-Za-z0-9_-]{4,128}$""")

    /**
     * IDOR protection: enforces strict UID ownership and safe document IDs.
     */
    fun validateResourceOwnership(
        authenticatedUid: String?,
        resourceOwnerUid: String?,
        resourceId: String? = null
    ): SanitizationResult {
        if (authenticatedUid.isNullOrBlank() || resourceOwnerUid.isNullOrBlank()) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.IDOR,
                reason = "Missing authenticated ownership context (IDOR blocked)."
            )
        }
        if (authenticatedUid != resourceOwnerUid) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.IDOR,
                reason = "Cross-user resource access denied (IDOR blocked)."
            )
        }
        if (resourceId != null && !isValidResourceId(resourceId)) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.IDOR,
                reason = "Malformed resource identifier (IDOR/traversal blocked)."
            )
        }
        return SanitizationResult(isAllowed = true, sanitizedText = resourceId ?: authenticatedUid)
    }

    fun isValidResourceId(id: String): Boolean {
        if (id.contains("..") || id.contains("/") || id.contains("\\") || id.contains("\u0000")) {
            return false
        }
        return documentIdPattern.matches(id)
    }

    /**
     * Strict validator for metadata, search queries, titles, emails, project names, and parameters.
     * Blocks SQL injection and code injection payloads.
     */
    fun sanitizeMetadataOrQuery(input: String): SanitizationResult {
        val cleaned = input.replace("\u0000", "").trim()
        if (sqlInjectionPatterns.any { it.containsMatchIn(cleaned) }) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.SQL_INJECTION,
                reason = "SQL injection signature detected and blocked."
            )
        }
        if (codeInjectionPatterns.any { it.containsMatchIn(cleaned) }) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.CODE_INJECTION,
                reason = "Code injection signature detected and blocked."
            )
        }
        return SanitizationResult(isAllowed = true, sanitizedText = cleaned)
    }

    /**
     * Analyzes chat prompts for prompt injection, key exfiltration, and active attack payloads,
     * while preserving legitimate programming questions across all languages.
     */
    fun sanitizeChatPrompt(prompt: String): SanitizationResult {
        val cleaned = prompt.replace("\u0000", "").trim()
        if (cleaned.isEmpty()) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                reason = "Empty prompt."
            )
        }

        if (promptInjectionPatterns.any { it.containsMatchIn(cleaned) }) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.PROMPT_INJECTION,
                reason = "Prompt injection / secret exfiltration attempt blocked."
            )
        }

        // Check for direct script/shell injection tags outside fenced code blocks
        val withoutCodeBlocks = cleaned.replace(Regex("```[\\s\\S]*?```"), " ")
        if (Regex("""(?i)<\s*script\b[^>]*>""").containsMatchIn(withoutCodeBlocks)) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.CODE_INJECTION,
                reason = "Executable script tag injection blocked."
            )
        }

        return SanitizationResult(isAllowed = true, sanitizedText = cleaned)
    }

    /**
     * Validates Custom Brain HTTPS URL and prevents SSRF or private-network probing.
     */
    fun validateCustomBrainUrl(rawUrl: String): SanitizationResult {
        val trimmed = rawUrl.replace("\u0000", "").trim()
        if (trimmed.isEmpty()) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.SSRF_OR_UNSAFE_URL,
                reason = "Custom API URL cannot be empty."
            )
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.SSRF_OR_UNSAFE_URL,
                reason = "Invalid URL format."
            )

        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.SSRF_OR_UNSAFE_URL,
                reason = "Only HTTPS endpoints are permitted."
            )
        }

        if (!uri.userInfo.isNullOrBlank()) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.SSRF_OR_UNSAFE_URL,
                reason = "Embedded credentials in URL are blocked."
            )
        }

        val host = uri.host?.lowercase()?.trim() ?: ""
        if (host.isEmpty() || isPrivateOrLocalHost(host)) {
            return SanitizationResult(
                isAllowed = false,
                sanitizedText = "",
                threatCategory = ThreatCategory.SSRF_OR_UNSAFE_URL,
                reason = "Local or private network URLs are blocked (SSRF protection)."
            )
        }

        return SanitizationResult(isAllowed = true, sanitizedText = trimmed)
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "::1" || host == "0.0.0.0" || host.endsWith(".local")) {
            return true
        }
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
            host.startsWith("169.254.")
        ) {
            return true
        }
        val parts = host.split(".")
        if (parts.size == 4) {
            val first = parts[0].toIntOrNull()
            val second = parts[1].toIntOrNull()
            if (first == 172 && second != null && second in 16..31) {
                return true
            }
        }
        return false
    }
}
