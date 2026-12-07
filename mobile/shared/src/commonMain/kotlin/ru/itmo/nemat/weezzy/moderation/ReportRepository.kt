package ru.itmo.nemat.weezzy.moderation

import ru.itmo.nemat.weezzy.network.apiCall

class ReportRepository(private val api: ReportApi) {

    suspend fun report(
        targetProfileId: String,
        reason: ProfileReportReason,
        comment: String,
    ): Result<ProfileReportResponse> = apiCall {
        api.report(
            targetProfileId,
            CreateProfileReportRequest(reason, comment.trim().ifEmpty { null }),
        )
    }
}
