package com.packatrack.feature.detail

import com.packatrack.core.db.EventEntity
import com.packatrack.core.db.TrackingLegEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTest {

    private val legs = listOf(leg(1L, "ubi_smart_parcel"), leg(2L, "cainiao")).associateBy { it.id }

    private fun leg(id: Long, carrierId: String) =
        TrackingLegEntity(id = id, shipmentId = 1L, trackingNumber = "AP00839790702074", carrierId = carrierId)

    private fun scan(id: Long, legId: Long, timeMs: Long?, description: String) = EventEntity(
        id = id, shipmentId = 1L, legId = legId, trackingNumber = "AP00839790702074",
        timeMs = timeMs, description = description,
    )

    @Test
    fun interleavedCopiesFromTwoCarriersAreMerged() {
        val result = deduplicateTimeline(
            listOf(
                scan(1L, 1L, 100_000L, "Arrived"),
                scan(2L, 1L, 100_000L, "Departed"),
                scan(3L, 2L, 100_000L, "Arrived"),
                scan(4L, 2L, 100_000L, "Departed"),
            ),
            legs,
        )
        assertEquals(listOf(1L, 2L), result.map { it.id })
        result.forEach { row ->
            assertEquals(listOf("ubi_smart_parcel", "cainiao"), row.carriers.map { it.first })
        }
    }

    @Test
    fun sameWordingAtAnotherTimeStaysSeparate() {
        val result = deduplicateTimeline(
            listOf(scan(1L, 1L, 500_000L, "Arrived"), scan(2L, 1L, 100_000L, "Arrived")),
            legs,
        )
        assertEquals(listOf(1L, 2L), result.map { it.id })
    }

    @Test
    fun oneCarrierIsListedOnce() {
        val row = deduplicateTimeline(
            listOf(scan(1L, 2L, null, "Accepted"), scan(2L, 2L, null, "Accepted")),
            legs,
        ).single()
        assertEquals(1, row.carriers.size)
    }
}
