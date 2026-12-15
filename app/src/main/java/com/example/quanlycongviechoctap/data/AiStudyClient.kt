package com.example.quanlycongviechoctap.data

import com.example.quanlycongviechoctap.BuildConfig
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import com.example.quanlycongviechoctap.auth.awaitResult
import com.google.firebase.auth.FirebaseAuth
import java.time.LocalDate
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AiServiceException(message: String, cause: Throwable? = null) : IOException(message, cause)

internal data class AiHttpResponse(val status: Int, val body: String)

interface AiStudyService {
    suspend fun suggestSteps(
        taskTitle: String,
        subject: String,
        description: String,
        existingSteps: List<String>
    ): List<String>

    suspend fun suggestPlan(
        taskTitle: String,
        today: LocalDate,
        dueDate: LocalDate,
        dailyLimit: Int,
        steps: List<StepEntity>
    ): Map<Long, LocalDate>
}

class AiStudyClient(
    private val baseUrl: String = BuildConfig.AI_BASE_URL,
    private val connectTimeoutMillis: Int = 5_000,
    private val readTimeoutMillis: Int = 60_000,
    private val tokenProvider: suspend (forceRefresh: Boolean) -> String? = { forceRefresh ->
        FirebaseAuth.getInstance().currentUser?.getIdToken(forceRefresh)?.awaitResult()?.token
    }
) : AiStudyService {
    override suspend fun suggestSteps(
        taskTitle: String,
        subject: String,
        description: String,
        existingSteps: List<String>
    ): List<String> = withContext(Dispatchers.IO) {
        val response = post(
            "/ai/task-breakdown",
            JSONObject()
                .put("task_title", taskTitle)
                .put("subject", subject)
                .put("description", description)
                .put("existing_steps", JSONArray(existingSteps))
        )
        val raw = response.optJSONArray("steps")
            ?: throw AiServiceException("AI returned no steps")
        val titles = (0 until raw.length()).map { raw.opt(it) as? String ?: "" }
        validateStepSuggestions(titles, existingSteps)
    }

    override suspend fun suggestPlan(
        taskTitle: String,
        today: LocalDate,
        dueDate: LocalDate,
        dailyLimit: Int,
        steps: List<StepEntity>
    ): Map<Long, LocalDate> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("task_title", taskTitle)
            .put("today", today.toString())
            .put("due_date", dueDate.toString())
            .put("daily_limit", dailyLimit)
            .put("steps", JSONArray().apply {
                steps.forEach { put(JSONObject().put("id", it.id).put("title", it.title)) }
            })
        val response = post("/ai/study-plan", body)
        val raw = response.optJSONArray("assignments")
            ?: throw AiServiceException("AI returned no plan")
        val assignments = (0 until raw.length()).map { index ->
            val item = raw.optJSONObject(index) ?: throw AiServiceException("Invalid plan item")
            val id = item.optLong("step_id", -1L)
            val date = runCatching { LocalDate.parse(item.optString("date")) }
                .getOrElse { throw AiServiceException("Invalid plan date", it) }
            id to date
        }
        validatePlanAssignments(
            assignments = assignments,
            expectedStepIds = steps.map(StepEntity::id),
            today = today,
            dueDate = dueDate,
            dailyLimit = dailyLimit
        )
    }

    private suspend fun post(path: String, body: JSONObject): JSONObject {
        val result = postRaw(path, body.toString())
        return runCatching { JSONObject(result.body) }
            .getOrElse { throw AiServiceException("AI service returned invalid JSON", it) }
    }

    internal suspend fun postRaw(path: String, body: String): AiHttpResponse {
        val initialToken = try {
            tokenProvider(false)
        } catch (error: Exception) {
            throw AiServiceException("Không lấy được phiên Firebase để gọi dịch vụ AI", error)
        }
        var result = postOnce(path, body, initialToken)
        if (result.status == HttpURLConnection.HTTP_UNAUTHORIZED && initialToken != null) {
            val refreshedToken = try {
                tokenProvider(true)
            } catch (error: Exception) {
                throw AiServiceException("Phiên đăng nhập hết hạn. Vui lòng đăng nhập lại.", error)
            } ?: throw AiServiceException("Phiên đăng nhập hết hạn. Vui lòng đăng nhập lại.")
            result = postOnce(path, body, refreshedToken)
        }
        if (result.status !in 200..299) {
            throw AiServiceException(
                when (result.status) {
                    HttpURLConnection.HTTP_UNAUTHORIZED -> "Cần đăng nhập để gọi dịch vụ AI"
                    HttpURLConnection.HTTP_FORBIDDEN -> "Tài khoản không có quyền gọi dịch vụ AI"
                    503 -> "AI service is not configured"
                    504 -> "AI request timed out"
                    else -> "AI service returned HTTP ${result.status}"
                }
            )
        }
        return result
    }

    private fun postOnce(path: String, body: String, token: String?): AiHttpResponse {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            if (!token.isNullOrBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            val status = connection.responseCode
            if (status !in 200..299) return AiHttpResponse(status, "")
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return AiHttpResponse(status, text)
        } catch (error: AiServiceException) {
            throw error
        } catch (error: Exception) {
            throw AiServiceException("Could not reach the AI service", error)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        fun validateStepSuggestions(
            titles: List<String>,
            existingTitles: List<String> = emptyList()
        ): List<String> {
            if (titles.size !in 3..12) throw AiServiceException("Invalid number of AI steps")
            val seen = existingTitles.map { normalize(it) }.toMutableSet()
            return titles.map { raw ->
                val title = raw.trim()
                val normalized = normalize(title)
                if (title.isEmpty() || title.length > 180 || !seen.add(normalized)) {
                    throw AiServiceException("AI returned duplicate or invalid steps")
                }
                title
            }
        }

        fun validatePlanAssignments(
            assignments: List<Pair<Long, LocalDate>>,
            expectedStepIds: List<Long>,
            today: LocalDate,
            dueDate: LocalDate,
            dailyLimit: Int
        ): Map<Long, LocalDate> {
            if (dailyLimit !in 1..5 || expectedStepIds.isEmpty() ||
                expectedStepIds.distinct().size != expectedStepIds.size ||
                assignments.size != expectedStepIds.size
            ) throw AiServiceException("AI returned an incomplete plan")

            val assignmentMap = assignments.toMap()
            if (assignmentMap.size != assignments.size || assignmentMap.keys != expectedStepIds.toSet()) {
                throw AiServiceException("AI plan must include every step exactly once")
            }
            if (assignments.any { (_, date) -> date < today || date > dueDate }) {
                throw AiServiceException("AI plan contains a date outside the allowed range")
            }
            if (assignments.groupingBy { it.second }.eachCount().values.any { it > dailyLimit }) {
                throw AiServiceException("AI plan exceeds the daily limit")
            }
            return assignmentMap
        }

        private fun normalize(value: String) = value.trim().lowercase(Locale.ROOT)
    }
}
