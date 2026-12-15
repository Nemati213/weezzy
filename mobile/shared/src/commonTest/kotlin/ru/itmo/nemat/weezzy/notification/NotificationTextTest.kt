package ru.itmo.nemat.weezzy.notification

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NotificationTextTest {

    private val anna = NotificationProfileResponse(profileId = "p1", displayName = "Anna")
    private val team = NotificationTeamResponse("t1", "Rocket", "tp1", "Backend")
    private val location = NotificationLocationResponse("l1", "Кронверкский")

    @Test
    fun likeAndMatchUseProfileNameOrUnavailableText() {
        assertEquals(NotificationText("Новый лайк", "Anna"), notification("NEW_LIKE", profile = anna).text())
        assertEquals(
            NotificationText("Новый лайк", "Профиль недоступен"),
            notification("NEW_LIKE").text(),
        )
        assertEquals(
            NotificationText("Новый матч", "Anna — симпатия взаимна, напишите в Telegram"),
            notification("NEW_MATCH", profile = anna).text(),
        )
        assertEquals("Профиль недоступен", notification("NEW_MATCH").text().body)
    }

    @Test
    fun teamNotificationsShowTeamPositionAndCounterpart() {
        assertEquals(
            NotificationText("Новый отклик", "Anna · Rocket · Backend"),
            notification("TEAM_APPLICATION_RECEIVED", profile = anna, team = team).text(),
        )
        assertEquals(
            NotificationText("Отклик принят", "Rocket · Backend"),
            notification("TEAM_APPLICATION_ACCEPTED", team = team).text(),
        )
        assertEquals(
            NotificationText("Приглашение в команду", "Rocket · Backend"),
            notification("TEAM_INVITATION_RECEIVED", team = team).text(),
        )
        assertEquals("Приглашение принято", notification("TEAM_INVITATION_ACCEPTED").text().title)
        assertNull(notification("TEAM_INVITATION_CANCELLED").text().body)
        listOf(
            "TEAM_APPLICATION_DECLINED" to "Отклик отклонён",
            "TEAM_APPLICATION_WITHDRAWN" to "Отклик отозван",
            "TEAM_INVITATION_DECLINED" to "Приглашение отклонено",
            "TEAM_INVITATION_CANCELLED" to "Приглашение отозвано",
        ).forEach { (type, title) -> assertEquals(title, notification(type).text().title) }
    }

    @Test
    fun lunchNotificationsShowLocationAndTime() {
        val formed = notification(
            "LUNCH_GROUP_FORMED",
            location = location,
            payload = mapOf("timeSlot" to JsonPrimitive("2026-12-18T13:05:00")),
        )
        assertEquals(
            NotificationText("Компания на обед найдена", "Кронверкский · 18.12 в 13:05"),
            formed.text(),
        )
        val cancelled = notification(
            "LUNCH_GROUP_CANCELLED",
            payload = mapOf("timeSlot" to JsonArray(listOf(2026, 1, 2, 9, 30).map(::JsonPrimitive))),
        )
        assertEquals(NotificationText("Обед отменён", "02.01 в 09:30"), cancelled.text())
        val extension = notification(
            "LUNCH_EXTENSION_REQUESTED",
            location = location,
            payload = mapOf("targetTimeSlot" to JsonPrimitive("2026-12-18T13:30:00")),
        )
        assertEquals(
            NotificationText("Продлить поиск обеда?", "Кронверкский · можно перейти на 18.12 в 13:30"),
            extension.text(),
        )
        assertNull(notification("LUNCH_GROUP_FORMED").text().body)
    }

    @Test
    fun moderationNotificationsUsePayload() {
        val sanction = notification(
            "ADMIN_SANCTION",
            payload = mapOf(
                "type" to JsonPrimitive("TEMPORARY_SUSPENSION"),
                "reason" to JsonPrimitive("Спам"),
                "expiresAt" to JsonPrimitive("2026-12-25T10:00:00"),
            ),
        )
        assertEquals(NotificationText("Аккаунт ограничен", "Спам · до 25.12 в 10:00"), sanction.text())
        assertEquals(
            "Аккаунт заблокирован",
            notification("ADMIN_SANCTION", payload = mapOf("type" to JsonPrimitive("PERMANENT_BAN")))
                .text().title,
        )
        assertEquals(
            NotificationText("Ограничение снято", "Ошибка модерации"),
            notification(
                "ADMIN_SANCTION_REVOKED",
                payload = mapOf("revocationReason" to JsonPrimitive("Ошибка модерации")),
            ).text(),
        )
        val report = notification(
            "REPORT_DECISION",
            profile = anna,
            payload = mapOf("status" to JsonPrimitive("REJECTED"), "decision" to JsonPrimitive("Нарушений нет")),
        )
        assertEquals(NotificationText("Жалоба отклонена", "Anna · Нарушений нет"), report.text())
        assertEquals("Жалоба рассмотрена", notification("REPORT_DECISION").text().title)
    }

    @Test
    fun unknownTypeAndBrokenPayloadAreNeutral() {
        assertEquals(NotificationText("Новое уведомление", null), notification("SOMETHING_NEW").text())
        val broken = notification(
            "ADMIN_SANCTION",
            payload = mapOf("reason" to JsonPrimitive(42), "expiresAt" to JsonPrimitive("soon")),
        )
        assertEquals(NotificationText("Аккаунт ограничен", null), broken.text())
    }

    @Test
    fun profileTargetOpensProfileExceptReportDecision() {
        assertEquals(
            NotificationProfileTarget("p1", matched = false),
            notification("NEW_LIKE", profile = anna).profileTarget(),
        )
        assertEquals(
            NotificationProfileTarget("p1", matched = true),
            notification("NEW_MATCH", profile = anna).profileTarget(),
        )
        assertEquals(
            NotificationProfileTarget("p1", matched = false),
            notification("TEAM_APPLICATION_RECEIVED", profile = anna).profileTarget(),
        )
        assertNull(notification("NEW_LIKE").profileTarget())
        assertNull(notification("REPORT_DECISION", profile = anna).profileTarget())
    }

    @Test
    fun createdAtIsFormatted() {
        assertEquals("05.03 в 08:07", notification("NEW_LIKE", createdAt = "2026-03-05T08:07:59.123").createdAtText())
        assertNull(notification("NEW_LIKE", createdAt = null).createdAtText())
    }

    private fun notification(
        type: String,
        profile: NotificationProfileResponse? = null,
        team: NotificationTeamResponse? = null,
        location: NotificationLocationResponse? = null,
        payload: Map<String, JsonElement> = emptyMap(),
        createdAt: String? = "2026-12-18T10:00:00",
    ) = NotificationResponse(
        id = "n1",
        type = type,
        payload = buildJsonObject { payload.forEach { (key, value) -> put(key, value) } },
        createdAt = createdAt,
        profile = profile,
        team = team,
        location = location,
    )
}
