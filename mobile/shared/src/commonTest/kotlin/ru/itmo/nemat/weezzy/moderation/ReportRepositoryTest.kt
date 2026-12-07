package ru.itmo.nemat.weezzy.moderation

import io.ktor.http.HttpMethod
import kotlinx.io.IOException
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

fun reportJson(target: String, reason: String = "SPAM") =
    """{"id":"r1","reporterProfileId":"me","targetProfileId":"$target","reason":"$reason",""" +
        """"comment":null,"status":"OPEN","createdAt":"2026-12-07T12:00:00"}"""

class ReportRepositoryTest {

    private val path = "/api/reports/p1"

    @Test
    fun reportSendsReasonAndTrimmedComment() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, created(reportJson("p1", "OTHER")))

        val report = app.reportRepository.report("p1", ProfileReportReason.OTHER, "  пишет гадости ")
            .getOrThrow()

        assertEquals(ProfileReportReason.OTHER, report.reason)
        assertEquals(
            """{"reason":"OTHER","comment":"пишет гадости"}""",
            app.backend.calls(HttpMethod.Post, path).single().body,
        )
    }

    @Test
    fun blankCommentIsOmitted() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, created(reportJson("p1")))

        app.reportRepository.report("p1", ProfileReportReason.SPAM, "   ").getOrThrow()

        assertEquals("""{"reason":"SPAM"}""", app.backend.requests.single().body)
    }

    @Test
    fun errorsAreMappedToMessages() = runViewModelTest {
        val cases = mapOf(
            fail(409, "An open report from profile a against profile b already exists") to
                "Вы уже отправили жалобу на этот профиль — она на рассмотрении",
            fail(409, "Cannot interact with deleted profile: p1") to "Пользователь удалил профиль",
            fail(404) to "Профиль недоступен",
            fail(400) to "Проверьте причину и комментарий",
            fail(500) to "Сервер временно недоступен. Попробуйте позже",
        )
        cases.forEach { (response, message) ->
            val app = TestApp()
            app.backend.on(HttpMethod.Post, path, response)
            val error = app.reportRepository.report("p1", ProfileReportReason.SPAM, "").exceptionOrNull()
            assertEquals(message, ReportErrors.create(assertIs<AppError.Http>(error)))
        }
        val offline = TestApp()
        offline.backend.on(HttpMethod.Post, path) { throw IOException("offline") }
        val error = offline.reportRepository.report("p1", ProfileReportReason.SPAM, "").exceptionOrNull()
        assertIs<AppError.Network>(error)
    }

    @Test
    fun commentValidationMatchesBackend() {
        assertNull(ReportInput.commentError(ProfileReportReason.SPAM, ""))
        assertEquals("Опишите, что случилось", ReportInput.commentError(ProfileReportReason.OTHER, "  "))
        assertNull(ReportInput.commentError(ProfileReportReason.OTHER, "a".repeat(ReportInput.COMMENT_MAX)))
        assertEquals(
            "Не больше ${ReportInput.COMMENT_MAX} символов",
            ReportInput.commentError(ProfileReportReason.SPAM, "a".repeat(ReportInput.COMMENT_MAX + 1)),
        )
        assertEquals("Выберите причину", ReportInput.reasonError(null))
    }
}
