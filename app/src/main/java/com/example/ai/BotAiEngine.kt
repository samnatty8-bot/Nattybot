package com.example.ai

import android.util.Log
import com.example.model.Bot
import com.example.model.BotCategory
import com.example.model.BotRule
import com.example.model.ReplyMode
import com.example.model.RuleMatchType
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

data class GeneratedBotBlueprint(
    val name: String,
    val description: String,
    val category: BotCategory,
    val replyMode: ReplyMode,
    val aiSystemPrompt: String,
    val knowledgeBase: String,
    val fallbackReply: String,
    val rules: List<BotRule>
)

class BotAiEngine {

    private val replyModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
    }

    private val blueprintSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "name" to Schema.string(description = "Short catchy name for the messaging bot (max 45 chars)"),
                "description" to Schema.string(description = "1 sentence summary of what the bot handles"),
                "category" to Schema.enumeration(
                    values = BotCategory.entries.map { it.name },
                    description = "Best matching category"
                ),
                "replyMode" to Schema.enumeration(
                    values = ReplyMode.entries.map { it.name },
                    description = "Recommended reply mode"
                ),
                "aiSystemPrompt" to Schema.string(description = "Persona and tone instructions for AI replies"),
                "knowledgeBase" to Schema.string(description = "Key facts, hours, pricing, or FAQ points for the bot"),
                "fallbackReply" to Schema.string(description = "Polite default reply using {sender} placeholder"),
                "rules" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "trigger" to Schema.string(description = "Keyword or phrase to match"),
                            "matchType" to Schema.enumeration(
                                values = listOf("CONTAINS", "EXACT", "STARTS_WITH", "WELCOME"),
                                description = "Match strategy"
                            ),
                            "reply" to Schema.string(description = "Reply message, optionally using {sender} or {app}")
                        )
                    ),
                    description = "4 to 6 high-value auto-reply rules"
                )
            )
        )
    }

    private val architectModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = blueprintSchema
            }
        )
    }

    suspend fun generateSmartReply(
        bot: Bot,
        appName: String,
        senderName: String,
        incomingMessage: String
    ): String {
        val prompt = buildString {
            appendLine("You are replying as a messaging bot named \"${bot.name}\" inside $appName.")
            if (bot.aiSystemPrompt.isNotBlank()) {
                appendLine("Persona & Instructions: ${bot.aiSystemPrompt}")
            }
            if (bot.knowledgeBase.isNotBlank()) {
                appendLine("Knowledge Base / Facts:")
                appendLine(bot.knowledgeBase)
            }
            appendLine("Rules: Write a natural, helpful chat message directly to $senderName. Keep it concise (1-3 sentences), friendly, and ready to send without markdown or quotes.")
            appendLine("Incoming message from $senderName: \"$incomingMessage\"")
        }

        return try {
            val response = withTimeout(45_000L) {
                replyModel.generateContent(prompt)
            }
            val text = response.text?.trim().orEmpty()
            if (text.isBlank()) {
                throw IllegalStateException("Gemini returned an empty reply.")
            }
            text
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI smart reply timed out", e)
            throw IllegalStateException("AI reply timed out after 45 seconds.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI smart reply failed", e)
            throw IllegalStateException(e.localizedMessage ?: "AI reply generation failed.", e)
        }
    }

    suspend fun generateBotBlueprint(
        userGoal: String,
        targetAppsSummary: String
    ): GeneratedBotBlueprint {
        val prompt = """
            Design a practical, ready-to-use auto-reply bot configuration for $targetAppsSummary.
            User goal: "$userGoal"
            Create a crisp bot name, clear persona instructions, useful knowledge base facts, a polite fallback reply (can use {sender} and {app}), and 4 to 6 realistic trigger rules.
        """.trimIndent()

        return try {
            val response = withTimeout(60_000L) {
                architectModel.generateContent(prompt)
            }
            val jsonString = response.text
                ?: throw IllegalStateException("AI Architect returned an empty response.")
            val json = JSONObject(jsonString)

            val rulesJson = json.optJSONArray("rules")
            val parsedRules = buildList {
                if (rulesJson != null) {
                    for (i in 0 until rulesJson.length()) {
                        val r = rulesJson.getJSONObject(i)
                        val trigger = r.optString("trigger").trim()
                        val reply = r.optString("reply").trim()
                        if (trigger.isNotBlank() && reply.isNotBlank()) {
                            add(
                                BotRule(
                                    id = UUID.randomUUID().toString(),
                                    trigger = trigger,
                                    matchType = RuleMatchType.safeValueOf(r.optString("matchType")).name,
                                    reply = reply,
                                    enabled = true
                                )
                            )
                        }
                    }
                }
            }

            GeneratedBotBlueprint(
                name = json.optString("name", "Smart Assistant Bot").take(60),
                description = json.optString("description", userGoal).take(240),
                category = BotCategory.safeValueOf(json.optString("category")),
                replyMode = ReplyMode.safeValueOf(json.optString("replyMode")),
                aiSystemPrompt = json.optString("aiSystemPrompt").take(1200),
                knowledgeBase = json.optString("knowledgeBase").take(2000),
                fallbackReply = json.optString("fallbackReply").take(500),
                rules = parsedRules
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Architect timed out", e)
            throw IllegalStateException("AI Architect timed out after 60 seconds. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Architect failed", e)
            throw IllegalStateException(e.localizedMessage ?: "Failed to generate bot blueprint.", e)
        }
    }

    private companion object {
        const val TAG = "BotAiEngine"
    }
}
