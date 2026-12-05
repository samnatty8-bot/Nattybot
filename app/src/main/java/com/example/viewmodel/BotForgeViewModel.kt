package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.BotAiEngine
import com.example.ai.GeneratedBotBlueprint
import com.example.data.BotEngineCache
import com.example.data.BotRepository
import com.example.engine.BotRuleEvaluator
import com.example.model.Bot
import com.example.model.BotLog
import com.example.model.BotTemplate
import com.example.model.MatchSource
import com.example.model.SupportedAppsRegistry
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiArchitectState {
    data object Idle : AiArchitectState
    data object Loading : AiArchitectState
    data class Success(val blueprint: GeneratedBotBlueprint) : AiArchitectState
    data class Error(val message: String) : AiArchitectState
}

data class SimulatorChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val fromBot: Boolean,
    val senderLabel: String,
    val text: String,
    val matchLabel: String? = null,
    val latencyMs: Long? = null
)

class BotForgeViewModel(
    private val repository: BotRepository,
    private val aiEngine: BotAiEngine,
    private val engineCache: BotEngineCache,
    private val currentUserId: String
) : ViewModel() {

    private val evaluator = BotRuleEvaluator(aiEngine)

    val masterEngineEnabled: StateFlow<Boolean> = engineCache.masterEngineEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = true
        )

    val botsState: StateFlow<UiState<List<Bot>>> = repository.observeBots(currentUserId)
        .onEach { bots ->
            engineCache.saveCachedBots(bots)
        }
        .map<List<Bot>, UiState<List<Bot>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing bots", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load bots"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val logsState: StateFlow<UiState<List<BotLog>>> = repository.observeLogs(currentUserId)
        .map<List<BotLog>, UiState<List<BotLog>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing logs", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load activity logs"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _aiArchitectState = MutableStateFlow<AiArchitectState>(AiArchitectState.Idle)
    val aiArchitectState: StateFlow<AiArchitectState> = _aiArchitectState.asStateFlow()

    private val _simulatorMessages = MutableStateFlow<List<SimulatorChatMessage>>(emptyList())
    val simulatorMessages: StateFlow<List<SimulatorChatMessage>> = _simulatorMessages.asStateFlow()

    private val _isSimulating = MutableStateFlow(false)
    val isSimulating: StateFlow<Boolean> = _isSimulating.asStateFlow()

    private val _simulatorError = MutableStateFlow<String?>(null)
    val simulatorError: StateFlow<String?> = _simulatorError.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        syncPendingLiveLogs()
    }

    fun syncPendingLiveLogs() {
        viewModelScope.launch {
            try {
                val pending = engineCache.drainPendingLiveLogs()
                for (log in pending) {
                    repository.logBotReply(currentUserId, log)
                    if (log.botId.isNotBlank()) {
                        repository.incrementReplyCount(currentUserId, log.botId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to sync pending live logs", e)
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun setMasterEngineEnabled(enabled: Boolean) {
        viewModelScope.launch {
            engineCache.setMasterEngineEnabled(enabled)
            _snackbarMessage.value = if (enabled) {
                "Bot Engine armed across selected apps"
            } else {
                "Bot Engine paused"
            }
        }
    }

    fun saveBot(bot: Bot, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (bot.id.isBlank()) {
                repository.createBot(currentUserId, bot).map { Unit }
            } else {
                repository.updateBot(currentUserId, bot)
            }
            _isSaving.value = false
            result.onSuccess {
                _snackbarMessage.value = if (bot.id.isBlank()) {
                    "Created \"${bot.name}\""
                } else {
                    "Saved \"${bot.name}\""
                }
                onSaved()
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to save bot"
            }
        }
    }

    fun toggleBotActive(bot: Bot, active: Boolean) {
        viewModelScope.launch {
            repository.toggleBotActive(currentUserId, bot.id, active)
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to update bot status"
                }
        }
    }

    fun duplicateBot(bot: Bot) {
        viewModelScope.launch {
            val copy = bot.copy(
                id = "",
                name = "${bot.name.take(50)} (Copy)",
                replyCount = 0L,
                createdAt = null,
                updatedAt = null
            )
            repository.createBot(currentUserId, copy)
                .onSuccess {
                    _snackbarMessage.value = "Duplicated \"${bot.name}\""
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to duplicate bot"
                }
        }
    }

    fun deleteBot(bot: Bot) {
        viewModelScope.launch {
            repository.deleteBot(currentUserId, bot.id)
                .onSuccess {
                    _snackbarMessage.value = "Deleted \"${bot.name}\""
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to delete bot"
                }
        }
    }

    fun installTemplate(template: BotTemplate, onInstalled: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createBot(currentUserId, template.bot)
            _isSaving.value = false
            result.onSuccess { newId ->
                _snackbarMessage.value = "Installed \"${template.bot.name}\" for free"
                onInstalled(newId)
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to install template"
            }
        }
    }

    fun deleteLog(logId: String) {
        viewModelScope.launch {
            repository.deleteLog(currentUserId, logId)
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to delete log"
                }
        }
    }

    fun generateBotWithAi(userGoal: String, targetPackages: List<String>) {
        if (userGoal.isBlank()) {
            _aiArchitectState.value = AiArchitectState.Error("Describe what your bot should do first.")
            return
        }
        viewModelScope.launch {
            _aiArchitectState.value = AiArchitectState.Loading
            try {
                val summary = SupportedAppsRegistry.formatTargetsSummary(targetPackages)
                val blueprint = aiEngine.generateBotBlueprint(userGoal.trim(), summary)
                _aiArchitectState.value = AiArchitectState.Success(blueprint)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiArchitectState.value = AiArchitectState.Error(
                    e.localizedMessage ?: "Failed to generate bot configuration."
                )
            }
        }
    }

    fun resetAiArchitect() {
        _aiArchitectState.value = AiArchitectState.Idle
    }

    fun clearSimulatorChat() {
        _simulatorMessages.value = emptyList()
        _simulatorError.value = null
    }

    fun sendSimulatedMessage(
        bot: Bot,
        appPackage: String,
        senderName: String,
        incomingMessage: String,
        isGroupChat: Boolean
    ) {
        val cleaned = incomingMessage.trim()
        if (cleaned.isEmpty()) return

        val appInfo = SupportedAppsRegistry.resolveApp(appPackage)
        val sender = senderName.trim().ifBlank { "Alex" }

        _simulatorError.value = null
        _simulatorMessages.value = _simulatorMessages.value + SimulatorChatMessage(
            fromBot = false,
            senderLabel = sender,
            text = cleaned
        )

        if (isGroupChat && bot.ignoreGroups) {
            _simulatorMessages.value = _simulatorMessages.value + SimulatorChatMessage(
                fromBot = true,
                senderLabel = bot.name,
                text = "(Skipped: bot is configured to ignore group chats)",
                matchLabel = "Ignored Group"
            )
            return
        }

        viewModelScope.launch {
            _isSimulating.value = true
            val startTime = System.currentTimeMillis()
            try {
                val evaluation = evaluator.evaluate(
                    bot = bot,
                    appName = appInfo.displayName,
                    senderName = sender,
                    incomingMessage = cleaned
                )
                val elapsed = System.currentTimeMillis() - startTime
                if (evaluation != null) {
                    _simulatorMessages.value = _simulatorMessages.value + SimulatorChatMessage(
                        fromBot = true,
                        senderLabel = bot.name,
                        text = evaluation.replyText,
                        matchLabel = evaluation.matchedRuleLabel,
                        latencyMs = elapsed
                    )
                    repository.logBotReply(
                        currentUserId,
                        BotLog(
                            botId = bot.id.ifBlank { "sim" },
                            botName = bot.name,
                            appPackage = appPackage,
                            appName = appInfo.displayName,
                            senderName = sender,
                            incomingMessage = cleaned,
                            replyMessage = evaluation.replyText,
                            matchSource = MatchSource.SIMULATOR.name,
                            simulated = true
                        )
                    )
                } else {
                    _simulatorMessages.value = _simulatorMessages.value + SimulatorChatMessage(
                        fromBot = true,
                        senderLabel = bot.name,
                        text = "(No rule matched and fallback reply is empty)",
                        matchLabel = "No Match",
                        latencyMs = elapsed
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Simulator evaluation failed", e)
                _simulatorError.value = e.localizedMessage ?: "Failed to simulate reply."
            } finally {
                _isSimulating.value = false
            }
        }
    }

    private companion object {
        const val TAG = "BotForgeVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
