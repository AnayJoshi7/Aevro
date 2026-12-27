package com.anay.fitnesstracker.components

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader as AndroidShader
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anay.fitnesstracker.R
import com.anay.fitnesstracker.Routes
import com.anay.fitnesstracker.data.agent.AevroAiAgentService
import com.anay.fitnesstracker.data.agent.FitnessAgentExecutor
import com.anay.fitnesstracker.data.viewmodel.FitnessViewModel
import com.anay.fitnesstracker.ui.theme.OneplusSlate
import com.anay.fitnesstracker.ui.theme.PrimaryGreen
import com.anay.fitnesstracker.ui.theme.TextMuted
import com.anay.fitnesstracker.ui.theme.TextWhite
import com.anay.fitnesstracker.ui.theme.glassEffect
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

// ---------- Navigation tokens (Figma-aligned capsule proportions) ----------

private object NavigationDefaults {
    val Blue = Color(0xFF0673CB)

    val Height = 64.dp
    val BarRadius = 32.dp
    val ActiveRadius = 26.dp
    val AgentSize = 54.dp

    val BarHorizontalPadding = 6.dp
    val BarVerticalPadding = 5.dp
    val ItemGap = 4.dp
    val AgentGap = 10.dp

    val BlurRadius = 40.dp
    val BorderWidth = 0.85.dp

    const val BarOpacity = 0.14f
    const val ActiveOpacity = 0.24f
    const val AgentOpacity = 1f

    val BarHighlight = Color.White.copy(alpha = 0.42f)
    val ActiveHighlight = Blue.copy(alpha = 0.48f)
    val InnerShade = Color.Black.copy(alpha = 0.26f)

    val AgentBorder = Color.White.copy(alpha = 0.72f)
    val AgentShadow = Color(0xFF0A1426).copy(alpha = 0.28f)
}

// ---------- Figma border gradients ----------

private val BarStroke = FigmaGradientBrush(
    color = Color.White,
    edgeAlpha = 0.08f,
    transform = floatArrayOf(
        0.9640361f, -0.035963885f, 0.035963885f,
        0.9640361f, 0.9640361f, -0.4640361f,
        0f, 0f, 1f
    )
)

private val ActiveStroke = FigmaGradientBrush(
    color = NavigationDefaults.Blue,
    edgeAlpha = 0.12f,
    transform = floatArrayOf(
        -0.7502514f, 0.2545889f, 0.74742264f,
        -0.2545889f, -0.25294638f, 0.7573994f,
        0f, 0f, 1f
    )
)

// ---------- Navigation items ----------

private data class NavItemConfig(
    val route: String,
    @DrawableRes val iconRes: Int,
    val label: String,
    val iconWidth: Dp = 19.dp,
    val iconHeight: Dp = 19.dp
)

private val navItems = listOf(
    NavItemConfig(
        route = Routes.DASHBOARD,
        iconRes = R.drawable.ic_home,
        label = "Home",
        iconWidth = 20.dp
    ),
    NavItemConfig(
        route = Routes.WORKOUTS,
        iconRes = R.drawable.ic_dumbbell,
        label = "Workouts"
    ),
    NavItemConfig(
        route = Routes.PROGRESS,
        iconRes = R.drawable.ic_progress,
        label = "Progress",
        iconHeight = 20.dp
    ),
    NavItemConfig(
        route = Routes.PROFILE,
        iconRes = R.drawable.ic_profile,
        label = "Profile"
    )
)

// ---------- Public navigation ----------

@Composable
fun AppBottomNavigationBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState,
    fontFamily: FontFamily? =
        MaterialTheme.typography.labelMedium.fontFamily,
    agentRoute: String = Routes.AI_AGENT,
    onAgentClick: (() -> Unit)? = null,
    barOpacity: Float = NavigationDefaults.BarOpacity,
    activeOpacity: Float = NavigationDefaults.ActiveOpacity,
    agentOpacity: Float = NavigationDefaults.AgentOpacity,
    blurRadius: Dp = NavigationDefaults.BlurRadius
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(NavigationDefaults.Height),
        horizontalArrangement = Arrangement.spacedBy(
            NavigationDefaults.AgentGap
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .navigationBarGlass(
                    hazeState = hazeState,
                    opacity = barOpacity,
                    blurRadius = blurRadius
                )
                .selectableGroup()
                .padding(
                    horizontal = NavigationDefaults.BarHorizontalPadding,
                    vertical = NavigationDefaults.BarVerticalPadding
                ),
            horizontalArrangement = Arrangement.spacedBy(NavigationDefaults.ItemGap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navItems.forEach { item ->
                val selected = currentRoute == item.route

                BottomNavItem(
                    item = item,
                    selected = selected,
                    hazeState = hazeState,
                    activeOpacity = activeOpacity,
                    blurRadius = blurRadius,
                    fontFamily = fontFamily,
                    onClick = {
                        if (currentRoute != item.route) {
                            onNavigate(item.route)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        AgentNavigationButton(
            opacity = agentOpacity,
            onClick = {
                if (onAgentClick != null) {
                    onAgentClick()
                } else if (currentRoute != agentRoute) {
                    onNavigate(agentRoute)
                }
            },
            modifier = Modifier.size(NavigationDefaults.AgentSize)
        )
    }
}

// ---------- Root-Level Popup Overlay Above Bottom Bar ----------

private data class PopupMealCard(
    val title: String,
    val calories: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val isLogged: Boolean = false
)

private data class PopupChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val actionBadge: String? = null,
    val mealCard: PopupMealCard? = null
)

private val PopupMessagesSaver =
    listSaver<SnapshotStateList<PopupChatMessage>, String>(
        save = { list ->
            list.flatMap { m ->
                listOf(
                    m.id,
                    m.text,
                    m.isUser.toString(),
                    m.actionBadge.orEmpty(),
                    m.mealCard?.title.orEmpty(),
                    m.mealCard?.calories?.toString() ?: "",
                    m.mealCard?.proteinGrams?.toString() ?: "",
                    m.mealCard?.carbsGrams?.toString() ?: "",
                    m.mealCard?.fatGrams?.toString() ?: "",
                    (m.mealCard?.isLogged == true).toString()
                )
            }
        },
        restore = { values ->
            values.chunked(10).map { f ->
                val title = f.getOrElse(4) { "" }
                val cals = f.getOrElse(5) { "" }.toIntOrNull()
                val meal = if (title.isNotBlank() && cals != null) {
                    PopupMealCard(
                        title = title,
                        calories = cals,
                        proteinGrams = f.getOrElse(6) { "0.0" }.toDoubleOrNull() ?: 0.0,
                        carbsGrams = f.getOrElse(7) { "0.0" }.toDoubleOrNull() ?: 0.0,
                        fatGrams = f.getOrElse(8) { "0.0" }.toDoubleOrNull() ?: 0.0,
                        isLogged = f.getOrElse(9) { "false" }.toBoolean()
                    )
                } else null

                PopupChatMessage(
                    id = f.getOrElse(0) { UUID.randomUUID().toString() },
                    text = f.getOrElse(1) { "" },
                    isUser = f.getOrElse(2) { "false" }.toBoolean(),
                    actionBadge = f.getOrElse(3) { "" }.takeIf { it.isNotBlank() },
                    mealCard = meal
                )
            }.toMutableStateList()
        }
    )

@Composable
fun AgentPopupOverlay(
    visible: Boolean,
    fitnessViewModel: FitnessViewModel,
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val executor = remember(context, fitnessViewModel) {
        FitnessAgentExecutor(context = context, viewModel = fitnessViewModel)
    }
    val agentService = remember(executor) {
        AevroAiAgentService(executor = executor)
    }

    var inputText by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    val messages = rememberSaveable(saver = PopupMessagesSaver) {
        mutableStateListOf(
            PopupChatMessage(
                text = "Hey! Ask me to estimate meal macros, calculate maintenance/deficit calories, check this week's stats, or update daily goals & water reminders.",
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

    val animatedBlur by animateFloatAsState(
        targetValue = if (visible) 26f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "popupBackdropBlur"
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible) 0.48f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "popupScrimAlpha"
    )

    LaunchedEffect(messages.size, isLoading) {
        val lastIdx = messages.lastIndex + if (isLoading) 1 else 0
        if (lastIdx >= 0) {
            listState.animateScrollToItem(lastIdx)
        }
    }

    fun sendPrompt(raw: String) {
        val clean = raw.trim()
        if (clean.isEmpty() || isLoading) return
        messages.add(PopupChatMessage(text = clean, isUser = true))
        inputText = ""
        isLoading = true

        scope.launch {
            try {
                val reply = agentService.sendMessage(clean)
                val cleanText = stripAsterisks(reply.text)
                val card = parseMealCardFromReply(clean, cleanText)
                messages.add(
                    PopupChatMessage(
                        text = cleanText,
                        isUser = false,
                        actionBadge = reply.appliedActionBadge?.let { stripAsterisks(it) },
                        mealCard = card
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                messages.add(
                    PopupChatMessage(
                        text = "Couldn't complete that request. Please try again.",
                        isUser = false
                    )
                )
            } finally {
                isLoading = false
            }
        }
    }

    fun logMeal(msgId: String, card: PopupMealCard) {
        if (card.isLogged) return
        executor.logMealToUser(
            title = card.title,
            calories = card.calories,
            proteinGrams = card.proteinGrams,
            carbsGrams = card.carbsGrams,
            fatGrams = card.fatGrams
        )
        val index = messages.indexOfFirst { it.id == msgId }
        if (index >= 0) {
            messages[index] = messages[index].copy(
                mealCard = card.copy(isLogged = true),
                actionBadge = "Logged ${card.calories} kcal (${card.title})"
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(durationMillis = 380, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(durationMillis = 360, easing = FastOutSlowInEasing)),
            modifier = Modifier.matchParentSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeEffect(state = hazeState) {
                        this.blurRadius = animatedBlur.dp
                        backgroundColor = Color.Transparent
                        tints = emptyList()
                        noiseFactor = 0f
                    }
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = NavigationDefaults.Height + 26.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            val dynamicMaxHeight = (maxHeight - 24.dp).coerceIn(240.dp, 540.dp)
            val panelShape = RoundedCornerShape(24.dp)

            AnimatedVisibility(
                visible = visible,
                enter = scaleIn(
                    initialScale = 0.78f,
                    transformOrigin = TransformOrigin(0.92f, 1f),
                    animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
                ) + fadeIn(
                    animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing)
                ),
                exit = scaleOut(
                    targetScale = 0.78f,
                    transformOrigin = TransformOrigin(0.92f, 1f),
                    animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing)
                ) + fadeOut(
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                )
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .heightIn(max = dynamicMaxHeight)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.92f, 1f)
                        }
                        .clip(panelShape)
                        .glassEffect(
                            hazeState = hazeState,
                            blurRadius = 40.dp,
                            cornerRadius = 26.dp,
                            shadowEnabled = true
                        )
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessLow
                            )
                        )
                        .padding(16.dp)
                ) {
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
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(weight = 1f, fill = false)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            PopupMessageBubble(
                                message = msg,
                                onLogMeal = { logMeal(msg.id, it) }
                            )
                        }

                        if (isLoading) {
                            item(key = "loading") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = TextWhite,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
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

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickPrompts.forEach { prompt ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF182030).copy(alpha = 0.90f))
                                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(50))
                                    .clickable(enabled = !isLoading) { sendPrompt(prompt) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = prompt,
                                    color = TextWhite.copy(alpha = if (isLoading) 0.45f else 0.95f),
                                    fontFamily = OneplusSlate,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    val canSend = inputText.isNotBlank() && !isLoading
                    val inputShape = RoundedCornerShape(20.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(inputShape)
                            .background(Color(0xFF121824).copy(alpha = 0.92f))
                            .border(1.dp, NavigationDefaults.Blue.copy(alpha = 0.85f), inputShape)
                            .animateContentSize()
                            .padding(start = 14.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp, top = 8.dp, bottom = 8.dp),
                            minLines = 1,
                            maxLines = 4,
                            cursorBrush = SolidColor(NavigationDefaults.Blue),
                            textStyle = TextStyle(
                                color = TextWhite,
                                fontFamily = OneplusSlate,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { if (canSend) sendPrompt(inputText) }),
                            decorationBox = { inner ->
                                Box {
                                    if (inputText.isEmpty()) {
                                        Text(
                                            text = "Ask AevroAI...",
                                            color = TextMuted,
                                            fontFamily = OneplusSlate,
                                            fontSize = 14.sp
                                        )
                                    }
                                    inner()
                                }
                            }
                        )

                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(NavigationDefaults.Blue.copy(alpha = if (canSend) 1f else 0.35f))
                                .clickable(enabled = canSend, role = Role.Button) { sendPrompt(inputText) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = TextWhite.copy(alpha = if (canSend) 1f else 0.55f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopupMessageBubble(
    message: PopupChatMessage,
    onLogMeal: (PopupMealCard) -> Unit
) {
    val bubbleShape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomEnd = if (message.isUser) 4.dp else 16.dp,
        bottomStart = if (message.isUser) 16.dp else 4.dp
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .align(if (message.isUser) Alignment.TopEnd else Alignment.TopStart)
                .widthIn(max = maxWidth * 0.94f)
                .clip(bubbleShape)
                .background(
                    if (message.isUser) NavigationDefaults.Blue.copy(alpha = 0.28f)
                    else Color(0xFF161E2E).copy(alpha = 0.90f)
                )
                .border(
                    width = 1.dp,
                    color = if (message.isUser) NavigationDefaults.Blue.copy(alpha = 0.55f)
                    else Color.White.copy(alpha = 0.14f),
                    shape = bubbleShape
                )
                .animateContentSize()
                .padding(horizontal = 13.dp, vertical = 10.dp)
        ) {
            Text(
                text = message.text,
                color = TextWhite,
                fontFamily = OneplusSlate,
                fontSize = 13.5.sp,
                lineHeight = 20.sp
            )

            message.mealCard?.let { card ->
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0E131F).copy(alpha = 0.94f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = card.title,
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PopupMacroChip("Protein", "${String.format(Locale.US, "%.1f", card.proteinGrams)}g", Modifier.weight(1f))
                        PopupMacroChip("Carbs", "${String.format(Locale.US, "%.1f", card.carbsGrams)}g", Modifier.weight(1f))
                        PopupMacroChip("Fat", "${String.format(Locale.US, "%.1f", card.fatGrams)}g", Modifier.weight(1f))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (card.isLogged) PrimaryGreen.copy(alpha = 0.18f) else NavigationDefaults.Blue)
                            .clickable(enabled = !card.isLogged) { onLogMeal(card) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (card.isLogged) Icons.Default.CheckCircle else Icons.Default.Add,
                                contentDescription = null,
                                tint = if (card.isLogged) PrimaryGreen else TextWhite,
                                modifier = Modifier.size(14.dp)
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

            message.actionBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(PrimaryGreen.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = PrimaryGreen,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = badge,
                        color = PrimaryGreen,
                        fontFamily = OneplusSlate,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PopupMacroChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, color = TextMuted, fontFamily = OneplusSlate, fontSize = 10.sp)
        Spacer(Modifier.height(2.dp))
        Text(text = value, color = TextWhite, fontFamily = OneplusSlate, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

private fun stripAsterisks(input: String): String =
    input.replace("*", "").replace(Regex("[ \\t]{2,}"), " ").trim()

private fun parseMealCardFromReply(prompt: String, reply: String): PopupMealCard? {
    val lower = reply.lowercase(Locale.US)
    if (!lower.contains("kcal") && !lower.contains("calories") && !lower.contains("protein")) return null

    val kcal = Regex("(\\d{2,4})\\s*kcal", RegexOption.IGNORE_CASE).find(reply)?.groupValues?.getOrNull(1)?.toIntOrNull()
        ?: Regex("calories[^\\d]{0,12}(\\d{2,4})", RegexOption.IGNORE_CASE).find(reply)?.groupValues?.getOrNull(1)?.toIntOrNull()
        ?: return null

    val protein = Regex("protein[^\\d]{0,12}(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
        .find(reply)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
    val carbs = Regex("carbs?[^\\d]{0,12}(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
        .find(reply)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
    val fat = Regex("fats?[^\\d]{0,12}(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
        .find(reply)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0

    val title = prompt
        .replace(Regex("\\b(macros?|calories?|cals?|estimate|log)\\b", RegexOption.IGNORE_CASE), "")
        .trim()
        .ifBlank { "Estimated Meal" }
        .replaceFirstChar { it.uppercase(Locale.US) }

    return PopupMealCard(
        title = title,
        calories = kcal,
        proteinGrams = protein,
        carbsGrams = carbs,
        fatGrams = fat,
        isLogged = false
    )
}

// ---------- Existing item & glass modifiers ----------

@Composable
private fun BottomNavItem(
    item: NavItemConfig,
    selected: Boolean,
    hazeState: HazeState,
    activeOpacity: Float,
    blurRadius: Dp,
    fontFamily: FontFamily?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(
        NavigationDefaults.ActiveRadius
    )

    val contentColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
        animationSpec = tween(durationMillis = 180),
        label = "navItemContentColor"
    )

    val activeModifier = if (selected) {
        Modifier.activeNavigationGlass(
            hazeState = hazeState,
            opacity = activeOpacity,
            blurRadius = blurRadius
        )
    } else {
        Modifier.clip(shape)
    }

    Box(
        modifier = modifier
            .then(activeModifier)
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = remember {
                    MutableInteractionSource()
                },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .semantics {
                contentDescription = item.label
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.clearAndSetSemantics { },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                painter = painterResource(item.iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(
                    width = item.iconWidth,
                    height = item.iconHeight
                )
            )

            Text(
                text = item.label,
                color = contentColor,
                fontFamily = fontFamily,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                },
                letterSpacing = 0.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AgentNavigationButton(
    opacity: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape

    Box(
        modifier = modifier
            .dropShadow(
                shape = shape,
                shadow = Shadow(
                    radius = 16.dp,
                    spread = 0.dp,
                    color = NavigationDefaults.AgentShadow,
                    offset = DpOffset(
                        x = 0.dp,
                        y = 6.dp
                    )
                )
            )
            .clip(shape)
            .background(
                Color.White.copy(
                    alpha = opacity.coerceIn(0f, 1f)
                )
            )
            .border(
                width = 1.dp,
                color = NavigationDefaults.AgentBorder,
                shape = shape
            )
            .clickable(
                role = Role.Button,
                interactionSource = remember {
                    MutableInteractionSource()
                },
                indication = null,
                onClick = onClick
            )
            .semantics {
                contentDescription = "Open Agent"
            },
        contentAlignment = Alignment.Center
    ) {
        AgentGlyph(
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun AgentGlyph(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f

        val halfWidth = size.width * (5f / 12f)
        val halfHeight = size.height * (5f / 12f)

        val insetX = halfWidth * 0.26f
        val insetY = halfHeight * 0.26f

        val path = Path().apply {
            moveTo(centerX, centerY - halfHeight)
            lineTo(centerX + insetX, centerY - insetY)
            lineTo(centerX + halfWidth, centerY)
            lineTo(centerX + insetX, centerY + insetY)
            lineTo(centerX, centerY + halfHeight)
            lineTo(centerX - insetX, centerY + insetY)
            lineTo(centerX - halfWidth, centerY)
            lineTo(centerX - insetX, centerY - insetY)
            close()
        }

        drawPath(
            path = path,
            color = NavigationDefaults.Blue
        )
    }
}

private fun Modifier.navigationBarGlass(
    hazeState: HazeState,
    opacity: Float,
    blurRadius: Dp
): Modifier = navigationGlassEffect(
    hazeState = hazeState,
    tint = Color.White.copy(
        alpha = opacity.coerceIn(0f, 1f)
    ),
    blurRadius = blurRadius,
    cornerRadius = NavigationDefaults.BarRadius,
    highlight = NavigationDefaults.BarHighlight,
    stroke = BarStroke
)

private fun Modifier.activeNavigationGlass(
    hazeState: HazeState,
    opacity: Float,
    blurRadius: Dp
): Modifier = navigationGlassEffect(
    hazeState = hazeState,
    tint = NavigationDefaults.Blue.copy(
        alpha = opacity.coerceIn(0f, 1f)
    ),
    blurRadius = blurRadius,
    cornerRadius = NavigationDefaults.ActiveRadius,
    highlight = NavigationDefaults.ActiveHighlight,
    stroke = ActiveStroke
)

private fun Modifier.navigationGlassEffect(
    hazeState: HazeState,
    tint: Color,
    blurRadius: Dp,
    cornerRadius: Dp,
    highlight: Color,
    stroke: Brush
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)

    return this
        .clip(shape)
        .hazeEffect(state = hazeState) {
            this.blurRadius = blurRadius
            backgroundColor = Color.Transparent
            tints = emptyList()
            noiseFactor = 0f
        }
        .background(
            color = tint,
            shape = shape
        )
        .innerShadow(
            shape = shape,
            shadow = Shadow(
                radius = 4.dp,
                spread = 0.dp,
                color = highlight,
                offset = DpOffset(
                    x = 0.dp,
                    y = 2.dp
                )
            )
        )
        .innerShadow(
            shape = shape,
            shadow = Shadow(
                radius = 4.dp,
                spread = 0.dp,
                color = NavigationDefaults.InnerShade,
                offset = DpOffset(
                    x = 0.dp,
                    y = (-2).dp
                )
            )
        )
        .insideGradientStroke(
            brush = stroke,
            width = NavigationDefaults.BorderWidth,
            radius = cornerRadius
        )
}

private fun Modifier.insideGradientStroke(
    brush: Brush,
    width: Dp,
    radius: Dp
): Modifier = drawWithCache {
    val strokeWidth = width.toPx()
    val inset = strokeWidth / 2f
    val corner = (radius.toPx() - inset).coerceAtLeast(0f)

    onDrawWithContent {
        drawContent()

        drawRoundRect(
            brush = brush,
            topLeft = Offset(inset, inset),
            size = Size(
                width = (size.width - strokeWidth)
                    .coerceAtLeast(0f),
                height = (size.height - strokeWidth)
                    .coerceAtLeast(0f)
            ),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = strokeWidth)
        )
    }
}

private class FigmaGradientBrush(
    private val color: Color,
    private val edgeAlpha: Float,
    transform: FloatArray
) : ShaderBrush() {

    private val gradientTransform = transform.copyOf()

    override fun createShader(size: Size): Shader {
        val figmaMatrix = Matrix().apply {
            setValues(gradientTransform)
        }

        val shaderMatrix = Matrix()

        check(figmaMatrix.invert(shaderMatrix)) {
            "Gradient transform must be invertible."
        }

        shaderMatrix.postScale(
            size.width,
            size.height
        )

        return LinearGradient(
            0f,
            0.5f,
            1f,
            0.5f,
            intArrayOf(
                color.copy(alpha = edgeAlpha).toArgb(),
                color.toArgb(),
                color.copy(alpha = edgeAlpha).toArgb()
            ),
            floatArrayOf(
                0f,
                0.5f,
                1f
            ),
            AndroidShader.TileMode.CLAMP
        ).apply {
            setLocalMatrix(shaderMatrix)
        }
    }
}