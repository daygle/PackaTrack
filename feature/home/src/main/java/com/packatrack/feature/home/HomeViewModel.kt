package com.packatrack.feature.home

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.packatrack.core.model.Carrier
import com.packatrack.data.PrefsStore
import com.packatrack.data.TrackingRepository
import com.packatrack.data.TrackingRepository.RefreshOutcome
import com.packatrack.notify.Notifier
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One item entered while adding a parcel: a name and/or an order link. */
data class NewItem(val name: String, val link: String?)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: TrackingRepository,
    val prefs: PrefsStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    // Created once: a fresh Flow per recomposition would restart every database query.
    val activeShipments = repository.observeActive()
    val archivedShipments = repository.observeArchived()
    val recentChanges = repository.observeRecentChanges()
    val firstEventTimes = repository.observeFirstEventTimes()
    val latestEvents = repository.observeLatestEvents()

    /**
     * Newest timestamped scan per courier leg: drives the overall-status recency vote so a
     * stale DELIVERED leg cannot outrank a leg that is still moving.
     */
    val newestEventMsByLeg = repository.observeLatestEventMsByLeg()

    /** Date pattern and transit thresholds; follows changes made in Settings. */
    val displayPrefs = prefs.observeDisplayPrefs()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    fun refreshAll(force: Boolean) = runSync { repository.refreshAll(force) }

    fun refreshShipment(shipmentId: Long) = runSync { repository.refreshShipment(shipmentId, force = true) }

    /**
     * Adds a parcel with the items entered in the add dialog and polls just that one. Never gated
     * by an in-flight refresh: the add waits for it on the repository's lock instead of being
     * dropped.
     */
    fun addShipment(number: String, items: List<NewItem>, carrier: Carrier?) {
        launchSync {
            // The repository creates the parcel with its first item; the rest are appended to the
            // same parcel, so a two-item parcel is saved as two order rows.
            val first = items.firstOrNull()
            val newId = repository.addShipment(number, first?.name, first?.link, carrier)
            for (item in items.drop(1)) repository.addOrder(newId, item.name, item.link)
            repository.refreshShipment(newId, force = true)
        }
    }

    fun delete(shipmentId: Long) = delete(listOf(shipmentId))

    fun delete(shipmentIds: Collection<Long>) {
        if (shipmentIds.isEmpty()) return
        viewModelScope.launch {
            shipmentIds.distinct().forEach { repository.delete(it) }
        }
    }

    fun setArchived(shipmentId: Long, archived: Boolean) = setArchived(listOf(shipmentId), archived)

    fun setArchived(shipmentIds: Collection<Long>, archived: Boolean) {
        if (shipmentIds.isEmpty()) return
        viewModelScope.launch {
            shipmentIds.distinct().forEach { id ->
                if (archived) repository.archive(id) else repository.unarchive(id)
            }
        }
    }

    /** Manual refresh: a no-op while one is already running. */
    private fun runSync(block: suspend () -> RefreshOutcome) {
        if (_syncing.value) return
        launchSync(block)
    }

    /**
     * Refreshes in flight. An add runs alongside a manual refresh, so a single boolean was cleared
     * by whichever finished first and the spinner vanished while the other was still running.
     * Only touched on the main thread (viewModelScope), so a plain counter is enough.
     */
    private var activeSyncs = 0

    private fun launchSync(block: suspend () -> RefreshOutcome) {
        activeSyncs++
        _syncing.value = true
        viewModelScope.launch {
            try {
                Notifier.postChanges(context, block().notable)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HomeViewModel", "Refresh failed", e)
            } finally {
                // Always clear the flag or a single failure would disable every refresh control.
                activeSyncs--
                _syncing.value = activeSyncs > 0
            }
        }
    }
}
