package com.example.engine

import com.example.ai.BotAiEngine
import com.example.model.Bot
import com.example.model.BotRule
import com.example.model.MatchSource
import com.example.model.ReplyMode
import com.example.model.RuleMatchType
import com.example.model.SupportedAppsRegistry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BotEvaluationResult(
    val replyText: String,
    val matchSource: MatchSource,
    val matchedRuleLabel: String? = null
)

class BotRuleEvaluator(private val aiEngine: BotAiEngine) {

    fun targetsPackage(bot: Bot, packageName: String): Boolean {
        if (!bot.active) return false
        return bot.targetPackages.contains(SupportedAppsRegistry.ALL_APPS_WILDCARD) ||
            bot.targetPackages.contains(packageName)
    }

    suspend fun evaluate(
        bot: Bot,
        appName: String,
        senderName: String,
        incomingMessage: String
    ): BotEvaluationResult? {
        val cleanedMsg = incomingMessage.trim()
        if (cleanedMsg.isEmpty()) return null

        val mode = bot.mode()

        if (mode == ReplyMode.AI_ONLY) {
            val aiText = aiEngine.generateSmartReply(bot, appName, senderName, cleanedMsg)
            return BotEvaluationResult(
                replyText = applyPlaceholders(aiText, senderName, appName, cleanedMsg),
                matchSource = MatchSource.AI_GEMINI,
                matchedRuleLabel = "Gemini AI Brain"
            )
        }

        val matchedRule = findMatchingRule(bot.rules, cleanedMsg)
        if (matchedRule != null) {
            val formatted = applyPlaceholders(matchedRule.reply, senderName, appName, cleanedMsg)
            return BotEvaluationResult(
                replyText = formatted,
                matchSource = MatchSource.RULE,
                matchedRuleLabel = "${RuleMatchType.safeValueOf(matchedRule.matchType).label}: \"${matchedRule.trigger}\""
            )
        }

        if (mode == ReplyMode.RULES_WITH_AI) {
            val aiText = aiEngine.generateSmartReply(bot, appName, senderName, cleanedMsg)
            return BotEvaluationResult(
                replyText = applyPlaceholders(aiText, senderName, appName, cleanedMsg),
                matchSource = MatchSource.AI_GEMINI,
                matchedRuleLabel = "AI Fallback"
            )
        }

        if (bot.fallbackReply.isNotBlank()) {
            return BotEvaluationResult(
                replyText = applyPlaceholders(bot.fallbackReply, senderName, appName, cleanedMsg),
                matchSource = MatchSource.FALLBACK,
                matchedRuleLabel = "Default Fallback"
            )
        }

        return null
    }

    fun findMatchingRule(rules: List<BotRule>, message: String): BotRule? {
        val normalized = message.trim()
        val lower = normalized.lowercase(Locale.getDefault())

        for (rule in rules) {
            if (!rule.enabled) continue
            val trigger = rule.trigger.trim()
            val triggerLower = trigger.lowercase(Locale.getDefault())
            val type = RuleMatchType.safeValueOf(rule.matchType)

            val matched = when (type) {
                RuleMatchType.EXACT -> trigger.isNotEmpty() && lower == triggerLower
                RuleMatchType.CONTAINS -> trigger.isNotEmpty() && lower.contains(triggerLower)
                RuleMatchType.STARTS_WITH -> trigger.isNotEmpty() && lower.startsWith(triggerLower)
                RuleMatchType.REGEX -> {
                    if (trigger.isEmpty()) false
                    else try {
                        Regex(trigger, RegexOption.IGNORE_CASE).containsMatchIn(normalized)
                    } catch (_: Exception) {
                        false
                    }
                }
                RuleMatchType.WELCOME -> {
                    val greetings = listOf("hi", "hello", "hey", "hola", "good morning", "good afternoon", "good evening")
                    (triggerLower.isNotEmpty() && lower.contains(triggerLower)) ||
                        greetings.any { g -> lower == g || lower.startsWith("$g ") || lower.startsWith("$g!") }
                }
            }

            if (matched) return rule
        }
        return null
    }

    fun applyPlaceholders(
        template: String,
        senderName: String,
        appName: String,
        incomingMessage: String
    ): String {
        val timeString = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        return template
            .replace("{sender}", senderName.ifBlank { "there" })
            .replace("{app}", appName)
            .replace("{time}", timeString)
            .replace("{message}", incomingMessage)
    }
}
