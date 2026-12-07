package ru.itmo.nemat.weezzy.moderation

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody

class ReportApi(private val client: HttpClient) {

    suspend fun report(targetProfileId: String, request: CreateProfileReportRequest): ProfileReportResponse =
        client.post("api/reports/$targetProfileId") { setBody(request) }.body()
}
