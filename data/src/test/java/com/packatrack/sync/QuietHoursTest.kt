package com.packatrack.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class QuietHoursTest {

    private fun remaining(hour: Int, minute: Int = 0): Long =
        SyncWorker.quietHoursRemainingMs(
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(2026, Calendar.DECEMBER, 31, hour, minute)
            },
        )

    @Test fun quietHoursLastUntilSevenInTheMorning() {
        assertEquals(8 * HOUR_MS, remaining(23))
        assertEquals(7 * HOUR_MS, remaining(0))
        assertEquals(HOUR_MS / 2, remaining(6, 30))
    }

    @Test fun daytimeIsNotQuiet() {
        assertEquals(0L, remaining(7))
        assertEquals(0L, remaining(22, 59))
    }

    private companion object {
        const val HOUR_MS = 60L * 60 * 1000
    }
}
