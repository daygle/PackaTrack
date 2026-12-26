package com.packatrack.core.model

import com.packatrack.core.db.TrackingLegEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ParentNumberTest {

    private fun leg(id: Long, number: String, carrier: Carrier = Carrier.CAINIAO, failures: Int = 0) =
        TrackingLegEntity(
            id = id, shipmentId = 1, trackingNumber = number, carrierId = carrier.id,
            lastSyncAt = 1, consecutiveFailures = failures,
        )

    private fun ids(legs: List<TrackingLegEntity>, newest: Map<Long, Long> = emptyMap()) =
        legsToCheck(legs, newest).map { it.id }

    @Test fun `a combined parcel checks its parent number and the delivery courier`() {
        // Seven orders, each on a UBI and a Cainiao leg, plus iMile.
        val legs = (1L..7L).flatMap {
            listOf(leg(it * 2, "AP$it", Carrier.UBI_SMART_PARCEL), leg(it * 2 + 1, "AP$it"))
        } + leg(99, "612", Carrier.IMILE)
        val scans = legs.associate { it.id to if (it.trackingNumber == "AP3") 200L else 100L }

        assertEquals(listOf(6L, 7L, 99L), ids(legs, scans))
        // The same scans on every number: the oldest leg's.
        assertEquals(listOf(2L, 3L, 99L), ids(legs, legs.associate { it.id to 100L }))
    }

    @Test fun `a parcel with one Cainiao number checks everything`() {
        val legs = listOf(leg(1, "AP1", Carrier.UBI_SMART_PARCEL), leg(2, "AP1"), leg(3, "612", Carrier.IMILE))
        assertEquals(listOf(1L, 2L, 3L), ids(legs))
    }

    @Test fun `a parent that keeps failing hands over`() {
        val scans = mapOf(1L to 200L, 2L to 100L)
        assertEquals(listOf(1L), ids(listOf(leg(1, "AP1", failures = 2), leg(2, "AP2")), scans))
        assertEquals(listOf(2L), ids(listOf(leg(1, "AP1", failures = 3), leg(2, "AP2")), scans))
        assertEquals(listOf(1L), ids(listOf(leg(1, "AP1", failures = 3), leg(2, "AP2", failures = 3)), scans))
    }

    @Test fun `a number never checked is asked about until it answers or gives up`() {
        val new = leg(2, "AP2").copy(lastSyncAt = null)
        assertEquals(listOf(1L, 2L), ids(listOf(leg(1, "AP1"), new), mapOf(1L to 100L)))
        assertEquals(listOf(1L), ids(listOf(leg(1, "AP1"), new.copy(consecutiveFailures = 3)), mapOf(1L to 100L)))
    }

    @Test fun `an exception left on a number no longer checked does not stick to the parcel`() {
        val child = leg(1, "AP1").copy(lastStatusCode = "EXCEPTION")
        val parent = leg(2, "AP2").copy(lastStatusCode = "DELIVERED")
        assertEquals("DELIVERED", overallStatusCode(listOf(child, parent), mapOf(1L to 100L, 2L to 200L)))
    }
}
