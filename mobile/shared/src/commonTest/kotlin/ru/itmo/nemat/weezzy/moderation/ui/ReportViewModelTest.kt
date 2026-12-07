package ru.itmo.nemat.weezzy.moderation.ui

import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import ru.itmo.nemat.weezzy.TestApp
import ru.itmo.nemat.weezzy.created
import ru.itmo.nemat.weezzy.fail
import ru.itmo.nemat.weezzy.moderation.ProfileReportReason
import ru.itmo.nemat.weezzy.moderation.reportJson
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {

    private val path = "/api/reports/p1"

    private fun TestApp.viewModel() = ReportViewModel("p1", reportRepository)

    @Test
    fun validationErrorsDoNotSendRequest() = runViewModelTest {
        val app = TestApp()
        val viewModel = app.viewModel()

        viewModel.send()
        assertEquals("Выберите причину", viewModel.state.value.reasonError)

        viewModel.onReason(ProfileReportReason.OTHER)
        viewModel.send()
        advanceUntilIdle()

        assertNull(viewModel.state.value.reasonError)
        assertEquals("Опишите, что случилось", viewModel.state.value.commentError)
        assertTrue(app.backend.requests.isEmpty())

        viewModel.onReason(ProfileReportReason.SPAM)
        assertNull(viewModel.state.value.commentError)
    }

    @Test
    fun successfulReportIsSentOnce() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, created(reportJson("p1", "HARASSMENT")))
        val viewModel = app.viewModel()

        viewModel.onReason(ProfileReportReason.HARASSMENT)
        viewModel.onComment("грубит")
        viewModel.send()
        viewModel.send()
        assertTrue(viewModel.state.value.sending)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.sending)
        assertTrue(state.sent)
        assertEquals(
            """{"reason":"HARASSMENT","comment":"грубит"}""",
            app.backend.calls(HttpMethod.Post, path).single().body,
        )
        viewModel.send()
        advanceUntilIdle()
        assertEquals(1, app.backend.requests.size)
    }

    @Test
    fun duplicateReportShowsMessage() = runViewModelTest {
        val app = TestApp()
        app.backend.on(HttpMethod.Post, path, fail(409, "An open report already exists"))
        val viewModel = app.viewModel()

        viewModel.onReason(ProfileReportReason.SPAM)
        viewModel.send()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.sent)
        assertFalse(state.sending)
        assertEquals("Вы уже отправили жалобу на этот профиль — она на рассмотрении", state.error)
    }
}
