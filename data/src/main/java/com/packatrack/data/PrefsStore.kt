package com.packatrack.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * User-configurable tracking behaviour.
 *
 * Non-secret settings are stored as plain values; the one secret we keep - the Australia Post
 * API key - is encrypted with an Android Keystore key via [KeystoreCrypto] before being written.
 */
@Singleton
class PrefsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // The key is read once per poll (every carrier fetch asks for it), and decrypting it is a
    // Keystore round trip, so the plaintext is memoised until the next write.
    @Volatile private var decryptedAusPostKey: String? = null
    @Volatile private var ausPostKeyLoaded = false

    var ausPostApiKey: String?
        get() {
            if (!ausPostKeyLoaded) {
                decryptedAusPostKey = prefs.getString(KEY_AUSPOST_KEY, null)
                    ?.let { stored ->
                        runCatching { String(KeystoreCrypto.decryptFromBase64(stored), Charsets.UTF_8) }.getOrNull()
                    }
                ausPostKeyLoaded = true
            }
            return decryptedAusPostKey
        }
        set(value) {
            val trimmed = value?.trim()
            prefs.edit {
                if (trimmed.isNullOrEmpty()) {
                    remove(KEY_AUSPOST_KEY)
                } else {
                    putString(KEY_AUSPOST_KEY, KeystoreCrypto.encryptToBase64(trimmed.toByteArray(Charsets.UTF_8)))
                }
            }
            decryptedAusPostKey = trimmed?.takeIf { it.isNotEmpty() }
            ausPostKeyLoaded = true
        }

    var syncIntervalHours: Int
        get() = prefs.getInt(KEY_SYNC_HOURS, 6)
        set(value) = prefs.edit { putInt(KEY_SYNC_HOURS, value.coerceIn(1, 48)) }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, true)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFICATIONS, value) }

    /**
     * True once the POST_NOTIFICATIONS prompt has been shown. The system dialog is only worth
     * showing once: asking on every launch harasses a user who has already declined.
     */
    var notificationPermissionRequested: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_REQUESTED, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIF_REQUESTED, value) }

    var notifyOnDelivered: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_DELIVERED, true)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFY_DELIVERED, value) }

    var notifyOnExceptions: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_EXCEPTIONS, true)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFY_EXCEPTIONS, value) }

    /**
     * Off by default: a journey produces a dozen or so scans, and each one used to buzz a new
     * install. Delivered and exception alerts are the two moments that matter, so the routine
     * movement is opt-in from Settings.
     */
    var notifyOnTransit: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_TRANSIT, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFY_TRANSIT, value) }

    var wifiOnlySync: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, false)
        set(value) = prefs.edit { putBoolean(KEY_WIFI_ONLY, value) }

    var themeMode: String
        get() = prefs.getString(KEY_THEME, "system") ?: "system"
        set(value) = prefs.edit { putString(KEY_THEME, value) }

    /** Emits the current [themeMode] and then every change, so the theme applies immediately. */
    fun observeThemeMode(): Flow<String> = observe(setOf(KEY_THEME)) { themeMode }

    var sortOrder: String
        get() = prefs.getString(KEY_SORT_ORDER, ParcelSortOrder.LAST_ACTIVITY.key) ?: ParcelSortOrder.LAST_ACTIVITY.key
        set(value) = prefs.edit { putString(KEY_SORT_ORDER, value) }

    var dateTimeFormat: String
        get() = prefs.getString(KEY_DATE_FORMAT, DEFAULT_DATE_FORMAT) ?: DEFAULT_DATE_FORMAT
        set(value) = prefs.edit { putString(KEY_DATE_FORMAT, value) }

    var historySortOrder: HistorySortOrder
        get() = HistorySortOrder.fromKey(prefs.getString(KEY_HISTORY_SORT, null))
        set(value) = prefs.edit { putString(KEY_HISTORY_SORT, value.key) }

    /** Moves a parcel to the archive once it is delivered. Off by default. */
    var autoArchiveDelivered: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ARCHIVE, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_ARCHIVE, value) }

    var smartImportEnabled: Boolean
        get() = prefs.getBoolean(KEY_SMART_IMPORT, false)
        set(value) = prefs.edit { putBoolean(KEY_SMART_IMPORT, value) }

    var smartImportAccount: String?
        get() = prefs.getString(KEY_SMART_ACCOUNT, null)
        set(value) = prefs.edit { putString(KEY_SMART_ACCOUNT, value) }

    /** True while Smart Import is stopped because Google needs the user to grant access (again). */
    var smartImportNeedsAccess: Boolean
        get() = prefs.getBoolean(KEY_SMART_NEEDS_ACCESS, false)
        set(value) = prefs.edit { putBoolean(KEY_SMART_NEEDS_ACCESS, value) }

    /** When Gmail Smart Import last completed, so each run only scans newer mail. */
    var smartImportLastRunAt: Long
        get() = prefs.getLong(KEY_SMART_LAST_RUN, 0L)
        set(value) = prefs.edit { putLong(KEY_SMART_LAST_RUN, value) }

    var biometricLock: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false)
        set(value) = prefs.edit { putBoolean(KEY_BIOMETRIC_LOCK, value) }

    /**
     * How long the app may stay backgrounded before it locks again. 0 (the default) locks on every
     * return, including from the file and account pickers.
     */
    var lockGraceSeconds: Int
        get() = prefs.getInt(KEY_LOCK_GRACE, 0)
        set(value) = prefs.edit { putInt(KEY_LOCK_GRACE, value.coerceIn(0, 600)) }

    /** Emits the current [biometricLock] and then every change, so the lock applies at once. */
    fun observeBiometricLock(): Flow<Boolean> = observe(setOf(KEY_BIOMETRIC_LOCK)) { biometricLock }

    var recentActivityDismissedAt: Long
        get() = prefs.getLong(KEY_ACTIVITY_DISMISSED, 0L)
        set(value) = prefs.edit { putLong(KEY_ACTIVITY_DISMISSED, value) }

    /**
     * Timestamp up to which a parcel's tracking changes have been seen by the user.
     * A parcel is highlighted as having new activity while it has changes newer than this.
     * Falls back to [recentActivityDismissedAt] so parcels never seen individually inherit
     * the global "first launch" baseline instead of lighting up their whole history.
     */
    fun activitySeenAt(shipmentId: Long): Long =
        prefs.getLong(activitySeenKey(shipmentId), recentActivityDismissedAt)

    /** Marks a parcel's activity as seen up to [at] (called when the parcel is opened). */
    fun markActivitySeen(shipmentId: Long, at: Long) =
        prefs.edit { putLong(activitySeenKey(shipmentId), at) }

    private fun activitySeenKey(shipmentId: Long) = "$KEY_ACTIVITY_SEEN_PREFIX$shipmentId"

    /**
     * True when the user took this parcel out of the archive themselves, so [autoArchiveDelivered]
     * must not put it straight back on the next refresh.
     */
    fun isKeptActive(shipmentId: Long): Boolean = prefs.getBoolean(keepActiveKey(shipmentId), false)

    fun setKeptActive(shipmentId: Long, keep: Boolean) = prefs.edit {
        if (keep) putBoolean(keepActiveKey(shipmentId), true) else remove(keepActiveKey(shipmentId))
    }

    private fun keepActiveKey(shipmentId: Long) = "$KEY_KEEP_ACTIVE_PREFIX$shipmentId"

    /** Drops everything stored for one parcel, when the parcel is deleted. */
    fun forgetParcel(shipmentId: Long) = prefs.edit {
        remove(activitySeenKey(shipmentId))
        remove(keepActiveKey(shipmentId))
    }

    var transitGreenDays: Int
        get() = prefs.getInt(KEY_TRANSIT_GREEN, 15)
        set(value) = prefs.edit { putInt(KEY_TRANSIT_GREEN, value.coerceAtLeast(1)) }

    var transitYellowDays: Int
        get() = prefs.getInt(KEY_TRANSIT_YELLOW, 30)
        set(value) = prefs.edit { putInt(KEY_TRANSIT_YELLOW, value.coerceAtLeast(1)) }

    var transitOrangeDays: Int
        get() = prefs.getInt(KEY_TRANSIT_ORANGE, 45)
        set(value) = prefs.edit { putInt(KEY_TRANSIT_ORANGE, value.coerceAtLeast(1)) }

    /** The current [DisplayPrefs]. */
    val displayPrefs: DisplayPrefs
        get() = DisplayPrefs(
            dateTimeFormat = dateTimeFormat,
            transitGreenDays = transitGreenDays,
            transitYellowDays = transitYellowDays,
            transitOrangeDays = transitOrangeDays,
        )

    /** Emits the current [displayPrefs] and then every change to one of them. */
    fun observeDisplayPrefs(): Flow<DisplayPrefs> = observe(DISPLAY_KEYS) { displayPrefs }

    /** Emits what [read] returns now, and again whenever one of [keys] is written. */
    private fun <T> observe(keys: Set<String>, read: () -> T): Flow<T> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key in keys) trySend(read())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    private companion object {
        val DISPLAY_KEYS = setOf(KEY_DATE_FORMAT, KEY_TRANSIT_GREEN, KEY_TRANSIT_YELLOW, KEY_TRANSIT_ORANGE)
        const val PREFS_NAME = "packatrack_prefs"
        const val DEFAULT_DATE_FORMAT = "dd MMM yyyy, HH:mm"
        const val KEY_AUSPOST_KEY = "auspost_key"
        const val KEY_SYNC_HOURS = "sync_interval_hours"
        const val KEY_NOTIFICATIONS = "notifications_enabled"
        const val KEY_NOTIFY_DELIVERED = "notify_delivered"
        const val KEY_NOTIFY_EXCEPTIONS = "notify_exceptions"
        const val KEY_NOTIFY_TRANSIT = "notify_transit"
        const val KEY_NOTIF_REQUESTED = "notification_permission_requested"
        const val KEY_WIFI_ONLY = "wifi_only_sync"
        const val KEY_THEME = "theme_mode"
        const val KEY_SORT_ORDER = "sort_order"
        const val KEY_DATE_FORMAT = "date_time_format"
        const val KEY_HISTORY_SORT = "history_sort_order"
        const val KEY_AUTO_ARCHIVE = "auto_archive_delivered"
        const val KEY_SMART_IMPORT = "smart_import_enabled"
        const val KEY_SMART_ACCOUNT = "smart_import_account"
        const val KEY_SMART_NEEDS_ACCESS = "smart_import_needs_access"
        const val KEY_SMART_LAST_RUN = "smart_import_last_run_at"
        const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        const val KEY_LOCK_GRACE = "lock_grace_seconds"
        const val KEY_ACTIVITY_DISMISSED = "recent_activity_dismissed_at"
        const val KEY_ACTIVITY_SEEN_PREFIX = "activity_seen_"
        const val KEY_KEEP_ACTIVE_PREFIX = "keep_active_"
        const val KEY_TRANSIT_GREEN = "transit_green_days"
        const val KEY_TRANSIT_YELLOW = "transit_yellow_days"
        const val KEY_TRANSIT_ORANGE = "transit_orange_days"
    }
}
