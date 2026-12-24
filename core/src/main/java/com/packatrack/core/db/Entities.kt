package com.packatrack.core.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.packatrack.core.model.ChangeDisplay

/**
 * A logical parcel the user cares about.
 *
 * A parcel is a *container*: the tracking numbers and carriers that carry it live in
 * [TrackingLegEntity] rows, so one parcel can be followed across several couriers at once
 * (e.g. a Cainiao leg for the China portion and an Australia Post leg for the final mile).
 */
@Entity(tableName = "shipments")
data class ShipmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Optional custom parcel name; when null the name is derived from its orders/legs. */
    val title: String? = null,
    /** Legacy single order link; superseded by [OrderItemEntity]. Kept for older rows. */
    val orderUrl: String? = null,
    /** True when this parcel was folded into another (kept for history, hidden by default). */
    val archived: Boolean = false,
    val createdAt: Long = 0L,
)

/**
 * One courier tracking a [ShipmentEntity] under one tracking number.
 *
 * Users add and remove legs freely, and each leg is polled independently. When a carrier
 * re-issues a number mid-journey the leg adopts the new number and keeps the old one in
 * [aliasNumbers].
 */
@Entity(
    tableName = "tracking_legs",
    indices = [
        Index("shipmentId"),
        Index(value = ["trackingNumber", "carrierId"], unique = true),
    ],
)
data class TrackingLegEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shipmentId: Long,
    /** Current tracking number for this leg; previous numbers move into [aliasNumbers]. */
    val trackingNumber: String,
    /** Carrier id (see core Carrier). */
    val carrierId: String,
    /**
     * Comma-separated numbers this leg was previously tracked under (after a renumbering, or a
     * hand-off nobody had claimed yet). Never a number another leg of the same parcel tracks now.
     */
    val aliasNumbers: String = "",
    /** How many times this leg has been refreshed. */
    val pollCount: Int = 0,
    val lastSyncAt: Long? = null,
    /** Normalized status code of this leg's most recent event. */
    val lastStatusCode: String? = null,
    val createdAt: Long = 0L,
    /**
     * Journey stages the carrier reports for this leg, joined by `|` ("Mainland China|Australia|
     * Delivered"). Kept even when a later poll fails, so the parcel still shows its route. Null
     * when the carrier reports no route - see core CarrierProgress.
     *
     * Nullable rather than defaulted so the 1->2 migration only adds plain columns: Room
     * compares an added column's SQL default against the entity's, and the simplest way to keep
     * that comparison exact is to add none.
     */
    val progressStages: String? = null,
    /** Fraction of the journey the carrier reports complete (0..1), or null. */
    val progressRate: Double? = null,
    /** Index of the furthest journey stage the carrier has marked reached, or null. */
    val progressStageIndex: Int? = null,
    /**
     * When this leg was last polled at all - success or failure. [lastSyncAt] only moves when a poll
     * actually returned data, so on its own it cannot tell a quiet parcel from a broken lookup.
     */
    val lastAttemptAt: Long? = null,
    /**
     * Why the last poll produced nothing ("HTTP 503 from ...", "No tracking data returned"), or
     * null when it succeeded. Null means the last check worked, not that it found new scans.
     */
    val lastError: String? = null,
    /** Failed polls since the last success; paces retries (see RetryPolicy). Null/0 when healthy. */
    val consecutiveFailures: Int? = null,
)

/**
 * One AliExpress order carried inside a parcel.
 *
 * When Cainiao consolidates several orders under one tracking number, that shared-number
 * parcel holds several of these - so the physical shipment is one parcel, but its contents
 * (and their order links) are recorded individually.
 */
@Entity(tableName = "orders", indices = [Index("shipmentId")])
data class OrderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shipmentId: Long,
    val name: String,
    /** AliExpress order page link for this order, optional. */
    val orderUrl: String? = null,
    val createdAt: Long = 0L,
)

/** A parcel together with the couriers tracking it and the orders it carries. */
data class ShipmentWithLegs(
    @Embedded val shipment: ShipmentEntity,
    @Relation(parentColumn = "id", entityColumn = "shipmentId")
    val legs: List<TrackingLegEntity>,
    @Relation(parentColumn = "id", entityColumn = "shipmentId")
    val orders: List<OrderItemEntity>,
)

@Entity(
    tableName = "events",
    indices = [
        Index("shipmentId"),
        Index("legId"),
        Index(value = ["legId", "timeMs", "description"], unique = true),
    ],
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Parcel this event belongs to - used for the merged timeline. */
    val shipmentId: Long,
    /** Courier leg that produced this event. */
    val legId: Long,
    val trackingNumber: String,
    val timeMs: Long?,
    val description: String,
    val location: String? = null,
    val statusCode: String? = null,
)

/** Earliest scan time for one shipment (projection for the "days in transit" count). */
data class ShipmentFirstEvent(
    val shipmentId: Long,
    val firstMs: Long?,
)

/** Newest scan time for one courier leg (projection for the status recency vote). */
data class LegLatestEvent(
    val legId: Long,
    val latestMs: Long?,
)

/** Newest recorded change for one shipment (projection for the "new activity" highlight). */
data class ShipmentLatestChange(
    val shipmentId: Long,
    val latestMs: Long,
)

/** Human-readable change entries: renumbered / combined / progress / courier added. */
@Entity(tableName = "changes", indices = [Index("shipmentId")])
data class ChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shipmentId: Long,
    /** One of: RENUMBERED | COMBINED | PROGRESS | COURIER | DUPLICATE */
    val type: String,
    /** Canonical English wording: stored, exported in backups and used as the de-duplication key. */
    val message: String,
    val createdAt: Long = 0L,
) {
    /**
     * In-memory only: the structured facts behind this change, so the notification can be
     * worded in the user's language. Rows read back from the database (and rows restored from
     * a backup) leave it null and fall back to [message].
     *
     * Declared in the class body rather than the constructor: Room's processor cannot match an
     * `@Ignore`d constructor parameter to a property, and rejects the whole entity when it sees
     * one ("must have a usable public constructor").
     */
    @Ignore
    var display: ChangeDisplay? = null
}
