package ru.itmo.nemat.weezzy.notification.push

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import ru.itmo.nemat.weezzy.runViewModelTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PushEventsTest {

    @Test
    fun tapWithNotificationIdOpensNotificationsUntilHandled() {
        val events = PushEvents()

        events.onNotificationTapped("n1")
        assertTrue(events.openNotifications.value)

        events.onOpenNotificationsHandled()
        assertFalse(events.openNotifications.value)
    }

    @Test
    fun launchWithoutNotificationIdIsIgnored() {
        val events = PushEvents()

        events.onNotificationTapped(null)
        events.onNotificationTapped(" ")

        assertFalse(events.openNotifications.value)
    }

    @Test
    fun receivedMessageIsReportedToCollectors() = runViewModelTest {
        val events = PushEvents()
        var received = 0
        backgroundScope.launch { events.received.collect { received++ } }
        runCurrent()

        events.onMessageReceived()
        runCurrent()
        events.onMessageReceived()
        runCurrent()

        assertEquals(2, received)
    }
}
