package com.example

import com.example.ai.BotAiEngine
import com.example.engine.BotRuleEvaluator
import com.example.model.Bot
import com.example.model.BotRule
import com.example.model.MatchSource
import com.example.model.ReplyMode
import com.example.model.RuleMatchType
import com.example.model.SupportedAppsRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotRuleEvaluatorTest {

    private val evaluator = BotRuleEvaluator(BotAiEngine())

    @Test
    fun `targetsPackage matches specific apps and universal wildcard`() {
        val waBot = Bot(active = true, targetPackages = listOf("com.whatsapp"))
        assertTrue(evaluator.targetsPackage(waBot, "com.whatsapp"))
        assertFalse(evaluator.targetsPackage(waBot, "org.telegram.messenger"))

        val universalBot = Bot(
            active = true,
            targetPackages = listOf(SupportedAppsRegistry.ALL_APPS_WILDCARD)
        )
        assertTrue(evaluator.targetsPackage(universalBot, "com.whatsapp"))
        assertTrue(evaluator.targetsPackage(universalBot, "com.instagram.android"))

        val inactiveBot = universalBot.copy(active = false)
        assertFalse(evaluator.targetsPackage(inactiveBot, "com.whatsapp"))
    }

    @Test
    fun `evaluate matches exact, contains, starts_with, regex, welcome and fallback`() = runTest {
        val bot = Bot(
            name = "Test Bot",
            replyMode = ReplyMode.RULES_ONLY.name,
            fallbackReply = "Default reply for {sender} on {app}",
            rules = listOf(
                BotRule(
                    trigger = "ping",
                    matchType = RuleMatchType.EXACT.name,
                    reply = "pong",
                    enabled = true
                ),
                BotRule(
                    trigger = "price",
                    matchType = RuleMatchType.CONTAINS.name,
                    reply = "Hi {sender}, pricing starts free!",
                    enabled = true
                ),
                BotRule(
                    trigger = "!order",
                    matchType = RuleMatchType.STARTS_WITH.name,
                    reply = "Checking order for {sender}",
                    enabled = true
                ),
                BotRule(
                    trigger = "^#[0-9]{4}$",
                    matchType = RuleMatchType.REGEX.name,
                    reply = "Ticket received: {message}",
                    enabled = true
                ),
                BotRule(
                    trigger = "welcome",
                    matchType = RuleMatchType.WELCOME.name,
                    reply = "Welcome to {app}, {sender}!",
                    enabled = true
                )
            )
        )

        val exact = evaluator.evaluate(bot, "WhatsApp", "Maya", "PING")
        assertNotNull(exact)
        assertEquals("pong", exact?.replyText)
        assertEquals(MatchSource.RULE, exact?.matchSource)

        val contains = evaluator.evaluate(bot, "WhatsApp", "Maya", "what is your price?")
        assertEquals("Hi Maya, pricing starts free!", contains?.replyText)

        val starts = evaluator.evaluate(bot, "Telegram", "Leo", "!order 123")
        assertEquals("Checking order for Leo", starts?.replyText)

        val regex = evaluator.evaluate(bot, "Discord", "Sam", "#4821")
        assertEquals("Ticket received: #4821", regex?.replyText)

        val welcome = evaluator.evaluate(bot, "Instagram", "Ava", "Hello!")
        assertEquals("Welcome to Instagram, Ava!", welcome?.replyText)

        val fallback = evaluator.evaluate(bot, "WhatsApp", "Ava", "unmatched text")
        assertEquals("Default reply for Ava on WhatsApp", fallback?.replyText)
        assertEquals(MatchSource.FALLBACK, fallback?.matchSource)

        val empty = evaluator.evaluate(bot, "WhatsApp", "Ava", "   ")
        assertNull(empty)
    }
}
