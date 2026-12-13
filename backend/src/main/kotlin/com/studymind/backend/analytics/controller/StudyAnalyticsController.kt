package com.studymind.backend.analytics.controller

import com.studymind.backend.analytics.dto.StudyDashboardResponse
import com.studymind.backend.analytics.service.StudyAnalyticsService
import com.studymind.backend.common.response.ApiResponse
import com.studymind.backend.security.model.SecurityUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/study")
@Tag(name = "Study Analytics", description = "Study dashboard, automatic streak tracking, upcoming exams, and per-subject progress")
class StudyAnalyticsController(
    private val studyAnalyticsService: StudyAnalyticsService
) {

    @GetMapping("/dashboard")
    @Operation(summary = "Get aggregated study dashboard (streak, 7-day activity, continue reading, upcoming exams, subject progress)")
    fun getDashboard(
        @AuthenticationPrincipal principal: SecurityUser,
        @RequestParam(name = "zoneId", required = false) zoneId: String?
    ): ResponseEntity<ApiResponse<StudyDashboardResponse>> {
        val dashboard = studyAnalyticsService.getDashboard(principal.id, zoneId)
        return ResponseEntity.ok(
            ApiResponse.success(data = dashboard, message = "Study dashboard retrieved successfully")
        )
    }
}
