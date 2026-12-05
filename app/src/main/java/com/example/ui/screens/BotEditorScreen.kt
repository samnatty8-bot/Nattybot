package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.Bot
import com.example.model.BotCategory
import com.example.model.BotRule
import com.example.model.ReplyMode
import com.example.model.RuleMatchType
import com.example.model.SupportedAppsRegistry
import com.example.viewmodel.AiArchitectState
import java.util.UUID
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BotEditorScreen(
    existingBot: Bot?,
    isSaving: Boolean,
    aiArchitectState: AiArchitectState,
    onGenerateWithAi: (String, List<String>) -> Unit,
    onResetAiArchitect: () -> Unit,
    onSaveBot: (Bot) -> Unit,
    onNavigateBack: () -> Unit
) {
    var name by remember(existingBot?.id) { mutableStateOf(existingBot?.name.orEmpty()) }
    var description by remember(existingBot?.id) { mutableStateOf(existingBot?.description.orEmpty()) }
    var category by remember(existingBot?.id) {
        mutableStateOf(existingBot?.botCategory() ?: BotCategory.SUPPORT)
    }
    var replyMode by remember(existingBot?.id) {
        mutableStateOf(existingBot?.mode() ?: ReplyMode.RULES_WITH_AI)
    }
    var targetPackages by remember(existingBot?.id) {
        mutableStateOf(existingBot?.targetPackages ?: listOf("com.whatsapp"))
    }
    var aiSystemPrompt by remember(existingBot?.id) {
        mutableStateOf(existingBot?.aiSystemPrompt.orEmpty())
    }
    var knowledgeBase by remember(existingBot?.id) {
        mutableStateOf(existingBot?.knowledgeBase.orEmpty())
    }
    var fallbackReply by remember(existingBot?.id) {
        mutableStateOf(
            existingBot?.fallbackReply
                ?: "Hi {sender}! Thanks for reaching out on {app}. I'll follow up shortly."
        )
    }
    var active by remember(existingBot?.id) { mutableStateOf(existingBot?.active ?: true) }
    var ignoreGroups by remember(existingBot?.id) {
        mutableStateOf(existingBot?.ignoreGroups ?: true)
    }
    var cooldownSeconds by remember(existingBot?.id) {
        mutableStateOf(existingBot?.cooldownSeconds ?: 30L)
    }
    var replyDelayFloat by remember(existingBot?.id) {
        mutableFloatStateOf((existingBot?.replyDelaySeconds ?: 1L).toFloat())
    }
    var rules by remember(existingBot?.id) {
        mutableStateOf(existingBot?.rules ?: emptyList())
    }

    var aiGoalInput by remember { mutableStateOf("") }
    var showCustomPkgDialog by remember { mutableStateOf(false) }
    var customPkgInput by remember { mutableStateOf("") }
    var editingRuleIndex by remember { mutableStateOf<Int?>(null) }
    var showRuleDialog by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(aiArchitectState) {
        if (aiArchitectState is AiArchitectState.Success) {
            val bp = aiArchitectState.blueprint
            name = bp.name
            description = bp.description
            category = bp.category
            replyMode = bp.replyMode
            aiSystemPrompt = bp.aiSystemPrompt
            knowledgeBase = bp.knowledgeBase
            fallbackReply = bp.fallbackReply
            if (bp.rules.isNotEmpty()) {
                rules = bp.rules
            }
            onResetAiArchitect()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (existingBot == null) "New Messaging Bot" else "Edit Bot",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            if (name.trim().isEmpty()) {
                                validationError = "Please enter a bot name."
                                return@Button
                            }
                            if (targetPackages.isEmpty()) {
                                validationError = "Select at least one target app or Universal (*)."
                                return@Button
                            }
                            validationError = null
                            val botToSave = (existingBot ?: Bot()).copy(
                                name = name.trim().take(60),
                                description = description.trim().take(240),
                                category = category.name,
                                replyMode = replyMode.name,
                                targetPackages = targetPackages.distinct().take(25),
                                aiSystemPrompt = aiSystemPrompt.trim().take(1200),
                                knowledgeBase = knowledgeBase.trim().take(2000),
                                fallbackReply = fallbackReply.trim().take(500),
                                active = active,
                                ignoreGroups = ignoreGroups,
                                cooldownSeconds = cooldownSeconds,
                                replyDelaySeconds = replyDelayFloat.roundToLong().coerceIn(0L, 60L),
                                rules = rules.take(30)
                            )
                            onSaveBot(botToSave)
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .testTag("save_bot_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (validationError != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                    }
                }
            }

            // AI Bot Architect Banner
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "AI Bot Architect (Free)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Describe what you want your bot to do and Gemini will auto-generate the persona, FAQ knowledge base, and trigger rules.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = aiGoalInput,
                            onValueChange = { aiGoalInput = it },
                            placeholder = {
                                Text("e.g., Salon booking bot for WhatsApp & Instagram with prices and hours")
                            },
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_architect_prompt_input")
                        )
                        if (aiArchitectState is AiArchitectState.Error) {
                            Text(
                                text = aiArchitectState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Button(
                            onClick = { onGenerateWithAi(aiGoalInput, targetPackages) },
                            enabled = aiArchitectState !is AiArchitectState.Loading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_architect_generate_button")
                        ) {
                            if (aiArchitectState is AiArchitectState.Loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Designing Bot Flow...")
                            } else {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Generate Bot & Rules with AI")
                            }
                        }
                    }
                }
            }

            // Basic Info
            item {
                SectionCard(title = "Identity & Category") {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 60) name = it },
                        label = { Text("Bot Name") },
                        placeholder = { Text("e.g., WhatsApp Business Assistant") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bot_name_input")
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= 240) description = it },
                        label = { Text("Description (optional)") },
                        placeholder = { Text("What does this bot handle?") },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BotCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }
            }

            // Target Apps
            item {
                SectionCard(title = "Target Messaging Apps") {
                    val isUniversal = targetPackages.contains(SupportedAppsRegistry.ALL_APPS_WILDCARD)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isUniversal) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                targetPackages = if (isUniversal) {
                                    listOf("com.whatsapp")
                                } else {
                                    listOf(SupportedAppsRegistry.ALL_APPS_WILDCARD)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "All Messaging Apps (*)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Reply across WhatsApp, Telegram, Instagram, Messenger, SMS & all apps",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = isUniversal,
                                onCheckedChange = { checked ->
                                    targetPackages = if (checked) {
                                        listOf(SupportedAppsRegistry.ALL_APPS_WILDCARD)
                                    } else {
                                        listOf("com.whatsapp")
                                    }
                                }
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SupportedAppsRegistry.supportedApps.forEach { app ->
                            val selected = targetPackages.contains(app.packageName)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val base = targetPackages.filterNot {
                                        it == SupportedAppsRegistry.ALL_APPS_WILDCARD
                                    }
                                    targetPackages = if (selected) {
                                        (base - app.packageName).ifEmpty { listOf(app.packageName) }
                                    } else {
                                        (base + app.packageName).take(25)
                                    }
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(app.displayName) }
                            )
                        }

                        // Custom packages added by user
                        targetPackages
                            .filter { pkg ->
                                pkg != SupportedAppsRegistry.ALL_APPS_WILDCARD &&
                                    SupportedAppsRegistry.supportedApps.none { it.packageName == pkg }
                            }
                            .forEach { customPkg ->
                                FilterChip(
                                    selected = true,
                                    onClick = {
                                        targetPackages = targetPackages - customPkg
                                    },
                                    label = { Text(customPkg) }
                                )
                            }
                    }

                    OutlinedButton(
                        onClick = { showCustomPkgDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Any Other App Package ID")
                    }
                }
            }

            // Reply Mode & AI Brain
            item {
                SectionCard(title = "Intelligence & Reply Mode") {
                    ReplyMode.entries.forEach { mode ->
                        val selected = replyMode == mode
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { replyMode = mode }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = mode.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = replyMode != ReplyMode.RULES_ONLY) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = aiSystemPrompt,
                                onValueChange = { if (it.length <= 1200) aiSystemPrompt = it },
                                label = { Text("AI Persona & Instructions") },
                                placeholder = {
                                    Text("e.g., Friendly store assistant. Reply in 1-2 short sentences.")
                                },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = knowledgeBase,
                                onValueChange = { if (it.length <= 2000) knowledgeBase = it },
                                label = { Text("Knowledge Base / FAQ Context") },
                                placeholder = {
                                    Text("Paste prices, hours, links, or policies the AI should know.")
                                },
                                minLines = 3,
                                maxLines = 6,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Trigger Rules
            if (replyMode != ReplyMode.AI_ONLY) {
                item {
                    SectionCard(title = "Trigger Rules (${rules.size}/30)") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Evaluated from top to bottom. Supports {sender}, {app}, {time}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    editingRuleIndex = null
                                    showRuleDialog = true
                                },
                                enabled = rules.size < 30,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("add_rule_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Rule")
                            }
                        }

                        if (rules.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No trigger rules yet. Tap Add Rule or use AI Bot Architect above.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }

                itemsIndexed(rules, key = { idx, r -> "${r.id}_$idx" }) { index, rule ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        editingRuleIndex = index
                                        showRuleDialog = true
                                    },
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = RuleMatchType.safeValueOf(rule.matchType).label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = "\"${rule.trigger}\"",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "→ ${rule.reply}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { checked ->
                                        rules = rules.toMutableList().apply {
                                            this[index] = rule.copy(enabled = checked)
                                        }
                                    }
                                )
                                IconButton(
                                    onClick = {
                                        editingRuleIndex = index
                                        showRuleDialog = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit rule")
                                }
                                IconButton(
                                    onClick = {
                                        rules = rules.toMutableList().apply { removeAt(index) }
                                    }
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete rule",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Timing & Behavior
            item {
                SectionCard(title = "Timing & Safety Controls") {
                    OutlinedTextField(
                        value = fallbackReply,
                        onValueChange = { if (it.length <= 500) fallbackReply = it },
                        label = { Text("Default Fallback Reply") },
                        placeholder = { Text("Sent if no rule matches (when AI is off)") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ignore Group Chats",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Only auto-reply in direct 1-on-1 messages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = ignoreGroups, onCheckedChange = { ignoreGroups = it })
                    }

                    Column {
                        Text(
                            text = "Natural Typing Delay: ${replyDelayFloat.roundToLong()}s",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Slider(
                            value = replyDelayFloat,
                            onValueChange = { replyDelayFloat = it },
                            valueRange = 0f..15f,
                            steps = 14
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Per-Contact Cooldown",
                            style = MaterialTheme.typography.titleSmall
                        )
                        val cooldownOptions = listOf(
                            0L to "None",
                            15L to "15s",
                            30L to "30s",
                            60L to "1m",
                            300L to "5m",
                            900L to "15m"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            cooldownOptions.forEach { (secs, label) ->
                                FilterChip(
                                    selected = cooldownSeconds == secs,
                                    onClick = { cooldownSeconds = secs },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Activate Bot Immediately", style = MaterialTheme.typography.titleSmall)
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (showCustomPkgDialog) {
        AlertDialog(
            onDismissRequest = { showCustomPkgDialog = false },
            title = { Text("Add Custom App Package") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter any Android app package name (e.g., com.skype.raider or com.tencent.mm).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = customPkgInput,
                        onValueChange = { customPkgInput = it },
                        label = { Text("Package Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pkg = customPkgInput.trim()
                        if (pkg.contains(".") && pkg.length <= 128) {
                            val base = targetPackages.filterNot {
                                it == SupportedAppsRegistry.ALL_APPS_WILDCARD
                            }
                            targetPackages = (base + pkg).distinct().take(25)
                            customPkgInput = ""
                            showCustomPkgDialog = false
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomPkgDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showRuleDialog) {
        val initialRule = editingRuleIndex?.let { rules.getOrNull(it) }
        RuleEditorDialog(
            initialRule = initialRule,
            onDismiss = { showRuleDialog = false },
            onSave = { savedRule ->
                rules = rules.toMutableList().apply {
                    val idx = editingRuleIndex
                    if (idx != null && idx in indices) {
                        this[idx] = savedRule
                    } else {
                        add(savedRule)
                    }
                }
                showRuleDialog = false
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun RuleEditorDialog(
    initialRule: BotRule?,
    onDismiss: () -> Unit,
    onSave: (BotRule) -> Unit
) {
    var matchType by remember {
        mutableStateOf(
            initialRule?.let { RuleMatchType.safeValueOf(it.matchType) } ?: RuleMatchType.CONTAINS
        )
    }
    var trigger by remember { mutableStateOf(initialRule?.trigger.orEmpty()) }
    var reply by remember { mutableStateOf(initialRule?.reply.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialRule == null) "New Trigger Rule" else "Edit Trigger Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RuleMatchType.entries.forEach { type ->
                        FilterChip(
                            selected = matchType == type,
                            onClick = { matchType = type },
                            label = { Text(type.label) }
                        )
                    }
                }
                Text(
                    text = matchType.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("Trigger Keyword / Pattern") },
                    placeholder = { Text("e.g., price, hours, !help") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reply,
                    onValueChange = { reply = it },
                    label = { Text("Bot Reply") },
                    placeholder = { Text("Hi {sender}, our price list is...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("{sender}", "{app}", "{time}").forEach { token ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable {
                                reply = if (reply.isEmpty()) token else "$reply $token"
                            }
                        ) {
                            Text(
                                text = "+ $token",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (reply.isNotBlank() && (matchType == RuleMatchType.WELCOME || trigger.isNotBlank())) {
                        onSave(
                            BotRule(
                                id = initialRule?.id ?: UUID.randomUUID().toString(),
                                trigger = trigger.trim().ifBlank { "hello" },
                                matchType = matchType.name,
                                reply = reply.trim(),
                                enabled = initialRule?.enabled ?: true
                            )
                        )
                    }
                }
            ) {
                Text("Save Rule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
