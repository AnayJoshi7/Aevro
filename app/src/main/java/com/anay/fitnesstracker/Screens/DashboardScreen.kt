package com.anay.fitnesstracker.Screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.anay.fitnesstracker.R
import com.anay.fitnesstracker.Routes
import com.anay.fitnesstracker.data.StepSensorManager
import com.anay.fitnesstracker.data.UserProfile
import com.anay.fitnesstracker.data.WorkoutScheduleHelper
import com.anay.fitnesstracker.data.viewmodel.FitnessViewModel
import com.anay.fitnesstracker.ui.theme.GlassCard
import com.anay.fitnesstracker.ui.theme.OneplusSlate
import com.anay.fitnesstracker.ui.theme.PrimaryGreen
import com.anay.fitnesstracker.ui.theme.SfProRounded
import com.anay.fitnesstracker.ui.theme.TextMuted
import com.anay.fitnesstracker.ui.theme.TextWhite
import com.anay.fitnesstracker.ui.theme.appBackgroundGradient
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private val AccentBlue = Color(0xFF0673cb)

private data class SwitchableWorkoutOption(
    val id: String,
    val title: String,
    val exercises: List<String>,
    val isCustom: Boolean,
    val dayLabel: String = ""
)

@Composable
fun DashboardScreen(
    onNavigate: (String) -> Unit,
    onNavigateMealLog: () -> Unit,
    fitnessViewModel: FitnessViewModel
) {
    val hazeState = rememberHazeState()
    val context = LocalContext.current

    val user by fitnessViewModel.currentUser.collectAsState()
    val calorieTarget = user?.dailyCalorieGoal ?: 2400

    val todayDate = LocalDate.now()
    val systemZone = remember { ZoneId.systemDefault() }

    val defaultTodayWorkout = remember(user, todayDate) {
        WorkoutScheduleHelper.getTodayWorkout(user)
    }
    val defaultTodayTitle = remember(defaultTodayWorkout) {
        extractWorkoutTitle(defaultTodayWorkout).ifBlank { "Push Day" }
    }
    val defaultTodayRoute = remember(defaultTodayWorkout) {
        extractWorkoutRoute(defaultTodayWorkout) ?: Routes.LOG_WORKOUT
    }

    // Build deduplicated list of available workouts (User Custom + Default Onboarding Generated)
    val availableWorkouts = remember(user, defaultTodayWorkout) {
        buildAvailableWorkoutOptions(user = user, defaultTodayWorkout = defaultTodayWorkout)
    }

    // Date-scoped override for the current calendar day (resets automatically tomorrow)
    val savedOverrideTitle = remember(context, user?.username, todayDate) {
        WorkoutDayOverrideStore.getTodayOverrideTitle(context, user?.username)
    }
    val effectiveTodayTitle = savedOverrideTitle ?: defaultTodayTitle

    // Tracks which workout option is currently active on Today's Workout card
    var selectedWorkoutId by remember(todayDate, availableWorkouts, savedOverrideTitle) {
        val targetTitle = savedOverrideTitle ?: defaultTodayTitle
        val initialMatch = availableWorkouts.firstOrNull { opt ->
            opt.title.equals(targetTitle, ignoreCase = true)
        } ?: availableWorkouts.firstOrNull()
        mutableStateOf(initialMatch?.id ?: "")
    }

    val activeWorkoutOption = remember(availableWorkouts, selectedWorkoutId, effectiveTodayTitle, user) {
        availableWorkouts.firstOrNull { it.id == selectedWorkoutId }
            ?: availableWorkouts.firstOrNull { it.title.equals(effectiveTodayTitle, ignoreCase = true) }
            ?: availableWorkouts.firstOrNull()
            ?: SwitchableWorkoutOption(
                id = "default_today",
                title = effectiveTodayTitle,
                exercises = WorkoutScheduleHelper.getTodayExercises(user),
                isCustom = false
            )
    }

    // Load & observe daily workout/rest timer totals
    LaunchedEffect(user?.username, todayDate) {
        WorkoutTimerManager.loadDailyStats(context, user?.username)
    }
    val dailyTimerStats by WorkoutTimerManager.dailyStats.collectAsState()

    val workoutTimeMins = remember(dailyTimerStats.totalWorkoutSeconds) {
        val secs = dailyTimerStats.totalWorkoutSeconds
        if (secs in 1..59) 1 else (secs / 60).toInt()
    }
    val restTimeMins = remember(dailyTimerStats.totalRestSeconds) {
        val secs = dailyTimerStats.totalRestSeconds
        if (secs in 1..59) 1 else (secs / 60).toInt()
    }

    // Dialog & Expansion states
    var showWaterDialog by remember { mutableStateOf(false) }
    var showWeightDialog by remember { mutableStateOf(false) }
    var todayWorkoutExpanded by remember { mutableStateOf(false) }
    var switchDropdownExpanded by remember { mutableStateOf(false) }
    var completedWorkoutExpanded by remember { mutableStateOf(false) }

    // ---------- Activity recognition permission ----------

    val permissionPrefs = remember(context) {
        context.getSharedPreferences(
            "app_permission_prefs",
            Context.MODE_PRIVATE
        )
    }

    var activityPermissionGranted by remember(context) {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACTIVITY_RECOGNITION
                    ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        activityPermissionGranted = granted

        permissionPrefs.edit()
            .putBoolean("activity_permission_prompted", true)
            .apply()
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasPromptedBefore = permissionPrefs.getBoolean(
                "activity_permission_prompted",
                false
            )

            if (!activityPermissionGranted && !hasPromptedBefore) {
                permissionLauncher.launch(
                    Manifest.permission.ACTIVITY_RECOGNITION
                )
            }
        }
    }

    // ---------- Step tracking ----------

    val stepSensorManager = remember(context) {
        StepSensorManager(context)
    }

    val currentSteps by stepSensorManager.todaySteps.collectAsState()

    DisposableEffect(stepSensorManager, activityPermissionGranted) {
        if (activityPermissionGranted) {
            stepSensorManager.startListening()
        }

        onDispose {
            stepSensorManager.stopListening()
        }
    }

    val stepGoal = user?.dailyStepGoal ?: 10_000

    val stepsFraction by remember(stepGoal) {
        derivedStateOf { (currentSteps.toFloat() / stepGoal).coerceIn(0f, 1f) }
    }
    val stepsPercent by remember {
        derivedStateOf { (stepsFraction * 100).toInt() }
    }

    // ---------- Today's totals & Active Workout resolution ----------

    val startOfTodayMillis = remember(todayDate) {
        todayDate
            .atStartOfDay(systemZone)
            .toInstant()
            .toEpochMilli()
    }

    // Track local deletions per active workout for today
    var deletedExercisesByWorkout by remember(todayDate) {
        mutableStateOf(mapOf<String, Set<String>>())
    }

    val isViewingDefaultTodayWorkout = activeWorkoutOption.title.equals(
        effectiveTodayTitle,
        ignoreCase = true
    )

    val plannedExercises = remember(
        user,
        user?.todayCustomWorkoutList,
        activeWorkoutOption,
        isViewingDefaultTodayWorkout,
        todayDate,
        deletedExercisesByWorkout
    ) {
        val deletedForActive = deletedExercisesByWorkout[activeWorkoutOption.id].orEmpty()

        val baseList = if (isViewingDefaultTodayWorkout) {
            val savedCustom = user?.todayCustomWorkoutList.orEmpty()
            val wasModifiedToday = WorkoutTimerManager.isCustomWorkoutListModifiedToday(
                context = context,
                username = user?.username,
                workoutTitle = effectiveTodayTitle
            )
            val isSubsetOfToday = savedCustom.isNotEmpty() && savedCustom.all { item ->
                activeWorkoutOption.exercises.any { it.trim().equals(item.trim(), ignoreCase = true) }
            }
            if (savedCustom.isNotEmpty() && (wasModifiedToday || isSubsetOfToday)) {
                savedCustom
            } else {
                activeWorkoutOption.exercises
            }
        } else {
            activeWorkoutOption.exercises
        }

        baseList.filter { ex ->
            !deletedForActive.contains(ex.trim().lowercase())
        }
    }

    val completedExercisesList = remember(user?.loggedWorkouts, todayDate) {
        user?.loggedWorkouts
            ?.filter { workout ->
                val millis = if (workout.timestamp < 100_000_000_000L) {
                    workout.timestamp * 1000L
                } else {
                    workout.timestamp
                }
                val workoutDate = Instant.ofEpochMilli(millis).atZone(systemZone).toLocalDate()
                workoutDate == todayDate
            }
            ?.map { it.exerciseName.trim().lowercase() }
            ?.distinct() ?: emptyList()
    }

    val remainingExercises = remember(plannedExercises, completedExercisesList) {
        plannedExercises.filter { plan ->
            !completedExercisesList.contains(plan.trim().lowercase())
        }
    }

    val completedExercisesToday = completedExercisesList.size
    val targetExercisesToday = (completedExercisesToday + remainingExercises.size)
        .coerceAtLeast(plannedExercises.size)
        .coerceAtLeast(1)

    val workoutProgressFraction = (completedExercisesToday.toFloat() / targetExercisesToday).coerceIn(0f, 1f)
    val workoutProgressPercent = (workoutProgressFraction * 100).toInt()

    val handleRemoveExerciseFromActiveWorkout: (String) -> Unit = { exerciseToRemove ->
        val normalized = exerciseToRemove.trim().lowercase()
        val updatedSet = deletedExercisesByWorkout[activeWorkoutOption.id].orEmpty() + normalized
        deletedExercisesByWorkout = deletedExercisesByWorkout + (activeWorkoutOption.id to updatedSet)

        if (isViewingDefaultTodayWorkout) {
            WorkoutTimerManager.markCustomWorkoutListModifiedToday(
                context = context,
                username = user?.username,
                workoutTitle = effectiveTodayTitle
            )
            fitnessViewModel.removePlannedExerciseFromToday(exerciseToRemove)
        }
    }

    val totalCaloriesConsumedToday = remember(
        user?.meals,
        startOfTodayMillis
    ) {
        user?.meals
            ?.filter { it.timestamp >= startOfTodayMillis }
            ?.sumOf { it.calories } ?: 0
    }

    val caloriesFraction = if (calorieTarget > 0) {
        (totalCaloriesConsumedToday.toFloat() / calorieTarget).coerceIn(0f, 1f)
    } else {
        0f
    }

    val caloriesPercent = (caloriesFraction * 100).toInt()

    // ---------- Water calculations ----------
    val todayWaterMl = remember(user?.waterLogs, startOfTodayMillis) {
        user?.waterLogs?.filter { it.timestamp >= startOfTodayMillis }?.sumOf { it.amountMl } ?: 0
    }
    val todayWaterLiters = todayWaterMl / 1000.0
    val waterGoalLiters = user?.dailyWaterGoalLiters ?: 4.0
    val waterFraction = (todayWaterLiters / waterGoalLiters).toFloat().coerceIn(0f, 1f)
    val waterPercent = (waterFraction * 100).toInt()

    // ---------- Weight calculations ----------
    val currentWeight = user?.weightKg ?: 70.0
    val lastWeekWeight = user?.lastWeekEndWeightKg ?: currentWeight
    val weightDiff = currentWeight - lastWeekWeight
    val weightDiffText = when {
        weightDiff > 0 -> "+${String.format(Locale.US, "%.1f", weightDiff)} kg than last week"
        weightDiff < 0 -> "-${String.format(Locale.US, "%.1f", -weightDiff)} kg than last week"
        else -> "Same as last week"
    }

    // ---------- Screen ----------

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
                .statusBarsPadding()
                .hazeSource(state = hazeState)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(22.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(top = 28.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Text(
                    text = "Greetings, ${
                        user?.name?.ifBlank { "Anay" } ?: "Anay"
                    } 👋",
                    color = Color(0XFFFFFFFF),
                    fontFamily = OneplusSlate,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(4.dp))

                SectionTitle("Today’s Workout")

                WorkoutCardTop(
                    hazeState = hazeState,
                    activeWorkout = activeWorkoutOption,
                    workoutOptions = availableWorkouts,
                    exerciseCount = "${plannedExercises.size} Exercises",
                    exercises = plannedExercises,
                    isExpanded = todayWorkoutExpanded,
                    isSwitchDropdownOpen = switchDropdownExpanded,
                    onToggleExpand = { todayWorkoutExpanded = !todayWorkoutExpanded },
                    onToggleSwitchDropdown = { switchDropdownExpanded = !switchDropdownExpanded },
                    onSelectWorkoutOption = { chosen ->
                        selectedWorkoutId = chosen.id
                        switchDropdownExpanded = false
                        WorkoutDayOverrideStore.saveTodayOverride(
                            context = context,
                            username = user?.username,
                            title = chosen.title
                        )
                    },
                    onDeleteExercise = handleRemoveExerciseFromActiveWorkout,
                    onStartClick = {
                        onNavigate(defaultTodayRoute)
                    }
                )

                Spacer(modifier = Modifier.height(4.dp))

                // 2. TODAY'S PROGRESS SECTION
                SectionTitle("Today’s Progress")

                TodayProgressCard(
                    hazeState = hazeState,
                    completed = completedExercisesToday,
                    fraction = workoutProgressFraction,
                    percent = workoutProgressPercent,
                    workoutTimeMins = workoutTimeMins,
                    restTimeMins = restTimeMins,
                    remainingExercises = remainingExercises,
                    isExpanded = completedWorkoutExpanded,
                    onToggleExpand = { completedWorkoutExpanded = !completedWorkoutExpanded },
                    onDeleteRemainingExercise = handleRemoveExerciseFromActiveWorkout
                )

                CaloriesCard(
                    hazeState = hazeState,
                    consumed = totalCaloriesConsumedToday,
                    target = calorieTarget,
                    fraction = caloriesFraction,
                    percent = caloriesPercent,
                    onClick = onNavigateMealLog
                )

                StepsCard(
                    hazeState = hazeState,
                    steps = currentSteps,
                    target = stepGoal,
                    fraction = stepsFraction,
                    percent = stepsPercent
                )

                // 3. WATER INTAKE CARD
                WaterIntakeCard(
                    hazeState = hazeState,
                    liters = todayWaterLiters,
                    goalLiters = waterGoalLiters,
                    fraction = waterFraction,
                    percent = waterPercent,
                    onLogClick = { showWaterDialog = true }
                )

                // 4. WEIGHT CARD
                WeightMetricCard(
                    hazeState = hazeState,
                    weightKg = currentWeight,
                    diffText = weightDiffText,
                    onLogClick = { showWeightDialog = true }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    color = Color.White.copy(alpha = 0.5f),
                    thickness = 1.dp
                )

                Spacer(modifier = Modifier.height(110.dp))
            }
        }
    }

    // Water Quick-Log Dialog
    if (showWaterDialog) {
        WaterLogDialog(
            hazeState = hazeState,
            onDismiss = { showWaterDialog = false },
            onAddWater = { ml ->
                fitnessViewModel.logWater(ml)
                showWaterDialog = false
            }
        )
    }

    // Weight Quick-Log Dialog
    if (showWeightDialog) {
        WeightLogDialog(
            hazeState = hazeState,
            currentWeight = currentWeight,
            onDismiss = { showWeightDialog = false },
            onSaveWeight = { wt ->
                fitnessViewModel.logWeight(wt)
                showWeightDialog = false
            }
        )
    }
}

// ---------- Workout Info & Options Helpers ----------

private fun extractWorkoutTitle(workoutInfo: Any?): String {
    if (workoutInfo == null) return ""
    return try {
        val getter = workoutInfo.javaClass.methods.firstOrNull {
            it.name == "getTitle" && it.parameterCount == 0
        }
        (getter?.invoke(workoutInfo) as? String)?.trim().orEmpty()
    } catch (_: Exception) {
        ""
    }
}

private fun extractWorkoutRoute(workoutInfo: Any?): String? {
    if (workoutInfo == null) return null
    return try {
        val getter = workoutInfo.javaClass.methods.firstOrNull {
            it.name == "getRoute" && it.parameterCount == 0
        }
        getter?.invoke(workoutInfo) as? String
    } catch (_: Exception) {
        null
    }
}

private fun isRestDayWorkout(title: String): Boolean {
    val clean = title.trim().lowercase()
    return clean == "rest" || clean == "rest day" || clean.startsWith("rest ") || clean.contains("recovery")
}

private fun buildAvailableWorkoutOptions(
    user: UserProfile?,
    defaultTodayWorkout: Any?
): List<SwitchableWorkoutOption> {
    val options = mutableListOf<SwitchableWorkoutOption>()
    val seenTitles = mutableSetOf<String>()

    // 1. User-created custom schedule workouts first
    user?.customSchedule
        ?.filter { it.muscleGroup.isNotBlank() }
        ?.forEach { day ->
            val titleTrimmed = day.muscleGroup.trim()
            val key = titleTrimmed.lowercase()
            if (seenTitles.add(key)) {
                val exList = if (isRestDayWorkout(titleTrimmed)) {
                    emptyList()
                } else {
                    day.exercises
                }
                options.add(
                    SwitchableWorkoutOption(
                        id = "custom_${day.dayName.lowercase()}_$key",
                        title = titleTrimmed,
                        exercises = exList,
                        isCustom = true,
                        dayLabel = day.dayName.take(3)
                    )
                )
            }
        }

    // 2. Default onboarding-generated workouts based on frequency (skip if same workout title already exists)
    val defaultWorkouts = getDefaultWorkoutsForUser(user = user, defaultTodayWorkout = defaultTodayWorkout)
    defaultWorkouts.forEach { preset ->
        val key = preset.title.trim().lowercase()
        if (seenTitles.add(key)) {
            val sanitizedPreset = if (isRestDayWorkout(preset.title)) {
                preset.copy(exercises = emptyList())
            } else {
                preset
            }
            options.add(sanitizedPreset)
        }
    }

    return options
}

private fun getDefaultWorkoutsForUser(
    user: UserProfile?,
    defaultTodayWorkout: Any?
): List<SwitchableWorkoutOption> {
    val todayExercises = WorkoutScheduleHelper.getTodayExercises(user)
    val defaultTitle = extractWorkoutTitle(defaultTodayWorkout)

    val presets = when (user?.workoutFrequency) {
        "3 Days a Week" -> listOf(
            SwitchableWorkoutOption(
                id = "default_full_body",
                title = "Full Body",
                exercises = listOf("Squats", "Bench Press", "Bent-over Rows", "Overhead Press", "Barbell Curls"),
                isCustom = false
            )
        )
        "4 Days a Week" -> listOf(
            SwitchableWorkoutOption(
                id = "default_upper_body",
                title = "Upper Body",
                exercises = listOf("Incline Bench Press", "Pull-Ups", "Dumbbell Shoulder Press", "Cable Rows", "Dips", "Bicep Curls"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_lower_body",
                title = "Lower Body",
                exercises = listOf("Squats", "Bulgarian Split Squats", "Calf Raises", "Leg Press", "Hanging Leg Raises"),
                isCustom = false
            )
        )
        "5 Days a Week" -> listOf(
            SwitchableWorkoutOption(
                id = "default_upper_body",
                title = "Upper Body",
                exercises = listOf("Incline Bench Press", "Pull-Ups", "Dumbbell Shoulder Press", "Cable Rows", "Dips", "Bicep Curls"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_lower_body",
                title = "Lower Body",
                exercises = listOf("Squats", "Bulgarian Split Squats", "Calf Raises", "Leg Press", "Hanging Leg Raises"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_push_day",
                title = "Push Day",
                exercises = listOf("Flat Bench Press", "Incline Dumbbell Press", "Overhead Press", "Lateral Raises", "Tricep Pushdowns"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_pull_day",
                title = "Pull Day",
                exercises = listOf("Deadlifts", "Lat Pulldown", "Barbell Row", "Face Pulls", "Bicep Curls"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_leg_day",
                title = "Leg Day",
                exercises = listOf("Barbell Squats", "Romanian Deadlift", "Leg Press", "Leg Extensions", "Calf Raises"),
                isCustom = false
            )
        )
        else -> listOf(
            SwitchableWorkoutOption(
                id = "default_push_day",
                title = "Push Day",
                exercises = listOf("Flat Bench Press", "Incline Dumbbell Press", "Overhead Press", "Lateral Raises", "Tricep Pushdowns"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_pull_day",
                title = "Pull Day",
                exercises = listOf("Deadlifts", "Lat Pulldown", "Barbell Row", "Face Pulls", "Bicep Curls"),
                isCustom = false
            ),
            SwitchableWorkoutOption(
                id = "default_leg_day",
                title = "Leg Day",
                exercises = listOf("Barbell Squats", "Romanian Deadlift", "Leg Press", "Leg Extensions", "Calf Raises"),
                isCustom = false
            )
        )
    }

    val result = presets.toMutableList()
    if (defaultTitle.isNotBlank() &&
        result.none { it.title.equals(defaultTitle, ignoreCase = true) }
    ) {
        result.add(
            0,
            SwitchableWorkoutOption(
                id = "default_today_${defaultTitle.lowercase()}",
                title = defaultTitle,
                exercises = todayExercises,
                isCustom = false,
                dayLabel = "Today"
            )
        )
    }
    return result
}

object WorkoutDayOverrideStore {
    private const val PREFS_NAME = "workout_timer_stats_prefs"
    private const val KEY_OVERRIDE_DATE = "day_override_date"
    private const val KEY_OVERRIDE_TITLE = "day_override_title"

    fun saveTodayOverride(context: Context, username: String?, title: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userKey = username?.trim()?.lowercase().orEmpty()
        prefs.edit()
            .putString("${userKey}_$KEY_OVERRIDE_DATE", LocalDate.now().toString())
            .putString("${userKey}_$KEY_OVERRIDE_TITLE", title.trim())
            .apply()
    }

    fun getTodayOverrideTitle(context: Context, username: String?): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userKey = username?.trim()?.lowercase().orEmpty()
        val today = LocalDate.now().toString()
        val savedDate = prefs.getString("${userKey}_$KEY_OVERRIDE_DATE", "")
        if (savedDate != today) return null
        return prefs.getString("${userKey}_$KEY_OVERRIDE_TITLE", null)?.takeIf { it.isNotBlank() }
    }
}

// ---------- Shared heading ----------

@Composable
private fun SectionTitle(
    title: String
) {
    Text(
        text = title,
        color = TextWhite,
        fontSize = 21.sp,
        fontFamily = OneplusSlate,
        fontWeight = FontWeight.Bold
    )
}

// ---------- Shared progress indicator ----------

@Composable
private fun GlassProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier
) {
    val safeFraction = if (fraction.isFinite()) {
        fraction.coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .height(8.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.10f))
    ) {
        if (safeFraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safeFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(PrimaryGreen)
            )
        }
    }
}

// ---------- Shared percentage pill ----------

@Composable
private fun ProgressPill(
    percent: Int
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${percent.coerceIn(0, 100)}%",
            color = AccentBlue,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

// ---------- Action Start / Log Pill ----------

@Composable
private fun ActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = AccentBlue,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

// ---------- Switch Pill Button ----------

@Composable
private fun SwitchWorkoutPill(
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Default.SwapHoriz,
            contentDescription = "Switch workout",
            tint = AccentBlue,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "Switch",
            color = AccentBlue,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Icon(
            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = AccentBlue,
            modifier = Modifier.size(16.dp)
        )
    }
}

// ---------- Reusable metric card ----------

@Composable
private fun DashboardMetricCard(
    hazeState: HazeState,
    title: String,
    value: String,
    supportingText: String,
    fraction: Float,
    percent: Int,
    modifier: Modifier = Modifier,
    footer: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        hazeState = hazeState,
        blurRadius = 40.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = title,
                    color = TextWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )

                ProgressPill(percent)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = value,
                        color = TextWhite,
                        fontSize = 36.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = supportingText,
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }

                trailing?.invoke()
            }

            GlassProgressBar(
                fraction = fraction,
                modifier = Modifier.fillMaxWidth()
            )

            footer?.let {
                Text(
                    text = it,
                    color = TextMuted,
                    fontSize = 12.sp
                )
            }
        }
    }
}

// ---------- Top Today's Workout Card (with Switch Dropdown & Animated Expansion) ----------

@Composable
private fun WorkoutCardTop(
    hazeState: HazeState,
    activeWorkout: SwitchableWorkoutOption,
    workoutOptions: List<SwitchableWorkoutOption>,
    exerciseCount: String,
    exercises: List<String>,
    isExpanded: Boolean,
    isSwitchDropdownOpen: Boolean,
    onToggleExpand: () -> Unit,
    onToggleSwitchDropdown: () -> Unit,
    onSelectWorkoutOption: (SwitchableWorkoutOption) -> Unit,
    onDeleteExercise: (String) -> Unit,
    onStartClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        hazeState = hazeState,
        blurRadius = 40.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = activeWorkout.title,
                        transitionSpec = {
                            (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 })
                                .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 3 })
                        },
                        label = "activeWorkoutTitleAnim"
                    ) { titleText ->
                        Text(
                            text = titleText,
                            color = TextWhite,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(onClick = onToggleExpand)
                    ) {
                        AnimatedContent(
                            targetState = exerciseCount,
                            transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(140))) },
                            label = "exerciseCountAnim"
                        ) { countText ->
                            Text(
                                text = countText,
                                color = TextMuted,
                                fontSize = 14.sp
                            )
                        }
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = "Expand",
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionPill(
                        text = "Start",
                        onClick = onStartClick
                    )

                    SwitchWorkoutPill(
                        isExpanded = isSwitchDropdownOpen,
                        onClick = onToggleSwitchDropdown
                    )
                }
            }

            // Switch Workout Dropdown List
            AnimatedVisibility(
                visible = isSwitchDropdownOpen,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(vertical = 6.dp)
                ) {
                    workoutOptions.forEachIndexed { idx, option ->
                        val isSelected = option.id == activeWorkout.id
                        val tagLabel = when {
                            option.isCustom && option.dayLabel.isNotBlank() -> "Custom · ${option.dayLabel}"
                            option.isCustom -> "Custom"
                            else -> "Default"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectWorkoutOption(option) }
                                .background(
                                    if (isSelected) AccentBlue.copy(alpha = 0.16f)
                                    else Color.Transparent
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    color = if (isSelected) AccentBlue else TextWhite,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                )
                                Text(
                                    text = "$tagLabel · ${option.exercises.size} Exercises",
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                            }

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = AccentBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (idx < workoutOptions.lastIndex) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.08f),
                                thickness = 0.6.dp,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            }

            // Expandable Exercise List for Active Workout
            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (exercises.isEmpty()) {
                        Text(
                            text = "No exercises scheduled for this workout.",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    } else {
                        exercises.forEachIndexed { index, ex ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${index + 1}. $ex",
                                    color = TextWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = Color(0xFFFF5252),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onDeleteExercise(ex) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Workout completion ----------

@Composable
private fun TodayProgressCard(
    hazeState: HazeState,
    completed: Int,
    fraction: Float,
    percent: Int,
    workoutTimeMins: Int,
    restTimeMins: Int,
    remainingExercises: List<String>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onDeleteRemainingExercise: (String) -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        hazeState = hazeState,
        blurRadius = 40.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Workouts Completed",
                    color = TextWhite,
                    fontFamily = SfProRounded,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )

                ProgressPill(percent)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = completed.toString(),
                        color = TextWhite,
                        fontSize = 40.sp,
                        lineHeight = 44.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(onClick = onToggleExpand)
                    ) {
                        Text(
                            text = "${remainingExercises.size} remaining",
                            color = TextMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = "Expand remaining",
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Total Workout Time & Rest Time Summary
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Time : $workoutTimeMins mins",
                        color = TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Rest : $restTimeMins mins",
                        color = TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (remainingExercises.isEmpty()) {
                        Text(
                            text = "All exercises completed for today!",
                            color = PrimaryGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        remainingExercises.forEachIndexed { index, rem ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${index + 1}. $rem",
                                    color = TextWhite,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = Color(0xFFFF5252),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onDeleteRemainingExercise(rem) }
                                )
                            }
                        }
                    }
                }
            }

            GlassProgressBar(
                fraction = fraction,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------- Calories ----------

@Composable
private fun CaloriesCard(
    hazeState: HazeState,
    consumed: Int,
    target: Int,
    fraction: Float,
    percent: Int,
    onClick: () -> Unit
) {
    DashboardMetricCard(
        modifier = Modifier.clickable(onClick = onClick),
        hazeState = hazeState,
        title = "Calories",
        value = consumed.toString(),
        supportingText = "of $target kcal",
        fraction = fraction,
        percent = percent,
        footer = if (consumed > target) {
            "${consumed - target} kcal over goal · Tap to log meals"
        } else {
            "${target - consumed} kcal remaining · Tap to log meals"
        },
        trailing = {
            ArrowBadge()
        }
    )
}

// ---------- Steps ----------

@Composable
private fun StepsCard(
    hazeState: HazeState,
    steps: Int,
    target: Int,
    fraction: Float,
    percent: Int
) {
    DashboardMetricCard(
        hazeState = hazeState,
        title = "Steps",
        value = steps.toString(),
        supportingText = "of $target steps",
        fraction = fraction,
        percent = percent,
        footer = if (steps >= target) {
            "Daily step goal reached"
        } else {
            "${target - steps} remaining"
        },
        trailing = {
            Image(
                painter = painterResource(R.drawable.ic_sneakers),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                contentScale = ContentScale.Fit
            )
        }
    )
}

// ---------- Water Intake Card ----------

@Composable
private fun WaterIntakeCard(
    hazeState: HazeState,
    liters: Double,
    goalLiters: Double,
    fraction: Float,
    percent: Int,
    onLogClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        hazeState = hazeState,
        blurRadius = 40.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Water Intake",
                    color = TextWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )

                ProgressPill(percent)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", liters),
                        color = TextWhite,
                        fontSize = 36.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold
                    )

                    val remaining = (goalLiters - liters).coerceAtLeast(0.0)
                    Text(
                        text = "${String.format(Locale.US, "%.1f", remaining)} L remaining",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }

                ActionPill(
                    text = "Log",
                    onClick = onLogClick
                )
            }

            GlassProgressBar(
                fraction = fraction,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------- Weight Card ----------

@Composable
private fun WeightMetricCard(
    hazeState: HazeState,
    weightKg: Double,
    diffText: String,
    onLogClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        hazeState = hazeState,
        blurRadius = 40.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Weight",
                color = TextWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${String.format(Locale.US, "%.1f", weightKg)} Kg",
                        color = TextWhite,
                        fontSize = 36.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = diffText,
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }

                ActionPill(
                    text = "Log",
                    onClick = onLogClick
                )
            }
        }
    }
}

// ---------- Shared decorative arrow ----------

@Composable
private fun ArrowBadge() {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 1f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(18.dp)
        )
    }
}

// ---------- Dialogs ----------

@Composable
private fun WaterLogDialog(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    onAddWater: (Int) -> Unit
) {
    var customInput by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF000000))
                .border(1.dp, Color(0xFFFFFFFF).copy(0.18f), RoundedCornerShape(14.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Log Water Intake",
                color = PrimaryGreen,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(200, 250, 500).forEach { amount ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(PrimaryGreen.copy(alpha = 0.15f))
                            .clickable { onAddWater(amount) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+$amount ml",
                            color = PrimaryGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (customInput.isEmpty()) {
                    Text(
                        text = "Or enter custom ml",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = customInput,
                    onValueChange = { customInput = it },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    textStyle = TextStyle(
                        color = TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", color = TextWhite, fontSize = 14.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(PrimaryGreen)
                        .clickable {
                            val addVal = customInput.toIntOrNull() ?: 0
                            if (addVal > 0) onAddWater(addVal)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Add", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun WeightLogDialog(
    hazeState: HazeState,
    currentWeight: Double,
    onDismiss: () -> Unit,
    onSaveWeight: (Double) -> Unit
) {
    var inputWeight by remember { mutableStateOf(String.format(Locale.US, "%.1f", currentWeight)) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF000000))
                .border(1.dp, Color(0xFFFFFFFF).copy(0.18f), RoundedCornerShape(14.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Log Weight",
                color = PrimaryGreen,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0.25, 0.5, 1.0).forEach { delta ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(PrimaryGreen.copy(alpha = 0.15f))
                            .clickable {
                                val cur = inputWeight.toDoubleOrNull() ?: currentWeight
                                inputWeight = String.format(Locale.US, "%.2f", cur + delta)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+$delta kg",
                            color = PrimaryGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputWeight.isEmpty()) {
                    Text(
                        text = "Enter weight in kg",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = inputWeight,
                    onValueChange = { inputWeight = it },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    textStyle = TextStyle(
                        color = TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", color = TextWhite, fontSize = 14.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(PrimaryGreen)
                        .clickable {
                            val wt = inputWeight.toDoubleOrNull()
                            if (wt != null && wt > 0) onSaveWeight(wt)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Save", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}