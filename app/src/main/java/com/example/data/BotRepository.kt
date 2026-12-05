package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Bot
import com.example.model.BotCategory
import com.example.model.BotLog
import com.example.model.MatchSource
import com.example.model.ReplyMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BotRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireSignedInUser(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        return uid
    }

    fun observeBots(userId: String): Flow<List<Bot>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/bots"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("bots")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Bot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeLogs(userId: String): Flow<List<BotLog>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/botLogs"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("botLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BotLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    private fun validateBotInputs(bot: Bot) {
        require(bot.name.trim().length in 1..60) { "Bot name must be 1 to 60 characters." }
        require(bot.description.length <= 240) { "Description must be 240 characters or fewer." }
        require(bot.targetPackages.isNotEmpty() && bot.targetPackages.size <= 25) {
            "Select between 1 and 25 target apps."
        }
        require(bot.aiSystemPrompt.length <= 1200) { "AI persona prompt must be 1200 characters or fewer." }
        require(bot.knowledgeBase.length <= 2000) { "Knowledge base must be 2000 characters or fewer." }
        require(bot.fallbackReply.length <= 500) { "Fallback reply must be 500 characters or fewer." }
        require(bot.cooldownSeconds in 0L..86400L) { "Cooldown must be between 0 and 86400 seconds." }
        require(bot.replyDelaySeconds in 0L..60L) { "Reply delay must be between 0 and 60 seconds." }
        require(bot.rules.size <= 30) { "A bot can have up to 30 rules." }
    }

    suspend fun createBot(userId: String, bot: Bot): Result<String> {
        var docPath = "users/$userId/bots"
        return try {
            val uid = requireSignedInUser(userId)
            validateBotInputs(bot)
            val docRef = db.collection("users").document(uid).collection("bots").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to bot.name.trim().take(60),
                "description" to bot.description.trim().take(240),
                "category" to BotCategory.safeValueOf(bot.category).name,
                "replyMode" to ReplyMode.safeValueOf(bot.replyMode).name,
                "targetPackages" to bot.targetPackages.distinct().take(25),
                "aiSystemPrompt" to bot.aiSystemPrompt.trim().take(1200),
                "knowledgeBase" to bot.knowledgeBase.trim().take(2000),
                "fallbackReply" to bot.fallbackReply.trim().take(500),
                "active" to bot.active,
                "ignoreGroups" to bot.ignoreGroups,
                "cooldownSeconds" to bot.cooldownSeconds.coerceIn(0L, 86400L),
                "replyDelaySeconds" to bot.replyDelaySeconds.coerceIn(0L, 60L),
                "rules" to bot.rules.take(30).map { it.toMap() },
                "replyCount" to bot.replyCount.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBot(userId: String, bot: Bot): Result<Unit> {
        var docPath = "users/$userId/bots/${bot.id}"
        return try {
            val uid = requireSignedInUser(userId)
            require(bot.id.isNotBlank()) { "Bot ID must not be blank for update." }
            validateBotInputs(bot)
            val docRef = db.collection("users").document(uid).collection("bots").document(bot.id)
            docPath = docRef.path
            val updates = mapOf(
                "name" to bot.name.trim().take(60),
                "description" to bot.description.trim().take(240),
                "category" to BotCategory.safeValueOf(bot.category).name,
                "replyMode" to ReplyMode.safeValueOf(bot.replyMode).name,
                "targetPackages" to bot.targetPackages.distinct().take(25),
                "aiSystemPrompt" to bot.aiSystemPrompt.trim().take(1200),
                "knowledgeBase" to bot.knowledgeBase.trim().take(2000),
                "fallbackReply" to bot.fallbackReply.trim().take(500),
                "active" to bot.active,
                "ignoreGroups" to bot.ignoreGroups,
                "cooldownSeconds" to bot.cooldownSeconds.coerceIn(0L, 86400L),
                "replyDelaySeconds" to bot.replyDelaySeconds.coerceIn(0L, 60L),
                "rules" to bot.rules.take(30).map { it.toMap() },
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleBotActive(userId: String, botId: String, active: Boolean): Result<Unit> {
        var docPath = "users/$userId/bots/$botId"
        return try {
            val uid = requireSignedInUser(userId)
            require(botId.isNotBlank()) { "Bot ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("bots").document(botId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementReplyCount(userId: String, botId: String): Result<Unit> {
        var docPath = "users/$userId/bots/$botId"
        return try {
            val uid = requireSignedInUser(userId)
            require(botId.isNotBlank()) { "Bot ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("bots").document(botId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "replyCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBot(userId: String, botId: String): Result<Unit> {
        var docPath = "users/$userId/bots/$botId"
        return try {
            val uid = requireSignedInUser(userId)
            require(botId.isNotBlank()) { "Bot ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("bots").document(botId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun logBotReply(userId: String, log: BotLog): Result<Unit> {
        var docPath = "users/$userId/botLogs"
        return try {
            val uid = requireSignedInUser(userId)
            val docRef = db.collection("users").document(uid).collection("botLogs").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "botId" to log.botId.ifBlank { "unknown" }.take(128),
                "botName" to log.botName.ifBlank { "Bot" }.take(60),
                "appPackage" to log.appPackage.ifBlank { "unknown" }.take(128),
                "appName" to log.appName.ifBlank { "App" }.take(60),
                "senderName" to log.senderName.ifBlank { "Contact" }.take(80),
                "incomingMessage" to log.incomingMessage.ifBlank { "(empty)" }.take(1000),
                "replyMessage" to log.replyMessage.ifBlank { "(replied)" }.take(1000),
                "matchSource" to MatchSource.safeValueOf(log.matchSource).name,
                "simulated" to log.simulated,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteLog(userId: String, logId: String): Result<Unit> {
        var docPath = "users/$userId/botLogs/$logId"
        return try {
            val uid = requireSignedInUser(userId)
            require(logId.isNotBlank()) { "Log ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("botLogs").document(logId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
