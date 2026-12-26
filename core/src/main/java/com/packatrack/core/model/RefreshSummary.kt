package com.packatrack.core.model

import com.packatrack.core.db.TrackingLegEntity

/**
 * How the last checks of one parcel's couriers went. A consolidated parcel can carry a dozen
 * numbers, so one courier that did not answer does not mean the parcel could not be refreshed.
 */
data class RefreshSummary(
    /** When any courier was last asked. */
    val checkedAt: Long,
    /** Couriers that have been asked at all; link-only ones never are. */
    val total: Int,
    /** Those whose last check failed. */
    val failed: Int,
) {
    val refreshed: Int get() = total - failed
    val allFailed: Boolean get() = failed == total
}

/** @return null when none of [legs] has been checked yet. */
fun refreshSummary(legs: List<TrackingLegEntity>): RefreshSummary? {
    val checked = legs.filter { it.lastAttemptAt != null || it.lastSyncAt != null }
    val checkedAt = checked.maxOfOrNull { maxOf(it.lastAttemptAt ?: 0L, it.lastSyncAt ?: 0L) } ?: return null
    return RefreshSummary(checkedAt, total = checked.size, failed = checked.count { it.lastError != null })
}
