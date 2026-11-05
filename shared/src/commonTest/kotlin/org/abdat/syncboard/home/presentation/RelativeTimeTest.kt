package org.abdat.syncboard.home.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

class RelativeTimeTest {

    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun `under a minute is just now`() = assertEquals("Just now", relativeTime(now - 30_000, now))

    @Test
    fun `a future time is just now`() = assertEquals("Just now", relativeTime(now + hour, now))

    @Test
    fun `minutes`() = assertEquals("10 min ago", relativeTime(now - 10 * minute, now))

    @Test
    fun `hours`() = assertEquals("3 h ago", relativeTime(now - 3 * hour - 5 * minute, now))

    @Test
    fun `one day is yesterday`() = assertEquals("Yesterday", relativeTime(now - day - hour, now))

    @Test
    fun `days`() = assertEquals("4 days ago", relativeTime(now - 4 * day, now))

    @Test
    fun `weeks`() {
        assertEquals("1 week ago", relativeTime(now - 8 * day, now))
        assertEquals("3 weeks ago", relativeTime(now - 21 * day, now))
    }

    @Test
    fun `edited label lowercases the time`() {
        assertEquals("Edited yesterday", editedLabel(now - day, now))
        assertEquals("Edited just now", editedLabel(now, now))
        assertEquals("Edited 10 min ago", editedLabel(now - 10 * minute, now))
    }
}
