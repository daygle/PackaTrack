package com.packatrack.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeUtilTest {

    /** 2026-06-11T23:04:00Z, i.e. 09:04 in Sydney the next morning. */
    private val expected = 1_781_219_040_000L

    @Test fun offsetsAreApplied() {
        assertEquals(expected, TimeUtil.parse("2026-06-12T09:04:00+10:00"))
        assertEquals(expected, TimeUtil.parse("2026-06-12T09:04:00+1000"))
        assertEquals(expected, TimeUtil.parse("2026-06-11T23:04:00Z"))
    }

    @Test fun fractionalSecondsKeepTheirOffset() {
        assertEquals(expected, TimeUtil.parse("2026-06-12T09:04:00.000+10:00"))
        assertEquals(expected, TimeUtil.parse("2026-06-12T09:04:00.123456+1000"))
        assertEquals(expected, TimeUtil.parse("2026-06-11T23:04:00.5Z"))
        assertEquals(expected, TimeUtil.parse("2026-06-11 23:04:00.0"))
    }

    @Test fun zonelessTimesAreUtc() {
        assertEquals(expected, TimeUtil.parse("2026-06-11T23:04:00"))
        assertEquals(expected, TimeUtil.parse("2026-06-11 23:04"))
    }

    @Test fun epochSecondsAndMillis() {
        assertEquals(expected, TimeUtil.parse("1781219040"))
        assertEquals(expected, TimeUtil.parse("1781219040000"))
    }

    @Test fun nothingUsableIsNull() {
        assertNull(TimeUtil.parse(null))
        assertNull(TimeUtil.parse(" "))
        assertNull(TimeUtil.parse("yesterday"))
    }
}
