package com.packatrack.feature.detail

import com.packatrack.core.db.EventEntity
import com.packatrack.core.db.TrackingLegEntity
import com.packatrack.core.model.Carrier
import kotlin.math.abs

/** A timeline entry that may combine duplicate scans from multiple carriers. */
internal data class TimelineDisplayEvent(
    /** Id of the first underlying event row: unique, so safe as a list key. */
    val id: Long,
    val timeMs: Long?,
    val description: String,
    val location: String?,
    val statusCode: String?,
    val carriers: List<Pair<String?, String?>>, // (carrierId, displayName)
)

/** Two carriers' copies of one scan can differ by the seconds one of them drops. */
private const val SAME_SCAN_MS = 60_000L

/**
 * Collapses duplicate scan events from multiple carriers (e.g. Cainiao + UBI Smart Parcel)
 * that share the same timestamp and description into a single entry with multiple carrier chips.
 *
 * The copies need not be neighbours: when a parcel has several scans in the same minute, the two
 * carriers' rows interleave.
 */
internal fun deduplicateTimeline(
    scans: List<EventEntity>,
    legById: Map<Long, TrackingLegEntity>,
): List<TimelineDisplayEvent> {
    val result = mutableListOf<TimelineDisplayEvent>()
    for (event in scans) {
        val carrierId = legById[event.legId]?.carrierId
        val carrier = carrierId to Carrier.fromId(carrierId)?.displayName
        val index = result.indexOfLast { it.description == event.description && isSameTime(it.timeMs, event.timeMs) }
        val twin = result.getOrNull(index)
        if (twin == null) {
            result += TimelineDisplayEvent(
                id = event.id,
                timeMs = event.timeMs,
                description = event.description,
                location = event.location,
                statusCode = event.statusCode,
                carriers = listOf(carrier),
            )
        } else if (carrier !in twin.carriers) {
            result[index] = twin.copy(carriers = twin.carriers + carrier)
        }
    }
    return result
}

private fun isSameTime(a: Long?, b: Long?): Boolean = abs((a ?: 0L) - (b ?: 0L)) <= SAME_SCAN_MS
