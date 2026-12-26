package com.packatrack.core.model

import com.packatrack.core.db.TrackingLegEntity

/** Failed checks in a row after which another of the parcel's numbers takes over as parent. */
private const val PARENT_GIVES_UP_AFTER = 3

private val TrackingLegEntity.servedByCainiao: Boolean
    get() = when (Carrier.fromId(carrierId)) {
        // An unknown carrier id is polled through Cainiao, see TrackingRepository.
        Carrier.CAINIAO, Carrier.UBI_SMART_PARCEL, null -> true
        else -> false
    }

private val TrackingLegEntity.givenUp: Boolean
    get() = (consecutiveFailures ?: 0) >= PARENT_GIVES_UP_AFTER

/**
 * The legs of one parcel that are worth checking, and that therefore describe it.
 *
 * Orders combined into one parcel keep the Cainiao number each of them started with, but they now
 * travel together, so one of those numbers - the parent - speaks for all. The others stay on the
 * parcel with the scans they already have and are not asked about again. Other couriers' legs are
 * always kept: the delivery courier reports scans Cainiao does not.
 *
 * Cainiao does not say which number is the parent, so it is the one with the newest scan (the
 * oldest leg on a tie), which then stays ahead because it is the only one still updated. A number
 * that keeps failing hands over to the next, and one that has never been checked is still asked
 * about until it has answered once, so the scans it brings are not lost.
 *
 * @param newestEventMsByLeg legId -> newest scan time, as for [overallStatusCode].
 */
fun legsToCheck(
    legs: List<TrackingLegEntity>,
    newestEventMsByLeg: Map<Long, Long?>? = null,
): List<TrackingLegEntity> {
    val cainiao = legs.filter { it.servedByCainiao }
    if (cainiao.distinctBy { it.trackingNumber }.size < 2) return legs
    val parent = cainiao.minWith(
        compareBy<TrackingLegEntity> { it.givenUp }
            .thenByDescending { newestEventMsByLeg?.get(it.id) ?: Long.MIN_VALUE }
            .thenBy { it.id },
    ).trackingNumber
    return legs.filter { leg ->
        !leg.servedByCainiao || leg.trackingNumber == parent || (leg.lastSyncAt == null && !leg.givenUp)
    }
}
