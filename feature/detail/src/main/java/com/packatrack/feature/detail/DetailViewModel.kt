package com.packatrack.feature.detail

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.packatrack.core.db.ChangeEntity
import com.packatrack.core.db.EventEntity
import com.packatrack.core.db.ShipmentWithLegs
import com.packatrack.core.model.Carrier
import com.packatrack.core.model.RawResponse
import com.packatrack.data.DisplayPrefs
import com.packatrack.data.PrefsStore
import com.packatrack.data.TrackingRepository
import com.packatrack.notify.Notifier
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class DetailViewModel @Inject constructor(
    private val repository: TrackingRepository,
    val prefs: PrefsStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val activeShipments: Flow<List<ShipmentWithLegs>> = repository.observeActive()

    /** Archived parcels, offered alongside active ones when combining. */
    val archivedShipments: Flow<List<ShipmentWithLegs>> = repository.observeArchived()

    /** Date pattern and transit thresholds; follows changes made in Settings. */
    val displayPrefs: Flow<DisplayPrefs> = prefs.observeDisplayPrefs()

    /**
     * Newest timestamped scan per courier leg: drives the overall-status recency vote so a
     * stale DELIVERED leg cannot outrank a leg that is still moving.
     */
    val newestEventMsByLeg: Flow<Map<Long, Long>> = repository.observeLatestEventMsByLeg()

    /**
     * Last raw payload per courier number, for the troubleshooting view. Filled by the refreshes
     * this process has run, so it reflects what the app actually received.
     */
    val rawResponses: StateFlow<Map<String, RawResponse>> = repository.rawResponses

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    fun observeShipment(id: Long): Flow<ShipmentWithLegs?> = repository.observeShipment(id)

    /** The parcel this one was merged into, when that is why it no longer exists. */
    fun mergedInto(id: Long): Long? = repository.mergedInto(id)

    fun observeEvents(id: Long): Flow<List<EventEntity>> = repository.observeEvents(id)

    /** Events the app recorded itself (a merged duplicate leg), shown in the parcel timeline. */
    fun observeChanges(id: Long): Flow<List<ChangeEntity>> = repository.observeChangesFor(id)

    fun refresh(id: Long) {
        if (_syncing.value) return
        launchSync { repository.refreshShipment(id, force = true) }
    }

    fun addCourier(id: Long, number: String, carrier: Carrier?) = launchSync {
        repository.addCourier(id, number, carrier)
        repository.refreshShipment(id, force = true)
    }

    fun removeCourier(legId: Long) = perform { repository.removeCourier(legId) }

    /**
     * Clears courier legs that only repeat another leg's scans. Runs when the parcel is opened, so
     * installs left with duplicates by the old related-number handling tidy themselves up.
     */
    fun removeDuplicateLegs(id: Long) = perform {
        val recorded = repository.removeDuplicateLegs(id)
        // Notified here because the cleanup is not part of a refresh, so nothing else would post
        // it; postChanges applies the user's notification switches and language.
        if (recorded.isNotEmpty()) Notifier.postChanges(context, recorded)
    }

    fun addOrder(id: Long, name: String, orderUrl: String?) = perform { repository.addOrder(id, name, orderUrl) }

    fun updateOrder(orderId: Long, name: String, orderUrl: String?) =
        perform { repository.updateOrder(orderId, name, orderUrl) }

    fun removeOrder(orderId: Long) = perform { repository.removeOrder(orderId) }

    fun rename(id: Long, title: String?) = perform { repository.updateShipment(id, title) }

    fun combineInto(targetId: Long, sourceId: Long) = perform { repository.combineInto(targetId, sourceId) }

    /**
     * The screen closes right after this, which clears the ViewModel, so the delete must not be
     * cancelled with it (it may still be waiting for an in-flight refresh to finish).
     */
    fun delete(id: Long) = perform { withContext(NonCancellable) { repository.delete(id) } }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Parcel update failed", e)
            }
        }
    }

    /**
     * Refreshes in flight; see HomeViewModel. Adding a courier during a pull-to-refresh used to
     * hide the indicator as soon as the first of the two finished. Main-thread only.
     */
    private var activeSyncs = 0

    private fun launchSync(block: suspend () -> List<ChangeEntity>) {
        activeSyncs++
        _syncing.value = true
        perform {
            try {
                Notifier.postChanges(context, block())
            } finally {
                activeSyncs--
                _syncing.value = activeSyncs > 0
            }
        }
    }

    private companion object {
        const val TAG = "DetailViewModel"
    }
}
