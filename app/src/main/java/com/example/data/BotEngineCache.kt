package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.Bot
import com.example.model.BotLog
import com.example.model.BotRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

private val Context.botEngineDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "botforge_engine_cache"
)

class BotEngineCache(private val context: Context) {

    private val masterEnabledKey = booleanPreferencesKey("master_engine_enabled")
    private val cachedBotsKey = stringPreferencesKey("cached_active_bots_json")
    private val pendingLiveLogsKey = stringPreferencesKey("pending_live_logs_json")

    private val cooldownMap = ConcurrentHashMap<String, Long>()

    val masterEngineEnabled: Flow<Boolean> = context.botEngineDataStore.data
        .map { prefs -> prefs[masterEnabledKey] ?: true }

    suspend fun setMasterEngineEnabled(enabled: Boolean) {
        context.botEngineDataStore.edit { prefs ->
            prefs[masterEnabledKey] = enabled
        }
    }

    suspend fun isMasterEngineEnabled(): Boolean {
        return context.botEngineDataStore.data.first()[masterEnabledKey] ?: true
    }

    suspend fun saveCachedBots(bots: List<Bot>) {
        val array = JSONArray()
        bots.filter { it.active }.forEach { bot ->
            val obj = JSONObject().apply {
                put("id", bot.id)
                put("userId", bot.userId)
                put("name", bot.name)
                put("description", bot.description)
                put("category", bot.category)
                put("replyMode", bot.replyMode)
                put("targetPackages", JSONArray(bot.targetPackages))
                put("aiSystemPrompt", bot.aiSystemPrompt)
                put("knowledgeBase", bot.knowledgeBase)
                put("fallbackReply", bot.fallbackReply)
                put("active", bot.active)
                put("ignoreGroups", bot.ignoreGroups)
                put("cooldownSeconds", bot.cooldownSeconds)
                put("replyDelaySeconds", bot.replyDelaySeconds)
                put("replyCount", bot.replyCount)
                val rulesArr = JSONArray()
                bot.rules.forEach { rule ->
                    rulesArr.put(JSONObject().apply {
                        put("id", rule.id)
                        put("trigger", rule.trigger)
                        put("matchType", rule.matchType)
                        put("reply", rule.reply)
                        put("enabled", rule.enabled)
                    })
                }
                put("rules", rulesArr)
            }
            array.put(obj)
        }
        context.botEngineDataStore.edit { prefs ->
            prefs[cachedBotsKey] = array.toString()
        }
    }

    suspend fun loadCachedActiveBots(): List<Bot> {
        val raw = context.botEngineDataStore.data.first()[cachedBotsKey].orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val pkgsArr = obj.optJSONArray("targetPackages") ?: JSONArray()
                    val pkgs = buildList {
                        for (j in 0 until pkgsArr.length()) {
                            add(pkgsArr.getString(j))
                        }
                    }
                    val rulesArr = obj.optJSONArray("rules") ?: JSONArray()
                    val rules = buildList {
                        for (j in 0 until rulesArr.length()) {
                            val r = rulesArr.getJSONObject(j)
                            add(
                                BotRule(
                                    id = r.optString("id"),
                                    trigger = r.optString("trigger"),
                                    matchType = r.optString("matchType"),
                                    reply = r.optString("reply"),
                                    enabled = r.optBoolean("enabled", true)
                                )
                            )
                        }
                    }
                    add(
                        Bot(
                            id = obj.optString("id"),
                            userId = obj.optString("userId"),
                            name = obj.optString("name"),
                            description = obj.optString("description"),
                            category = obj.optString("category"),
                            replyMode = obj.optString("replyMode"),
                            targetPackages = pkgs,
                            aiSystemPrompt = obj.optString("aiSystemPrompt"),
                            knowledgeBase = obj.optString("knowledgeBase"),
                            fallbackReply = obj.optString("fallbackReply"),
                            active = obj.optBoolean("active", true),
                            ignoreGroups = obj.optBoolean("ignoreGroups", true),
                            cooldownSeconds = obj.optLong("cooldownSeconds", 30L),
                            replyDelaySeconds = obj.optLong("replyDelaySeconds", 1L),
                            rules = rules,
                            replyCount = obj.optLong("replyCount", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun shouldSkipDueToCooldown(botId: String, senderKey: String, cooldownSeconds: Long): Boolean {
        if (cooldownSeconds <= 0L) return false
        val key = "$botId::$senderKey"
        val now = System.currentTimeMillis()
        val last = cooldownMap[key] ?: 0L
        return (now - last) < (cooldownSeconds * 1000L)
    }

    fun markReplied(botId: String, senderKey: String) {
        cooldownMap["$botId::$senderKey"] = System.currentTimeMillis()
    }

    suspend fun enqueuePendingLiveLog(log: BotLog) {
        context.botEngineDataStore.edit { prefs ->
            val current = prefs[pendingLiveLogsKey].orEmpty()
            val array = if (current.isBlank()) JSONArray() else try {
                JSONArray(current)
            } catch (_: Exception) {
                JSONArray()
            }
            array.put(JSONObject().apply {
                put("botId", log.botId)
                put("botName", log.botName)
                put("appPackage", log.appPackage)
                put("appName", log.appName)
                put("senderName", log.senderName)
                put("incomingMessage", log.incomingMessage)
                put("replyMessage", log.replyMessage)
                put("matchSource", log.matchSource)
            })
            prefs[pendingLiveLogsKey] = array.toString()
        }
    }

    suspend fun drainPendingLiveLogs(): List<BotLog> {
        var result: List<BotLog> = emptyList()
        context.botEngineDataStore.edit { prefs ->
            val raw = prefs[pendingLiveLogsKey].orEmpty()
            if (raw.isNotBlank()) {
                result = try {
                    val array = JSONArray(raw)
                    buildList {
                        for (i in 0 until array.length()) {
                            val obj = array.getJSONObject(i)
                            add(
                                BotLog(
                                    botId = obj.optString("botId"),
                                    botName = obj.optString("botName"),
                                    appPackage = obj.optString("appPackage"),
                                    appName = obj.optString("appName"),
                                    senderName = obj.optString("senderName"),
                                    incomingMessage = obj.optString("incomingMessage"),
                                    replyMessage = obj.optString("replyMessage"),
                                    matchSource = obj.optString("matchSource"),
                                    simulated = false
                                )
                            )
                        }
                    }
                } catch (_: Exception) {
                    emptyList()
                }
                prefs.remove(pendingLiveLogsKey)
            }
        }
        return result
    }
}
