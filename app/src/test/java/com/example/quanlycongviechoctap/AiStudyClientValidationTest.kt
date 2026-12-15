package com.example.quanlycongviechoctap

import com.example.quanlycongviechoctap.data.AiServiceException
import com.example.quanlycongviechoctap.data.AiStudyClient
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AiStudyClientValidationTest {
    @Test fun aiClientRefreshesAnIdTokenOnceAfterUnauthorizedResponse() {
        val requests = AtomicInteger()
        val authorizationHeaders = CopyOnWriteArrayList<String?>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ai/task-breakdown") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            authorizationHeaders += exchange.requestHeaders.getFirst("Authorization")
            if (requests.incrementAndGet() == 1) {
                exchange.sendResponseHeaders(401, -1)
            } else {
                val body = """{"steps":["Phân tích","Thực hiện","Kiểm tra"]}"""
                    .toByteArray(Charsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            exchange.close()
        }
        server.start()
        try {
            val tokenRefreshes = mutableListOf<Boolean>()
            val client = AiStudyClient(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                tokenProvider = { forceRefresh ->
                    tokenRefreshes += forceRefresh
                    if (forceRefresh) "fresh-token" else "stale-token"
                }
            )
            assertEquals(
                """{"steps":["Phân tích","Thực hiện","Kiểm tra"]}""",
                kotlinx.coroutines.runBlocking { client.postRaw("/ai/task-breakdown", "{}").body }
            )
            assertEquals(listOf(false, true), tokenRefreshes)
            assertEquals(2, requests.get())
            assertEquals(listOf("Bearer stale-token", "Bearer fresh-token"), authorizationHeaders)
        } finally {
            server.stop(0)
        }
    }

    @Test fun stepSuggestionsAreTrimmedAndMustBeUniqueAndUseful() {
        assertEquals(
            listOf("Phân tích yêu cầu", "Thiết kế dữ liệu", "Kiểm thử"),
            AiStudyClient.validateStepSuggestions(
                listOf(" Phân tích yêu cầu ", "Thiết kế dữ liệu", "Kiểm thử")
            )
        )
        assertThrows(AiServiceException::class.java) {
            AiStudyClient.validateStepSuggestions(
                listOf("A", "b", "c"), listOf(" a ")
            )
        }
        assertThrows(AiServiceException::class.java) {
            AiStudyClient.validateStepSuggestions(listOf("A", "a", "B"))
        }
    }

    @Test fun planMustCoverEachStepOnceAndRespectDateAndDailyLimits() {
        val today = LocalDate.of(2026, 12, 12)
        val due = today.plusDays(2)
        val valid = AiStudyClient.validatePlanAssignments(
            listOf(1L to today, 2L to today.plusDays(1), 3L to due),
            listOf(1L, 2L, 3L), today, due, 1
        )
        assertEquals(today.plusDays(1), valid[2L])

        assertThrows(AiServiceException::class.java) {
            AiStudyClient.validatePlanAssignments(
                listOf(1L to today, 1L to due, 3L to due),
                listOf(1L, 2L, 3L), today, due, 2
            )
        }
        assertThrows(AiServiceException::class.java) {
            AiStudyClient.validatePlanAssignments(
                listOf(1L to today, 2L to today, 3L to today),
                listOf(1L, 2L, 3L), today, due, 2
            )
        }
        assertThrows(AiServiceException::class.java) {
            AiStudyClient.validatePlanAssignments(
                listOf(1L to today.minusDays(1), 2L to today, 3L to due),
                listOf(1L, 2L, 3L), today, due, 2
            )
        }
    }
}
