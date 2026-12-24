package ru.itmo.nemat.weezzy.team

import kotlin.time.Clock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationPositionResponse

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

fun TeamRecommendationPositionResponse.spokenText(applied: Boolean, now: LocalDateTime): String {
    val (common, other) = orderedSkills().partition { it.common }
    return listOfNotNull(
        "${note(applied)}: ${position.name}",
        terms(now),
        common.joinToString { it.name }.ifEmpty { null }?.let { "Общие навыки: $it" },
        other.joinToString { it.name }.ifEmpty { null }?.let { "Другие навыки: $it" },
        hint().takeIf { position.skills.isEmpty() },
    ).joinToString(". ")
}

fun deadlineText(deadline: String, now: LocalDateTime): String {
    val until = LocalDateTime.parse(deadline)
    val time = "${until.hour.twoDigits()}:${until.minute.twoDigits()}"
    val days = now.date.daysUntil(until.date)
    val date = "${until.date.day} ${MONTHS[until.date.month.number - 1]}"
    return when {
        until <= now -> "набор завершён"
        days == 0 -> "набор сегодня до $time"
        days == 1 -> "набор до завтра, $time"
        days < DAYS_IN_YEAR -> "набор до $date"
        else -> "набор до $date ${until.date.year}"
    }
}

fun seatsText(count: Long): String = "$count ${plural(count, "место", "места", "мест")}"

fun morePositionsText(count: Int): String =
    "Ещё $count ${plural(count.toLong(), "позиция", "позиции", "позиций")}"

fun moreMembersText(count: Int): String =
    "Ещё $count ${plural(count.toLong(), "участник", "участника", "участников")}"

fun String.breakableAfterHyphens(): String = replace("-", "-\u200B")

private fun plural(count: Long, one: String, few: String, many: String): String = when {
    count % 100 in 11..14 -> many
    count % 10 == 1L -> one
    count % 10 in 2..4 -> few
    else -> many
}

private fun Int.twoDigits() = toString().padStart(2, '0')

private const val DAYS_IN_YEAR = 365

private val MONTHS = listOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)
