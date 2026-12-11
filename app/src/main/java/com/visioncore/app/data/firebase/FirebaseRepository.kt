package com.visioncore.app.data.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.visioncore.app.data.model.BrainType
import com.visioncore.app.data.model.ChatMessage
import com.visioncore.app.data.model.ChatSession
import com.visioncore.app.data.model.FeedbackVote
import com.visioncore.app.data.model.LibraryItem
import com.visioncore.app.data.model.MessageRole
import com.visioncore.app.data.model.ProjectFolder
import com.visioncore.app.data.model.UserProfile
import com.visioncore.app.security.InputSanitizer
import kotlinx.coroutines.tasks.await

sealed class AuthResult {
    data class Success(val profile: UserProfile) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

class FirebaseRepository(context: Context) {

    val isFirebaseConfigured: Boolean = run {
        if (FirebaseApp.getApps(context).isEmpty()) {
            runCatching { FirebaseApp.initializeApp(context) }.getOrNull()
        }
        FirebaseApp.getApps(context).isNotEmpty()
    }

    private val auth: FirebaseAuth? by lazy {
        if (isFirebaseConfigured) FirebaseAuth.getInstance() else null
    }

    private val firestore: FirebaseFirestore? by lazy {
        if (isFirebaseConfigured) {
            FirebaseFirestore.getInstance().apply {
                // Online-only policy: memory cache only, no offline disk persistence
                firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    .build()
            }
        } else {
            null
        }
    }

    fun getCurrentUserProfile(): UserProfile? {
        val user = auth?.currentUser ?: return null
        val provider = user.providerData.lastOrNull()?.providerId ?: "email"
        return UserProfile(
            uid = user.uid,
            email = user.email ?: "",
            displayName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "Vision Core User",
            authProvider = if (provider.contains("google")) "Google" else "Email",
            firebaseConfigured = isFirebaseConfigured
        )
    }

    suspend fun signInWithEmail(email: String, password: String): AuthResult {
        val emailCheck = InputSanitizer.sanitizeMetadataOrQuery(email)
        if (!emailCheck.isAllowed) return AuthResult.Error(emailCheck.reason)

        val firebaseAuth = auth ?: return AuthResult.Error(
            "Firebase is not configured yet. Add app/google-services.json (Spark free plan) to enable live Firebase Auth."
        )

        return runCatching {
            firebaseAuth.signInWithEmailAndPassword(emailCheck.sanitizedText, password).await()
            val profile = getCurrentUserProfile()
                ?: return AuthResult.Error("Authentication succeeded but user profile is unavailable.")
            AuthResult.Success(profile)
        }.getOrElse { ex ->
            AuthResult.Error(ex.localizedMessage ?: "Email sign-in failed.")
        }
    }

    suspend fun signUpWithEmail(email: String, password: String): AuthResult {
        val emailCheck = InputSanitizer.sanitizeMetadataOrQuery(email)
        if (!emailCheck.isAllowed) return AuthResult.Error(emailCheck.reason)

        val firebaseAuth = auth ?: return AuthResult.Error(
            "Firebase is not configured yet. Add app/google-services.json (Spark free plan) to enable account creation."
        )

        return runCatching {
            firebaseAuth.createUserWithEmailAndPassword(emailCheck.sanitizedText, password).await()
            val profile = getCurrentUserProfile()
                ?: return AuthResult.Error("Account created but user profile is unavailable.")
            AuthResult.Success(profile)
        }.getOrElse { ex ->
            AuthResult.Error(ex.localizedMessage ?: "Email sign-up failed.")
        }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): AuthResult {
        val firebaseAuth = auth ?: return AuthResult.Error(
            "Firebase is not configured yet. Add app/google-services.json (Spark free plan) to enable Google Sign-In."
        )
        return runCatching {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            firebaseAuth.signInWithCredential(credential).await()
            val profile = getCurrentUserProfile()
                ?: return AuthResult.Error("Google sign-in succeeded but user profile is unavailable.")
            AuthResult.Success(profile)
        }.getOrElse { ex ->
            AuthResult.Error(ex.localizedMessage ?: "Google sign-in failed.")
        }
    }

    fun signOut() {
        auth?.signOut()
    }

    suspend fun saveChatSession(session: ChatSession): Result<Unit> {
        val db = firestore ?: return Result.success(Unit)
        val uid = auth?.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))

        val ownerCheck = InputSanitizer.validateResourceOwnership(uid, session.ownerUid.ifBlank { uid }, session.id)
        if (!ownerCheck.isAllowed) {
            return Result.failure(SecurityException(ownerCheck.reason))
        }

        return runCatching {
            val chatDoc = db.collection("users").document(uid)
                .collection("chats").document(session.id)

            val chatData = mapOf(
                "id" to session.id,
                "ownerUid" to uid,
                "title" to session.title,
                "brainType" to session.brainType.id,
                "modelName" to session.modelName,
                "projectId" to session.projectId,
                "updatedAtMillis" to session.updatedAtMillis
            )
            chatDoc.set(chatData).await()

            session.messages.forEach { msg ->
                val msgData = mapOf(
                    "id" to msg.id,
                    "role" to msg.role.name,
                    "content" to msg.content,
                    "brainUsed" to msg.brainUsed.id,
                    "modelUsed" to msg.modelUsed,
                    "detectedLanguage" to msg.detectedLanguage,
                    "timestampMillis" to msg.timestampMillis,
                    "feedback" to msg.feedback.name,
                    "isBookmarked" to msg.isBookmarked
                )
                chatDoc.collection("messages").document(msg.id).set(msgData).await()
            }
        }
    }

    suspend fun loadChatSessions(): Result<List<ChatSession>> {
        val db = firestore ?: return Result.success(emptyList())
        val uid = auth?.currentUser?.uid ?: return Result.success(emptyList())

        return runCatching {
            val snapshot = db.collection("users").document(uid)
                .collection("chats")
                .orderBy("updatedAtMillis", Query.Direction.DESCENDING)
                .limit(50)
                .get(Source.SERVER)
                .await()

            snapshot.documents.mapNotNull { doc ->
                val ownerUid = doc.getString("ownerUid") ?: ""
                if (ownerUid != uid) return@mapNotNull null
                val chatId = doc.id
                if (!InputSanitizer.isValidResourceId(chatId)) return@mapNotNull null

                val msgsSnap = doc.reference.collection("messages")
                    .orderBy("timestampMillis", Query.Direction.ASCENDING)
                    .get(Source.SERVER)
                    .await()

                val messages = msgsSnap.documents.map { mDoc ->
                    ChatMessage(
                        id = mDoc.id,
                        role = runCatching {
                            MessageRole.valueOf(mDoc.getString("role") ?: "USER")
                        }.getOrDefault(MessageRole.USER),
                        content = mDoc.getString("content") ?: "",
                        brainUsed = BrainType.entries.firstOrNull {
                            it.id == mDoc.getString("brainUsed")
                        } ?: BrainType.GEMINI,
                        modelUsed = mDoc.getString("modelUsed") ?: "",
                        detectedLanguage = mDoc.getString("detectedLanguage") ?: "English",
                        timestampMillis = mDoc.getLong("timestampMillis") ?: 0L,
                        feedback = runCatching {
                            FeedbackVote.valueOf(mDoc.getString("feedback") ?: "NONE")
                        }.getOrDefault(FeedbackVote.NONE),
                        isBookmarked = mDoc.getBoolean("isBookmarked") ?: false
                    )
                }

                ChatSession(
                    id = chatId,
                    ownerUid = ownerUid,
                    title = doc.getString("title") ?: "New Chat",
                    brainType = BrainType.entries.firstOrNull {
                        it.id == doc.getString("brainType")
                    } ?: BrainType.GEMINI,
                    modelName = doc.getString("modelName") ?: "",
                    projectId = doc.getString("projectId"),
                    updatedAtMillis = doc.getLong("updatedAtMillis") ?: 0L,
                    messages = messages
                )
            }
        }
    }

    suspend fun saveProject(project: ProjectFolder): Result<Unit> {
        val db = firestore ?: return Result.success(Unit)
        val uid = auth?.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val check = InputSanitizer.validateResourceOwnership(uid, project.ownerUid.ifBlank { uid }, project.id)
        if (!check.isAllowed) return Result.failure(SecurityException(check.reason))

        return runCatching {
            db.collection("users").document(uid)
                .collection("projects").document(project.id)
                .set(
                    mapOf(
                        "id" to project.id,
                        "ownerUid" to uid,
                        "name" to project.name,
                        "description" to project.description,
                        "preferredBrain" to project.preferredBrain.id,
                        "createdAtMillis" to project.createdAtMillis
                    )
                ).await()
        }
    }

    suspend fun saveLibraryItem(item: LibraryItem): Result<Unit> {
        val db = firestore ?: return Result.success(Unit)
        val uid = auth?.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val check = InputSanitizer.validateResourceOwnership(uid, item.ownerUid.ifBlank { uid }, item.id)
        if (!check.isAllowed) return Result.failure(SecurityException(check.reason))

        return runCatching {
            db.collection("users").document(uid)
                .collection("library").document(item.id)
                .set(
                    mapOf(
                        "id" to item.id,
                        "ownerUid" to uid,
                        "title" to item.title,
                        "content" to item.content,
                        "languageTag" to item.languageTag,
                        "savedAtMillis" to item.savedAtMillis
                    )
                ).await()
        }
    }
}
