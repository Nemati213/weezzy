package ru.itmo.nemat.weezzy.team.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDateTime
import ru.itmo.nemat.weezzy.designsystem.WeezzyAvatar
import ru.itmo.nemat.weezzy.designsystem.WeezzyBottomSheet
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySectionTitle
import ru.itmo.nemat.weezzy.designsystem.WeezzyTag
import ru.itmo.nemat.weezzy.designsystem.WeezzyTextField
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.feed.FeedNotice
import ru.itmo.nemat.weezzy.feed.ui.FeedNoticeMessage
import ru.itmo.nemat.weezzy.profile.ordered
import ru.itmo.nemat.weezzy.team.PositionSkill
import ru.itmo.nemat.weezzy.team.TeamInput
import ru.itmo.nemat.weezzy.team.breakableAfterHyphens
import ru.itmo.nemat.weezzy.team.commonSkillsText
import ru.itmo.nemat.weezzy.team.note
import ru.itmo.nemat.weezzy.team.orderedSkills
import ru.itmo.nemat.weezzy.team.recommendation.TeamMemberResponse
import ru.itmo.nemat.weezzy.team.roleText
import ru.itmo.nemat.weezzy.team.terms

@Composable
fun TeamSheet(
    card: TeamFeedCard,
    now: LocalDateTime,
    notice: FeedNotice?,
    onOpenProfile: (String) -> Unit,
    onOpenPosition: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val team = card.recommendation.team
    WeezzyBottomSheet(onDismiss = onDismiss) {
        notice?.let { FeedNoticeMessage(it) }
        Text(team.name.breakableAfterHyphens(), style = WeezzyTheme.typography.headlineSmall)
        Text(team.purpose, style = WeezzyTheme.typography.bodyLarge)
        Description("О команде", team.description)
        WeezzySectionTitle("Кого ищем")
        Column {
            card.recommendation.options.forEach { option ->
                val applied = option.position.id in card.applications
                WeezzyListRow(
                    title = option.position.name.breakableAfterHyphens(),
                    subtitle = if (applied) option.note(applied = true) else option.terms(now),
                    caption = option.commonSkillsText().takeUnless { applied },
                    icon = if (applied) WeezzyIcons.Check else WeezzyIcons.Forward,
                    onClick = { onOpenPosition(option.position.id) },
                )
            }
        }
        WeezzySectionTitle("Участники")
        Column {
            team.members.forEach { member ->
                TeamMemberRow(
                    member = member,
                    role = team.roleText(member),
                    onClick = { onOpenProfile(member.profileId) },
                )
            }
        }
    }
}

@Composable
fun TeamPositionSheet(
    form: TeamPositionForm,
    busy: Boolean,
    now: LocalDateTime,
    onMessage: (String) -> Unit,
    onSend: () -> Unit,
    onWithdraw: () -> Unit,
    onActivateProfile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val option = form.option
    val application = form.application
    val (common, other) = option.orderedSkills().partition { it.common }
    WeezzyBottomSheet(
        onDismiss = onDismiss,
        bottom = {
            form.error?.let {
                WeezzyMessage(
                    it,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (form.profileHidden) {
                WeezzySecondaryButton(
                    text = "Сделать профиль видимым",
                    onClick = onActivateProfile,
                    enabled = !busy,
                )
            }
            if (application == null) {
                WeezzyPrimaryButton(text = "Откликнуться", onClick = onSend, loading = busy)
            } else {
                WeezzySecondaryButton(
                    text = "Отозвать отклик",
                    onClick = onWithdraw,
                    enabled = !busy,
                )
            }
        },
    ) {
        Text(
            option.position.name.breakableAfterHyphens(),
            style = WeezzyTheme.typography.headlineSmall,
        )
        Column(verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs)) {
            Caption(form.teamName)
            Caption(option.terms(now))
        }
        option.position.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = WeezzyTheme.typography.bodyLarge)
        }
        Skills("Общие навыки", common)
        Skills(if (common.isEmpty()) "Навыки" else "Другие навыки", other)
        if (application == null && common.isEmpty() && other.isNotEmpty()) {
            Caption("Общих навыков нет, но откликнуться можно")
        }
        Description(option.request.title, option.request.description)
        if (application == null) {
            WeezzyTextField(
                value = form.message,
                onValueChange = onMessage,
                label = "Сообщение команде (необязательно)",
                error = form.messageError,
                supportingText =
                    "${form.message.trim().length} / ${TeamInput.APPLICATION_MESSAGE_MAX}",
                enabled = !busy,
                singleLine = false,
                minLines = 3,
                imeAction = ImeAction.Default,
            )
        } else {
            WeezzySectionTitle(option.note(applied = true))
            application.message?.let { Text(it, style = WeezzyTheme.typography.bodyLarge) }
            Caption("Ответ владельца придёт в уведомления")
        }
    }
}

@Composable
internal fun TeamMemberRow(
    member: TeamMemberResponse,
    role: String,
    onClick: (() -> Unit)?,
    caption: String? = null,
) {
    WeezzyListRow(
        title = member.displayName,
        subtitle = role,
        caption = caption,
        leading = {
            WeezzyAvatar(
                url = member.photos.ordered().firstOrNull()?.downloadUrl,
                size = 49.dp,
                placeholder = WeezzyIcons.Profile,
            )
        },
        onClick = onClick,
    )
}

@Composable
internal fun Description(title: String, text: String?) {
    if (text.isNullOrBlank()) return
    WeezzySectionTitle(title)
    Text(text, style = WeezzyTheme.typography.bodyLarge)
}

@Composable
private fun Skills(title: String, skills: List<PositionSkill>) {
    if (skills.isEmpty()) return
    WeezzySectionTitle(title)
    WeezzyChipGroup {
        skills.forEach { WeezzyTag(it.name, highlighted = it.common) }
    }
}
