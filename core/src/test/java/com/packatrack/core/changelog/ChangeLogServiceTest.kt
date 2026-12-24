package com.packatrack.core.changelog

import com.packatrack.core.model.ParcelChange
import com.packatrack.core.model.Snapshot
import com.packatrack.core.model.TrackingEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeLogServiceTest {

    @Test fun sameNumberWithNewLastEventProducesProgress() {
        val prev = Snapshot("CNX111",
            listOf(TrackingEvent("CNX111", 1L, "Arrived Sydney")))
        val cur = Snapshot("CNX111",
            listOf(TrackingEvent("CNX111", 2L, "Out for delivery")))

        val changes = ChangeLogService.detect(mapOf("CNX111" to prev), cur)
        assertEquals(1, changes.size)
        assertTrue(changes[0] is ParcelChange.Progress)
    }

    @Test fun repeatedWordingAtANewTimeIsProgress() {
        // Every hub says "Arrived at facility", so the wording alone cannot tell the scans apart.
        val first = TrackingEvent("CNX111", 1_000L, "Arrived at facility")
        val second = TrackingEvent("CNX111", 2_000L, "Arrived at facility")
        val changes = ChangeLogService.detect(
            mapOf("CNX111" to Snapshot("CNX111", listOf(first))),
            Snapshot("CNX111", listOf(second, first)),
        )
        assertEquals(listOf(ParcelChange.Progress("Arrived at facility", 2_000L)), changes)
    }

    @Test fun retimedOlderScanIsNotProgress() {
        val newest = TrackingEvent("CNX111", 5_000L, "Departed facility")
        val changes = ChangeLogService.detect(
            mapOf("CNX111" to Snapshot("CNX111", listOf(newest, TrackingEvent("CNX111", 1_000L, "Arrived at facility")))),
            Snapshot("CNX111", listOf(newest, TrackingEvent("CNX111", 1_060L, "Arrived at facility"))),
        )
        assertTrue(changes.isEmpty())
    }

    @Test fun differentNumberProducesNoChange() {
        // Renumbering is the repository's job (it compares the number the carrier reports with
        // the one it polled), so a snapshot under another number is simply not a progress update.
        val prev = Snapshot("600087654321", listOf(TrackingEvent("600087654321", 1L, "Arrived Sydney")))
        val cur = Snapshot("AU600087654321", listOf(TrackingEvent("AU600087654321", 2L, "Out for delivery")))
        assertTrue(ChangeLogService.detect(mapOf("600087654321" to prev), cur).isEmpty())
    }

    @Test fun combinedDetectedBySharedConsolidationEvent() {
        val consolidated = "Parcel consolidated in warehouse"
        val p1 = Snapshot("CNPART00001",
            listOf(TrackingEvent("CNPART00001", 1L, consolidated)))
        val p2 = Snapshot("CNPART00002",
            listOf(TrackingEvent("CNPART00002", 2L, consolidated.uppercase())))
        val unrelated = Snapshot("CNOTHER0003",
            listOf(TrackingEvent("CNOTHER0003", 3L, "Arrived at sorting centre")))
        val combined = Snapshot("CNCOMBO9XZ",
            listOf(TrackingEvent("CNCOMBO9XZ", 4L, consolidated)))

        val result = ChangeLogService.detectCombination(
            previousByNumber = listOf(p1, p2, unrelated).associateBy { it.trackingNumber },
            combinedSnapshot = combined,
        )
        assertEquals(listOf("CNPART00001", "CNPART00002"), result!!.mergedFrom.toList())
    }

    @Test fun noCombinationWhenOnlyOtherParcelsMentionConsolidation() {
        // Regression: a keyword on unrelated parcels used to flag every refreshed parcel.
        val p1 = Snapshot("CNPART00001",
            listOf(TrackingEvent("CNPART00001", 1L, "Parcel consolidated in warehouse")))
        val p2 = Snapshot("CNPART00002",
            listOf(TrackingEvent("CNPART00002", 2L, "Parcel consolidated in warehouse")))
        val current = Snapshot("CNCOMBO9XZ",
            listOf(TrackingEvent("CNCOMBO9XZ", 4L, "Arrived at sorting centre")))

        assertEquals(null, ChangeLogService.detectCombination(
            listOf(p1, p2).associateBy { it.trackingNumber }, current))
        assertEquals(false, ChangeLogService.mentionsConsolidation(current))
        assertEquals(true, ChangeLogService.mentionsConsolidation(p1))
    }

    @Test fun noCombinationWithSingleSharingParcel() {
        val consolidated = "Parcel consolidated in warehouse"
        val p1 = Snapshot("CNPART00001", listOf(TrackingEvent("CNPART00001", 1L, consolidated)))
        val p2 = Snapshot("CNPART00002", emptyList())
        val combined = Snapshot("CNCOMBO9XZ", listOf(TrackingEvent("CNCOMBO9XZ", 4L, consolidated)))

        assertEquals(null, ChangeLogService.detectCombination(
            listOf(p1, p2).associateBy { it.trackingNumber }, combined))
    }

    @Test fun noFalseCombinationWhenNothingChanged() {
        val p = Snapshot("SNGL001", emptyList())
        assertEquals(null, ChangeLogService.detectCombination(mapOf(p.trackingNumber to p),
            Snapshot("SNGL001", emptyList())))
    }

    @Test fun humanReadableLines() {
        assertTrue(
            ChangeLogService.humanReadable(
                ParcelChange.Renumbered("old12345678", "new12345678"),
            ).contains("old12345678"),
        )
    }

    @Test fun progressCarriesEventTimeMs() {
        val prev = Snapshot("CNX111",
            listOf(TrackingEvent("CNX111", 1L, "Arrived Sydney")))
        val cur = Snapshot("CNX111",
            listOf(TrackingEvent("CNX111", 1_700_000_000_000L, "Out for delivery")))

        val changes = ChangeLogService.detect(mapOf("CNX111" to prev), cur)
        val progress = changes[0] as ParcelChange.Progress
        assertEquals(1_700_000_000_000L, progress.timeMs)
    }

    @Test fun humanReadableProgressAppendsUtcStamp() {
        val line = ChangeLogService.humanReadable(
            ParcelChange.Progress("Arrived at sorting facility", 1_700_000_000_000L),
        )
        assertTrue(line.startsWith("Arrived at sorting facility"))
        assertTrue(line.contains("2023-11-14 22:13"))
        assertTrue(line.endsWith("UTC"))
    }

    @Test fun humanReadableProgressWithoutTimeOmitsStamp() {
        val line = ChangeLogService.humanReadable(ParcelChange.Progress("Arrived at sorting facility"))
        assertEquals("Arrived at sorting facility", line)
    }
}
