package com.example.quanlycongviechoctap.data.sync

import com.example.quanlycongviechoctap.BuildConfig
import com.example.quanlycongviechoctap.auth.awaitResult
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class RemoteSubject(
    val syncId: String,
    val version: Long,
    val deleted: Boolean,
    val content: JSONObject?
)

internal data class RemoteTask(
    val syncId: String,
    val subjectSyncId: String?,
    val version: Long,
    val deleted: Boolean,
    val content: JSONObject?
)

internal data class SyncSnapshot(
    val subjects: List<RemoteSubject>,
    val tasks: List<RemoteTask>,
    val schemaVersion: Int = 1
)

internal sealed interface PushResult {
    data class Applied(val version: Long) : PushResult
    data class Conflict(val code: String, val version: Long?, val current: JSONObject?) : PushResult
}

internal sealed class SyncApiException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class Unauthorized : SyncApiException("Authentication required")
    class Forbidden : SyncApiException("Account is not allowed to sync")
    class Retryable(cause: Throwable? = null) : SyncApiException("Sync service unavailable", cause)
    class Permanent(val httpStatus: Int, val code: String) : SyncApiException("Sync request rejected")
}

/** Authenticated P03 API client. It never logs request bodies, tokens, or response payloads. */
internal class SyncApiClient(
    private val baseUrl: String = BuildConfig.AI_BASE_URL,
    private val tokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        FirebaseAuth.getInstance().currentUser?.getIdToken(forceRefresh)?.awaitResult()?.token
    },
    private val connectTimeoutMillis: Int = 5_000,
    private val readTimeoutMillis: Int = 20_000
) {
    suspend fun push(operation: SyncOperationEntity): PushResult = withContext(Dispatchers.IO) {
        val body = JSONObject().put("operations", JSONArray().put(
            JSONObject()
                .put("operationId", operation.operationId)
                .put("type", operation.operationType)
                .put("syncId", operation.syncId)
                .put("baseVersion", operation.baseVersion)
                .put("content", JSONObject(operation.contentJson))
        ))
        val response = request("POST", "/v1/sync/push", body.toString())
        val json = parseJson(response.body)
        if (response.status == 409) {
            val detail = json.optJSONObject("detail")
            val conflicts = detail?.optJSONArray("conflicts")
            val conflict = conflicts?.optJSONObject(0)
                ?: throw SyncApiException.Permanent(409, "unknown_conflict")
            return@withContext PushResult.Conflict(
                code = conflict.optString("code", "sync_conflict"),
                version = conflict.longOrNull("currentVersion"),
                current = conflict.optJSONObject("current")
            )
        }
        val results = json.optJSONArray("results")
            ?: throw SyncApiException.Permanent(response.status, "invalid_receipt")
        val receipt = (0 until results.length()).asSequence()
            .mapNotNull(results::optJSONObject)
            .firstOrNull { it.optString("operationId") == operation.operationId }
            ?: throw SyncApiException.Permanent(response.status, "missing_receipt")
        PushResult.Applied(receipt.optLong("version"))
    }

    suspend fun pull(): SyncSnapshot = withContext(Dispatchers.IO) {
        val response = request("GET", "/v1/sync/pull", null)
        val json = parseJson(response.body)
        try {
            val snapshot = SyncSnapshot(
                subjects = json.requiredArray("subjects").toObjectList().map { item ->
                    RemoteSubject(
                        syncId = item.requiredString("syncId"),
                        version = item.requiredLong("version"),
                        deleted = item.requiredBoolean("deleted"),
                        content = item.requiredNullableObject("content")
                    )
                },
                tasks = json.requiredArray("tasks").toObjectList().map { item ->
                    RemoteTask(
                        syncId = item.requiredString("syncId"),
                        subjectSyncId = item.requiredNullableString("subjectId"),
                        version = item.requiredLong("version"),
                        deleted = item.requiredBoolean("deleted"),
                        content = item.requiredNullableObject("content")
                    )
                },
                schemaVersion = json.requiredLong("schemaVersion").toIntExact()
            )
            SyncSnapshotValidator.validate(snapshot)
            snapshot
        } catch (error: SyncApiException.Permanent) {
            throw error
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw invalidSnapshot()
        }
    }

    private suspend fun request(method: String, path: String, body: String?): HttpResult {
        val initialToken = try {
            tokenProvider(false)
        } catch (error: Exception) {
            throw SyncApiException.Unauthorized()
        }
        var response = requestOnce(method, path, body, initialToken)
        if (response.status == HttpURLConnection.HTTP_UNAUTHORIZED && initialToken != null) {
            val refreshed = try {
                tokenProvider(true)
            } catch (error: Exception) {
                throw SyncApiException.Unauthorized()
            } ?: throw SyncApiException.Unauthorized()
            response = requestOnce(method, path, body, refreshed)
        }
        return when (response.status) {
            in 200..299, 409 -> response
            HttpURLConnection.HTTP_UNAUTHORIZED -> throw SyncApiException.Unauthorized()
            HttpURLConnection.HTTP_FORBIDDEN -> throw SyncApiException.Forbidden()
            in 500..599 -> throw SyncApiException.Retryable()
            else -> {
                val code = runCatching { JSONObject(response.body).optJSONObject("detail")?.optString("code") }
                    .getOrNull().orEmpty()
                throw SyncApiException.Permanent(response.status, code.ifBlank { "request_rejected" })
            }
        }
    }

    private fun requestOnce(method: String, path: String, body: String?, token: String?): HttpResult {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = method
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer ${token.orEmpty()}")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpResult(status, text)
        } catch (error: SyncApiException) {
            throw error
        } catch (error: Exception) {
            throw SyncApiException.Retryable(error)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseJson(text: String): JSONObject = runCatching { JSONObject(text) }
        .getOrElse { throw SyncApiException.Permanent(200, "invalid_json") }

    private fun JSONObject.requiredArray(key: String): JSONArray =
        optJSONArray(key) ?: throw invalidSnapshot()

    private fun JSONArray.toObjectList(): List<JSONObject> = (0 until length()).map { index ->
        optJSONObject(index) ?: throw invalidSnapshot()
    }

    private fun JSONObject.requiredString(key: String): String =
        opt(key) as? String ?: throw invalidSnapshot()

    private fun JSONObject.requiredLong(key: String): Long {
        val number = opt(key) as? Number ?: throw invalidSnapshot()
        val value = number.toLong()
        if (!number.toDouble().isFinite() || number.toDouble() != value.toDouble()) throw invalidSnapshot()
        return value
    }

    private fun Long.toIntExact(): Int {
        if (this !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) throw invalidSnapshot()
        return toInt()
    }

    private fun JSONObject.requiredBoolean(key: String): Boolean =
        opt(key) as? Boolean ?: throw invalidSnapshot()

    private fun JSONObject.requiredNullableString(key: String): String? {
        if (!has(key)) throw invalidSnapshot()
        if (isNull(key)) return null
        return requiredString(key)
    }

    private fun JSONObject.requiredNullableObject(key: String): JSONObject? {
        if (!has(key)) throw invalidSnapshot()
        if (isNull(key)) return null
        return optJSONObject(key) ?: throw invalidSnapshot()
    }

    private fun invalidSnapshot() = SyncApiException.Permanent(200, "invalid_snapshot")

    private fun JSONObject.longOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private data class HttpResult(val status: Int, val body: String)
}
