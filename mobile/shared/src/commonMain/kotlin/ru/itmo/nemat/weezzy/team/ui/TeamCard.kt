package ru.itmo.nemat.weezzy.team.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.datetime.LocalDateTime
import ru.itmo.nemat.weezzy.designsystem.WeezzyAvatar
import ru.itmo.nemat.weezzy.designsystem.WeezzyChipGroup
import ru.itmo.nemat.weezzy.designsystem.WeezzyIcons
import ru.itmo.nemat.weezzy.designsystem.WeezzyListRow
import ru.itmo.nemat.weezzy.designsystem.WeezzyPrimaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzySecondaryButton
import ru.itmo.nemat.weezzy.designsystem.WeezzyTag
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.feed.ui.FeedTopBarHeight
import ru.itmo.nemat.weezzy.profile.ordered
import ru.itmo.nemat.weezzy.team.breakableAfterHyphens
import ru.itmo.nemat.weezzy.team.hint
import ru.itmo.nemat.weezzy.team.moreMembersText
import ru.itmo.nemat.weezzy.team.morePositionsText
import ru.itmo.nemat.weezzy.team.note
import ru.itmo.nemat.weezzy.team.orderedSkills
import ru.itmo.nemat.weezzy.team.recommendation.TeamMemberResponse
import ru.itmo.nemat.weezzy.team.recommendation.TeamRecommendationPositionResponse
import ru.itmo.nemat.weezzy.team.spokenText
import ru.itmo.nemat.weezzy.team.terms

@Composable
fun TeamCard(
    card: TeamFeedCard,
    now: LocalDateTime,
    onOpenProfile: (String) -> Unit,
    onOpenTeam: () -> Unit,
    onOpenPosition: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val team = card.recommendation.team
    val option = card.recommendation.recommendedOption ?: return
    val others = card.recommendation.options - option
    val applied = option.position.id in card.applications
    val feedActions = listOf(
        CustomAccessibilityAction("Следующая команда") {
            onNext()
            true
        },
        CustomAccessibilityAction("Предыдущая команда") {
            onPrevious()
            true
        },
    )

    TeamCardLayout(
        members = { TeamMembers(team.members, onOpenProfile, onOpenTeam) },
        about = { step ->
            TeamAbout(
                name = team.name,
                purpose = team.purpose,
                step = step,
                onOpenTeam = onOpenTeam,
                modifier = Modifier.semantics { customActions = feedActions },
            )
            TeamPosition(
                option = option,
                applied = applied,
                now = now,
                step = step,
                onClick = { onOpenPosition(option.position.id) },
                modifier = Modifier.semantics { customActions = feedActions },
            )
            if (others.isNotEmpty() && TeamCardCut.NO_OTHER_POSITIONS !in step) {
                WeezzyListRow(
                    title = morePositionsText(others.size),
                    subtitle = others.joinToString { it.position.name }
                        .takeUnless { TeamCardCut.NO_POSITION_NAMES in step },
                    subtitleMaxLines = 1,
                    minHeight = if (TeamCardCut.TIGHT in step) 48.dp else 56.dp,
                    onClick = onOpenTeam,
                )
            }
        },
        button = {
            val open = { onOpenPosition(option.position.id) }
            if (applied) {
                WeezzySecondaryButton(text = "Мой отклик", onClick = open)
            } else {
                WeezzyPrimaryButton(text = "Откликнуться", onClick = open)
            }
        },
    )
}

@Composable
private fun TeamCardLayout(
    members: @Composable () -> Unit,
    about: @Composable (TeamCardStep) -> Unit,
    button: @Composable () -> Unit,
) {
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    val textSize = with(LocalDensity.current) { WeezzyTheme.typography.bodyLarge.fontSize.toDp() }
    val horizontal = WeezzyTheme.spacing.md + WeezzyTheme.spacing.xs
    val gap = WeezzyTheme.spacing.md - WeezzyTheme.spacing.xs

    SubcomposeLayout(
        modifier = Modifier.fillMaxSize().background(WeezzyTheme.colors.background),
    ) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val row = Constraints(minWidth = width, maxWidth = width)

        val buttonPlaceable = subcompose(TeamCardSlot.BUTTON) {
            Box(Modifier.padding(horizontal, gap, horizontal, WeezzyTheme.spacing.md)) { button() }
        }.single().measure(row)

        val measured = mutableMapOf<TeamCardStep, Placeable>()
        fun aboutPlaceable(step: TeamCardStep) = measured.getOrPut(step) {
            subcompose(step) {
                val top = if (TeamCardCut.TIGHT in step) WeezzyTheme.spacing.xs else gap
                Column(Modifier.padding(horizontal, top, horizontal, 0.dp)) { about(step) }
            }.single().measure(row)
        }

        val maxPhotoHeight = height / 2
        val step = teamCardStep(
            minPhotoHeight = (topInset + MIN_PHOTO_HEIGHT + textSize * LABEL_LINES).roundToPx(),
            comfortablePhotoHeight = minOf(
                (topInset + COMFORTABLE_PHOTO_HEIGHT).roundToPx(),
                maxPhotoHeight,
            ),
        ) { height - buttonPlaceable.height - aboutPlaceable(it).height }
        val aboutPlaceable = aboutPlaceable(step)
        val photoHeight = (height - buttonPlaceable.height - aboutPlaceable.height)
            .coerceIn(0, maxPhotoHeight)
        val membersPlaceable = subcompose(TeamCardSlot.MEMBERS, members)
            .single().measure(Constraints.fixed(width, photoHeight))

        layout(width, height) {
            membersPlaceable.place(0, 0)
            aboutPlaceable.place(0, photoHeight)
            buttonPlaceable.place(0, height - buttonPlaceable.height)
        }
    }
}

@Composable
private fun TeamMembers(
    members: List<TeamMemberResponse>,
    onOpenProfile: (String) -> Unit,
    onOpenTeam: () -> Unit,
) {
    val shown = members.take(visibleMemberCount(members.size))
    val rest = members.drop(shown.size)
    Box {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            shown.forEach { member ->
                MemberTile(
                    member = member,
                    onClick = { onOpenProfile(member.profileId) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
            if (rest.isNotEmpty()) {
                MoreMembersTile(
                    members = rest,
                    onClick = onOpenTeam,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        if (members.any { it.photos.isNotEmpty() }) TopScrim()
    }
}

@Composable
private fun TopScrim() {
    val photo = WeezzyTheme.photo
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(topInset + FeedTopBarHeight + WeezzyTheme.spacing.xl)
            .background(
                Brush.verticalGradient(
                    0f to photo.scrimMedium,
                    0.5f to photo.scrimMedium,
                    1f to Color.Transparent,
                ),
            ),
    )
}

@Composable
private fun MemberTile(
    member: TeamMemberResponse,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val url = member.photos.ordered().firstOrNull()?.downloadUrl
    val textSize = with(LocalDensity.current) { WeezzyTheme.typography.bodyLarge.fontSize.toDp() }
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    BoxWithConstraints(
        modifier = modifier
            .background(WeezzyTheme.colors.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${member.displayName}, ${member.positionName}" },
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(84.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, WeezzyTheme.photo.scrimStrong),
                        ),
                    ),
            )
        }
        val positionFits = maxWidth >= textSize * NARROW_TILE_LETTERS &&
            maxHeight - topInset - FeedTopBarHeight >= textSize * 2
        TileContent(
            title = member.displayName,
            subtitle = member.positionName.takeIf { positionFits },
            onPhoto = url != null,
        ) { freeHeight ->
            if (url == null) {
                Icon(
                    WeezzyIcons.Profile,
                    contentDescription = null,
                    tint = WeezzyTheme.colors.onSurface.copy(alpha = 0.4f),
                    modifier = Modifier.size(minOf(freeHeight, 56.dp)),
                )
            }
        }
    }
}

@Composable
private fun MoreMembersTile(
    members: List<TeamMemberResponse>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val panel = WeezzyTheme.colors.surfaceContainerHigh
    Box(
        modifier = modifier
            .background(panel)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = moreMembersText(members.size) },
    ) {
        TileContent(title = "Ещё ${members.size}", subtitle = null, onPhoto = false) { freeHeight ->
            Row(horizontalArrangement = Arrangement.spacedBy(-WeezzyTheme.spacing.md)) {
                members.take(MAX_STACKED_AVATARS).forEach { member ->
                    WeezzyAvatar(
                        url = member.photos.ordered().firstOrNull()?.downloadUrl,
                        size = minOf(freeHeight - 4.dp, 42.dp),
                        placeholder = WeezzyIcons.Profile,
                        background = WeezzyTheme.colors.surfaceContainerHighest,
                        modifier = Modifier.border(2.dp, panel, CircleShape).padding(2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TileContent(
    title: String,
    subtitle: String?,
    onPhoto: Boolean,
    placeholder: @Composable (freeHeight: Dp) -> Unit,
) {
    val colors = WeezzyTheme.colors
    val photo = WeezzyTheme.photo
    val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clearAndSetSemantics {}
            .padding(start = 12.dp, end = 10.dp, bottom = 10.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = topInset + FeedTopBarHeight),
            contentAlignment = Alignment.Center,
        ) {
            if (maxHeight >= MIN_PLACEHOLDER_HEIGHT) placeholder(maxHeight)
        }
        Text(
            title,
            style = WeezzyTheme.typography.labelLarge,
            color = if (onPhoto) photo.content else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = WeezzyTheme.typography.bodySmall,
                color = if (onPhoto) photo.contentMuted else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TeamAbout(
    name: String,
    purpose: String,
    step: TeamCardStep,
    onOpenTeam: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = "О команде", role = Role.Button, onClick = onOpenTeam),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
    ) {
        Text(
            name.breakableAfterHyphens(),
            style = WeezzyTheme.typography.headlineSmall,
            color = WeezzyTheme.colors.onBackground,
            maxLines = if (TeamCardCut.SHORT_NAME in step) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            WeezzyIcons.Forward,
            contentDescription = null,
            tint = WeezzyTheme.colors.onBackground,
            modifier = Modifier.size(20.dp),
        )
    }
    if (TeamCardCut.NO_PURPOSE !in step) {
        Text(
            purpose.replace('\n', ' '),
            style = WeezzyTheme.typography.bodyLarge,
            color = WeezzyTheme.colors.secondary,
            maxLines = if (TeamCardCut.SHORT_PURPOSE in step) 2 else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = WeezzyTheme.spacing.xs),
        )
    }
}

@Composable
private fun TeamPosition(
    option: TeamRecommendationPositionResponse,
    applied: Boolean,
    now: LocalDateTime,
    step: TeamCardStep,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = WeezzyTheme.spacing.md - WeezzyTheme.spacing.xs
    val vertical = if (TeamCardCut.TIGHT in step) gap else WeezzyTheme.spacing.md
    val spoken = option.spokenText(applied, now)
    Box(
        modifier = Modifier
            .padding(top = vertical)
            .fillMaxWidth()
            .clip(WeezzyTheme.shapes.large)
            .background(WeezzyTheme.colors.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = spoken }
            .then(modifier),
    ) {
        Column(
            modifier = Modifier
                .clearAndSetSemantics {}
                .padding(horizontal = WeezzyTheme.spacing.md, vertical = vertical),
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
        ) {
            if (TeamCardCut.NO_NOTE !in step) Caption(option.note(applied))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                Text(
                    option.position.name.breakableAfterHyphens(),
                    style = WeezzyTheme.typography.titleMedium,
                    color = WeezzyTheme.colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (applied) WeezzyIcons.Check else WeezzyIcons.Forward,
                    contentDescription = null,
                    tint = WeezzyTheme.colors.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Caption(option.terms(now))
            if (option.position.skills.isEmpty()) {
                Text(
                    option.hint().replace('\n', ' '),
                    style = WeezzyTheme.typography.bodyMedium,
                    color = WeezzyTheme.colors.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = WeezzyTheme.spacing.xs),
                )
            } else {
                PositionSkills(option, step, Modifier.padding(top = WeezzyTheme.spacing.sm))
            }
        }
    }
}

@Composable
private fun PositionSkills(
    option: TeamRecommendationPositionResponse,
    step: TeamCardStep,
    modifier: Modifier = Modifier,
) {
    val skills = option.orderedSkills()
    val shown = skills.take(visibleSkillCount(skills.size, step))
    val rest = "+${skills.size - shown.size}".takeIf { shown.size < skills.size }
    if (TeamCardCut.SINGLE_SKILL in step) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
        ) {
            shown.forEach {
                Box(Modifier.weight(1f, fill = false)) {
                    WeezzyTag(it.name, highlighted = it.common, maxLines = 1)
                }
            }
            rest?.let { WeezzyTag(it, maxLines = 1) }
        }
    } else {
        WeezzyChipGroup(modifier) {
            shown.forEach { WeezzyTag(it.name, highlighted = it.common, maxLines = 1) }
            rest?.let { WeezzyTag(it, maxLines = 1) }
        }
    }
}

@Composable
internal fun Caption(text: String) {
    Text(
        text,
        style = WeezzyTheme.typography.bodyMedium,
        color = WeezzyTheme.colors.onSurfaceVariant,
    )
}

private enum class TeamCardSlot { MEMBERS, BUTTON }

private val MIN_PHOTO_HEIGHT: Dp = 74.dp
private val COMFORTABLE_PHOTO_HEIGHT: Dp = 150.dp
private val MIN_PLACEHOLDER_HEIGHT: Dp = 24.dp
private const val LABEL_LINES = 1.9f
private const val NARROW_TILE_LETTERS = 5
private const val MAX_STACKED_AVATARS = 3
