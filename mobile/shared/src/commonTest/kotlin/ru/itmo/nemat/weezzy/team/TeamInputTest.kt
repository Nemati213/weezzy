package ru.itmo.nemat.weezzy.team

import ru.itmo.nemat.weezzy.network.AppError
import ru.itmo.nemat.weezzy.network.defaultMessage
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class TeamInputTest {

    @Test
    fun messageValidationMatchesBackend() {
        val longest = "a".repeat(TeamInput.APPLICATION_MESSAGE_MAX)
        assertNull(TeamInput.applicationMessageError(""))
        assertNull(TeamInput.applicationMessageError(longest))
        assertNull(TeamInput.applicationMessageError("  $longest\n"))
        assertEquals("Не больше 2000 символов", TeamInput.applicationMessageError(longest + "a"))
    }

    @Test
    fun sendErrorsAreExplained() {
        val cases = mapOf(
            AppError.Http(400, "message: size must be between 0 and 2000") to
                "Проверьте сообщение: не больше 2000 символов",
            AppError.Http(404, "Team request not found: r1") to
                "Набор закрыт или команда больше недоступна",
            AppError.Http(409, COOLDOWN) to "Сейчас на эту позицию нельзя откликнуться",
            AppError.Network to
                "Нет соединения. Не удалось проверить, отправлен ли отклик. Попробуйте ещё раз",
        )
        cases.forEach { (error, text) -> assertEquals(text, TeamErrors.sendApplication(error)) }
    }

    @Test
    fun withdrawErrorsAreExplained() {
        val cases = mapOf(
            AppError.Http(404, "Team application not found: a1") to "Отклик не найден",
            AppError.Http(409, "Team application is already resolved: ACCEPTED") to
                "Команда уже ответила на этот отклик",
            AppError.Network to "Нет соединения. Не удалось отозвать отклик. Попробуйте ещё раз",
        )
        cases.forEach { (error, text) -> assertEquals(text, TeamErrors.withdrawApplication(error)) }
    }

    @Test
    fun teamDetailsAndLeavingErrorsAreExplained() {
        assertEquals(
            "Состав недоступен: команда в архиве или временно скрыта",
            TeamErrors.teamDetails(AppError.Http(404, "Team not found: t1")),
        )
        assertEquals(AppError.Network.defaultMessage(), TeamErrors.teamDetails(AppError.Network))
        val cases = mapOf(
            AppError.Http(404, "Team not found: t1") to "Команда не найдена",
            AppError.Http(409, "Team is not active: t1") to
                "Команда уже в архиве, выйти из неё нельзя",
            AppError.Network to "Нет соединения. Не удалось выйти из команды. Попробуйте ещё раз",
        )
        cases.forEach { (error, text) -> assertEquals(text, TeamErrors.leaveTeam(error)) }
    }

    @Test
    fun decisionIsExplained() {
        val cases = mapOf(
            TeamApplicationStatus.ACCEPTED to "Команда «Орбита» уже приняла ваш отклик",
            TeamApplicationStatus.DECLINED to "Команда «Орбита» отклонила ваш отклик",
            TeamApplicationStatus.WITHDRAWN to "Команда «Орбита» уже ответила на ваш отклик",
        )
        cases.forEach { (status, text) -> assertEquals(text, TeamErrors.decision(status, "Орбита")) }
    }

    @Test
    fun restrictionAndCommonErrorsAreTheSameForAllActions() {
        val banned = AppError.Http(403, "Account is permanently banned: spam")
        val unexpected = IllegalStateException("boom")
        messages.forEach { message ->
            assertEquals(
                "Доступ к аккаунту ограничен: Account is permanently banned: spam",
                message(banned),
            )
            assertEquals("Доступ к аккаунту ограничен", message(AppError.Http(403, null)))
            listOf(429, 503).map { AppError.Http(it, "server text") }.forEach { error ->
                assertEquals(error.defaultMessage(), message(error))
            }
            assertEquals(AppError.Unexpected(unexpected).defaultMessage(), message(unexpected))
        }
    }

    @Test
    fun serverTextIsNotShownForExpectedErrors() {
        listOf(400, 404, 409).forEach { status ->
            messages.forEach { message ->
                assertFalse("2026" in message(AppError.Http(status, COOLDOWN)))
            }
        }
    }

    private val messages: List<(Throwable) -> String> = listOf(
        TeamErrors::sendApplication,
        TeamErrors::withdrawApplication,
        TeamErrors::teamDetails,
        TeamErrors::leaveTeam,
        TeamErrors::common,
    )

    private companion object {
        const val COOLDOWN =
            "Reapplying for this team position is unavailable until 2026-12-26T12:00:00"
    }
}
