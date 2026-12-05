package com.example.model

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.DiscordBrand
import com.example.ui.theme.InstagramBrand
import com.example.ui.theme.MessengerBrand
import com.example.ui.theme.SignalBrand
import com.example.ui.theme.SlackBrand
import com.example.ui.theme.SmsBrand
import com.example.ui.theme.TelegramBrand
import com.example.ui.theme.WhatsAppBrand
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.UUID

enum class BotCategory(val label: String) {
    SUPPORT("Support"),
    AWAY("Away"),
    SALES("Sales"),
    PERSONAL_AI("Personal AI"),
    COMMUNITY("Community"),
    CUSTOM("Custom");

    companion object {
        fun safeValueOf(raw: String): BotCategory =
            entries.firstOrNull { it.name == raw } ?: CUSTOM
    }
}

enum class ReplyMode(val label: String, val subtitle: String) {
    RULES_ONLY("Rules Only", "Instant deterministic keyword & regex matching"),
    RULES_WITH_AI("Rules + AI Brain", "Matches rules first; Gemini AI handles everything else"),
    AI_ONLY("AI Smart Brain", "Gemini AI crafts personalized replies from your persona");

    companion object {
        fun safeValueOf(raw: String): ReplyMode =
            entries.firstOrNull { it.name == raw } ?: RULES_WITH_AI
    }
}

enum class RuleMatchType(val label: String, val hint: String) {
    CONTAINS("Contains", "Matches if message contains phrase"),
    EXACT("Exact Match", "Matches whole message (case-insensitive)"),
    STARTS_WITH("Starts With", "Matches if message begins with phrase"),
    REGEX("Regex", "Matches advanced regular expression pattern"),
    WELCOME("Greeting", "Matches hi, hello, hey, or first message");

    companion object {
        fun safeValueOf(raw: String): RuleMatchType =
            entries.firstOrNull { it.name == raw } ?: CONTAINS
    }
}

enum class MatchSource(val label: String) {
    RULE("Rule"),
    AI_GEMINI("Gemini AI"),
    FALLBACK("Fallback"),
    SIMULATOR("Simulator");

    companion object {
        fun safeValueOf(raw: String): MatchSource =
            entries.firstOrNull { it.name == raw } ?: RULE
    }
}

data class SupportedApp(
    val packageName: String,
    val displayName: String,
    val shortCode: String,
    val brandColor: Color
)

object SupportedAppsRegistry {
    const val ALL_APPS_WILDCARD = "*"

    val allAppsEntry = SupportedApp(
        packageName = ALL_APPS_WILDCARD,
        displayName = "All Messaging Apps",
        shortCode = "ALL",
        brandColor = CyanAccent
    )

    val supportedApps: List<SupportedApp> = listOf(
        SupportedApp("com.whatsapp", "WhatsApp", "WA", WhatsAppBrand),
        SupportedApp("com.whatsapp.w4b", "WhatsApp Business", "WB", WhatsAppBrand),
        SupportedApp("org.telegram.messenger", "Telegram", "TG", TelegramBrand),
        SupportedApp("com.instagram.android", "Instagram", "IG", InstagramBrand),
        SupportedApp("com.facebook.orca", "Messenger", "FB", MessengerBrand),
        SupportedApp("com.discord", "Discord", "DC", DiscordBrand),
        SupportedApp("org.thoughtcrime.securesms", "Signal", "SG", SignalBrand),
        SupportedApp("com.Slack", "Slack", "SL", SlackBrand),
        SupportedApp("com.google.android.apps.messaging", "Messages (SMS)", "SMS", SmsBrand),
        SupportedApp("com.viber.voip", "Viber", "VB", Color(0xFF7360F2)),
        SupportedApp("jp.naver.line.android", "LINE", "LN", Color(0xFF06C755)),
        SupportedApp("com.snapchat.android", "Snapchat", "SC", Color(0xFFEAB308)),
        SupportedApp("com.twitter.android", "X (Twitter)", "X", Color(0xFF64748B)),
        SupportedApp("com.linkedin.android", "LinkedIn", "IN", Color(0xFF0A66C2))
    )

    fun resolveApp(packageName: String): SupportedApp {
        if (packageName == ALL_APPS_WILDCARD) return allAppsEntry
        return supportedApps.firstOrNull { it.packageName == packageName }
            ?: SupportedApp(
                packageName = packageName,
                displayName = packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() },
                shortCode = packageName.substringAfterLast('.').take(3).uppercase(),
                brandColor = CyanAccent
            )
    }

    fun formatTargetsSummary(packages: List<String>): String {
        if (packages.contains(ALL_APPS_WILDCARD)) return "All Apps"
        if (packages.isEmpty()) return "No apps"
        val names = packages.map { resolveApp(it).displayName }
        return if (names.size <= 2) names.joinToString(" • ")
        else "${names.take(2).joinToString(" • ")} +${names.size - 2}"
    }
}

@Keep
@IgnoreExtraProperties
data class BotRule(
    val id: String = UUID.randomUUID().toString(),
    val trigger: String = "",
    val matchType: String = RuleMatchType.CONTAINS.name,
    val reply: String = "",
    val enabled: Boolean = true
) {
    fun toMap(): Map<String, Any> = mapOf(
        "id" to id.ifBlank { UUID.randomUUID().toString() },
        "trigger" to trigger,
        "matchType" to matchType,
        "reply" to reply,
        "enabled" to enabled
    )
}

@Keep
@IgnoreExtraProperties
data class Bot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = BotCategory.SUPPORT.name,
    val replyMode: String = ReplyMode.RULES_WITH_AI.name,
    val targetPackages: List<String> = listOf("com.whatsapp"),
    val aiSystemPrompt: String = "",
    val knowledgeBase: String = "",
    val fallbackReply: String = "",
    val active: Boolean = true,
    val ignoreGroups: Boolean = true,
    val cooldownSeconds: Long = 30L,
    val replyDelaySeconds: Long = 1L,
    val rules: List<BotRule> = emptyList(),
    val replyCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun botCategory(): BotCategory = BotCategory.safeValueOf(category)
    fun mode(): ReplyMode = ReplyMode.safeValueOf(replyMode)
}

@Keep
@IgnoreExtraProperties
data class BotLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val botId: String = "",
    val botName: String = "",
    val appPackage: String = "",
    val appName: String = "",
    val senderName: String = "",
    val incomingMessage: String = "",
    val replyMessage: String = "",
    val matchSource: String = MatchSource.RULE.name,
    val simulated: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class BotTemplate(
    val id: String,
    val title: String,
    val tagline: String,
    val badge: String,
    val bot: Bot
)

object FreeBotTemplates {
    val templates: List<BotTemplate> = listOf(
        BotTemplate(
            id = "tpl_wa_support",
            title = "WhatsApp Business Desk",
            tagline = "Instant answers for pricing, hours, location, and order status with AI fallback.",
            badge = "WhatsApp + Business",
            bot = Bot(
                name = "Business Support Desk",
                description = "Handles customer FAQs on WhatsApp & WhatsApp Business with smart AI fallback.",
                category = BotCategory.SUPPORT.name,
                replyMode = ReplyMode.RULES_WITH_AI.name,
                targetPackages = listOf("com.whatsapp", "com.whatsapp.w4b"),
                aiSystemPrompt = "You are a polite, helpful customer support assistant. Keep answers under 3 sentences and ask a clear follow-up question if needed.",
                knowledgeBase = "Support Hours: Mon-Sat 9:00 AM - 6:00 PM.\nStandard Delivery: 2-3 business days.\nAll inquiries are answered in order.",
                fallbackReply = "Hi {sender}! Thanks for reaching out. Our team has received your message and will follow up shortly.",
                active = true,
                ignoreGroups = true,
                cooldownSeconds = 30L,
                replyDelaySeconds = 1L,
                rules = listOf(
                    BotRule(
                        id = "r_hello",
                        trigger = "hello",
                        matchType = RuleMatchType.WELCOME.name,
                        reply = "Hi {sender}! Welcome to our {app} desk. Reply with 'hours', 'price', or 'status' for instant info!",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_hours",
                        trigger = "hours",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "We are open Monday to Saturday, 9:00 AM - 6:00 PM.",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_price",
                        trigger = "price",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "Hi {sender}, share the item name you are interested in and I will send full pricing right away!",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_order",
                        trigger = "order",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "Please share your Order # and we will check the live status for you.",
                        enabled = true
                    )
                )
            )
        ),
        BotTemplate(
            id = "tpl_universal_away",
            title = "Universal Away & Focus Bot",
            tagline = "Works across WhatsApp, Telegram, Instagram, SMS, and every other app when busy.",
            badge = "All Apps",
            bot = Bot(
                name = "Away & Focus Auto-Reply",
                description = "Auto-replies across all messaging apps while driving, sleeping, or in deep work.",
                category = BotCategory.AWAY.name,
                replyMode = ReplyMode.RULES_ONLY.name,
                targetPackages = listOf(SupportedAppsRegistry.ALL_APPS_WILDCARD),
                aiSystemPrompt = "",
                knowledgeBase = "",
                fallbackReply = "Hey {sender}, I am currently away from my phone ({time}). If it is urgent, reply with 'URGENT' and I will check as soon as possible!",
                active = true,
                ignoreGroups = true,
                cooldownSeconds = 600L,
                replyDelaySeconds = 2L,
                rules = listOf(
                    BotRule(
                        id = "r_urgent",
                        trigger = "urgent",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "Got it {sender} — marked as priority. Please call me directly if this needs immediate attention.",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_call",
                        trigger = "call",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "I can't pick up right now, {sender}, but I will call you back later today!",
                        enabled = true
                    )
                )
            )
        ),
        BotTemplate(
            id = "tpl_ai_concierge",
            title = "AI Smart Personal Concierge",
            tagline = "Gemini-powered conversational assistant tailored to your schedule and preferences.",
            badge = "AI Brain",
            bot = Bot(
                name = "AI Concierge",
                description = "Conversational AI assistant that drafts warm, natural replies on WhatsApp, Telegram & Messenger.",
                category = BotCategory.PERSONAL_AI.name,
                replyMode = ReplyMode.AI_ONLY.name,
                targetPackages = listOf("com.whatsapp", "org.telegram.messenger", "com.facebook.orca"),
                aiSystemPrompt = "You are a warm, witty personal messaging assistant. Respond naturally in 1-2 short sentences like a real text message. Never sound robotic.",
                knowledgeBase = "Available for meetings Tue-Thu afternoons. Prefers quick text summaries over long voice notes.",
                fallbackReply = "Hey {sender}! Got your message on {app}, I'll reply properly soon.",
                active = true,
                ignoreGroups = true,
                cooldownSeconds = 45L,
                replyDelaySeconds = 2L,
                rules = emptyList()
            )
        ),
        BotTemplate(
            id = "tpl_creator_dm",
            title = "Creator & Collab DM Bot",
            tagline = "Auto-qualify sponsorship DMs, media kit requests, and fan questions on IG & Telegram.",
            badge = "Instagram + Telegram",
            bot = Bot(
                name = "Creator DM Assistant",
                description = "Handles brand collabs, rates, and community FAQs on Instagram & Telegram.",
                category = BotCategory.COMMUNITY.name,
                replyMode = ReplyMode.RULES_WITH_AI.name,
                targetPackages = listOf("com.instagram.android", "org.telegram.messenger", "com.discord"),
                aiSystemPrompt = "You manage DMs for a digital creator. Be energetic, professional, and concise. Direct business inquiries to share campaign budget and timeline.",
                knowledgeBase = "Content niches: Tech, Productivity, Lifestyle. Turnaround: 5-7 days for sponsored reels.",
                fallbackReply = "Thanks for messaging {sender}! Drop details about your collab or question and I'll get back to you.",
                active = true,
                ignoreGroups = true,
                cooldownSeconds = 120L,
                replyDelaySeconds = 1L,
                rules = listOf(
                    BotRule(
                        id = "r_collab",
                        trigger = "collab",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "Hey {sender}! Thanks for reaching out about a collaboration. Please share your brand name, deliverables, and timeline!",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_rates",
                        trigger = "rate",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "Rates depend on deliverables (Reel / Story / Integration). Let me know what you have in mind and we'll send our media kit!",
                        enabled = true
                    )
                )
            )
        ),
        BotTemplate(
            id = "tpl_ecommerce",
            title = "Storefront & Catalog Bot",
            tagline = "Convert WhatsApp & Messenger shoppers with instant catalog, shipping, and promo replies.",
            badge = "Sales + Catalog",
            bot = Bot(
                name = "Storefront Sales Bot",
                description = "Turns incoming product questions into instant sales replies across WhatsApp & Messenger.",
                category = BotCategory.SALES.name,
                replyMode = ReplyMode.RULES_WITH_AI.name,
                targetPackages = listOf("com.whatsapp", "com.whatsapp.w4b", "com.facebook.orca"),
                aiSystemPrompt = "You are a helpful storefront sales concierge. Highlight product benefits clearly, keep replies upbeat and concise, and invite the customer to confirm their order.",
                knowledgeBase = "Free shipping on orders over $50. 14-day easy returns. Payment via card, bank transfer, or cash on delivery.",
                fallbackReply = "Hi {sender}! Thanks for shopping with us. Ask about 'shipping', 'returns', or 'promo' anytime.",
                active = true,
                ignoreGroups = true,
                cooldownSeconds = 20L,
                replyDelaySeconds = 1L,
                rules = listOf(
                    BotRule(
                        id = "r_ship",
                        trigger = "shipping",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "We ship nationwide in 2-3 days, and orders over $50 qualify for free delivery!",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_promo",
                        trigger = "discount",
                        matchType = RuleMatchType.CONTAINS.name,
                        reply = "Good news {sender}! Mention WELCOME10 when placing your order for 10% off your first purchase.",
                        enabled = true
                    )
                )
            )
        ),
        BotTemplate(
            id = "tpl_discord_mod",
            title = "Community & Team Helper",
            tagline = "Instant answers for Discord, Slack, and Signal rules, links, and onboarding.",
            badge = "Discord + Slack",
            bot = Bot(
                name = "Community Helper Bot",
                description = "Answers recurring member questions on Discord, Slack, and Signal.",
                category = BotCategory.COMMUNITY.name,
                replyMode = ReplyMode.RULES_WITH_AI.name,
                targetPackages = listOf("com.discord", "com.Slack", "org.thoughtcrime.securesms"),
                aiSystemPrompt = "You are a friendly community moderator. Answer questions clearly, concisely, and warmly.",
                knowledgeBase = "Community rules: Be respectful, no spam, use #help for support questions.",
                fallbackReply = "Hey {sender}, thanks for the ping! Check #announcements or wait for a moderator to follow up.",
                active = true,
                ignoreGroups = false,
                cooldownSeconds = 30L,
                replyDelaySeconds = 1L,
                rules = listOf(
                    BotRule(
                        id = "r_rules",
                        trigger = "!rules",
                        matchType = RuleMatchType.STARTS_WITH.name,
                        reply = "Community Guidelines: 1) Be kind, 2) Keep topics in the right channels, 3) Zero spam.",
                        enabled = true
                    ),
                    BotRule(
                        id = "r_help",
                        trigger = "!help",
                        matchType = RuleMatchType.STARTS_WITH.name,
                        reply = "Hi {sender}! Type your question directly here and our AI helper or a mod will assist you.",
                        enabled = true
                    )
                )
            )
        )
    )
}
