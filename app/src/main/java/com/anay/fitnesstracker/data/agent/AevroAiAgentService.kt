package com.anay.fitnesstracker.data.agent

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

data class AgentReply(
    val text: String,
    val appliedActionBadge: String? = null
)

class AevroAiAgentService(
    private val executor: FitnessAgentExecutor
) {
    private val tools = listOf(
        Tool.functionDeclarations(
            listOf(
                FunctionDeclaration(
                    name = "lookup_food_macros",
                    description = "Look up calories, protein, carbs, and fats for a food item and quantity in grams from Aevro's food database.",
                    parameters = mapOf(
                        "foodQuery" to Schema.string("Name of the food item, e.g. 'paneer' or 'cooked rice'"),
                        "quantityGrams" to Schema.double("Weight in grams (convert pieces/cups/scoops to grams first)")
                    ),
                    optionalParameters = listOf("quantityGrams")
                ),
                FunctionDeclaration(
                    name = "get_maintenance_and_deficit_plan",
                    description = "Calculate the user's maintenance calories (TDEE) and optionally the required daily calorie deficit to lose targetLossKg in days.",
                    parameters = mapOf(
                        "targetLossKg" to Schema.double("Weight to lose in kg, e.g. 2.0"),
                        "days" to Schema.integer("Number of days for the goal, e.g. 15")
                    ),
                    optionalParameters = listOf("targetLossKg", "days")
                ),
                FunctionDeclaration(
                    name = "get_weekly_stats",
                    description = "Get the user's average workout time, total calories, average daily calories, and steps for this week.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "update_daily_goals",
                    description = "Update the user's daily calorie goal, daily step goal, or daily water goal in liters.",
                    parameters = mapOf(
                        "calorieGoal" to Schema.integer("New daily calorie target in kcal, e.g. 2400"),
                        "stepGoal" to Schema.integer("New daily step target, e.g. 15000"),
                        "waterGoalLiters" to Schema.double("New daily water target in liters, e.g. 3.5")
                    ),
                    optionalParameters = listOf("calorieGoal", "stepGoal", "waterGoalLiters")
                ),
                FunctionDeclaration(
                    name = "set_water_reminder_enabled",
                    description = "Turn the user's water intake reminder notifications on or off.",
                    parameters = mapOf(
                        "enabled" to Schema.boolean("true to enable reminders, false to turn them off")
                    )
                )
            )
        )
    )

    private val generativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                temperature = 0.4f
            },
            tools = tools,
            systemInstruction = content {
                text(
                    "You are Aevro AI, a concise, supportive fitness & nutrition assistant built into the Aevro Android app. " +
                            "Always use the provided tools to check food database macros, calculate maintenance/deficit calories, read weekly stats, " +
                            "or update user goals and reminders. If a food is not in the database, provide a realistic macro estimate. " +
                            "Keep answers crisp, practical, and easy to scan on mobile."
                )
            }
        )
    }

    private var chatSession = generativeModel.startChat()

    suspend fun sendMessage(userText: String): AgentReply = withContext(Dispatchers.IO) {
        try {
            var actionBadge: String? = null
            var response = chatSession.sendMessage(userText)

            repeat(3) {
                val functionCalls = response.functionCalls
                if (functionCalls.isEmpty()) return@repeat

                val toolResponseContent: Content = content(role = "user") {
                    functionCalls.forEach { call ->
                        val args: Map<String, JsonElement> = call.args
                        val rawResult: Map<String, Any?> = when (call.name) {
                            "lookup_food_macros" -> {
                                val query = args["foodQuery"].asStringValue().orEmpty()
                                val grams = args["quantityGrams"].asDoubleValue()
                                executor.lookupFoodMacros(query, grams)
                            }
                            "get_maintenance_and_deficit_plan" -> {
                                val lossKg = args["targetLossKg"].asDoubleValue()
                                val days = args["days"].asIntValue()
                                executor.getMaintenanceAndDeficitPlan(lossKg, days)
                            }
                            "get_weekly_stats" -> {
                                executor.getWeeklyStats()
                            }
                            "update_daily_goals" -> {
                                val cals = args["calorieGoal"].asIntValue()
                                val steps = args["stepGoal"].asIntValue()
                                val water = args["waterGoalLiters"].asDoubleValue()
                                val res = executor.updateDailyGoals(cals, steps, water)
                                if (res["success"] == true) {
                                    actionBadge = buildList {
                                        if (cals != null) add("Calories -> $cals kcal")
                                        if (steps != null) add("Steps -> $steps")
                                        if (water != null) add("Water -> ${water}L")
                                    }.joinToString(" · ")
                                }
                                res
                            }
                            "set_water_reminder_enabled" -> {
                                val enabled = args["enabled"].asBooleanValue() ?: false
                                val res = executor.setWaterReminderEnabled(enabled)
                                actionBadge = if (enabled) "Water reminders ON" else "Water reminders OFF"
                                res
                            }
                            else -> mapOf("error" to "Unknown tool: ${call.name}")
                        }

                        part(FunctionResponsePart(call.name, JsonObject(rawResult.toJsonElementMap())))
                    }
                }

                response = chatSession.sendMessage(toolResponseContent)
            }

            AgentReply(
                text = response.text?.trim().orEmpty().ifBlank { "Done!" },
                appliedActionBadge = actionBadge
            )
        } catch (e: Exception) {
            // Reset chat session so a failed turn doesn't leave an incomplete history state
            chatSession = generativeModel.startChat()
            AgentReply(
                text = "Couldn't reach Aevro AI right now (${e.localizedMessage ?: "Network error"}). Verify Firebase AI Logic is enabled in your Firebase project."
            )
        }
    }

    private fun JsonElement?.asStringValue(): String? =
        (this as? JsonPrimitive)?.content

    private fun JsonElement?.asDoubleValue(): Double? {
        val prim = this as? JsonPrimitive ?: return null
        return prim.doubleOrNull ?: prim.content.toDoubleOrNull()
    }

    private fun JsonElement?.asIntValue(): Int? {
        val prim = this as? JsonPrimitive ?: return null
        return prim.intOrNull ?: prim.doubleOrNull?.toInt() ?: prim.content.toIntOrNull()
    }

    private fun JsonElement?.asBooleanValue(): Boolean? {
        val prim = this as? JsonPrimitive ?: return null
        return prim.booleanOrNull ?: prim.content.toBooleanStrictOrNull()
    }

    private fun Any?.toJsonElement(): JsonElement = when (this) {
        null -> JsonNull
        is JsonElement -> this
        is Boolean -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is String -> JsonPrimitive(this)
        is Map<*, *> -> {
            val map = linkedMapOf<String, JsonElement>()
            for ((k, v) in this) {
                if (k != null) map[k.toString()] = v.toJsonElement()
            }
            JsonObject(map)
        }
        is Iterable<*> -> JsonArray(this.map { it.toJsonElement() })
        is Array<*> -> JsonArray(this.map { it.toJsonElement() })
        else -> JsonPrimitive(this.toString())
    }

    private fun Map<String, Any?>.toJsonElementMap(): Map<String, JsonElement> =
        mapValues { (_, value) -> value.toJsonElement() }
}