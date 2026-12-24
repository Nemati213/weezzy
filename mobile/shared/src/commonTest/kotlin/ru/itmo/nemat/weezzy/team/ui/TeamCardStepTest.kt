package ru.itmo.nemat.weezzy.team.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TeamCardStepTest {

    private val last = TeamCardStep(TeamCardCut.entries.size)

    private fun step(vararg photoHeights: Int): Int =
        teamCardStep(minPhotoHeight = 100, comfortablePhotoHeight = 150) {
            photoHeights[it.cuts]
        }.cuts

    @Test
    fun nothingIsCutWhileEverythingFits() {
        assertEquals(0, step(150))
        assertEquals(0, step(600))
    }

    @Test
    fun paddingsAndTextAreCutForComfortablePhoto() {
        assertEquals(1, step(149, 150))
        assertEquals(2, step(120, 130, 150))
        assertEquals(3, step(120, 130, 140, 149))
    }

    @Test
    fun skillsAndPurposeAreCutOnlyWhenCardDoesNotFit() {
        assertEquals(3, step(-50, 0, 50, 100))
        assertEquals(4, step(-50, 0, 50, 99, 100))
        assertEquals(8, step(0, 0, 0, 0, 0, 0, 0, 99, 100))
    }

    @Test
    fun everythingIsCutWhenNothingFits() {
        assertEquals(last.cuts, step(0, 0, 0, 0, 0, 0, 0, 0, 0))
        assertTrue(TeamCardCut.entries.all { it in last })
    }

    @Test
    fun cutsAreAppliedInOrder() {
        val step = TeamCardStep(2)
        assertTrue(TeamCardCut.TIGHT in step)
        assertTrue(TeamCardCut.SHORT_NAME in step)
        assertFalse(TeamCardCut.SHORT_PURPOSE in step)
        assertFalse(TeamCardCut.entries.any { it in TeamCardStep() })
    }

    @Test
    fun biggerMinimumIsRespectedOnEveryStep() {
        val chosen = teamCardStep(minPhotoHeight = 200, comfortablePhotoHeight = 150) { 180 }
        assertEquals(last, chosen)
    }

    @Test
    fun skillsAreLimited() {
        val full = TeamCardStep()
        assertEquals(listOf(0, 1, 5, 4, 4), listOf(0, 1, 5, 6, 10).map { visibleSkillCount(it, full) })
        val few = TeamCardStep(TeamCardCut.FEW_SKILLS.ordinal + 1)
        assertEquals(listOf(0, 1, 2, 2), listOf(0, 1, 2, 10).map { visibleSkillCount(it, few) })
        assertEquals(listOf(0, 1, 1), listOf(0, 1, 10).map { visibleSkillCount(it, last) })
    }

    @Test
    fun membersAreLimited() {
        assertEquals(listOf(1, 2, 3, 2, 2), listOf(1, 2, 3, 4, 7).map { visibleMemberCount(it) })
    }
}
