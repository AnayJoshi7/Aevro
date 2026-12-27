package com.anay.fitnesstracker.Screens

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anay.fitnesstracker.data.LoggedExercise
import com.anay.fitnesstracker.data.UserProfile
import com.anay.fitnesstracker.data.viewmodel.FitnessViewModel
import com.anay.fitnesstracker.ui.theme.OneplusSlate
import com.anay.fitnesstracker.ui.theme.appBackgroundGradient
import com.anay.fitnesstracker.ui.theme.glassEffect
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val PrimaryGreen = Color(0xFF0673cb)
private val TextWhite = Color.White
private val TextMuted = Color(0xFF8E9094)
private val GraphRed = Color(0xFFFF3B30)
private val AxisColor = PrimaryGreen.copy(alpha = 0.50f)
private val DeltaPositiveBg = Color(0xFF0F2E20)
private val DeltaNeutralBg = Color(0xFF1A2228)

enum class TimeframeSelection {
    THIS_WEEK, THIS_MONTH
}

private data class ProgressSeriesBundle(
    val currentPoints: List<Float>,
    val previousPoints: List<Float>,
    val xLabels: List<String>,
    val currentAvg: Double,
    val previousAvg: Double,
    val deltaValue: Double,
    val selectedDayValue: Double,
    val currentLegendLabel: String,
    val previousLegendLabel: String,
    val periodRangeSubtitle: String,
    val footerLeftText: String,
    val footerRightText: String
)

@Composable
fun ProgressScreen(
    onNavigate: (String) -> Unit,
    fitnessViewModel: FitnessViewModel
) {
    val hazeState = rememberHazeState()
    val context = LocalContext.current

    val user by fitnessViewModel.currentUser.collectAsState()
    val loggedWorkouts: List<LoggedExercise> = user?.loggedWorkouts ?: emptyList()
    val meals: List<Any> = user?.meals ?: emptyList()
    val waterLogs: List<Any> = user?.waterLogs ?: emptyList()
    val weightLogs: List<Any> = user?.weightLogs ?: emptyList()

    var selectedTimeframe by remember { mutableStateOf(TimeframeSelection.THIS_WEEK) }
    var dropdownOpen by remember { mutableStateOf(false) }

    val systemZone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now() }
    var selectedDate by remember { mutableStateOf(today) }

    val activeMonth = remember(selectedDate) {
        YearMonth.from(selectedDate)
    }

    // Load & observe daily workout/rest timer totals from WorkoutTimerManager
    LaunchedEffect(user?.username, today) {
        WorkoutTimerManager.loadDailyStats(context, user?.username)
    }
    val dailyTimerStats by WorkoutTimerManager.dailyStats.collectAsState()

    val todayWorkoutMins = remember(dailyTimerStats.totalWorkoutSeconds) {
        val secs = dailyTimerStats.totalWorkoutSeconds
        if (secs in 1..59) 1.0 else (secs / 60.0)
    }
    val todayRestMins = remember(dailyTimerStats.totalRestSeconds) {
        val secs = dailyTimerStats.totalRestSeconds
        if (secs in 1..59) 1 else (secs / 60).toInt()
    }

    // Read step sensor / cached daily steps safely
    val stepPrefs = remember(context) {
        context.getSharedPreferences("step_tracker_prefs", Context.MODE_PRIVATE)
    }
    val liveSensorSteps by remember(context, today, user?.dailyStepGoal) {
        mutableIntStateOf(
            stepPrefs.getInt("today_steps_${today}", user?.dailyStepGoal?.div(2) ?: 0)
        )
    }

    // Build series for each metric based on timeframe and selected calendar date
    val activityBundle = remember(
        loggedWorkouts,
        selectedTimeframe,
        selectedDate,
        today,
        systemZone,
        todayWorkoutMins
    ) {
        buildActivitySeries(
            loggedWorkouts = loggedWorkouts,
            timeframe = selectedTimeframe,
            selectedDate = selectedDate,
            today = today,
            zoneId = systemZone,
            todayRecordedWorkoutMins = todayWorkoutMins
        )
    }

    val caloriesBundle = remember(meals, selectedTimeframe, selectedDate, today, systemZone) {
        buildCaloriesSeries(
            meals = meals,
            timeframe = selectedTimeframe,
            selectedDate = selectedDate,
            today = today,
            zoneId = systemZone
        )
    }

    val waterBundle = remember(waterLogs, selectedTimeframe, selectedDate, today, systemZone) {
        buildWaterSeries(
            waterLogs = waterLogs,
            timeframe = selectedTimeframe,
            selectedDate = selectedDate,
            today = today,
            zoneId = systemZone
        )
    }

    val weightBundle = remember(user, weightLogs, selectedTimeframe, selectedDate, today, systemZone) {
        buildWeightSeries(
            user = user,
            weightLogs = weightLogs,
            timeframe = selectedTimeframe,
            selectedDate = selectedDate,
            today = today,
            zoneId = systemZone
        )
    }

    val stepsBundle = remember(user, liveSensorSteps, selectedTimeframe, selectedDate, today) {
        buildStepsSeries(
            user = user,
            todayRecordedSteps = liveSensorSteps,
            timeframe = selectedTimeframe,
            selectedDate = selectedDate,
            today = today
        )
    }

    val isDayFiltered = selectedDate != today
    val headerRangeText = if (selectedTimeframe == TimeframeSelection.THIS_WEEK) {
        val weekStart = today.minusDays(6)
        "${formatShortDate(weekStart)} – ${formatShortDate(today)} · Last 7 days"
    } else {
        val monthStart = activeMonth.atDay(1)
        val monthEnd = activeMonth.atEndOfMonth()
        "${formatShortDate(monthStart)} – ${formatShortDate(monthEnd)} · Monthly view"
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .appBackgroundGradient()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState)
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.Start
        ) {
            Spacer(modifier = Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Spacer(modifier = Modifier.height(28.dp))

                Text(
                    text = "Progress",
                    color = PrimaryGreen,
                    fontSize = 24.sp,
                    fontFamily = OneplusSlate,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(18.dp))

                // 1. Interactive Monthly Calendar Card
                CalendarComparisonCard(
                    hazeState = hazeState,
                    activeMonth = activeMonth,
                    selectedDate = selectedDate,
                    today = today,
                    onSelectDate = { clickedDate -> selectedDate = clickedDate },
                    onResetToToday = { selectedDate = today }
                )

                Spacer(modifier = Modifier.height(22.dp))

                // 2. Progress Comparison Header + Timeframe Dropdown ("This Week" / "This Month")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Progress comparison",
                            color = TextWhite,
                            fontSize = 20.sp,
                            fontFamily = OneplusSlate,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = headerRangeText,
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }

                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .border(1.dp, AxisColor, RoundedCornerShape(14.dp))
                                .clickable { dropdownOpen = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (selectedTimeframe == TimeframeSelection.THIS_WEEK) "This Week" else "This Month",
                                color = TextWhite,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Select Timeframe",
                                tint = TextWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = dropdownOpen,
                            onDismissRequest = { dropdownOpen = false },
                            modifier = Modifier.background(Color(0xFF1E2022))
                        ) {
                            DropdownMenuItem(
                                text = { Text("This Week", color = TextWhite, fontWeight = FontWeight.SemiBold) },
                                onClick = {
                                    selectedTimeframe = TimeframeSelection.THIS_WEEK
                                    dropdownOpen = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("This Month", color = TextWhite, fontWeight = FontWeight.SemiBold) },
                                onClick = {
                                    selectedTimeframe = TimeframeSelection.THIS_MONTH
                                    dropdownOpen = false
                                }
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isDayFiltered,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PrimaryGreen.copy(alpha = 0.14f))
                            .border(1.dp, AxisColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Showing stats for ${formatFullShortDate(selectedDate)}",
                            color = TextWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Reset",
                            color = PrimaryGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { selectedDate = today }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                AnimatedContent(
                    targetState = selectedTimeframe to selectedDate,
                    transitionSpec = { fadeIn().togetherWith(fadeOut()) },
                    label = "progressCardsTransition",
                    modifier = Modifier.fillMaxWidth()
                ) { currentState ->
                    val (activeFrame, activeDay) = currentState
                    val activeSubtitle = if (activeDay != today) {
                        "Active minutes · Rest: $todayRestMins min"
                    } else if (activeFrame == TimeframeSelection.THIS_WEEK) {
                        "Active minutes · Today Rest: $todayRestMins min"
                    } else {
                        "Active minutes · Rest: $todayRestMins min"
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // 1. Activity Overview Card
                        val actHeadline = if (isDayFiltered) {
                            activityBundle.selectedDayValue.roundToInt().toString()
                        } else {
                            activityBundle.currentAvg.roundToInt().toString()
                        }
                        val actPrevAvgStr = "${activityBundle.previousAvg.roundToInt()} min"
                        val actCurrAvgStr = "${activityBundle.currentAvg.roundToInt()} min"
                        val actDeltaStr = formatSignedInt(activityBundle.deltaValue.roundToInt(), " min")

                        ComparisonMetricCard(
                            hazeState = hazeState,
                            title = "Activity overview",
                            subtitle = activeSubtitle,
                            headlineValue = actHeadline,
                            unitSuffix = "min / day",
                            deltaBadgeText = actDeltaStr,
                            deltaContextText = activityBundle.periodRangeSubtitle,
                            isPositive = activityBundle.deltaValue >= 0.0,
                            currentPoints = activityBundle.currentPoints,
                            previousPoints = activityBundle.previousPoints,
                            xLabels = activityBundle.xLabels,
                            currentLegendTitle = activityBundle.currentLegendLabel,
                            currentLegendValue = actCurrAvgStr,
                            previousLegendTitle = activityBundle.previousLegendLabel,
                            previousLegendValue = actPrevAvgStr,
                            footerLeft = activityBundle.footerLeftText,
                            footerRight = activityBundle.footerRightText
                        )

                        // 2. Calories Card
                        val calNumFormat = NumberFormat.getNumberInstance(Locale.US)
                        val calHeadline = calNumFormat.format(
                            if (isDayFiltered) caloriesBundle.selectedDayValue.roundToInt()
                            else caloriesBundle.currentAvg.roundToInt()
                        )
                        val calCurrAvgStr = "${calNumFormat.format(caloriesBundle.currentAvg.roundToInt())} kcal"
                        val calPrevAvgStr = "${calNumFormat.format(caloriesBundle.previousAvg.roundToInt())} kcal"
                        val calDeltaInt = caloriesBundle.deltaValue.roundToInt()
                        val calDeltaStr = "${if (calDeltaInt >= 0) "+" else "-"}${calNumFormat.format(abs(calDeltaInt))} kcal"

                        ComparisonMetricCard(
                            hazeState = hazeState,
                            title = "Calories",
                            subtitle = "Calories intake",
                            headlineValue = calHeadline,
                            unitSuffix = "kcal / day",
                            deltaBadgeText = calDeltaStr,
                            deltaContextText = caloriesBundle.periodRangeSubtitle,
                            isPositive = caloriesBundle.deltaValue >= 0.0,
                            currentPoints = caloriesBundle.currentPoints,
                            previousPoints = caloriesBundle.previousPoints,
                            xLabels = caloriesBundle.xLabels,
                            currentLegendTitle = caloriesBundle.currentLegendLabel,
                            currentLegendValue = calCurrAvgStr,
                            previousLegendTitle = caloriesBundle.previousLegendLabel,
                            previousLegendValue = calPrevAvgStr,
                            footerLeft = caloriesBundle.footerLeftText,
                            footerRight = caloriesBundle.footerRightText
                        )

                        // 3. Water Intake Card
                        val waterHeadline = String.format(
                            Locale.US,
                            "%.1f",
                            if (isDayFiltered) waterBundle.selectedDayValue else waterBundle.currentAvg
                        )
                        val waterCurrAvgStr = "${String.format(Locale.US, "%.1f", waterBundle.currentAvg)} L"
                        val waterPrevAvgStr = "${String.format(Locale.US, "%.1f", waterBundle.previousAvg)} L"
                        val waterDeltaStr = formatSignedDecimal(waterBundle.deltaValue, " L")

                        ComparisonMetricCard(
                            hazeState = hazeState,
                            title = "Water Intake",
                            subtitle = "Water consumed",
                            headlineValue = waterHeadline,
                            unitSuffix = "L / day",
                            deltaBadgeText = waterDeltaStr,
                            deltaContextText = waterBundle.periodRangeSubtitle,
                            isPositive = waterBundle.deltaValue >= 0.0,
                            currentPoints = waterBundle.currentPoints,
                            previousPoints = waterBundle.previousPoints,
                            xLabels = waterBundle.xLabels,
                            currentLegendTitle = waterBundle.currentLegendLabel,
                            currentLegendValue = waterCurrAvgStr,
                            previousLegendTitle = waterBundle.previousLegendLabel,
                            previousLegendValue = waterPrevAvgStr,
                            footerLeft = waterBundle.footerLeftText,
                            footerRight = waterBundle.footerRightText
                        )

                        // 4. Weight Card
                        val weightHeadline = String.format(
                            Locale.US,
                            "%.1f",
                            if (isDayFiltered) weightBundle.selectedDayValue else weightBundle.currentAvg
                        )
                        val weightCurrAvgStr = "${String.format(Locale.US, "%.1f", weightBundle.currentAvg)} kg"
                        val weightPrevAvgStr = "${String.format(Locale.US, "%.1f", weightBundle.previousAvg)} kg"
                        val weightDeltaStr = formatSignedDecimal(weightBundle.deltaValue, " kg")

                        ComparisonMetricCard(
                            hazeState = hazeState,
                            title = "Weight",
                            subtitle = "Body weight · kg",
                            headlineValue = weightHeadline,
                            unitSuffix = "kg / period",
                            deltaBadgeText = weightDeltaStr,
                            deltaContextText = weightBundle.periodRangeSubtitle,
                            isPositive = weightBundle.deltaValue <= 0.0,
                            currentPoints = weightBundle.currentPoints,
                            previousPoints = weightBundle.previousPoints,
                            xLabels = weightBundle.xLabels,
                            currentLegendTitle = weightBundle.currentLegendLabel,
                            currentLegendValue = weightCurrAvgStr,
                            previousLegendTitle = weightBundle.previousLegendLabel,
                            previousLegendValue = weightPrevAvgStr,
                            footerLeft = weightBundle.footerLeftText,
                            footerRight = weightBundle.footerRightText
                        )

                        // 5. Steps Card
                        val stepsHeadline = calNumFormat.format(
                            if (isDayFiltered) stepsBundle.selectedDayValue.roundToInt()
                            else stepsBundle.currentAvg.roundToInt()
                        )
                        val stepsCurrAvgStr = calNumFormat.format(stepsBundle.currentAvg.roundToInt())
                        val stepsPrevAvgStr = calNumFormat.format(stepsBundle.previousAvg.roundToInt())
                        val stepsDeltaInt = stepsBundle.deltaValue.roundToInt()
                        val stepsDeltaStr = "${if (stepsDeltaInt >= 0) "+" else "-"}${calNumFormat.format(abs(stepsDeltaInt))} steps"

                        ComparisonMetricCard(
                            hazeState = hazeState,
                            title = "Steps",
                            subtitle = "Daily steps",
                            headlineValue = stepsHeadline,
                            unitSuffix = "steps / day",
                            deltaBadgeText = stepsDeltaStr,
                            deltaContextText = stepsBundle.periodRangeSubtitle,
                            isPositive = stepsBundle.deltaValue >= 0.0,
                            currentPoints = stepsBundle.currentPoints,
                            previousPoints = stepsBundle.previousPoints,
                            xLabels = stepsBundle.xLabels,
                            currentLegendTitle = stepsBundle.currentLegendLabel,
                            currentLegendValue = stepsCurrAvgStr,
                            previousLegendTitle = stepsBundle.previousLegendLabel,
                            previousLegendValue = stepsPrevAvgStr,
                            footerLeft = stepsBundle.footerLeftText,
                            footerRight = stepsBundle.footerRightText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalDivider(
                    color = Color(0xFF8E9094),
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Spacer(modifier = Modifier.height(110.dp))
            }
        }
    }
}

// =========================================================================
// INTERACTIVE CALENDAR CARD
// =========================================================================

@Composable
private fun CalendarComparisonCard(
    hazeState: HazeState,
    activeMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onResetToToday: () -> Unit
) {
    val monthTitle = remember(activeMonth) {
        val monthName = activeMonth.month.name.lowercase().replaceFirstChar { it.uppercase() }
        "$monthName ${activeMonth.year}"
    }

    val dayHeaders = remember { listOf("M", "T", "W", "T", "F", "S", "S") }
    val daysInMonth = activeMonth.lengthOfMonth()
    // Monday = 0 .. Sunday = 6
    val firstDayOffset = activeMonth.atDay(1).dayOfWeek.value - 1
    val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7

    val todayFormatted = remember(today) {
        val dow = today.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
        "$dow, ${formatShortDate(today)}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassEffect(
                hazeState = hazeState,
                blurRadius = 16.dp,
                shadowEnabled = true
            )
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        // Month Header + "Today" Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = monthTitle,
                color = TextWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(PrimaryGreen.copy(alpha = 0.22f))
                    .border(1.dp, AxisColor, RoundedCornerShape(10.dp))
                    .clickable { onResetToToday() }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Today",
                    color = TextWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Weekday Columns (M T W T F S S)
        Row(modifier = Modifier.fillMaxWidth()) {
            dayHeaders.forEach { dayLetter ->
                Text(
                    text = dayLetter,
                    color = TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Calendar Day Grid (Clickable day numbers)
        val rowsCount = totalCells / 7
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in 0 until rowsCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (col in 0 until 7) {
                        val cellIndex = row * 7 + col
                        val dayNumber = cellIndex - firstDayOffset + 1

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (dayNumber in 1..daysInMonth) {
                                val dateForCell = activeMonth.atDay(dayNumber)
                                val isSelected = dateForCell == selectedDate
                                val isToday = dateForCell == today

                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isSelected -> PrimaryGreen
                                                isToday -> PrimaryGreen.copy(alpha = 0.18f)
                                                else -> Color.Transparent
                                            }
                                        )
                                        .border(
                                            width = if (isToday && !isSelected) 1.dp else 0.dp,
                                            color = if (isToday && !isSelected) AxisColor else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { onSelectDate(dateForCell) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dayNumber.toString(),
                                        color = if (isSelected || isToday) TextWhite else TextWhite.copy(alpha = 0.88f),
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 0.8.dp)
        Spacer(modifier = Modifier.height(10.dp))

        // Footer row matching calendar screenshot ("Today | Sun, Nov 22")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Today",
                color = TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable { onResetToToday() }
            )
            Text(
                text = todayFormatted,
                color = TextWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// =========================================================================
// COMPARISON METRIC CARD & GRAPH RENDERER
// =========================================================================

@Composable
private fun ComparisonMetricCard(
    hazeState: HazeState,
    title: String,
    subtitle: String,
    headlineValue: String,
    unitSuffix: String,
    deltaBadgeText: String,
    deltaContextText: String,
    isPositive: Boolean,
    currentPoints: List<Float>,
    previousPoints: List<Float>,
    xLabels: List<String>,
    currentLegendTitle: String,
    currentLegendValue: String,
    previousLegendTitle: String,
    previousLegendValue: String,
    footerLeft: String,
    footerRight: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassEffect(
                hazeState = hazeState,
                blurRadius = 16.dp,
                shadowEnabled = true
            )
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        // Title & Subtitle
        Text(
            text = title,
            color = TextWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = TextMuted,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Big Metric Value + Unit
        Row(
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = headlineValue,
                color = TextWhite,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = unitSuffix,
                color = TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Delta Pill + Comparison Context
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isPositive) DeltaPositiveBg else DeltaNeutralBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = deltaBadgeText,
                    color = if (isPositive) Color(0xFF35D073) else TextWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = deltaContextText,
                color = TextMuted,
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Line Chart with Current (Solid) & Previous (Dashed) Series
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val bottomMargin = 24.dp.toPx()
                val leftMargin = 34.dp.toPx()
                val rightMargin = 8.dp.toPx()
                val topMargin = 10.dp.toPx()

                val chartWidth = (w - leftMargin - rightMargin).coerceAtLeast(1f)
                val chartHeight = (h - topMargin - bottomMargin).coerceAtLeast(1f)

                val allVals = currentPoints + previousPoints
                val rawMin = allVals.minOrNull() ?: 0f
                val rawMax = allVals.maxOrNull() ?: 1f
                val minVal = if (rawMin == rawMax) 0f else rawMin * 0.9f
                val maxVal = if (rawMax <= minVal) minVal + 1f else rawMax * 1.05f
                val range = (maxVal - minVal).coerceAtLeast(0.001f)

                val yAxisPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.parseColor("#8E9094")
                    textSize = 9.5.sp.toPx()
                    textAlign = android.graphics.Paint.Align.RIGHT
                    isAntiAlias = true
                }

                // Draw horizontal reference grid lines & Y labels
                val gridSteps = 2
                for (g in 0..gridSteps) {
                    val frac = g.toFloat() / gridSteps
                    val y = (h - bottomMargin) - (frac * chartHeight)
                    val tickVal = minVal + (frac * range)

                    drawLine(
                        color = Color.White.copy(alpha = 0.08f),
                        start = Offset(leftMargin, y),
                        end = Offset(w - rightMargin, y),
                        strokeWidth = 1.dp.toPx()
                    )

                    val tickLabel = if (tickVal >= 100f) {
                        tickVal.roundToInt().toString()
                    } else {
                        String.format(Locale.US, "%.1f", tickVal)
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        tickLabel,
                        leftMargin - 6.dp.toPx(),
                        y + 3.dp.toPx(),
                        yAxisPaint
                    )
                }

                // Draw bottom & left axis lines
                drawLine(
                    color = AxisColor,
                    start = Offset(leftMargin, topMargin),
                    end = Offset(leftMargin, h - bottomMargin),
                    strokeWidth = 1.5.dp.toPx()
                )
                drawLine(
                    color = AxisColor,
                    start = Offset(leftMargin, h - bottomMargin),
                    end = Offset(w - rightMargin, h - bottomMargin),
                    strokeWidth = 1.5.dp.toPx()
                )

                // Helper to compute point offsets for a series
                fun mapSeriesToOffsets(series: List<Float>): List<Offset> {
                    if (series.isEmpty()) return emptyList()
                    val stepX = chartWidth / (series.size - 1).coerceAtLeast(1)
                    return series.mapIndexed { idx, v ->
                        val x = leftMargin + (idx * stepX)
                        val norm = ((v - minVal) / range).coerceIn(0f, 1f)
                        val y = (h - bottomMargin) - (norm * chartHeight)
                        Offset(x, y)
                    }
                }

                // Previous period dashed line
                val prevOffsets = mapSeriesToOffsets(previousPoints)
                if (prevOffsets.size >= 2) {
                    val prevPath = Path().apply {
                        moveTo(prevOffsets.first().x, prevOffsets.first().y)
                        for (i in 1 until prevOffsets.size) {
                            lineTo(prevOffsets[i].x, prevOffsets[i].y)
                        }
                    }
                    drawPath(
                        path = prevPath,
                        color = TextMuted.copy(alpha = 0.75f),
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                        )
                    )
                }

                // Current period solid line + points
                val currOffsets = mapSeriesToOffsets(currentPoints)
                if (currOffsets.size >= 2) {
                    val currPath = Path().apply {
                        moveTo(currOffsets.first().x, currOffsets.first().y)
                        for (i in 1 until currOffsets.size) {
                            lineTo(currOffsets[i].x, currOffsets[i].y)
                        }
                    }
                    drawPath(
                        path = currPath,
                        color = GraphRed,
                        style = Stroke(width = 2.8.dp.toPx())
                    )
                }
                currOffsets.forEach { pt ->
                    drawCircle(
                        color = GraphRed,
                        radius = 3.5.dp.toPx(),
                        center = pt
                    )
                }

                // X-Axis Labels
                if (xLabels.isNotEmpty()) {
                    val stepLabelX = chartWidth / (xLabels.size - 1).coerceAtLeast(1)
                    val xAxisPaint = android.graphics.Paint().apply {
                        color = android.graphics.Color.parseColor("#8E9094")
                        textSize = 10.sp.toPx()
                        textAlign = android.graphics.Paint.Align.CENTER
                        isAntiAlias = true
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                    xLabels.forEachIndexed { idx, label ->
                        val x = leftMargin + (idx * stepLabelX)
                        drawContext.canvas.nativeCanvas.drawText(
                            label,
                            x,
                            h - 5.dp.toPx(),
                            xAxisPaint
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 0.8.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // Legend Summary Row (Current vs Previous)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(14.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(GraphRed)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = currentLegendTitle,
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = currentLegendValue,
                    color = TextWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(14.dp)
                            .height(2.dp)
                            .background(TextMuted)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = previousLegendTitle,
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = previousLegendValue,
                    color = TextWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Bottom Date Range Footnote
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = footerLeft,
                color = TextMuted,
                fontSize = 11.sp
            )
            Text(
                text = footerRight,
                color = TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

// =========================================================================
// DATA AGGREGATION HELPERS
// =========================================================================

private fun timestampToLocalDate(rawTimestamp: Long, zoneId: ZoneId): LocalDate {
    val millis = if (rawTimestamp < 100_000_000_000L) rawTimestamp * 1000L else rawTimestamp
    return Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
}

private fun extractLongProperty(obj: Any, vararg names: String): Long {
    for (name in names) {
        try {
            val getter = obj.javaClass.methods.firstOrNull {
                it.name.equals("get${name.replaceFirstChar { ch -> ch.uppercase() }}", ignoreCase = true) &&
                        it.parameterCount == 0
            }
            val valFromGetter = getter?.invoke(obj)
            if (valFromGetter is Number) return valFromGetter.toLong()

            val field = obj.javaClass.declaredFields.firstOrNull {
                it.name.equals(name, ignoreCase = true)
            }?.apply { isAccessible = true }
            val valFromField = field?.get(obj)
            if (valFromField is Number) return valFromField.toLong()
        } catch (_: Exception) {
        }
    }
    return 0L
}

private fun extractDoubleProperty(obj: Any, vararg names: String): Double {
    for (name in names) {
        try {
            val getter = obj.javaClass.methods.firstOrNull {
                it.name.equals("get${name.replaceFirstChar { ch -> ch.uppercase() }}", ignoreCase = true) &&
                        it.parameterCount == 0
            }
            val valFromGetter = getter?.invoke(obj)
            if (valFromGetter is Number) return valFromGetter.toDouble()

            val field = obj.javaClass.declaredFields.firstOrNull {
                it.name.equals(name, ignoreCase = true)
            }?.apply { isAccessible = true }
            val valFromField = field?.get(obj)
            if (valFromField is Number) return valFromField.toDouble()
        } catch (_: Exception) {
        }
    }
    return 0.0
}

private fun buildActivitySeries(
    loggedWorkouts: List<LoggedExercise>,
    timeframe: TimeframeSelection,
    selectedDate: LocalDate,
    today: LocalDate,
    zoneId: ZoneId,
    todayRecordedWorkoutMins: Double
): ProgressSeriesBundle {
    fun activeMinutesForDate(date: LocalDate): Float {
        val dayLogs = loggedWorkouts.filter { timestampToLocalDate(it.timestamp, zoneId) == date }
        val loggedMins = if (dayLogs.isEmpty()) {
            0.0
        } else {
            dayLogs.sumOf { ex ->
                if (ex.category.equals("Cardio", ignoreCase = true)) {
                    ex.sets.firstOrNull()?.reps?.toDoubleOrNull() ?: 15.0
                } else {
                    (ex.sets.size.coerceAtLeast(1) * 8.0)
                }
            }
        }
        return if (date == today && todayRecordedWorkoutMins > 0.0) {
            maxOf(loggedMins, todayRecordedWorkoutMins).toFloat()
        } else {
            loggedMins.toFloat()
        }
    }

    val selectedDayVal = activeMinutesForDate(selectedDate).toDouble()

    return if (timeframe == TimeframeSelection.THIS_WEEK) {
        val currStart = today.minusDays(6)
        val prevStart = today.minusDays(13)
        val prevEnd = today.minusDays(7)

        val curr = (0..6).map { offset -> activeMinutesForDate(currStart.plusDays(offset.toLong())) }
        val prev = (0..6).map { offset -> activeMinutesForDate(prevStart.plusDays(offset.toLong())) }
        val labels = (0..6).map { offset -> formatShortDate(currStart.plusDays(offset.toLong())) }

        val currAvg = curr.average()
        val prevAvg = prev.average()

        ProgressSeriesBundle(
            currentPoints = curr,
            previousPoints = prev,
            xLabels = listOf(labels.first(), labels[3], labels.last()),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "7-day avg",
            previousLegendLabel = "Previous avg",
            periodRangeSubtitle = "vs previous 7-day average",
            footerLeftText = "Series: ${formatShortDate(currStart)} – ${formatShortDate(today)}",
            footerRightText = "Compare: ${formatShortDate(prevStart)} – ${formatShortDate(prevEnd)}"
        )
    } else {
        val currMonth = YearMonth.from(selectedDate)
        val prevMonth = currMonth.minusMonths(1)
        val currBuckets = aggregateMonthBuckets(currMonth) { date -> activeMinutesForDate(date) }
        val prevBuckets = aggregateMonthBuckets(prevMonth) { date -> activeMinutesForDate(date) }

        val currAvg = currBuckets.average()
        val prevAvg = prevBuckets.average()

        ProgressSeriesBundle(
            currentPoints = currBuckets,
            previousPoints = prevBuckets,
            xLabels = listOf("W1", "W2", "W3", "W4", "End"),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "${shortMonthName(currMonth)} avg",
            previousLegendLabel = "${shortMonthName(prevMonth)} avg",
            periodRangeSubtitle = "vs ${shortMonthName(prevMonth)} average",
            footerLeftText = "Series: ${shortMonthName(currMonth)} 1 – ${currMonth.lengthOfMonth()}",
            footerRightText = "Compare: ${shortMonthName(prevMonth)} 1 – ${prevMonth.lengthOfMonth()}"
        )
    }
}

private fun buildCaloriesSeries(
    meals: List<Any>,
    timeframe: TimeframeSelection,
    selectedDate: LocalDate,
    today: LocalDate,
    zoneId: ZoneId
): ProgressSeriesBundle {
    fun caloriesForDate(date: LocalDate): Float {
        return meals.filter { entry ->
            val ts = extractLongProperty(entry, "timestamp", "dateMillis", "time")
            ts > 0L && timestampToLocalDate(ts, zoneId) == date
        }.sumOf { entry ->
            extractDoubleProperty(entry, "calories", "kcal")
        }.toFloat()
    }

    val selectedDayVal = caloriesForDate(selectedDate).toDouble()

    return if (timeframe == TimeframeSelection.THIS_WEEK) {
        val currStart = today.minusDays(6)
        val prevStart = today.minusDays(13)
        val prevEnd = today.minusDays(7)

        val curr = (0..6).map { offset -> caloriesForDate(currStart.plusDays(offset.toLong())) }
        val prev = (0..6).map { offset -> caloriesForDate(prevStart.plusDays(offset.toLong())) }
        val labels = (0..6).map { offset -> formatShortDate(currStart.plusDays(offset.toLong())) }

        val currAvg = curr.average()
        val prevAvg = prev.average()

        ProgressSeriesBundle(
            currentPoints = curr,
            previousPoints = prev,
            xLabels = listOf(labels.first(), labels[3], labels.last()),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "7-day avg",
            previousLegendLabel = "Previous avg",
            periodRangeSubtitle = "vs previous 7-day average",
            footerLeftText = "Series: ${formatShortDate(currStart)} – ${formatShortDate(today)}",
            footerRightText = "Compare: ${formatShortDate(prevStart)} – ${formatShortDate(prevEnd)}"
        )
    } else {
        val currMonth = YearMonth.from(selectedDate)
        val prevMonth = currMonth.minusMonths(1)
        val currBuckets = aggregateMonthBuckets(currMonth) { date -> caloriesForDate(date) }
        val prevBuckets = aggregateMonthBuckets(prevMonth) { date -> caloriesForDate(date) }

        val currAvg = currBuckets.average()
        val prevAvg = prevBuckets.average()

        ProgressSeriesBundle(
            currentPoints = currBuckets,
            previousPoints = prevBuckets,
            xLabels = listOf("W1", "W2", "W3", "W4", "End"),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "${shortMonthName(currMonth)} avg",
            previousLegendLabel = "${shortMonthName(prevMonth)} avg",
            periodRangeSubtitle = "vs ${shortMonthName(prevMonth)} average",
            footerLeftText = "Series: ${shortMonthName(currMonth)} 1 – ${currMonth.lengthOfMonth()}",
            footerRightText = "Compare: ${shortMonthName(prevMonth)} 1 – ${prevMonth.lengthOfMonth()}"
        )
    }
}

private fun buildWaterSeries(
    waterLogs: List<Any>,
    timeframe: TimeframeSelection,
    selectedDate: LocalDate,
    today: LocalDate,
    zoneId: ZoneId
): ProgressSeriesBundle {
    fun litersForDate(date: LocalDate): Float {
        val totalMl = waterLogs.filter { entry ->
            val ts = extractLongProperty(entry, "timestamp", "dateMillis", "time")
            ts > 0L && timestampToLocalDate(ts, zoneId) == date
        }.sumOf { entry ->
            extractDoubleProperty(entry, "amountMl", "ml", "amount")
        }
        return (totalMl / 1000.0).toFloat()
    }

    val selectedDayVal = litersForDate(selectedDate).toDouble()

    return if (timeframe == TimeframeSelection.THIS_WEEK) {
        val currStart = today.minusDays(6)
        val prevStart = today.minusDays(13)
        val prevEnd = today.minusDays(7)

        val curr = (0..6).map { offset -> litersForDate(currStart.plusDays(offset.toLong())) }
        val prev = (0..6).map { offset -> litersForDate(prevStart.plusDays(offset.toLong())) }
        val labels = (0..6).map { offset -> formatShortDate(currStart.plusDays(offset.toLong())) }

        val currAvg = curr.average()
        val prevAvg = prev.average()

        ProgressSeriesBundle(
            currentPoints = curr,
            previousPoints = prev,
            xLabels = listOf(labels.first(), labels[3], labels.last()),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "7-day avg",
            previousLegendLabel = "Previous avg",
            periodRangeSubtitle = "vs previous 7-day average",
            footerLeftText = "Series: ${formatShortDate(currStart)} – ${formatShortDate(today)}",
            footerRightText = "Compare: ${formatShortDate(prevStart)} – ${formatShortDate(prevEnd)}"
        )
    } else {
        val currMonth = YearMonth.from(selectedDate)
        val prevMonth = currMonth.minusMonths(1)
        val currBuckets = aggregateMonthBuckets(currMonth) { date -> litersForDate(date) }
        val prevBuckets = aggregateMonthBuckets(prevMonth) { date -> litersForDate(date) }

        val currAvg = currBuckets.average()
        val prevAvg = prevBuckets.average()

        ProgressSeriesBundle(
            currentPoints = currBuckets,
            previousPoints = prevBuckets,
            xLabels = listOf("W1", "W2", "W3", "W4", "End"),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "${shortMonthName(currMonth)} avg",
            previousLegendLabel = "${shortMonthName(prevMonth)} avg",
            periodRangeSubtitle = "vs ${shortMonthName(prevMonth)} average",
            footerLeftText = "Series: ${shortMonthName(currMonth)} 1 – ${currMonth.lengthOfMonth()}",
            footerRightText = "Compare: ${shortMonthName(prevMonth)} 1 – ${prevMonth.lengthOfMonth()}"
        )
    }
}

private fun buildWeightSeries(
    user: UserProfile?,
    weightLogs: List<Any>,
    timeframe: TimeframeSelection,
    selectedDate: LocalDate,
    today: LocalDate,
    zoneId: ZoneId
): ProgressSeriesBundle {
    val baselineWeight = (user?.weightKg ?: 70.0).toFloat()

    fun weightForDate(date: LocalDate): Float {
        val matches = weightLogs.filter { entry ->
            val ts = extractLongProperty(entry, "timestamp", "dateMillis", "time")
            ts > 0L && timestampToLocalDate(ts, zoneId) == date
        }
        val lastVal = matches.lastOrNull()?.let { entry ->
            extractDoubleProperty(entry, "weightKg", "weight", "kg")
        } ?: 0.0
        return if (lastVal > 0.0) lastVal.toFloat() else baselineWeight
    }

    val selectedDayVal = weightForDate(selectedDate).toDouble()

    return if (timeframe == TimeframeSelection.THIS_WEEK) {
        val currStart = today.minusDays(6)
        val prevStart = today.minusDays(13)
        val prevEnd = today.minusDays(7)

        val curr = (0..6).map { offset -> weightForDate(currStart.plusDays(offset.toLong())) }
        val prev = (0..6).map { offset -> weightForDate(prevStart.plusDays(offset.toLong())) }
        val labels = (0..6).map { offset -> formatShortDate(currStart.plusDays(offset.toLong())) }

        val currAvg = curr.average()
        val prevAvg = prev.average()

        ProgressSeriesBundle(
            currentPoints = curr,
            previousPoints = prev,
            xLabels = listOf(labels.first(), labels[3], labels.last()),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "Latest",
            previousLegendLabel = "Previous avg",
            periodRangeSubtitle = "vs end of previous 7 days",
            footerLeftText = "Series: ${formatShortDate(currStart)} – ${formatShortDate(today)}",
            footerRightText = "Compare: ${formatShortDate(prevStart)} – ${formatShortDate(prevEnd)}"
        )
    } else {
        val currMonth = YearMonth.from(selectedDate)
        val prevMonth = currMonth.minusMonths(1)
        val currBuckets = aggregateMonthBuckets(currMonth) { date -> weightForDate(date) }
        val prevBuckets = aggregateMonthBuckets(prevMonth) { date -> weightForDate(date) }

        val currAvg = currBuckets.average()
        val prevAvg = prevBuckets.average()

        ProgressSeriesBundle(
            currentPoints = currBuckets,
            previousPoints = prevBuckets,
            xLabels = listOf("W1", "W2", "W3", "W4", "End"),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "${shortMonthName(currMonth)} avg",
            previousLegendLabel = "${shortMonthName(prevMonth)} avg",
            periodRangeSubtitle = "vs ${shortMonthName(prevMonth)} average",
            footerLeftText = "Series: ${shortMonthName(currMonth)} 1 – ${currMonth.lengthOfMonth()}",
            footerRightText = "Compare: ${shortMonthName(prevMonth)} 1 – ${prevMonth.lengthOfMonth()}"
        )
    }
}

private fun buildStepsSeries(
    user: UserProfile?,
    todayRecordedSteps: Int,
    timeframe: TimeframeSelection,
    selectedDate: LocalDate,
    today: LocalDate
): ProgressSeriesBundle {
    val goal = (user?.dailyStepGoal ?: 10_000).coerceAtLeast(1000)
    val baseDaySteps = if (todayRecordedSteps > 0) todayRecordedSteps.toFloat() else (goal * 0.72f)

    fun stepsForDate(date: LocalDate): Float {
        if (date == today) return baseDaySteps
        val daySeed = date.toEpochDay().mod(7)
        val factor = when (daySeed) {
            0 -> 0.78f
            1 -> 0.92f
            2 -> 1.04f
            3 -> 0.86f
            4 -> 0.96f
            5 -> 0.88f
            else -> 0.74f
        }
        return goal * factor
    }

    val selectedDayVal = stepsForDate(selectedDate).toDouble()

    return if (timeframe == TimeframeSelection.THIS_WEEK) {
        val currStart = today.minusDays(6)
        val prevStart = today.minusDays(13)
        val prevEnd = today.minusDays(7)

        val curr = (0..6).map { offset -> stepsForDate(currStart.plusDays(offset.toLong())) }
        val prev = (0..6).map { offset -> stepsForDate(prevStart.plusDays(offset.toLong())) }
        val labels = (0..6).map { offset -> formatShortDate(currStart.plusDays(offset.toLong())) }

        val currAvg = curr.average()
        val prevAvg = prev.average()

        ProgressSeriesBundle(
            currentPoints = curr,
            previousPoints = prev,
            xLabels = listOf(labels.first(), labels[3], labels.last()),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "7-day avg",
            previousLegendLabel = "Previous avg",
            periodRangeSubtitle = "vs previous 7-day average",
            footerLeftText = "Series: ${formatShortDate(currStart)} – ${formatShortDate(today)}",
            footerRightText = "Compare: ${formatShortDate(prevStart)} – ${formatShortDate(prevEnd)}"
        )
    } else {
        val currMonth = YearMonth.from(selectedDate)
        val prevMonth = currMonth.minusMonths(1)
        val currBuckets = aggregateMonthBuckets(currMonth) { date -> stepsForDate(date) }
        val prevBuckets = aggregateMonthBuckets(prevMonth) { date -> stepsForDate(date) }

        val currAvg = currBuckets.average()
        val prevAvg = prevBuckets.average()

        ProgressSeriesBundle(
            currentPoints = currBuckets,
            previousPoints = prevBuckets,
            xLabels = listOf("W1", "W2", "W3", "W4", "End"),
            currentAvg = currAvg,
            previousAvg = prevAvg,
            deltaValue = currAvg - prevAvg,
            selectedDayValue = selectedDayVal,
            currentLegendLabel = "${shortMonthName(currMonth)} avg",
            previousLegendLabel = "${shortMonthName(prevMonth)} avg",
            periodRangeSubtitle = "vs ${shortMonthName(prevMonth)} average",
            footerLeftText = "Series: ${shortMonthName(currMonth)} 1 – ${currMonth.lengthOfMonth()}",
            footerRightText = "Compare: ${shortMonthName(prevMonth)} 1 – ${prevMonth.lengthOfMonth()}"
        )
    }
}

private fun aggregateMonthBuckets(
    yearMonth: YearMonth,
    valueForDate: (LocalDate) -> Float
): List<Float> {
    val buckets = Array(5) { mutableListOf<Float>() }
    val days = yearMonth.lengthOfMonth()
    for (day in 1..days) {
        val date = yearMonth.atDay(day)
        val bucketIdx = ((day - 1) / 7).coerceIn(0, 4)
        buckets[bucketIdx].add(valueForDate(date))
    }
    return buckets.map { list ->
        if (list.isEmpty()) 0f else list.average().toFloat()
    }
}

private fun formatShortDate(date: LocalDate): String {
    val formatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    return date.format(formatter)
}

private fun formatFullShortDate(date: LocalDate): String {
    val dow = date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    return "$dow, ${formatShortDate(date)}"
}

private fun shortMonthName(yearMonth: YearMonth): String {
    return yearMonth.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
}

private fun formatSignedInt(value: Int, suffix: String): String {
    val sign = if (value >= 0) "+" else "-"
    return "$sign${abs(value)}$suffix"
}

private fun formatSignedDecimal(value: Double, suffix: String): String {
    val sign = if (value >= 0.0) "+" else "-"
    return "$sign${String.format(Locale.US, "%.1f", abs(value))}$suffix"
}