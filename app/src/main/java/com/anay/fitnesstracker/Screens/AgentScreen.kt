package com.anay.fitnesstracker.Screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anay.fitnesstracker.data.agent.AevroAiAgentService
import com.anay.fitnesstracker.data.agent.FitnessAgentExecutor
import com.anay.fitnesstracker.data.viewmodel.FitnessViewModel
import com.anay.fitnesstracker.ui.theme.OneplusSlate
import com.anay.fitnesstracker.ui.theme.PrimaryGreen
import com.anay.fitnesstracker.ui.theme.TextMuted
import com.anay.fitnesstracker.ui.theme.TextWhite
import com.anay.fitnesstracker.ui.theme.appBackgroundGradient
import com.anay.fitnesstracker.ui.theme.glassEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private val AccentBlue = Color(0xFF0673CB)
private val PanelShape = RoundedCornerShape(24.dp)
private val InputShape = RoundedCornerShape(20.dp)

private data class MealMacroCardData(
    val mealTitle: String,
    val calories: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val isLogged: Boolean = false
)

private data class AgentUiMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val actionBadge: String? = null,
    val mealCard: MealMacroCardData? = null
)

private val AgentMessagesSaver =
    listSaver<SnapshotStateList<AgentUiMessage>, String>(
        save = { messages ->
            messages.flatMap { message ->
                listOf(
                    message.id,
                    message.text,
                    message.isUser.toString(),
                    message.actionBadge.orEmpty(),
                    message.mealCard?.mealTitle.orEmpty(),
                    message.mealCard?.calories?.toString() ?: "",
                    message.mealCard?.proteinGrams?.toString() ?: "",
                    message.mealCard?.carbsGrams?.toString() ?: "",
                    message.mealCard?.fatGrams?.toString() ?: "",
                    (message.mealCard?.isLogged == true).toString()
                )
            }
        },
        restore = { values ->
            values.chunked(10)
                .map { fields ->
                    val title = fields.getOrElse(4) { "" }
                    val cals = fields.getOrElse(5) { "" }.toIntOrNull()
                    val card = if (title.isNotBlank() && cals != null) {
                        MealMacroCardData(
                            mealTitle = title,
                            calories = cals,
                            proteinGrams = fields.getOrElse(6) { "0.0" }.toDoubleOrNull() ?: 0.0,
                            carbsGrams = fields.getOrElse(7) { "0.0" }.toDoubleOrNull() ?: 0.0,
                            fatGrams = fields.getOrElse(8) { "0.0" }.toDoubleOrNull() ?: 0.0,
                            isLogged = fields.getOrElse(9) { "false" }.toBoolean()
                        )
                    } else null

                    AgentUiMessage(
                        id = fields.getOrElse(0) { UUID.randomUUID().toString() },
                        text = fields.getOrElse(1) { "" },
                        isUser = fields.getOrElse(2) { "false" }.toBoolean(),
                        actionBadge = fields.getOrElse(3) { "" }.takeIf { it.isNotBlank() },
                        mealCard = card
                    )
                }
                .toMutableStateList()
        }
    )

@Composable
fun AgentScreen(
    fitnessViewModel: FitnessViewModel,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {}
) {
    val context = LocalContext.current
    val hazeState = rememberHazeState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val agentService = remember(context, fitnessViewModel) {
        val executor = FitnessAgentExecutor(
            context = context,
            viewModel = fitnessViewModel
        )
        AevroAiAgentService(executor = executor)
    }

    var inputText by rememberSaveable {
        mutableStateOf("")
    }

    var isLoading by remember {
        mutableStateOf(false)
    }

    var panelVisible by remember {
        mutableStateOf(false)
    }

    var isClosing by remember {
        mutableStateOf(false)
    }

    val messages = rememberSaveable(
        saver = AgentMessagesSaver
    ) {
        mutableStateListOf(
            AgentUiMessage(
                text = "Hey! Ask me to estimate meal macros, " +
                        "calculate your maintenance/deficit calories, " +
                        "check this week's stats, or update your " +
                        "daily goals & water reminders.",
                isUser = false
            )
        )
    }

    val quickPrompts = remember {
        listOf(
            "What is my maintenance cals?",
            "Lose 2 kg in 15 days",
            "My avg workout time & cals this week",
            "200g paneer + 150g rice macros",
            "Set daily calories goal to 2400",
            "Turn off water reminder"
        )
    }

    LaunchedEffect(Unit) {
        panelVisible = true
    }

    fun triggerDismiss() {
        if (isClosing) return
        isClosing = true
        panelVisible = false
        scope.launch {
            delay(220)
            onDismiss()
        }
    }

    val backdropProgress by animateFloatAsState(
        targetValue = if (panelVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 280,
            easing = FastOutSlowInEasing
        ),
        label = "Agent backdrop"
    )

    LaunchedEffect(messages.size, isLoading) {
        val lastItem = messages.lastIndex + if (isLoading) 1 else 0
        if (lastItem >= 0) {
            listState.animateScrollToItem(lastItem)
        }
    }

    fun submitPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || isLoading) return

        val userMsg = AgentUiMessage(
            text = clean,
            isUser = true
        )
        messages.add(userMsg)
        inputText = ""
        isLoading = true

        scope.launch {
            try {
                val reply = agentService.sendMessage(clean)
                val sanitizedText = sanitizeAgentText(reply.text)
                val extractedCard = extractMealMacroCard(
                    prompt = clean,
                    replyText = sanitizedText
                )

                messages.add(
                    AgentUiMessage(
                        text = sanitizedText,
                        isUser = false,
                        actionBadge = reply.appliedActionBadge,
                        mealCard = extractedCard
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                messages.add(
                    AgentUiMessage(
                        text = "I couldn't complete that request. Please try again.",
                        isUser = false
                    )
                )
            } finally {
                isLoading = false
            }
        }
    }

    fun logEstimatedMeal(messageId: String, card: MealMacroCardData) {
        if (card.isLogged) return
        tryLogMealToViewModel(fitnessViewModel, card)
        val idx = messages.indexOfFirst { it.id == messageId }
        if (idx >= 0) {
            messages[idx] = messages[idx].copy(
                mealCard = card.copy(isLogged = true),
                actionBadge = "Logged ${card.calories} kcal (${card.mealTitle})"
            )
        }
    }

    Box(
        modifier = modifier.fillMaxSize()
    ) {
        // Blurred background matching Aevro's visual style
        Box(
            modifier = Modifier
                .matchParentSize()
                .hazeSource(state = hazeState)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .appBackgroundGradient()
            )

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(radius = (24f * backdropProgress).dp)
            )

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.36f * backdropProgress))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        triggerDismiss()
                    }
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            val panelMaxHeight = minOf(
                580.dp,
                (maxHeight - 104.dp).coerceAtLeast(0.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 104.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedVisibility(
                    visible = panelVisible,
                    enter = scaleIn(
                        initialScale = 0.88f,
                        transformOrigin = TransformOrigin(0.85f, 1f),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeIn(tween(180)),
                    exit = scaleOut(
                        targetScale = 0.88f,
                        transformOrigin = TransformOrigin(0.85f, 1f),
                        animationSpec = tween(
                            durationMillis = 190,
                            easing = FastOutSlowInEasing
                        )
                    ) + fadeOut(tween(170))
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .widthIn(max = 480.dp)
                            .fillMaxWidth()
                            .heightIn(max = panelMaxHeight)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.85f, 1f)
                            }
                            .clip(PanelShape)
                            .glassEffect(
                                hazeState = hazeState,
                                blurRadius = 24.dp,
                                shadowEnabled = true
                            )
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.18f),
                                        Color.White.copy(alpha = 0.07f)
                                    )
                                )
                            )
                            .border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.65f),
                                        Color.White.copy(alpha = 0.18f)
                                    )
                                ),
                                shape = PanelShape
                            )
                            .animateContentSize(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessLow
                                )
                            )
                            .padding(16.dp)
                    ) {
                        // Header
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = TextWhite,
                                modifier = Modifier.size(20.dp)
                            )

                            Text(
                                text = "Ask AevroAI",
                                color = TextWhite,
                                fontFamily = OneplusSlate,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        // Dynamic height chat list
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(weight = 1f, fill = false)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 10.dp)
                        ) {
                            items(
                                items = messages,
                                key = { it.id }
                            ) { message ->
                                AgentMessageCard(
                                    message = message,
                                    onLogMeal = { card ->
                                        logEstimatedMeal(message.id, card)
                                    }
                                )
                            }

                            if (isLoading) {
                                item(key = "loading") {
                                    Row(
                                        modifier = Modifier.padding(
                                            start = 4.dp,
                                            top = 4.dp,
                                            bottom = 4.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = TextWhite,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )

                                        Text(
                                            text = "Thinking...",
                                            color = TextWhite.copy(alpha = 0.75f),
                                            fontFamily = OneplusSlate,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        // Quick prompts
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickPrompts.forEach { prompt ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.Black.copy(alpha = 0.28f))
                                        .border(
                                            width = 1.dp,
                                            color = Color.White.copy(alpha = 0.18f),
                                            shape = RoundedCornerShape(50)
                                        )
                                        .clickable(enabled = !isLoading) {
                                            submitPrompt(prompt)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = prompt,
                                        color = TextWhite.copy(
                                            alpha = if (isLoading) 0.45f else 0.9f
                                        ),
                                        fontFamily = OneplusSlate,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        AgentInput(
                            value = inputText,
                            onValueChange = { inputText = it },
                            isLoading = isLoading,
                            onSend = { submitPrompt(inputText) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentMessageCard(
    message: AgentUiMessage,
    onLogMeal: (MealMacroCardData) -> Unit
) {
    val bubbleShape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomEnd = if (message.isUser) 4.dp else 16.dp,
        bottomStart = if (message.isUser) 16.dp else 4.dp
    )

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .align(
                    if (message.isUser) Alignment.TopEnd else Alignment.TopStart
                )
                .widthIn(max = maxWidth * 0.94f)
                .clip(bubbleShape)
                .background(
                    if (message.isUser) {
                        AccentBlue.copy(alpha = 0.20f)
                    } else {
                        Color.Black.copy(alpha = 0.22f)
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (message.isUser) {
                        AccentBlue.copy(alpha = 0.45f)
                    } else {
                        Color.White.copy(alpha = 0.12f)
                    },
                    shape = bubbleShape
                )
                .animateContentSize()
                .padding(horizontal = 13.dp, vertical = 11.dp)
        ) {
            Text(
                text = message.text,
                color = TextWhite,
                fontFamily = OneplusSlate,
                fontSize = 14.sp,
                lineHeight = 21.sp
            )

            message.mealCard?.let { card ->
                Spacer(Modifier.height(10.dp))
                MealMacroSummaryCard(
                    card = card,
                    onLogClick = { onLogMeal(card) }
                )
            }

            message.actionBadge
                ?.takeIf { it.isNotBlank() }
                ?.let { badge ->
                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PrimaryGreen.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(14.dp)
                        )

                        Text(
                            text = badge,
                            color = PrimaryGreen,
                            fontFamily = OneplusSlate,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(weight = 1f, fill = false)
                        )
                    }
                }
        }
    }
}

@Composable
private fun MealMacroSummaryCard(
    card: MealMacroCardData,
    onLogClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(Color.Black.copy(alpha = 0.34f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), cardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = card.mealTitle,
                color = TextWhite,
                fontFamily = OneplusSlate,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "${card.calories} kcal",
                color = PrimaryGreen,
                fontFamily = OneplusSlate,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MacroPillChip(
                label = "Protein",
                value = "${String.format(Locale.US, "%.1f", card.proteinGrams)}g",
                modifier = Modifier.weight(1f)
            )
            MacroPillChip(
                label = "Carbs",
                value = "${String.format(Locale.US, "%.1f", card.carbsGrams)}g",
                modifier = Modifier.weight(1f)
            )
            MacroPillChip(
                label = "Fat",
                value = "${String.format(Locale.US, "%.1f", card.fatGrams)}g",
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (card.isLogged) PrimaryGreen.copy(alpha = 0.18f)
                    else AccentBlue
                )
                .clickable(enabled = !card.isLogged, onClick = onLogClick)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (card.isLogged) Icons.Default.CheckCircle else Icons.Default.Add,
                    contentDescription = null,
                    tint = if (card.isLogged) PrimaryGreen else TextWhite,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (card.isLogged) "Logged to Meals" else "Log Meal",
                    color = if (card.isLogged) PrimaryGreen else TextWhite,
                    fontFamily = OneplusSlate,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun MacroPillChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = TextMuted,
            fontFamily = OneplusSlate,
            fontSize = 10.sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = TextWhite,
            fontFamily = OneplusSlate,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AgentInput(
    value: String,
    onValueChange: (String) -> Unit,
    isLoading: Boolean,
    onSend: () -> Unit
) {
    val canSend = value.isNotBlank() && !isLoading

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(InputShape)
            .background(Color.Black.copy(alpha = 0.36f))
            .border(
                width = 1.dp,
                color = AccentBlue.copy(alpha = 0.85f),
                shape = InputShape
            )
            .animateContentSize()
            .padding(start = 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp, top = 9.dp, bottom = 9.dp),
            minLines = 1,
            maxLines = 5,
            cursorBrush = SolidColor(AccentBlue),
            textStyle = TextStyle(
                color = TextWhite,
                fontFamily = OneplusSlate,
                fontSize = 14.sp,
                lineHeight = 21.sp
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
                onSend = {
                    if (canSend) onSend()
                }
            ),
            decorationBox = { innerTextField ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = "Ask AevroAI...",
                            color = TextMuted,
                            fontFamily = OneplusSlate,
                            fontSize = 14.sp,
                            lineHeight = 21.sp
                        )
                    }
                    innerTextField()
                }
            }
        )

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(AccentBlue.copy(alpha = if (canSend) 1f else 0.35f))
                .clickable(
                    enabled = canSend,
                    role = Role.Button,
                    onClick = onSend
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send message",
                tint = TextWhite.copy(alpha = if (canSend) 1f else 0.55f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// =========================================================================
// TEXT SANITIZATION, MACRO EXTRACTION & MEAL LOGGING HELPERS
// =========================================================================

private fun sanitizeAgentText(raw: String): String {
    return raw
        .replace(Regex("\\*{2,}"), "")
        .replace("*", "")
        .replace(Regex("[ \\t]{2,}"), " ")
        .trim()
}

private fun extractMealMacroCard(prompt: String, replyText: String): MealMacroCardData? {
    val lowerReply = replyText.lowercase(Locale.US)
    val looksLikeFoodResponse = lowerReply.contains("kcal") ||
            lowerReply.contains("calories") ||
            lowerReply.contains("protein") ||
            lowerReply.contains("carbs")

    if (!looksLikeFoodResponse) return null

    val kcalMatch = Regex("(\\d{2,4})\\s*kcal", RegexOption.IGNORE_CASE).find(replyText)
        ?: Regex("calories[^\\d]{0,12}(\\d{2,4})", RegexOption.IGNORE_CASE).find(replyText)
    val calories = kcalMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null

    val protein = Regex("protein[^\\d]{0,12}(\\d+(?:\\.\\d+)?)\\s*g?", RegexOption.IGNORE_CASE)
        .find(replyText)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
    val carbs = Regex("carbs?[^\\d]{0,12}(\\d+(?:\\.\\d+)?)\\s*g?", RegexOption.IGNORE_CASE)
        .find(replyText)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
    val fat = Regex("fats?[^\\d]{0,12}(\\d+(?:\\.\\d+)?)\\s*g?", RegexOption.IGNORE_CASE)
        .find(replyText)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0

    val cleanedTitle = prompt
        .replace(Regex("\\b(macros?|calories?|cals?|estimate|log)\\b", RegexOption.IGNORE_CASE), "")
        .trim()
        .ifBlank { "Estimated Meal" }
        .replaceFirstChar { it.uppercase(Locale.US) }

    return MealMacroCardData(
        mealTitle = cleanedTitle,
        calories = calories,
        proteinGrams = protein,
        carbsGrams = carbs,
        fatGrams = fat,
        isLogged = false
    )
}

private fun tryLogMealToViewModel(viewModel: FitnessViewModel, card: MealMacroCardData) {
    try {
        val logMethod = viewModel.javaClass.methods.firstOrNull { method ->
            method.name in listOf("logMeal", "addMeal", "logMealEntry", "addMealEntry")
        }
        if (logMethod != null) {
            val params = logMethod.parameterTypes
            when (params.size) {
                4 -> {
                    logMethod.invoke(
                        viewModel,
                        card.mealTitle,
                        card.calories,
                        card.proteinGrams,
                        card.carbsGrams
                    )
                    return
                }
                5 -> {
                    logMethod.invoke(
                        viewModel,
                        card.mealTitle,
                        card.calories,
                        card.proteinGrams,
                        card.carbsGrams,
                        card.fatGrams
                    )
                    return
                }
            }
        }
    } catch (_: Exception) {
    }
}