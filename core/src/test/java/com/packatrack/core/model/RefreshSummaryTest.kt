package com.packatrack.core.model

import com.packatrack.core.db.TrackingLegEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshSummaryTest {

    private val ok = TrackingLegEntity(
        id = 1, shipmentId = 1, trackingNumber = "A", carrierId = "cainiao", lastSyncAt = 100, lastAttemptAt = 100,
    )
    private val failed = ok.copy(id = 2, lastSyncAt = null, lastAttemptAt = 200, lastError = "HTTP 503")
    private val linkOnly = TrackingLegEntity(id = 3, shipmentId = 1, trackingNumber = "C", carrierId = "speed_pak")

    @Test fun `one failing courier does not fail the parcel`() {
        val summary = refreshSummary(listOf(ok, failed, linkOnly))!!
        assertEquals(RefreshSummary(checkedAt = 200, total = 2, failed = 1), summary)
        assertFalse(summary.allFailed)
    }

    @Test fun `every checked courier failing fails the parcel`() {
        assertTrue(refreshSummary(listOf(failed, linkOnly))!!.allFailed)
    }

    @Test fun `an unchecked parcel has no summary`() {
        assertEquals(null, refreshSummary(listOf(linkOnly)))
        assertEquals(null, refreshSummary(emptyList()))
    }
}
