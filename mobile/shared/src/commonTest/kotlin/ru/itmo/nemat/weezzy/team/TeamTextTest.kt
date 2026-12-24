package ru.itmo.nemat.weezzy.team

import kotlinx.datetime.LocalDateTime
import ru.itmo.nemat.weezzy.network.WeezzyJson
import ru.itmo.nemat.weezzy.team.application.TeamApplicationResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationPositionResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TeamTextTest {

    private val now = LocalDateTime.parse("2026-12-25T18:30:00")

    private fun option(
        matched: List<String> = emptyList(),
        unmatched: List<String> = emptyList(),
    ) = WeezzyJson.decodeFromString<TeamRecommendationPositionResponse>(
        teamOptionJson("a", matched, unmatched),
    )

    @Test
    fun deadlineNamesNearestDays() {
        val cases = mapOf(
            "2026-12-25T23:59:00" to "набор сегодня до 23:59",
            "2026-12-25T18:31" to "набор сегодня до 18:31",
            "2026-12-26T09:05:00" to "набор до завтра, 09:05",
            "2026-12-27T00:00:00" to "набор до 27 декабря",
            "2027-02-03T23:59:00" to "набор до 3 февраля",
            "2027-12-24T23:59:00.123456" to "набор до 24 декабря",
            "2027-12-25T23:59:00" to "набор до 25 декабря 2027",
        )
        cases.forEach { (deadline, text) -> assertEquals(text, deadlineText(deadline, now)) }
    }

    @Test
    fun passedDeadlineMeansRecruitmentIsOver() {
        listOf("2026-12-25T18:30:00", "2026-12-25T10:00:00", "2026-12-24T23:59:00").forEach {
            assertEquals("набор завершён", deadlineText(it, now))
        }
    }

    @Test
    fun midnightTurnsTomorrowIntoToday() {
        val deadline = "2026-12-26T23:59:00"
        val beforeMidnight = LocalDateTime.parse("2026-12-25T23:59:59")
        val afterMidnight = LocalDateTime.parse("2026-12-26T00:00:00")
        assertEquals("набор до завтра, 23:59", deadlineText(deadline, beforeMidnight))
        assertEquals("набор сегодня до 23:59", deadlineText(deadline, afterMidnight))
    }

    @Test
    fun applicationStatusNamesItsDay() {
        fun text(status: String, resolvedAt: String? = null) =
            WeezzyJson.decodeFromString<TeamApplicationResponse>(
                teamApplicationJson("a1", status, resolvedAt = resolvedAt),
            ).statusText(now)

        assertEquals("На рассмотрении с 25 декабря", text("PENDING"))
        assertEquals("Принят 26 декабря", text("ACCEPTED", "2026-12-26T00:10:00"))
        assertEquals("Отклонён 1 января 2027", text("DECLINED", "2027-01-01T09:00:00.123"))
        assertEquals("Отозван 25 декабря", text("WITHDRAWN", "2026-12-25T13:00:00"))
    }

    @Test
    fun countsAreDeclined() {
        val seats = mapOf(
            1L to "1 место", 2L to "2 места", 4L to "4 места", 5L to "5 мест", 11L to "11 мест",
            12L to "12 мест", 21L to "21 место", 22L to "22 места", 111L to "111 мест",
        )
        seats.forEach { (count, text) -> assertEquals(text, seatsText(count)) }
        assertEquals("Ещё 1 позиция", morePositionsText(1))
        assertEquals("Ещё 4 позиции", morePositionsText(4))
        assertEquals("Ещё 5 участников", moreMembersText(5))
    }

    @Test
    fun lineMayBreakAfterHyphen() {
        assertEquals("Android-\u200Bразработчик", "Android-разработчик".breakableAfterHyphens())
        assertEquals("Дизайнер", "Дизайнер".breakableAfterHyphens())
    }

    @Test
    fun commonSkillsGoFirst() {
        val option = option(matched = listOf("k3"), unmatched = listOf("k1", "k2"))
        val reversed = option.copy(
            position = option.position.copy(skills = option.position.skills.reversed()),
        )

        assertEquals(
            listOf("Skill k3" to true, "Skill k2" to false, "Skill k1" to false),
            reversed.orderedSkills().map { it.name to it.common },
        )
    }

    @Test
    fun commonSkillsAreListedOnlyWhenPresent() {
        assertEquals(
            "Общие навыки: Skill k1, Skill k2",
            option(matched = listOf("k1", "k2"), unmatched = listOf("k3")).commonSkillsText(),
        )
        assertNull(option(unmatched = listOf("k3")).commonSkillsText())
    }

    @Test
    fun ownerIsMarkedAmongMembers() {
        val team = WeezzyJson.decodeFromString<TeamRecommendationResponse>(teamCardJson("t1")).team
        val owner = team.members.single()

        assertEquals("Designer, владелец", team.roleText(owner))
        assertEquals("Designer", team.roleText(owner.copy(profileId = "other")))
    }

    @Test
    fun membershipNamesRoleMembersAndFreeSeats() {
        fun membership(json: String) = WeezzyJson.decodeFromString<TeamMembershipResponse>(json)

        val member = membership(teamMembershipJson("t1"))
        assertEquals("Developer", member.roleText())
        assertEquals("3 участника, свободно 2 места", member.summaryText())
        val owner = membership(teamMembershipJson("t1", owner = true, members = 1, slots = 0))
        assertEquals("Developer, владелец", owner.roleText())
        assertEquals("1 участник, свободных мест нет", owner.summaryText())
        val archived = membership(teamMembershipJson("t1", status = "ARCHIVED"))
        assertEquals("В архиве", archived.summaryText())
        assertEquals("5 участников", membersText(5))
    }

    @Test
    fun ownerIsMarkedInOwnTeam() {
        val team = WeezzyJson.decodeFromString<TeamResponse>(teamJson("t1"))

        assertEquals(
            listOf("Designer, владелец", "Developer"),
            team.members.map { team.roleText(it) },
        )
    }

    @Test
    fun noteDependsOnApplicationAndCommonSkills() {
        assertEquals("Подходит по навыкам", option(matched = listOf("k1")).note(applied = false))
        assertEquals("Ищут в команду", option(unmatched = listOf("k1")).note(applied = false))
        assertEquals("Отклик отправлен", option(matched = listOf("k1")).note(applied = true))
    }

    @Test
    fun spokenTextContainsWholePosition() {
        assertEquals(
            "Подходит по навыкам: Position a. 1 место, набор до 10 января. " +
                "Общие навыки: Skill k1, Skill k2. Другие навыки: Skill k3",
            option(listOf("k1", "k2"), listOf("k3")).spokenText(applied = false, now = now),
        )
        val empty = option()
        assertEquals(
            "Отклик отправлен: Position a. 1 место, набор до 10 января. Навыки не указаны",
            empty.spokenText(applied = true, now = now),
        )
        val described = empty.copy(position = empty.position.copy(description = "Собрать стенд"))
        assertEquals("Собрать стенд", described.hint())
    }
}
