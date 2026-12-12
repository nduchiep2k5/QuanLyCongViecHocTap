package com.example.quanlycongviechoctap

import com.example.quanlycongviechoctap.data.AiServiceException
import com.example.quanlycongviechoctap.data.AiStudyClient
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AiStudyClientValidationTest {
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
