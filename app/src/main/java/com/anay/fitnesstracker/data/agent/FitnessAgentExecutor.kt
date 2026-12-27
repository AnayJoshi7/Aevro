package com.anay.fitnesstracker.data.agent

import android.content.Context
import com.anay.fitnesstracker.Screens.WorkoutTimerManager
import com.anay.fitnesstracker.data.UserProfile
import com.anay.fitnesstracker.data.viewmodel.FitnessViewModel
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

data class FoodNutritionItem(
    val name: String,
    val caloriesPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val defaultServingGrams: Double = 100.0,
    val aliases: List<String> = emptyList()
)

class FitnessAgentExecutor(
    private val context: Context,
    private val viewModel: FitnessViewModel,
    private val foodDatabase: List<FoodNutritionItem> = defaultIndianAndGlobalFoods()
) {

    fun lookupFoodMacros(foodQuery: String, quantityGrams: Double?): Map<String, Any> {
        val cleanQuery = foodQuery.trim().lowercase(Locale.US)
        val match = foodDatabase.firstOrNull { item ->
            item.name.lowercase(Locale.US).contains(cleanQuery) ||
                    cleanQuery.contains(item.name.lowercase(Locale.US)) ||
                    item.aliases.any { it.lowercase(Locale.US).contains(cleanQuery) }
        }

        if (match == null) {
            return mapOf(
                "foundInDatabase" to false,
                "foodQuery" to foodQuery,
                "requestedGrams" to (quantityGrams ?: 100.0),
                "instruction" to "Not in local food database. Estimate accurate calories, protein, carbs, and fats for this quantity."
            )
        }

        val grams = (quantityGrams ?: match.defaultServingGrams).coerceAtLeast(1.0)
        val factor = grams / 100.0

        return mapOf(
            "foundInDatabase" to true,
            "foodName" to match.name,
            "grams" to grams,
            "calories" to (match.caloriesPer100g * factor).roundToInt(),
            "proteinGrams" to (((match.proteinPer100g * factor) * 10.0).roundToInt() / 10.0),
            "carbsGrams" to (((match.carbsPer100g * factor) * 10.0).roundToInt() / 10.0),
            "fatGrams" to (((match.fatPer100g * factor) * 10.0).roundToInt() / 10.0)
        )
    }

    fun getMaintenanceAndDeficitPlan(targetLossKg: Double?, days: Int?): Map<String, Any> {
        val user = viewModel.currentUser.value
        val age = if (user != null && user.birthYear in 1920..2022) {
            (2026 - user.birthYear).coerceIn(12, 95)
        } else 21
        val weight = if (user != null && user.weightKg > 20.0) user.weightKg else 72.0
        val height = if (user != null && user.heightCm > 80.0) user.heightCm else 174.0
        val gender = user?.gender ?: "Male"

        val baseBmr = (10.0 * weight) + (6.25 * height) - (5.0 * age)
        val bmr = when (gender.trim().lowercase(Locale.US)) {
            "male" -> baseBmr + 5.0
            "female" -> baseBmr - 161.0
            else -> baseBmr - 78.0
        }

        val freq = user?.workoutFrequency ?: "5 Days a Week"
        val multiplier = when {
            freq.contains("6") -> 1.725
            freq.contains("5") -> 1.625
            freq.contains("4") -> 1.55
            freq.contains("3") -> 1.375
            else -> 1.45
        }

        val maintenanceCals = (bmr * multiplier).roundToInt()
        val result = mutableMapOf<String, Any>(
            "maintenanceCalories" to maintenanceCals,
            "bmr" to bmr.roundToInt(),
            "currentWeightKg" to weight,
            "workoutFrequency" to freq
        )

        if (targetLossKg != null && targetLossKg > 0.0 && days != null && days > 0) {
            val totalDeficitKcal = (abs(targetLossKg) * 7700.0).roundToInt()
            val dailyDeficit = (totalDeficitKcal.toDouble() / days).roundToInt()
            val suggestedIntake = (maintenanceCals - dailyDeficit).coerceAtLeast(1200)
            result["targetLossKg"] = abs(targetLossKg)
            result["days"] = days
            result["totalDeficitKcal"] = totalDeficitKcal
            result["requiredDailyDeficitKcal"] = dailyDeficit
            result["resultingDailyCalorieTarget"] = suggestedIntake
            result["isAggressiveDeficit"] = dailyDeficit > 750
        }

        return result
    }

    fun getWeeklyStats(): Map<String, Any> {
        val user = viewModel.currentUser.value
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val weekStartMillis = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

        val weekMeals = user?.meals?.filter { it.timestamp >= weekStartMillis }.orEmpty()
        val totalWeekCals = weekMeals.sumOf { it.calories }
        val daysElapsed = (today.dayOfWeek.value).coerceIn(1, 7)
        val avgDailyCals = (totalWeekCals.toDouble() / daysElapsed).roundToInt()

        val weekWorkouts = user?.loggedWorkouts?.filter {
            val ms = if (it.timestamp < 100_000_000_000L) it.timestamp * 1000L else it.timestamp
            ms >= weekStartMillis
        }.orEmpty()

        val loggedWorkoutMins = weekWorkouts.sumOf { ex ->
            if (ex.category.equals("Cardio", ignoreCase = true)) {
                ex.sets.firstOrNull()?.reps?.toIntOrNull() ?: 15
            } else {
                ex.sets.size.coerceAtLeast(1) * 8
            }
        }
        val timerStats = WorkoutTimerManager.dailyStats.value
        val totalWorkoutMins = maxOf(loggedWorkoutMins, (timerStats.totalWorkoutSeconds / 60).toInt())
        val avgWorkoutMinsPerDay = (totalWorkoutMins.toDouble() / daysElapsed).roundToInt()

        val stepPrefs = context.getSharedPreferences("step_tracker_prefs", Context.MODE_PRIVATE)
        val todaySteps = stepPrefs.getInt("today_steps_$today", 0)

        return mapOf(
            "daysCountedThisWeek" to daysElapsed,
            "totalWorkoutMinutes" to totalWorkoutMins,
            "avgWorkoutMinutesPerDay" to avgWorkoutMinsPerDay,
            "totalCaloriesThisWeek" to totalWeekCals,
            "avgCaloriesPerDay" to avgDailyCals,
            "todaySteps" to todaySteps,
            "dailyCalorieGoal" to (user?.dailyCalorieGoal ?: 2400),
            "dailyStepGoal" to (user?.dailyStepGoal ?: 10000)
        )
    }

    fun logMealToUser(
        title: String,
        calories: Int,
        proteinGrams: Double = 0.0,
        carbsGrams: Double = 0.0,
        fatGrams: Double = 0.0
    ): Boolean {
        if (viewModel.currentUser.value == null) return false
        viewModel.addMeal(
            name = title,
            calories = calories,
            protein = proteinGrams,
            carbs = carbsGrams,
            fat = fatGrams
        )
        return true
    }

    private fun copyUserWithMeals(user: UserProfile, updatedMeals: List<Any>): UserProfile? {
        return try {
            // Prefer a copy method whose parameter name or position matches `meals`
            val copyMethods = user.javaClass.methods.filter { it.name == "copy" }
            val targetMethod = copyMethods.firstOrNull { m ->
                m.parameters.any { it.name.contains("meal", ignoreCase = true) }
            } ?: copyMethods.firstOrNull { m ->
                m.parameterTypes.any { List::class.java.isAssignableFrom(it) }
            } ?: return null

            val args = arrayOfNulls<Any>(targetMethod.parameterTypes.size)
            targetMethod.parameterTypes.forEachIndexed { i, paramType ->
                val paramName = targetMethod.parameters.getOrNull(i)?.name
                args[i] = when {
                    paramName?.contains("meal", ignoreCase = true) == true -> updatedMeals
                    List::class.java.isAssignableFrom(paramType) &&
                            (getFieldValueSafe(user, paramName) as? List<*>) === user.meals -> updatedMeals
                    else -> getFieldValueSafe(user, paramName)
                }
            }
            targetMethod.invoke(user, *args) as? UserProfile
        } catch (_: Exception) {
            null
        }
    }

    private fun buildMealEntryInstance(
        entryClass: Class<*>,
        title: String,
        calories: Int,
        proteinGrams: Double,
        carbsGrams: Double,
        fatGrams: Double,
        timestamp: Long
    ): Any? {
        return try {
            val ctor = entryClass.constructors.firstOrNull() ?: return null
            val args = ctor.parameters.map { param ->
                val pName = param.name.lowercase(Locale.US)
                when {
                    param.type == String::class.java && (pName.contains("id")) -> UUID.randomUUID().toString()
                    param.type == String::class.java -> title
                    param.type == Int::class.java || param.type == Integer::class.java -> calories
                    param.type == Long::class.java || param.type == java.lang.Long::class.java -> timestamp
                    param.type == Double::class.java || param.type == java.lang.Double::class.java -> when {
                        pName.contains("protein") -> proteinGrams
                        pName.contains("carb") -> carbsGrams
                        pName.contains("fat") -> fatGrams
                        else -> 0.0
                    }
                    param.type == Float::class.java || param.type == java.lang.Float::class.java -> when {
                        pName.contains("protein") -> proteinGrams.toFloat()
                        pName.contains("carb") -> carbsGrams.toFloat()
                        pName.contains("fat") -> fatGrams.toFloat()
                        else -> 0f
                    }
                    param.type == Boolean::class.java || param.type == java.lang.Boolean::class.java -> false
                    else -> null
                }
            }.toTypedArray()
            ctor.newInstance(*args)
        } catch (_: Exception) {
            null
        }
    }

    private fun getFieldValueSafe(target: Any, fieldName: String?): Any? {
        if (fieldName == null) return null
        return try {
            val f = target.javaClass.declaredFields.firstOrNull { it.name == fieldName } ?: return null
            f.isAccessible = true
            f.get(target)
        } catch (_: Exception) {
            null
        }
    }

    fun updateDailyGoals(
        calorieGoal: Int?,
        stepGoal: Int?,
        waterGoalLiters: Double?
    ): Map<String, Any> {
        val current = viewModel.currentUser.value
            ?: return mapOf("success" to false, "message" to "No active user profile loaded.")

        val newCals = calorieGoal?.coerceIn(1000, 8000) ?: current.dailyCalorieGoal
        val newSteps = stepGoal?.coerceIn(500, 100_000) ?: current.dailyStepGoal
        val newWater = waterGoalLiters?.coerceIn(1.0, 10.0) ?: current.dailyWaterGoalLiters

        if (calorieGoal != null) {
            viewModel.updateDailyCalorieGoal(newCals)
        }

        return mapOf(
            "success" to true,
            "dailyCalorieGoal" to newCals,
            "dailyStepGoal" to newSteps,
            "dailyWaterGoalLiters" to newWater
        )
    }

    fun setWaterReminderEnabled(enabled: Boolean): Map<String, Any> {
        context.getSharedPreferences("water_reminder_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("water_reminder_enabled", enabled)
            .apply()

        return mapOf(
            "success" to true,
            "waterReminderEnabled" to enabled
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun persistUpdatedUserProfile(updated: UserProfile) {
        try {
            for (field in viewModel.javaClass.declaredFields) {
                field.isAccessible = true
                val obj = field.get(viewModel)
                if (obj is kotlinx.coroutines.flow.MutableStateFlow<*>) {
                    val value = obj.value
                    if (value is UserProfile) {
                        (obj as kotlinx.coroutines.flow.MutableStateFlow<UserProfile>).value = updated
                        break
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        // Seed foods (replace or merge with your existing FoodDatabase list)
        fun defaultIndianAndGlobalFoods(): List<FoodNutritionItem> = listOf(
            FoodNutritionItem("Cooked White Rice", 130.0, 2.7, 28.0, 0.3, 150.0, listOf("rice", "chawal")),
            FoodNutritionItem("Roti / Chapati", 297.0, 9.8, 56.0, 3.7, 40.0, listOf("roti", "chapati", "phulka")),
            FoodNutritionItem("Chicken Breast (Cooked)", 165.0, 31.0, 0.0, 3.6, 150.0, listOf("chicken", "grilled chicken")),
            FoodNutritionItem("Paneer", 265.0, 18.3, 1.2, 20.8, 100.0, listOf("cottage cheese", "paneer")),
            FoodNutritionItem("Whole Egg (Boiled)", 155.0, 12.6, 1.1, 10.6, 50.0, listOf("egg", "eggs", "boiled egg")),
            FoodNutritionItem("Oats (Rolled, Dry)", 389.0, 16.9, 66.3, 6.9, 50.0, listOf("oats", "oatmeal")),
            FoodNutritionItem("Banana", 89.0, 1.1, 22.8, 0.3, 118.0, listOf("banana", "kela")),
            FoodNutritionItem("Whey Protein Scoop", 380.0, 78.0, 8.0, 4.5, 32.0, listOf("whey", "protein shake")),
            FoodNutritionItem("Toned Milk", 58.0, 3.1, 4.8, 3.0, 250.0, listOf("milk", "doodh")),
            FoodNutritionItem("Peanut Butter", 588.0, 25.0, 20.0, 50.0, 16.0, listOf("peanut butter"))
        )
    }
}