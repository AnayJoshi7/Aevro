package com.anay.fitnesstracker.Screens

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.app.NotificationCompat
import com.anay.fitnesstracker.MainActivity
import com.anay.fitnesstracker.R
import com.anay.fitnesstracker.data.*
import com.anay.fitnesstracker.data.viewmodel.FitnessViewModel
import com.anay.fitnesstracker.ui.theme.OneplusSlate
import com.anay.fitnesstracker.ui.theme.appBackgroundGradient
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.anay.fitnesstracker.ui.theme.glassEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.round

private val CardDarkBg = Color(0x1AFFFFFF)
private val CardBorderColor = Color(0xFFFFFFFF).copy(alpha = 0.18f)
private val DropdownCardBg = Color(0xFF161719)
private val PillGrayBg = Color(0xFFAEB2B0)
private val PrimaryGreen = Color(0xFF0673cb)
private val TextWhite = Color(0xFFFFFFFF)

private const val KG_TO_LB = 2.20462262
private const val LB_TO_KG = 0.45359237

enum class WorkoutLogMode {
    WEIGHTS, CARDIO
}

enum class TimerPhase {
    IDLE, WORKOUT, REST
}

data class DailyTimerStats(
    val date: String = LocalDate.now().toString(),
    val totalWorkoutSeconds: Long = 0L,
    val totalRestSeconds: Long = 0L
)

// ---------- Weight Unit Helpers (Clean kg / lb separation + nearest integer conversion) ----------

private fun isWeightInLb(raw: String): Boolean =
    raw.contains("lb", ignoreCase = true)

private fun parseWeightNumber(raw: String): Double {
    val match = Regex("[-+]?\\d+(?:\\.\\d+)?").find(raw.trim())
    return match?.value?.toDoubleOrNull() ?: 0.0
}

private fun toCanonicalKgInt(raw: String): Int {
    val value = parseWeightNumber(raw)
    return if (isWeightInLb(raw)) round(value * LB_TO_KG).toInt() else round(value).toInt()
}

private fun formatStoredWeight(raw: String, isKg: Boolean): String {
    val numeric = parseWeightNumber(raw)
    val unit = if (isKg) "kg" else "lb"
    return "${round(numeric).toInt()} $unit"
}

private fun formatWeightForDisplay(raw: String): String {
    if (raw.isBlank()) return "0 kg"
    val isLb = isWeightInLb(raw)
    val value = round(parseWeightNumber(raw)).toInt()
    return "$value ${if (isLb) "lb" else "kg"}"
}

private fun convertStoredWeightForEditor(raw: String, targetIsKg: Boolean): String {
    if (raw.isBlank()) return ""
    val sourceIsLb = isWeightInLb(raw)
    val value = parseWeightNumber(raw)
    val converted = when {
        targetIsKg && sourceIsLb -> round(value * LB_TO_KG).toInt()
        !targetIsKg && !sourceIsLb -> round(value * KG_TO_LB).toInt()
        else -> round(value).toInt()
    }
    return converted.toString()
}

// ---------- Live / Promoted Workout Timer Notification ----------

object WorkoutTimerNotificationManager {
    const val CHANNEL_ID = "aevro_workout_timer_live"
    const val NOTIFICATION_ID = 4096

    const val ACTION_TOGGLE_PAUSE = "com.anay.fitnesstracker.action.TIMER_TOGGLE_PAUSE"
    const val ACTION_RESET = "com.anay.fitnesstracker.action.TIMER_RESET"
    const val ACTION_STOP = "com.anay.fitnesstracker.action.TIMER_STOP"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Workout Timer",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Live workout and rest timer with pause, reset, and stop controls"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun showOrUpdate(
        context: Context,
        phase: TimerPhase,
        activeSeconds: Long,
        workoutTitle: String = "Workout Timer"
    ) {
        if (phase == TimerPhase.IDLE) {
            cancel(context)
            return
        }

        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val contentIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = PendingIntent.getBroadcast(
            context,
            11,
            Intent(context, WorkoutTimerReceiver::class.java).apply { action = ACTION_TOGGLE_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val resetIntent = PendingIntent.getBroadcast(
            context,
            12,
            Intent(context, WorkoutTimerReceiver::class.java).apply { action = ACTION_RESET },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getBroadcast(
            context,
            13,
            Intent(context, WorkoutTimerReceiver::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isResting = phase == TimerPhase.REST
        val title = if (isResting) "Rest Time" else workoutTitle
        val statusText = if (isResting) "Resting • Tap to return" else "Workout active • Tap to return"
        val baseMillis = System.currentTimeMillis() - (activeSeconds * 1000L)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dumbbell)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setRequestPromotedOngoing(true)
            .setWhen(baseMillis)
            .setShowWhen(true)
            .setUsesChronometer(!isResting)
            .setChronometerCountDown(false)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(0, if (isResting) "Resume" else "Pause", pauseIntent)
            .addAction(0, "Reset", resetIntent)
            .addAction(0, "Stop", stopIntent)

        if (isResting) {
            val mins = activeSeconds / 60
            val secs = activeSeconds % 60
            builder.setShortCriticalText(String.format(Locale.US, "%d:%02d", mins, secs))
        }

        nm.notify(NOTIFICATION_ID, builder.build())
    }

    fun cancel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(NOTIFICATION_ID)
    }
}

class WorkoutTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        when (intent?.action) {
            WorkoutTimerNotificationManager.ACTION_TOGGLE_PAUSE -> {
                WorkoutTimerManager.togglePlayPause(appContext)
            }
            WorkoutTimerNotificationManager.ACTION_RESET -> {
                WorkoutTimerManager.resetSession(appContext)
            }
            WorkoutTimerNotificationManager.ACTION_STOP -> {
                WorkoutTimerManager.endSessionAndSave(appContext, WorkoutTimerManager.lastUsername)
            }
        }
    }
}

/**
 * Manages live Workout / Rest timer states, persists completed daily totals,
 * and syncs the Live Update / ongoing timer notification.
 */
object WorkoutTimerManager {
    private const val PREFS_NAME = "workout_timer_stats_prefs"
    private const val KEY_DATE = "stats_date"
    private const val KEY_WORKOUT_SECS = "total_workout_secs"
    private const val KEY_REST_SECS = "total_rest_secs"
    private const val KEY_CUSTOM_LIST_DATE = "custom_workout_list_date"
    private const val KEY_CUSTOM_LIST_TITLE = "custom_workout_list_title"

    private val _dailyStats = MutableStateFlow(DailyTimerStats())
    val dailyStats: StateFlow<DailyTimerStats> = _dailyStats.asStateFlow()

    var phase by mutableStateOf(TimerPhase.IDLE)
        private set
    var sessionWorkoutSeconds by mutableLongStateOf(0L)
        private set
    var currentRestSeconds by mutableLongStateOf(0L)
        private set
    var sessionTotalRestSeconds by mutableLongStateOf(0L)
        private set

    var lastUsername: String? = null
        private set
    var activeWorkoutTitle: String = "Workout Timer"
        private set

    private var appContext: Context? = null
    private var lastTickRealtime: Long = 0L
    private var ticksSinceNotificationSync: Int = 0

    fun attachSessionContext(context: Context, username: String?, workoutTitle: String? = null) {
        appContext = context.applicationContext
        if (username != null) lastUsername = username
        if (!workoutTitle.isNullOrBlank()) activeWorkoutTitle = workoutTitle
    }

    fun loadDailyStats(context: Context, username: String?) {
        attachSessionContext(context, username)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userKey = username?.trim()?.lowercase().orEmpty()
        val today = LocalDate.now().toString()
        val savedDate = prefs.getString("${userKey}_$KEY_DATE", "") ?: ""

        if (savedDate == today) {
            _dailyStats.value = DailyTimerStats(
                date = today,
                totalWorkoutSeconds = prefs.getLong("${userKey}_$KEY_WORKOUT_SECS", 0L),
                totalRestSeconds = prefs.getLong("${userKey}_$KEY_REST_SECS", 0L)
            )
        } else {
            _dailyStats.value = DailyTimerStats(date = today, totalWorkoutSeconds = 0L, totalRestSeconds = 0L)
        }
    }

    fun togglePlayPause(context: Context? = appContext) {
        context?.let { attachSessionContext(it, lastUsername) }
        lastTickRealtime = SystemClock.elapsedRealtime()
        ticksSinceNotificationSync = 0

        when (phase) {
            TimerPhase.IDLE -> phase = TimerPhase.WORKOUT
            TimerPhase.WORKOUT -> {
                phase = TimerPhase.REST
                currentRestSeconds = 0L
            }
            TimerPhase.REST -> phase = TimerPhase.WORKOUT
        }

        syncNotification()
    }

    fun resetSession(context: Context? = appContext) {
        context?.let { attachSessionContext(it, lastUsername) }
        lastTickRealtime = SystemClock.elapsedRealtime()
        ticksSinceNotificationSync = 0
        sessionWorkoutSeconds = 0L
        currentRestSeconds = 0L
        sessionTotalRestSeconds = 0L
        if (phase != TimerPhase.IDLE) {
            phase = TimerPhase.WORKOUT
        }
        syncNotification()
    }

    fun onTick() {
        if (phase == TimerPhase.IDLE) return
        val now = SystemClock.elapsedRealtime()
        val elapsedSecs = ((now - lastTickRealtime) / 1000L).coerceAtLeast(1L)
        lastTickRealtime = now

        if (phase == TimerPhase.WORKOUT) {
            sessionWorkoutSeconds += elapsedSecs
        } else if (phase == TimerPhase.REST) {
            currentRestSeconds += elapsedSecs
            sessionTotalRestSeconds += elapsedSecs
        }

        ticksSinceNotificationSync++
        if (ticksSinceNotificationSync >= 5) {
            ticksSinceNotificationSync = 0
            syncNotification()
        }
    }

    fun endSessionAndSave(context: Context, username: String?): Boolean {
        attachSessionContext(context, username)
        val hasRecordedTime = sessionWorkoutSeconds > 0L || sessionTotalRestSeconds > 0L || phase != TimerPhase.IDLE
        if (!hasRecordedTime) {
            WorkoutTimerNotificationManager.cancel(context)
            return false
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userKey = username?.trim()?.lowercase().orEmpty()
        val today = LocalDate.now().toString()
        val savedDate = prefs.getString("${userKey}_$KEY_DATE", "") ?: ""

        val prevWorkout = if (savedDate == today) prefs.getLong("${userKey}_$KEY_WORKOUT_SECS", 0L) else 0L
        val prevRest = if (savedDate == today) prefs.getLong("${userKey}_$KEY_REST_SECS", 0L) else 0L

        val newWorkoutTotal = prevWorkout + sessionWorkoutSeconds
        val newRestTotal = prevRest + sessionTotalRestSeconds

        prefs.edit()
            .putString("${userKey}_$KEY_DATE", today)
            .putLong("${userKey}_$KEY_WORKOUT_SECS", newWorkoutTotal)
            .putLong("${userKey}_$KEY_REST_SECS", newRestTotal)
            .apply()

        _dailyStats.value = DailyTimerStats(
            date = today,
            totalWorkoutSeconds = newWorkoutTotal,
            totalRestSeconds = newRestTotal
        )

        phase = TimerPhase.IDLE
        sessionWorkoutSeconds = 0L
        currentRestSeconds = 0L
        sessionTotalRestSeconds = 0L
        ticksSinceNotificationSync = 0
        WorkoutTimerNotificationManager.cancel(context)
        return true
    }

    private fun syncNotification() {
        val ctx = appContext ?: return
        val activeSecs = if (phase == TimerPhase.REST) currentRestSeconds else sessionWorkoutSeconds
        WorkoutTimerNotificationManager.showOrUpdate(
            context = ctx,
            phase = phase,
            activeSeconds = activeSecs,
            workoutTitle = activeWorkoutTitle
        )
    }

    fun markCustomWorkoutListModifiedToday(context: Context, username: String?, workoutTitle: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userKey = username?.trim()?.lowercase().orEmpty()
        prefs.edit()
            .putString("${userKey}_$KEY_CUSTOM_LIST_DATE", LocalDate.now().toString())
            .putString("${userKey}_$KEY_CUSTOM_LIST_TITLE", workoutTitle)
            .apply()
    }

    fun isCustomWorkoutListModifiedToday(context: Context, username: String?, workoutTitle: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userKey = username?.trim()?.lowercase().orEmpty()
        val savedDate = prefs.getString("${userKey}_$KEY_CUSTOM_LIST_DATE", "")
        val savedTitle = prefs.getString("${userKey}_$KEY_CUSTOM_LIST_TITLE", "")
        return savedDate == LocalDate.now().toString() && savedTitle == workoutTitle
    }
}

@Composable
fun LogWorkoutScreen(
    viewModel: FitnessViewModel,
    onBack: () -> Unit
) {
    val hazeState = rememberHazeState()

    val context = LocalContext.current
    val user by viewModel.currentUser.collectAsState()
    val allLogged = user?.loggedWorkouts ?: emptyList()

    val todayWorkout = remember(user?.workoutFrequency, user?.workoutSplit, user?.customSchedule) {
        WorkoutScheduleHelper.getTodayWorkout(user)
    }
    val currentWorkoutCategory = todayWorkout.title

    LaunchedEffect(context, user?.username, currentWorkoutCategory) {
        WorkoutTimerManager.attachSessionContext(context, user?.username, currentWorkoutCategory)
    }

    // Tick coroutine for active Workout / Rest timer
    LaunchedEffect(WorkoutTimerManager.phase) {
        while (WorkoutTimerManager.phase != TimerPhase.IDLE) {
            delay(1000L)
            WorkoutTimerManager.onTick()
        }
    }

    val todayDate = remember { LocalDate.now() }
    val systemZone = remember { ZoneId.systemDefault() }

    val todayLogged = remember(allLogged, todayDate) {
        allLogged.filter { workout ->
            val millis = if (workout.timestamp < 100_000_000_000L) {
                workout.timestamp * 1000L
            } else {
                workout.timestamp
            }
            val workoutDate = Instant.ofEpochMilli(millis).atZone(systemZone).toLocalDate()
            workoutDate == todayDate
        }
    }

    var logMode by remember { mutableStateOf(WorkoutLogMode.WEIGHTS) }
    var selectedExercise by remember { mutableStateOf("") }
    var dropdownExpanded by remember { mutableStateOf(false) }
    var isKg by remember { mutableStateOf(true) }

    var cardioDurationMins by remember { mutableStateOf("") }

    var editingWorkout by remember { mutableStateOf<LoggedExercise?>(null) }

    val allAvailableExercises = remember(user?.customExercises, logMode) {
        if (logMode == WorkoutLogMode.CARDIO) {
            listOf("Treadmill", "Cycling", "Running", "Elliptical", "Rowing", "Jump Rope", "Stair Climber")
        } else {
            viewModel.getAllAvailableExercises()
        }
    }
    val filteredExercises = remember(selectedExercise, allAvailableExercises) {
        if (selectedExercise.isBlank()) allAvailableExercises
        else allAvailableExercises.filter { it.contains(selectedExercise, ignoreCase = true) }
    }

    var currentSets by remember {
        mutableStateOf(
            listOf(
                WorkoutSet(setNumber = 1, weightKg = "", reps = ""),
                WorkoutSet(setNumber = 2, weightKg = "", reps = ""),
                WorkoutSet(setNumber = 3, weightKg = "", reps = "")
            )
        )
    }

    var totalDrag by remember { mutableFloatStateOf(0f) }
    val swipeModifier = Modifier.pointerInput(logMode) {
        detectHorizontalDragGestures(
            onDragStart = { totalDrag = 0f },
            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
            onDragEnd = {
                val swipeThreshold = 60f
                if (totalDrag < -swipeThreshold && logMode == WorkoutLogMode.WEIGHTS) {
                    logMode = WorkoutLogMode.CARDIO
                    selectedExercise = ""
                } else if (totalDrag > swipeThreshold && logMode == WorkoutLogMode.CARDIO) {
                    logMode = WorkoutLogMode.WEIGHTS
                    selectedExercise = ""
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .appBackgroundGradient()
            .hazeSource(state = hazeState)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Back Button Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onBack() }
                .padding(vertical = 12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_back),
                contentDescription = null,
                modifier = Modifier.size(38.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Back", color = PrimaryGreen, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }

        Spacer(modifier = Modifier.height(6.dp))

        // ================== WORKOUT & REST TIMER CARD ==================
        WorkoutTimerCard(
            phase = WorkoutTimerManager.phase,
            hazeState = hazeState,
            workoutSeconds = WorkoutTimerManager.sessionWorkoutSeconds,
            restSeconds = WorkoutTimerManager.currentRestSeconds,
            onPlayPauseClick = {
                WorkoutTimerManager.togglePlayPause(context)
            },
            onResetClick = {
                WorkoutTimerManager.resetSession(context)
                Toast.makeText(context, "Timer reset.", Toast.LENGTH_SHORT).show()
            },
            onEndClick = {
                val saved = WorkoutTimerManager.endSessionAndSave(context, user?.username)
                if (saved) {
                    Toast.makeText(
                        context,
                        "Workout ended! Total workout & rest time saved.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "Log Your Workout",
            color = PrimaryGreen,
            fontSize = 28.sp,
            fontFamily = OneplusSlate,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Weights / Cardio Segmented Switcher
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .then(swipeModifier)
                .glassEffect(
                    hazeState = hazeState,
                    blurRadius = 40.dp,
                    cornerRadius = 26.dp,
                    shadowEnabled = true
                )
                .padding(6.dp)
        ) {
            val totalWidth = maxWidth
            val halfWidth = totalWidth / 2
            val indicatorOffset by animateDpAsState(
                targetValue = if (logMode == WorkoutLogMode.WEIGHTS) 0.dp else halfWidth,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "segmentedIndicator"
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(halfWidth)
                    .height(44.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(PrimaryGreen)
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (logMode != WorkoutLogMode.WEIGHTS) {
                                logMode = WorkoutLogMode.WEIGHTS
                                selectedExercise = ""
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Weights",
                        color = if (logMode == WorkoutLogMode.WEIGHTS) Color.Black else TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (logMode != WorkoutLogMode.CARDIO) {
                                logMode = WorkoutLogMode.CARDIO
                                selectedExercise = ""
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cardio",
                        color = if (logMode == WorkoutLogMode.CARDIO) Color.Black else TextWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Main Exercise Form Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(swipeModifier)
                .glassEffect(
                    hazeState = hazeState,
                    blurRadius = 40.dp,
                    cornerRadius = 26.dp,
                    shadowEnabled = true
                )
                .padding(20.dp)
        ) {
            Text(
                text = "Name of the exercise",
                color = TextWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(PillGrayBg)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (selectedExercise.isEmpty()) {
                            Text(
                                text = if (logMode == WorkoutLogMode.WEIGHTS) "Select or type exercise" else "e.g. Treadmill, Running",
                                color = Color(0xFF4A4E4C),
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = selectedExercise,
                            onValueChange = { query ->
                                selectedExercise = query
                                dropdownExpanded = query.isNotBlank()
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = Color.Black,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (selectedExercise.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                selectedExercise = ""
                                dropdownExpanded = false
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = Color(0xFF4A4E4C),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { dropdownExpanded = !dropdownExpanded },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Expand",
                            tint = Color.Black
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = dropdownExpanded && filteredExercises.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .heightIn(max = 190.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(DropdownCardBg)
                        .border(1.dp, Color(0xFFFFFFFF), RoundedCornerShape(16.dp))
                        .verticalScroll(rememberScrollState())
                ) {
                    filteredExercises.forEachIndexed { index, exercise ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedExercise = exercise
                                    dropdownExpanded = false
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = exercise,
                                color = TextWhite,
                                fontSize = 14.sp
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = Color.DarkGray,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (index < filteredExercises.lastIndex) {
                            HorizontalDivider(
                                color = Color(0xFF242528),
                                thickness = 0.8.dp,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            AnimatedContent(
                targetState = logMode,
                transitionSpec = {
                    if (targetState == WorkoutLogMode.CARDIO) {
                        (slideInHorizontally(tween(250)) { it } + fadeIn()).togetherWith(
                            slideOutHorizontally(tween(250)) { -it } + fadeOut()
                        )
                    } else {
                        (slideInHorizontally(tween(250)) { -it } + fadeIn()).togetherWith(
                            slideOutHorizontally(tween(250)) { it } + fadeOut()
                        )
                    }
                },
                label = "modeSwipeTransition"
            ) { targetMode ->
                if (targetMode == WorkoutLogMode.WEIGHTS) {
                    Column {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, CardBorderColor, RoundedCornerShape(18.dp))
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SET",
                                    color = TextWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(36.dp),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isKg) "WEIGHT (KG)" else "WEIGHT (LB)",
                                    color = TextWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1.35f),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "REPS",
                                    color = TextWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.width(8.dp))

                                Box(
                                    modifier = Modifier.width(62.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF0673cb).copy(alpha = 0.075f))
                                            .border(1.dp, CardBorderColor, RoundedCornerShape(12.dp))
                                            .padding(2.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isKg) PrimaryGreen else Color.Transparent)
                                                    .clickable { isKg = true }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Kg",
                                                    color = if (isKg) Color.Black else TextWhite,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (!isKg) PrimaryGreen else Color.Transparent)
                                                    .clickable { isKg = false }
                                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Lb",
                                                    color = if (!isKg) Color.Black else TextWhite,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            currentSets.forEachIndexed { index, setItem ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${setItem.setNumber}",
                                        color = TextWhite,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(36.dp),
                                        textAlign = TextAlign.Center
                                    )

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Box(
                                        modifier = Modifier
                                            .weight(1.35f)
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(PillGrayBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicTextField(
                                            value = setItem.weightKg,
                                            onValueChange = { newVal ->
                                                currentSets = currentSets.toMutableList().also {
                                                    it[index] = it[index].copy(weightKg = newVal)
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                color = Color.Black,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(PillGrayBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BasicTextField(
                                            value = setItem.reps,
                                            onValueChange = { newVal ->
                                                currentSets = currentSets.toMutableList().also {
                                                    it[index] = it[index].copy(reps = newVal)
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                color = Color.Black,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Box(
                                        modifier = Modifier.width(62.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (currentSets.size > 1) {
                                            IconButton(
                                                onClick = {
                                                    val mutable = currentSets.toMutableList()
                                                    mutable.removeAt(index)
                                                    currentSets = mutable.mapIndexed { i, s -> s.copy(setNumber = i + 1) }
                                                },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Delete Set",
                                                    tint = TextWhite.copy(alpha = 0.8f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(23.dp))
                                    .background(PrimaryGreen)
                                    .clickable {
                                        currentSets = currentSets + WorkoutSet(
                                            setNumber = currentSets.size + 1,
                                            weightKg = "",
                                            reps = ""
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add Set", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(23.dp))
                                    .background(PrimaryGreen)
                                    .clickable {
                                        val lastSet = currentSets.lastOrNull()
                                        currentSets = currentSets + WorkoutSet(
                                            setNumber = currentSets.size + 1,
                                            weightKg = lastSet?.weightKg ?: "",
                                            reps = lastSet?.reps ?: ""
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Copy Last Set", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    Column {
                        Text("Duration (MINS)", color = TextWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(PillGrayBg)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (cardioDurationMins.isEmpty()) {
                                Text("e.g. 30, 45", color = Color(0xFF4A4E4C), fontSize = 14.sp)
                            }
                            BasicTextField(
                                value = cardioDurationMins,
                                onValueChange = { cardioDurationMins = it },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = Color.Black,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Save Exercise Pill Button (clean kg / lb separation)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(25.dp))
                    .background(PrimaryGreen)
                    .clickable {
                        if (selectedExercise.isBlank()) {
                            Toast.makeText(context, "Select or enter an exercise first", Toast.LENGTH_SHORT).show()
                            return@clickable
                        }

                        if (logMode == WorkoutLogMode.WEIGHTS) {
                            val validSets = currentSets.filter { it.weightKg.isNotBlank() && it.reps.isNotBlank() }
                            if (validSets.isEmpty()) {
                                Toast.makeText(context, "Please enter weight and reps", Toast.LENGTH_SHORT).show()
                                return@clickable
                            }

                            val finalSets = validSets.map { set ->
                                set.copy(weightKg = formatStoredWeight(set.weightKg, isKg))
                            }

                            viewModel.logExercise(selectedExercise.trim(), currentWorkoutCategory, finalSets)
                            currentSets = listOf(
                                WorkoutSet(1, "", ""),
                                WorkoutSet(2, "", ""),
                                WorkoutSet(3, "", "")
                            )
                        } else {
                            if (cardioDurationMins.isBlank()) {
                                Toast.makeText(context, "Please enter duration in minutes", Toast.LENGTH_SHORT).show()
                                return@clickable
                            }
                            val cardioSet = listOf(WorkoutSet(setNumber = 1, weightKg = "0", reps = cardioDurationMins.trim()))
                            viewModel.logExercise(selectedExercise.trim(), "Cardio", cardioSet)
                            cardioDurationMins = ""
                        }

                        selectedExercise = ""
                        Toast.makeText(context, "Exercise saved successfully!", Toast.LENGTH_SHORT).show()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Save Exercise", color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(26.dp))

        // Logged Exercises Header
        Text(
            text = "Logged Exercises",
            color = TextWhite,
            fontSize = 20.sp,
            fontFamily = OneplusSlate,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (todayLogged.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassEffect(
                        hazeState = hazeState,
                        blurRadius = 40.dp,
                        cornerRadius = 26.dp,
                        shadowEnabled = true
                    )
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("No exercises logged yet today.", color = Color.Gray, fontSize = 14.sp)
            }
        } else {
            todayLogged.forEach { exercise ->
                val isCardioExercise = exercise.category.equals("Cardio", ignoreCase = true)

                val previousLog = remember(allLogged, exercise.exerciseName) {
                    allLogged
                        .filter { it.id != exercise.id && it.exerciseName.trim().equals(exercise.exerciseName.trim(), ignoreCase = true) }
                        .maxByOrNull { it.timestamp }
                }

                val progressBadgeText = remember(exercise, previousLog) {
                    if (previousLog == null) null
                    else {
                        val currMaxWt = exercise.sets.maxOfOrNull { toCanonicalKgInt(it.weightKg) } ?: 0
                        val prevMaxWt = previousLog.sets.maxOfOrNull { toCanonicalKgInt(it.weightKg) } ?: 0
                        val currMaxReps = exercise.sets.mapNotNull { it.reps.toIntOrNull() }.maxOrNull() ?: 0
                        val prevMaxReps = previousLog.sets.mapNotNull { it.reps.toIntOrNull() }.maxOrNull() ?: 0

                        val wtDiff = currMaxWt - prevMaxWt
                        val repDiff = currMaxReps - prevMaxReps

                        when {
                            wtDiff > 0 -> "+$wtDiff kg"
                            wtDiff < 0 -> "$wtDiff kg"
                            repDiff > 0 -> "+$repDiff reps"
                            repDiff < 0 -> "$repDiff reps"
                            else -> "same"
                        }
                    }
                }

                if (isCardioExercise) {
                    val duration = exercise.sets.firstOrNull()?.reps ?: "0"
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassEffect(
                                hazeState = hazeState,
                                blurRadius = 40.dp,
                                cornerRadius = 26.dp,
                                shadowEnabled = true
                            )
                            .padding(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${exercise.exerciseName} : $duration Mins",
                                color = TextWhite,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { editingWorkout = exercise }) {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = PrimaryGreen)
                            }
                            IconButton(onClick = { viewModel.deleteLoggedExercise(exercise.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassEffect(
                                hazeState = hazeState,
                                blurRadius = 40.dp,
                                cornerRadius = 26.dp,
                                shadowEnabled = true
                            )
                            .padding(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = exercise.exerciseName,
                                color = TextWhite,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                progressBadgeText?.let { badge ->
                                    Text(
                                        text = badge,
                                        color = if (badge.startsWith("+")) PrimaryGreen else Color.LightGray,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit",
                                    tint = PrimaryGreen,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable { editingWorkout = exercise }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = Color.Red,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable { viewModel.deleteLoggedExercise(exercise.id) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        exercise.sets.forEach { set ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Set : ${set.setNumber}", color = TextWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("Weight : ${formatWeightForDisplay(set.weightKg)}", color = TextWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.3f))
                                Text("Reps : ${set.reps}", color = TextWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            }
                        }

                        if (previousLog != null) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Previous", color = Color(0xFF7D8C83), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(8.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(1.dp, CardBorderColor.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                                    .padding(14.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(previousLog.exerciseName, color = TextWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    previousLog.sets.forEach { prevSet ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Set : ${prevSet.setNumber}", color = TextWhite.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.weight(1f))
                                            Text("Weight : ${formatWeightForDisplay(prevSet.weightKg)}", color = TextWhite.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.weight(1.3f))
                                            Text("Reps : ${prevSet.reps}", color = TextWhite.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    editingWorkout?.let { workoutToEdit ->
        EditExerciseDialog(
            workout = workoutToEdit,
            isKg = isKg,
            onDismiss = { editingWorkout = null },
            onSave = { updatedWorkout ->
                viewModel.deleteLoggedExercise(workoutToEdit.id)
                viewModel.logExercise(
                    exerciseName = updatedWorkout.exerciseName,
                    category = updatedWorkout.category,
                    sets = updatedWorkout.sets
                )
                editingWorkout = null
                Toast.makeText(context, "Exercise updated successfully!", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun WorkoutTimerCard(
    phase: TimerPhase,
    hazeState: HazeState,
    workoutSeconds: Long,
    restSeconds: Long,
    onPlayPauseClick: () -> Unit,
    onResetClick: () -> Unit,
    onEndClick: () -> Unit
) {
    val activeSeconds = if (phase == TimerPhase.REST) restSeconds else workoutSeconds
    val hours = activeSeconds / 3600
    val minutes = (activeSeconds % 3600) / 60
    val seconds = activeSeconds % 60

    val headerLabel = when (phase) {
        TimerPhase.REST -> "Rest Time"
        TimerPhase.WORKOUT -> "Workout Time"
        TimerPhase.IDLE -> "Workout Timer"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassEffect(
                hazeState = hazeState,
                blurRadius = 40.dp,
                cornerRadius = 26.dp,
                shadowEnabled = true
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = headerLabel,
            color = PrimaryGreen,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TimerUnitPill(text = "${hours}h", modifier = Modifier.weight(1f))
            TimerUnitPill(text = "${minutes}m", modifier = Modifier.weight(1f))
            TimerUnitPill(text = "${seconds}s", modifier = Modifier.weight(1f))

            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, CardBorderColor, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPlayPauseClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        if (phase == TimerPhase.WORKOUT) {
                            val barWidth = size.width * 0.28f
                            val barHeight = size.height * 0.85f
                            val topOffset = (size.height - barHeight) / 2f
                            drawRoundRect(
                                color = PrimaryGreen,
                                topLeft = Offset(size.width * 0.14f, topOffset),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                            drawRoundRect(
                                color = PrimaryGreen,
                                topLeft = Offset(size.width * 0.58f, topOffset),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        } else {
                            val path = Path().apply {
                                moveTo(size.width * 0.15f, size.height * 0.08f)
                                lineTo(size.width * 0.92f, size.height * 0.50f)
                                lineTo(size.width * 0.15f, size.height * 0.92f)
                                close()
                            }
                            drawPath(path = path, color = PrimaryGreen)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onResetClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Timer",
                        tint = TextWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onEndClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFFF0000))
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerUnitPill(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PillGrayBg)
            .border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EditExerciseDialog(
    workout: LoggedExercise,
    isKg: Boolean,
    onDismiss: () -> Unit,
    onSave: (LoggedExercise) -> Unit
) {
    val isCardio = workout.category.equals("Cardio", ignoreCase = true)
    var editName by remember { mutableStateOf(workout.exerciseName) }
    var editDuration by remember { mutableStateOf(workout.sets.firstOrNull()?.reps ?: "") }

    var editableSets by remember {
        mutableStateOf(
            workout.sets.map { set ->
                set.copy(weightKg = convertStoredWeightForEditor(set.weightKg, targetIsKg = isKg))
            }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF161719))
                .border(1.dp, CardBorderColor, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Edit Exercise", color = PrimaryGreen, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextWhite)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text("Exercise Name", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PillGrayBg)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = editName,
                    onValueChange = { editName = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isCardio) {
                Text("Duration (Mins)", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PillGrayBg)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = editDuration,
                        onValueChange = { editDuration = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Text(
                    text = if (isKg) "Sets & Weight (kg)" else "Sets & Weight (lb)",
                    color = TextWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    editableSets.forEachIndexed { idx, setItem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${setItem.setNumber}",
                                color = TextWhite,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(28.dp),
                                textAlign = TextAlign.Center
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PillGrayBg),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicTextField(
                                    value = setItem.weightKg,
                                    onValueChange = { newW ->
                                        editableSets = editableSets.toMutableList().also {
                                            it[idx] = it[idx].copy(weightKg = newW)
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PillGrayBg),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicTextField(
                                    value = setItem.reps,
                                    onValueChange = { newR ->
                                        editableSets = editableSets.toMutableList().also {
                                            it[idx] = it[idx].copy(reps = newR)
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            IconButton(
                                onClick = {
                                    if (editableSets.size > 1) {
                                        val m = editableSets.toMutableList()
                                        m.removeAt(idx)
                                        editableSets = m.mapIndexed { i, s -> s.copy(setNumber = i + 1) }
                                    }
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Delete", tint = Color.Gray, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0F1E16))
                        .border(1.dp, CardBorderColor, RoundedCornerShape(18.dp))
                        .clickable {
                            val last = editableSets.lastOrNull()
                            editableSets = editableSets + WorkoutSet(
                                setNumber = editableSets.size + 1,
                                weightKg = last?.weightKg ?: "",
                                reps = last?.reps ?: ""
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ Add Set", color = PrimaryGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF242528))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Cancel", color = TextWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(PrimaryGreen)
                        .clickable {
                            if (editName.isBlank()) return@clickable

                            if (isCardio) {
                                val updated = workout.copy(
                                    exerciseName = editName.trim(),
                                    sets = listOf(WorkoutSet(1, "0", editDuration.trim()))
                                )
                                onSave(updated)
                            } else {
                                val validSets = editableSets.filter { it.weightKg.isNotBlank() && it.reps.isNotBlank() }
                                if (validSets.isEmpty()) return@clickable

                                val normalizedSets = validSets.map { set ->
                                    set.copy(weightKg = formatStoredWeight(set.weightKg, isKg))
                                }

                                val updated = workout.copy(
                                    exerciseName = editName.trim(),
                                    sets = normalizedSets
                                )
                                onSave(updated)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Save Changes", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}