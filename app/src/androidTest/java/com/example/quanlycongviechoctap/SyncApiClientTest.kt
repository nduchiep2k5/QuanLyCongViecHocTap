package com.example.quanlycongviechoctap

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.sync.PushResult
import com.example.quanlycongviechoctap.data.sync.SyncApiClient
import com.example.quanlycongviechoctap.data.sync.SyncApiException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SyncApiClientTest {
    @Test fun unauthorizedRefreshesTokenExactlyOnce() = runBlocking {
        val server = FakeHttpServer(
            listOf(
                401 to "{\"detail\":\"invalid token\"}",
                200 to "{\"schemaVersion\":1,\"subjects\":[],\"tasks\":[]}"
            )
        )
        val calls = mutableListOf<Boolean>()
        try {
            val snapshot = SyncApiClient(
                baseUrl = server.baseUrl,
                tokenProvider = { forceRefresh -> calls += forceRefresh; "test-token" }
            ).pull()
            assertTrue(snapshot.subjects.isEmpty())
            assertTrue(snapshot.tasks.isEmpty())
            assertEquals(1, snapshot.schemaVersion)
            assertEquals(listOf(false, true), calls)
        } finally {
            server.close()
        }
    }

    @Test fun incompleteSnapshotIsRejectedAndNotInterpretedAsAnEmptyAccount() = runBlocking {
        val server = FakeHttpServer(listOf(200 to """{"schemaVersion":1,"subjects":[]}"""))
        try {
            val error = runCatching {
                SyncApiClient(server.baseUrl, tokenProvider = { "test-token" }).pull()
            }.exceptionOrNull()
            assertTrue(error is SyncApiException.Permanent)
            assertEquals("invalid_snapshot", (error as SyncApiException.Permanent).code)
        } finally {
            server.close()
        }
    }

    @Test fun forbiddenIsDistinctAndAConflictReturnsCurrentVersion() = runBlocking {
        val forbiddenServer = FakeHttpServer(listOf(403 to "{\"detail\":\"forbidden\"}"))
        try {
            val error = runCatching {
                SyncApiClient(forbiddenServer.baseUrl, tokenProvider = { "test-token" }).pull()
            }.exceptionOrNull()
            assertTrue(error is SyncApiException.Forbidden)
        } finally {
            forbiddenServer.close()
        }

        val operationId = UUID.randomUUID().toString()
        val entityId = UUID.randomUUID().toString()
        val conflictServer = FakeHttpServer(
            listOf(
                409 to """{"detail":{"code":"sync_conflict","conflicts":[{"operationId":"$operationId","code":"version_conflict","currentVersion":3,"current":{"syncId":"$entityId","version":3,"deleted":false,"content":{"subjectName":"Remote","colorHex":"#5146E5"}}}]}}"""
            )
        )
        try {
            val result = SyncApiClient(conflictServer.baseUrl, tokenProvider = { "test-token" }).push(
                SyncOperationEntity(
                    operationId = operationId,
                    entityType = SyncOperationEntity.SUBJECT,
                    operationType = "subject.upsert",
                    syncId = entityId,
                    baseVersion = 2,
                    contentJson = "{\"subjectName\":\"Local\",\"colorHex\":\"#5146E5\"}"
                )
            )
            assertTrue(result is PushResult.Conflict)
            assertEquals(3L, (result as PushResult.Conflict).version)
            assertEquals("version_conflict", result.code)
        } finally {
            conflictServer.close()
        }
    }

    private class FakeHttpServer(responses: List<Pair<Int, String>>) {
        private val socket = ServerSocket(0)
        val baseUrl = "http://127.0.0.1:${socket.localPort}"
        private val thread = Thread {
            responses.forEach { (status, body) ->
                runCatching { socket.accept().use { respond(it, status, body) } }
            }
        }.apply { start() }

        fun close() {
            runCatching { socket.close() }
            thread.join(2_000)
        }

        private fun respond(client: Socket, status: Int, body: String) {
            val input = client.getInputStream().bufferedReader(Charsets.US_ASCII)
            input.readLine()
            while (input.readLine()?.isNotEmpty() == true) { }
            val bytes = body.toByteArray(Charsets.UTF_8)
            val phrase = when (status) {
                200 -> "OK"
                401 -> "Unauthorized"
                403 -> "Forbidden"
                409 -> "Conflict"
                else -> "Error"
            }
            val header = "HTTP/1.1 $status $phrase\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
            client.getOutputStream().apply {
                write(header.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }
    }
}
