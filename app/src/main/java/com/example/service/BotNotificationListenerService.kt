package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.ai.BotAiEngine
import com.example.data.BotEngineCache
import com.example.engine.BotRuleEvaluator
import com.example.model.BotLog
import com.example.model.SupportedAppsRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BotNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var engineCache: BotEngineCache
    private val evaluator = BotRuleEvaluator(BotAiEngine())

    override fun onCreate() {
        super.onCreate()
        engineCache = BotEngineCache(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return

        if (pkg == applicationContext.packageName) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val replyAction = findReplyAction(notification) ?: return
        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val messageText = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString()?.trim().orEmpty()

        if (sender.isBlank() || messageText.isBlank()) return
        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)

        serviceScope.launch {
            try {
                if (!engineCache.isMasterEngineEnabled()) return@launch
                val activeBots = engineCache.loadCachedActiveBots()
                val matchingBot = activeBots.firstOrNull { bot ->
                    evaluator.targetsPackage(bot, pkg) && (!bot.ignoreGroups || !isGroup)
                } ?: return@launch

                val senderKey = "$pkg::$sender"
                if (engineCache.shouldSkipDueToCooldown(matchingBot.id, senderKey, matchingBot.cooldownSeconds)) {
                    return@launch
                }

                val appInfo = SupportedAppsRegistry.resolveApp(pkg)
                val evaluation = evaluator.evaluate(
                    bot = matchingBot,
                    appName = appInfo.displayName,
                    senderName = sender,
                    incomingMessage = messageText
                ) ?: return@launch

                if (matchingBot.replyDelaySeconds > 0L) {
                    delay(matchingBot.replyDelaySeconds * 1000L)
                }

                sendRemoteInputReply(replyAction, evaluation.replyText)
                engineCache.markReplied(matchingBot.id, senderKey)
                engineCache.enqueuePendingLiveLog(
                    BotLog(
                        botId = matchingBot.id,
                        botName = matchingBot.name,
                        appPackage = pkg,
                        appName = appInfo.displayName,
                        senderName = sender,
                        incomingMessage = messageText,
                        replyMessage = evaluation.replyText,
                        matchSource = evaluation.matchSource.name,
                        simulated = false
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error handling notification for $pkg", e)
            }
        }
    }

    private fun findReplyAction(notification: Notification): Pair<Notification.Action, RemoteInput>? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val remoteInputs = action.remoteInputs ?: continue
            for (input in remoteInputs) {
                if (input.allowFreeFormInput) {
                    return action to input
                }
            }
        }
        return null
    }

    private fun sendRemoteInputReply(
        actionPair: Pair<Notification.Action, RemoteInput>,
        replyText: String
    ) {
        val (action, remoteInput) = actionPair
        val intent = Intent()
        val bundle = Bundle().apply {
            putCharSequence(remoteInput.resultKey, replyText)
        }
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, bundle)
        action.actionIntent.send(applicationContext, 0, intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "BotNotificationService"

        fun isNotificationAccessEnabled(context: Context): Boolean {
            return NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        fun openNotificationAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
