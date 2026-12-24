package ru.itmo.nemat.weezzy.team.ui

enum class TeamCardCut {
    TIGHT,
    SHORT_NAME,
    SHORT_PURPOSE,
    FEW_SKILLS,
    NO_POSITION_NAMES,
    NO_PURPOSE,
    NO_NOTE,
    SINGLE_SKILL,
    NO_OTHER_POSITIONS,
}

data class TeamCardStep(val cuts: Int = 0) {
    operator fun contains(cut: TeamCardCut): Boolean = cut.ordinal < cuts
}

fun teamCardStep(
    minPhotoHeight: Int,
    comfortablePhotoHeight: Int,
    photoHeight: (TeamCardStep) -> Int,
): TeamCardStep = (0 until TeamCardCut.entries.size)
    .asSequence()
    .map { TeamCardStep(it) }
    .firstOrNull { step ->
        val required = if (TeamCardCut.SHORT_PURPOSE in step) {
            minPhotoHeight
        } else {
            maxOf(minPhotoHeight, comfortablePhotoHeight)
        }
        photoHeight(step) >= required
    }
    ?: TeamCardStep(TeamCardCut.entries.size)

fun visibleSkillCount(total: Int, step: TeamCardStep): Int = when {
    TeamCardCut.SINGLE_SKILL in step -> minOf(total, 1)
    TeamCardCut.FEW_SKILLS in step -> minOf(total, FEW_SKILL_COUNT)
    total > MAX_SKILL_COUNT -> MAX_SKILL_COUNT - 1
    else -> total
}

fun visibleMemberCount(total: Int): Int =
    if (total > MAX_MEMBER_COUNT) MAX_MEMBER_COUNT - 1 else total

private const val FEW_SKILL_COUNT = 2
private const val MAX_SKILL_COUNT = 5
private const val MAX_MEMBER_COUNT = 3
