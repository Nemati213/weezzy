package ru.itmo.nemat.weezzy.team

import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import ru.itmo.nemat.weezzy.team.application.TeamApplicationResponse
import ru.itmo.nemat.weezzy.team.application.TeamApplicationStatus
import ru.itmo.nemat.weezzy.team.recommendation.TeamMemberResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationPositionResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationTeamResponse

data class PositionSkill(val name: String, val common: Boolean)

fun currentLocalDateTime(): LocalDateTime =
    Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone())

fun TeamRecommendationPositionResponse.orderedSkills(): List<PositionSkill> = position.skills
    .map { PositionSkill(it.name, it.id in matchedSkillIds) }
    .sortedByDescending { it.common }

fun TeamRecommendationPositionResponse.note(applied: Boolean): String = when {
    applied -> "Отклик отправлен"
    matchedSkillIds.isNotEmpty() -> "Подходит по навыкам"
    else -> "Ищут в команду"
}

fun TeamRecommendationPositionResponse.terms(now: LocalDateTime): String =
    "${seatsText(position.remainingSlotsCount)}, ${deadlineText(request.recruitmentDeadline, now)}"

fun TeamRecommendationPositionResponse.hint(): String =
    position.description?.takeIf { it.isNotBlank() } ?: "Навыки не указаны"

fun TeamRecommendationPositionResponse.commonSkillsText(): String? =
    orderedSkills().filter { it.common }.namesOrNull()?.let { "Общие навыки: $it" }

fun TeamRecommendationPositionResponse.spokenText(applied: Boolean, now: LocalDateTime): String =
    listOfNotNull(
        "${note(applied)}: ${position.name}",
        terms(now),
        commonSkillsText(),
        orderedSkills().filterNot { it.common }.namesOrNull()?.let { "Другие навыки: $it" },
        hint().takeIf { position.skills.isEmpty() },
    ).joinToString(". ")

fun TeamRecommendationTeamResponse.roleText(member: TeamMemberResponse): String =
    member.positionName.withOwnerMark(member.profileId == ownerProfileId)

fun TeamResponse.roleText(member: TeamMemberResponse): String =
    member.positionName.withOwnerMark(member.profileId == ownerProfileId)

fun TeamMembershipResponse.roleText(): String = positionName.withOwnerMark(owner)

fun TeamMembershipResponse.summaryText(): String = when {
    status == TeamStatus.ARCHIVED -> "В архиве"
    remainingSlotsCount == 0L -> "${membersText(memberCount)}, свободных мест нет"
    else -> "${membersText(memberCount)}, свободно ${seatsText(remainingSlotsCount)}"
}

fun deadlineText(deadline: String, now: LocalDateTime): String {
    val until = LocalDateTime.parse(deadline)
    val time = "${until.hour.twoDigits()}:${until.minute.twoDigits()}"
    val days = now.date.daysUntil(until.date)
    val date = until.date.dayText()
    return when {
        until <= now -> "набор завершён"
        days == 0 -> "набор сегодня до $time"
        days == 1 -> "набор до завтра, $time"
        days < DAYS_IN_YEAR -> "набор до $date"
        else -> "набор до $date ${until.date.year}"
    }
}

fun TeamApplicationResponse.statusText(now: LocalDateTime): String {
    val date = LocalDateTime.parse(resolvedAt ?: createdAt).date
    val day = if (date.year == now.year) date.dayText() else "${date.dayText()} ${date.year}"
    return when (status) {
        TeamApplicationStatus.PENDING -> "На рассмотрении с $day"
        TeamApplicationStatus.ACCEPTED -> "Принят $day"
        TeamApplicationStatus.DECLINED -> "Отклонён $day"
        TeamApplicationStatus.WITHDRAWN -> "Отозван $day"
    }
}

fun seatsText(count: Long): String = "$count ${plural(count, "место", "места", "мест")}"

fun membersText(count: Long): String =
    "$count ${plural(count, "участник", "участника", "участников")}"

fun morePositionsText(count: Int): String =
    "Ещё $count ${plural(count.toLong(), "позиция", "позиции", "позиций")}"

fun moreMembersText(count: Int): String =
    "Ещё $count ${plural(count.toLong(), "участник", "участника", "участников")}"

fun String.breakableAfterHyphens(): String = replace("-", "-\u200B")

private fun String.withOwnerMark(owner: Boolean): String = if (owner) "$this, владелец" else this

private fun List<PositionSkill>.namesOrNull(): String? =
    joinToString { it.name }.ifEmpty { null }

private fun plural(count: Long, one: String, few: String, many: String): String = when {
    count % 100 in 11..14 -> many
    count % 10 == 1L -> one
    count % 10 in 2..4 -> few
    else -> many
}

private fun LocalDate.dayText() = "$day ${MONTHS[month.number - 1]}"

private fun Int.twoDigits() = toString().padStart(2, '0')

private const val DAYS_IN_YEAR = 365

private val MONTHS = listOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)
