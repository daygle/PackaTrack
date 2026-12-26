package com.packatrack.feature.common

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import com.packatrack.core.db.ShipmentWithLegs
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.packatrack.core.db.OrderItemEntity
import com.packatrack.core.db.ShipmentEntity
import com.packatrack.core.db.TrackingLegEntity
import com.packatrack.core.model.RefreshSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Display names for parcels, falling back from custom title to order name to tracking number.
 *
 * Holds [Resources] rather than being a composable so it can run inside `remember` blocks that
 * filter and sort the list; get one with [rememberParcelNamer]. The "+N more" suffix and the
 * last-resort "Parcel" used to be hard-coded English.
 */
class ParcelNamer(private val resources: Resources) {
    fun name(
        shipment: ShipmentEntity,
        orders: List<OrderItemEntity>,
        legs: List<TrackingLegEntity>,
    ): String {
        shipment.title?.takeIf { it.isNotBlank() }?.let { return it }
        orders.firstOrNull()?.let { first ->
            if (orders.size == 1) return first.name
            val more = orders.size - 1
            return resources.getQuantityString(R.plurals.parcel_name_more_items, more, first.name, more)
        }
        return newestTrackingNumber(legs) ?: resources.getString(R.string.parcel)
    }

    fun name(entry: ShipmentWithLegs): String = name(entry.shipment, entry.orders, entry.legs)
}

/** A [ParcelNamer] for the current locale; renewed when the configuration changes. */
@Composable
fun rememberParcelNamer(): ParcelNamer {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(resources, configuration) { ParcelNamer(resources) }
}

/**
 * The leg carrying the parcel's current number: the one added most recently.
 *
 * A parcel's number changes by gaining a leg - a hand-off to the local carrier, a second view of
 * the same parcel - so the newest leg is the number being tracked now, while the first leg keeps
 * the origin carrier's number the parcel was created with. Ties (rows without a createdAt) keep the
 * first leg, so the choice stays stable.
 */
fun newestLeg(legs: List<TrackingLegEntity>): TrackingLegEntity? = legs.maxByOrNull { it.createdAt }

/** The number shown for a parcel; see [newestLeg]. */
fun newestTrackingNumber(legs: List<TrackingLegEntity>): String? = newestLeg(legs)?.trackingNumber

/** String resource for a normalized status code, or null when the code is not one we know. */
@StringRes
fun statusLabelRes(code: String?): Int? = when (code?.trim()?.uppercase()) {
    "DELIVERED" -> R.string.status_delivered
    "OUT_FOR_DELIVERY" -> R.string.status_out_for_delivery
    "PICKUP_AVAILABLE" -> R.string.status_pickup_available
    "IN_TRANSIT" -> R.string.status_in_transit
    "LABEL_CREATED" -> R.string.status_label_created
    "EXCEPTION" -> R.string.status_exception
    null, "" -> R.string.status_waiting_for_scans
    else -> null
}

/** Localized label for a normalized status code. */
@Composable
fun statusLabel(code: String?): String {
    statusLabelRes(code)?.let { return stringResource(it) }
    // An unrecognised carrier code: show it tidied up rather than inventing a translation.
    return code.orEmpty().trim().lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** One line on when a parcel was last checked, and how much of it answered. */
@Composable
fun refreshLabel(refresh: RefreshSummary, datePattern: String): String {
    val time = formatLocalDateTime(refresh.checkedAt, datePattern)
    return when {
        refresh.failed == 0 -> stringResource(R.string.checked_at, time)
        refresh.allFailed -> stringResource(R.string.refresh_failed_at, time)
        else -> stringResource(R.string.refresh_partial_at, refresh.refreshed, refresh.total, time)
    }
}

fun daysInTransit(startMs: Long?): Int {
    if (startMs == null || startMs <= 0L) return 0
    val day = 24L * 60 * 60 * 1000
    return ((System.currentTimeMillis() / day) - (startMs / day)).toInt().coerceAtLeast(0)
}

private const val DEFAULT_DATE_PATTERN = "dd MMM yyyy, HH:mm"

// Built once per pattern and language per thread: SimpleDateFormat is neither thread-safe nor cheap to
// construct, and these are called for every card and timeline row on every recomposition.
private val dateFormatters = object : ThreadLocal<HashMap<Pair<String, Locale>, SimpleDateFormat>>() {
    override fun initialValue() = HashMap<Pair<String, Locale>, SimpleDateFormat>()
}

/**
 * Formats a device-clock timestamp (e.g. a last sync, or a change the app recorded) with the
 * user's chosen pattern in the device's time zone, falling back to the default pattern if it is
 * invalid. Carrier scan times go through TimeUtil.format instead, which shows them as reported.
 */
fun formatLocalDateTime(timeMs: Long, pattern: String): String = dateFormatters.get()!!
    .getOrPut(pattern to Locale.getDefault()) {
        try {
            SimpleDateFormat(pattern, Locale.getDefault())
        } catch (_: IllegalArgumentException) {
            SimpleDateFormat(DEFAULT_DATE_PATTERN, Locale.getDefault())
        }
    }
    // A cached formatter keeps the zone it was built with; follow the device if it has changed
    // since (travel, or a manual change) instead of showing every time in the old zone.
    .apply { timeZone = TimeZone.getDefault() }
    .format(Date(timeMs))
