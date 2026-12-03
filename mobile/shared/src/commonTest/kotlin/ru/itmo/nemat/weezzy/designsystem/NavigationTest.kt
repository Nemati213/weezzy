package ru.itmo.nemat.weezzy.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavigationTest {

    @Test
    fun badgeIsHiddenForZeroAndCappedAtNinetyNine() {
        assertNull(formatBadgeCount(0))
        assertNull(formatBadgeCount(-1))
        assertEquals("1", formatBadgeCount(1))
        assertEquals("99", formatBadgeCount(99))
        assertEquals("99+", formatBadgeCount(100))
    }
}
