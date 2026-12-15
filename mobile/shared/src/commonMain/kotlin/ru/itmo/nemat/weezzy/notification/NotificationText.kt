package ru.itmo.nemat.weezzy.notification

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

data class NotificationText(val title: String, val body: String?)

data class NotificationProfileTarget(val profileId: String, val matched: Boolean)

private const val UNAVAILABLE = "Профиль недоступен"

fun NotificationResponse.text(): NotificationText {
    val name = profile?.displayName
    val teamLine = team?.let { listOfNotNull(it.name, it.positionName).joinToString(" · ") }
    val lunchLine = listOfNotNull(location?.name, dateTime(payload["timeSlot"]))
        .joinToString(" · ").ifBlank { null }
    return when (type) {
        "NEW_LIKE" -> NotificationText("Новый лайк", name ?: UNAVAILABLE)
        "NEW_MATCH" -> NotificationText(
            "Новый матч",
            name?.let { "$it — симпатия взаимна, напишите в Telegram" } ?: UNAVAILABLE,
        )
        "REPORT_DECISION" -> NotificationText(
            reportTitle(string("status")),
            listOfNotNull(name, string("decision")).joinToString(" · ").ifBlank { null },
        )
        "ADMIN_SANCTION" -> NotificationText(
            if (string("type") == "PERMANENT_BAN") "Аккаунт заблокирован" else "Аккаунт ограничен",
            listOfNotNull(
                string("reason"),
                dateTime(payload["expiresAt"])?.let { "до $it" },
            ).joinToString(" · ").ifBlank { null },
        )
        "ADMIN_SANCTION_REVOKED" -> NotificationText(
            "Ограничение снято",
            string("revocationReason"),
        )
        "LUNCH_GROUP_FORMED" -> NotificationText("Компания на обед найдена", lunchLine)
        "LUNCH_GROUP_CANCELLED" -> NotificationText("Обед отменён", lunchLine)
        "LUNCH_EXTENSION_REQUESTED" -> NotificationText(
            "Продлить поиск обеда?",
            listOfNotNull(
                location?.name,
                dateTime(payload["targetTimeSlot"])?.let { "можно перейти на $it" },
            ).joinToString(" · ").ifBlank { null },
        )
        "TEAM_INVITATION_RECEIVED" -> NotificationText("Приглашение в команду", teamLine)
        "TEAM_INVITATION_ACCEPTED" -> NotificationText("Приглашение принято", withName(name, teamLine))
        "TEAM_INVITATION_DECLINED" -> NotificationText("Приглашение отклонено", withName(name, teamLine))
        "TEAM_INVITATION_CANCELLED" -> NotificationText("Приглашение отозвано", teamLine)
        "TEAM_APPLICATION_RECEIVED" -> NotificationText("Новый отклик", withName(name, teamLine))
        "TEAM_APPLICATION_ACCEPTED" -> NotificationText("Отклик принят", teamLine)
        "TEAM_APPLICATION_DECLINED" -> NotificationText("Отклик отклонён", teamLine)
        "TEAM_APPLICATION_WITHDRAWN" -> NotificationText("Отклик отозван", withName(name, teamLine))
        else -> NotificationText("Новое уведомление", null)
    }
}

fun NotificationResponse.profileTarget(): NotificationProfileTarget? {
    val profileId = profile?.profileId ?: return null
    if (type == "REPORT_DECISION") return null
    return NotificationProfileTarget(profileId, matched = type == "NEW_MATCH")
}

val NotificationResponse.unread: Boolean get() = readAt == null

fun NotificationResponse.createdAtText(): String? = createdAt?.let { dateTime(JsonPrimitive(it)) }

private fun NotificationResponse.string(key: String): String? =
    (payload[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

private fun reportTitle(status: String?) = when (status) {
    "REJECTED" -> "Жалоба отклонена"
    else -> "Жалоба рассмотрена"
}

private fun withName(name: String?, teamLine: String?): String? =
    listOfNotNull(name, teamLine).joinToString(" · ").ifBlank { null }

private val ISO_DATE_TIME = Regex("""^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})""")

internal fun dateTime(value: JsonElement?): String? {
    val parts: List<Int> = when (value) {
        is JsonPrimitive -> value.takeIf { it.isString }?.content
            ?.let { ISO_DATE_TIME.find(it) }
            ?.destructured?.toList()?.map { it.toInt() }
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.takeIf { it.size >= 5 }
        else -> null
    } ?: return null
    val (_, month, day, hour, minute) = parts
    return "${two(day)}.${two(month)} в ${two(hour)}:${two(minute)}"
}

private fun two(value: Int) = value.toString().padStart(2, '0')
