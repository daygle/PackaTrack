@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.packatrack.feature.home

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.packatrack.feature.common.components.ConfirmDialog
import com.packatrack.feature.common.components.CourierPicker
import com.packatrack.feature.common.statusLabel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.packatrack.feature.common.R
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.packatrack.data.ParcelSortOrder
import com.packatrack.core.db.ShipmentWithLegs
import com.packatrack.feature.common.components.CarrierChip
import com.packatrack.feature.common.components.ShipmentProgressTracker
import com.packatrack.feature.common.components.StatusPill
import com.packatrack.feature.common.daysInTransit
import com.packatrack.feature.common.formatLocalDateTime
import com.packatrack.feature.common.newestLeg
import com.packatrack.feature.common.refreshLabel
import com.packatrack.feature.common.rememberParcelNamer
import com.packatrack.data.DisplayPrefs
import com.packatrack.feature.common.theme.readableOnSurface
import com.packatrack.feature.common.theme.MonoNumber
import com.packatrack.feature.common.theme.daysInTransitColor
import com.packatrack.core.detect.CarrierDetector
import com.packatrack.core.model.Carrier
import com.packatrack.core.model.legsToCheck
import com.packatrack.core.model.overallStatusCode
import com.packatrack.core.model.refreshSummary
import com.packatrack.core.util.FingerprintUtil
import com.packatrack.core.util.TimeUtil

import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.packatrack.core.db.EventEntity
import com.packatrack.util.ConnectivityObserver
import com.packatrack.util.NetworkConnectivityObserver

@Composable
fun HomeScreen(
    onOpenDetail: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    initialNumber: String? = null,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    val networkStatusFlow = remember { NetworkConnectivityObserver(context).observe() }
    val networkStatus by networkStatusFlow.collectAsStateWithLifecycle(initialValue = ConnectivityObserver.Status.Available)

    // Saveable, so rotating the phone or a dark-mode switch keeps the open tab and search.
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0: Active, 1: Archived
    var selectedIds by rememberSaveable(stateSaver = LongSetSaver) { mutableStateOf(emptySet<Long>()) }
    var pendingDeleteIds by rememberSaveable(stateSaver = LongListSaver) { mutableStateOf(emptyList<Long>()) }
    var pendingDeleteLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var sortOrder by remember { mutableStateOf(ParcelSortOrder.fromKey(viewModel.prefs.sortOrder)) }
    var showSortMenu by remember { mutableStateOf(false) }

    // Null until the database has answered; see HomeViewModel.
    val loadedActive by viewModel.activeShipments.collectAsStateWithLifecycle()
    val loadedArchived by viewModel.archivedShipments.collectAsStateWithLifecycle()
    val loadedChangeTimes by viewModel.latestChangeTimes.collectAsStateWithLifecycle()
    val loadedFirstEventTimes by viewModel.firstEventTimes.collectAsStateWithLifecycle()
    val loadedLatestEvents by viewModel.latestEvents.collectAsStateWithLifecycle()
    val loadedNewestEventMs by viewModel.newestEventMsByLeg.collectAsStateWithLifecycle()
    val activeShipments = loadedActive.orEmpty()
    val archivedShipments = loadedArchived.orEmpty()
    val latestChangeTimes = loadedChangeTimes.orEmpty()
    val firstEventTimes = loadedFirstEventTimes.orEmpty()
    val latestEvents = loadedLatestEvents.orEmpty()
    val newestEventMsByLeg = loadedNewestEventMs.orEmpty()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val displayPrefs by viewModel.displayPrefs.collectAsStateWithLifecycle(initialValue = viewModel.prefs.displayPrefs)
    val namer = rememberParcelNamer()

    val currentShipments = if (selectedTab == 0) activeShipments else archivedShipments
    // The scan times decide each card's status and the sort order, so wait for them too: otherwise
    // the cards appear in one order and jump to another a moment later.
    val loading = (if (selectedTab == 0) loadedActive else loadedArchived) == null ||
        loadedFirstEventTimes == null || loadedLatestEvents == null || loadedNewestEventMs == null
    val selectedShipments = currentShipments.filter { it.shipment.id in selectedIds }
    val selectionMode = selectedShipments.isNotEmpty()

    // Drop selections for parcels that disappeared (for example after a sync merged them).
    // Wait for a non-empty list so restored state is not cleared before the database emits.
    LaunchedEffect(currentShipments, selectedIds) {
        if (currentShipments.isNotEmpty() && selectedIds.isNotEmpty()) {
            val present = currentShipments.mapTo(HashSet()) { it.shipment.id }
            if (!present.containsAll(selectedIds)) selectedIds = selectedIds.intersect(present)
        }
    }

    // Status is matched on the label the card shows ("Out for delivery"), not the internal code
    // ("OUT_FOR_DELIVERY"), so typing what you see finds the parcel in every language.
    val statusLabels = SEARCHABLE_STATUSES.associateWith { statusLabel(it) }
    val filteredShipments = remember(currentShipments, searchQuery, sortOrder, latestEvents, firstEventTimes, newestEventMsByLeg, statusLabels, namer) {
        val query = searchQuery.trim()
        val filtered = if (query.isEmpty()) currentShipments else currentShipments.filter { entry ->
            val title = namer.name(entry)
            val numbers = entry.legs.map { it.trackingNumber }
            val code = overallStatusCode(entry.legs, newestEventMsByLeg)
            val status = statusLabels[code] ?: code.orEmpty().replace('_', ' ')

            title.contains(query, ignoreCase = true) ||
                    numbers.any { it.contains(query, ignoreCase = true) } ||
                    status.contains(query, ignoreCase = true)
        }

        when (sortOrder) {
            ParcelSortOrder.NAME -> filtered.sortedBy { namer.name(it).lowercase() }
            ParcelSortOrder.DATE_ADDED -> filtered.sortedByDescending { it.shipment.createdAt }
            ParcelSortOrder.LAST_ACTIVITY -> filtered.sortedByDescending { latestEvents[it.shipment.id]?.timeMs ?: 0L }
            // Oldest start first; same start time as the card's day count (first scan, else added).
            ParcelSortOrder.DAYS_IN_TRANSIT -> filtered.sortedBy { firstEventTimes[it.shipment.id] ?: it.shipment.createdAt }
            ParcelSortOrder.STATUS -> {
                val rank = listOf("EXCEPTION", "OUT_FOR_DELIVERY", "PICKUP_AVAILABLE", "IN_TRANSIT", "LABEL_CREATED", "DELIVERED", null)
                filtered.sortedBy { entry ->
                    val code = overallStatusCode(entry.legs, newestEventMsByLeg)
                    rank.indexOf(code).takeIf { it >= 0 } ?: rank.size
                }
            }
        }
    }

    val allFilteredSelected = filteredShipments.isNotEmpty() && filteredShipments.all { it.shipment.id in selectedIds }

    var showAddDialog by rememberSaveable { mutableStateOf(initialNumber != null) }

    fun closeSearch() {
        showSearch = false
        searchQuery = ""
    }
    fun clearSelection() {
        selectedIds = emptySet()
    }
    fun requestDelete(shipments: List<ShipmentWithLegs>) {
        pendingDeleteIds = shipments.map { it.shipment.id }
        pendingDeleteLabel = shipments.singleOrNull()?.let { namer.name(it) }
    }
    fun dismissDelete() {
        pendingDeleteIds = emptyList()
        pendingDeleteLabel = null
    }
    // Back leaves selection mode first, then closes the search field instead of the screen.
    BackHandler(enabled = selectionMode || showSearch) {
        if (selectionMode) clearSelection() else closeSearch()
    }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(showSearch, selectionMode) {
        // Opening search, or returning from selection, puts the cursor in the field.
        if (showSearch && !selectionMode) runCatching { searchFocus.requestFocus() }
    }

    // First launch after install: treat the existing tracking history as already seen so
    // parcels don't all light up at once. This establishes the per-parcel "seen" baseline
    // (see PrefsStore.activitySeenAt).
    LaunchedEffect(latestChangeTimes) {
        if (viewModel.prefs.recentActivityDismissedAt == 0L && latestChangeTimes.isNotEmpty()) {
            viewModel.prefs.recentActivityDismissedAt = latestChangeTimes.values.max()
        }
    }

    // The parcel's own screen marks its changes as seen, so the highlight is gone on the way back.
    fun hasNewActivity(shipmentId: Long): Boolean {
        val newest = latestChangeTimes[shipmentId] ?: return false
        return newest > viewModel.prefs.activitySeenAt(shipmentId)
    }

    Scaffold(
        topBar = {
            Column {
                if (selectionMode) {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { clearSelection() }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear_selection))
                            }
                        },
                        title = {
                            Text(
                                pluralStringResource(
                                    R.plurals.parcels_selected,
                                    selectedShipments.size,
                                    selectedShipments.size,
                                ),
                            )
                        },
                        actions = {
                            IconButton(
                                onClick = { selectedIds = filteredShipments.mapTo(HashSet()) { it.shipment.id } },
                                enabled = filteredShipments.isNotEmpty() && !allFilteredSelected,
                            ) {
                                Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.select_all))
                            }
                            val archiveSelected = selectedShipments.any { !it.shipment.archived }
                            IconButton(
                                onClick = {
                                    val ids = selectedShipments.map { it.shipment.id }
                                    clearSelection()
                                    viewModel.setArchived(ids, archived = archiveSelected)
                                },
                            ) {
                                Icon(
                                    if (archiveSelected) Icons.Default.Archive else Icons.Default.Unarchive,
                                    contentDescription = stringResource(
                                        if (archiveSelected) R.string.archive else R.string.unarchive,
                                    ),
                                )
                            }
                            IconButton(
                                onClick = { requestDelete(selectedShipments) },
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.delete),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                } else {
                    TopAppBar(
                        title = {
                            if (showSearch) {
                                TextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text(stringResource(R.string.search_placeholder)) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocus)
                                        .testTag("home_search_field"),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                    ),
                                    trailingIcon = {
                                        IconButton(onClick = { closeSearch() }) {
                                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close_search))
                                        }
                                    },
                                    singleLine = true
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                                        if (activeShipments.isNotEmpty()) {
                                            val inTransit = activeShipments.count { overallStatusCode(it.legs, newestEventMsByLeg) == "IN_TRANSIT" }
                                            Text(
                                                pluralStringResource(R.plurals.shipment_summary, activeShipments.size, inTransit, activeShipments.size),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            )
                                        }
                                    }
                                    if (networkStatus != ConnectivityObserver.Status.Available) {
                                        // The text beside it already says "Offline"; describing the
                                        // icon too made TalkBack read the word twice.
                                        Icon(
                                            Icons.Default.WifiOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(end = 8.dp).size(20.dp)
                                        )
                                        Text(
                                            stringResource(R.string.offline),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(end = 16.dp)
                                        )
                                    }
                                }
                            }
                        },
                        actions = {
                            if (!showSearch) {
                                IconButton(onClick = { showSearch = true }) {
                                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.search))
                                }
                                Box {
                                    IconButton(onClick = { showSortMenu = true }) {
                                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.sort))
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false }
                                    ) {
                                        Text(
                                            text = stringResource(R.string.sort_by),
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        ParcelSortOrder.entries.forEach { order ->
                                            val labelRes = when (order) {
                                                ParcelSortOrder.LAST_ACTIVITY -> R.string.sort_last_activity
                                                ParcelSortOrder.DATE_ADDED -> R.string.sort_date_added
                                                ParcelSortOrder.NAME -> R.string.sort_name
                                                ParcelSortOrder.DAYS_IN_TRANSIT -> R.string.sort_days_in_transit
                                                ParcelSortOrder.STATUS -> R.string.sort_status
                                            }
                                            DropdownMenuItem(
                                                text = { Text(stringResource(labelRes)) },
                                                onClick = {
                                                    sortOrder = order
                                                    viewModel.prefs.sortOrder = order.key
                                                    showSortMenu = false
                                                },
                                                trailingIcon = {
                                                    if (sortOrder == order) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                                val refreshingLabel = stringResource(R.string.refreshing)
                                IconButton(
                                    onClick = { viewModel.refreshAll() },
                                    // Tapping during a refresh did nothing; say so instead.
                                    enabled = !syncing,
                                ) {
                                    if (syncing) {
                                        CircularProgressIndicator(
                                            Modifier
                                                .size(22.dp)
                                                .semantics { contentDescription = refreshingLabel },
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh_all))
                                    }
                                }
                                IconButton(onClick = onOpenSettings) {
                                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text(stringResource(R.string.tab_active)) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text(stringResource(R.string.tab_archived)) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                // Icon only: the label took a row of the list for a word the ＋ already says.
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("home_add_parcel_fab"),
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_parcel))
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = syncing,
            // A pull is as deliberate as the toolbar button, so it gets the same (manual) cooldown.
            // With the background cooldown it skipped every number checked in the last ten
            // minutes, so a pull often spun and changed nothing.
            onRefresh = { viewModel.refreshAll() },
            modifier = Modifier.padding(padding)
        ) {
            if (loading) {
                LoadingState()
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (filteredShipments.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(isSearch = searchQuery.isNotBlank(), isArchive = selectedTab == 1)
                        }
                    }

                    items(filteredShipments, key = { it.shipment.id }) { entry ->
                        ParcelCard(
                            entry = entry,
                            firstEventMs = firstEventTimes[entry.shipment.id],
                            latestEvent = latestEvents[entry.shipment.id],
                            hasNewActivity = hasNewActivity(entry.shipment.id),
                            newestEventMsByLeg = newestEventMsByLeg,
                            displayPrefs = displayPrefs,
                            title = namer.name(entry),
                            isSelectionMode = selectionMode,
                            isSelected = entry.shipment.id in selectedIds,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (entry.shipment.id in selectedIds) {
                                        selectedIds - entry.shipment.id
                                    } else {
                                        selectedIds + entry.shipment.id
                                    }
                                } else {
                                    onOpenDetail(entry.shipment.id)
                                }
                            },
                            onLongClick = { selectedIds = selectedIds + entry.shipment.id },
                            onDelete = { requestDelete(listOf(entry)) },
                            onArchive = { viewModel.setArchived(entry.shipment.id, !entry.shipment.archived) },
                            onRefresh = { viewModel.refreshShipment(entry.shipment.id) },
                        )
                    }
                }
            }
        }
    }

    // Deleting removes the parcel(s) and whole history, so it is confirmed first: the menu item
    // sits right under Archive, and one slip used to lose the parcel for good.
    if (pendingDeleteIds.isNotEmpty()) {
        val singleName = pendingDeleteLabel.takeIf { pendingDeleteIds.size == 1 }
        ConfirmDialog(
            title = if (singleName != null) {
                stringResource(R.string.confirm_delete_parcel_title)
            } else {
                pluralStringResource(R.plurals.confirm_delete_parcels_title, pendingDeleteIds.size, pendingDeleteIds.size)
            },
            message = if (singleName != null) {
                stringResource(R.string.confirm_delete_parcel_message, singleName)
            } else {
                pluralStringResource(R.plurals.confirm_delete_parcels_message, pendingDeleteIds.size, pendingDeleteIds.size)
            },
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                val ids = pendingDeleteIds
                dismissDelete()
                clearSelection()
                viewModel.delete(ids)
            },
            onDismiss = { dismissDelete() },
        )
    }

    if (showAddDialog) {
        AddShipmentDialog(
            initialNumber = initialNumber,
            activeShipments = activeShipments,
            archivedShipments = archivedShipments,
            viewModel = viewModel,
            onDismiss = { showAddDialog = false },
            onSave = { number, items, carrier ->
                showAddDialog = false
                viewModel.addShipment(number, items, carrier)
            },
        )
    }
}

private val LongSetSaver = listSaver<Set<Long>, Long>(
    save = { it.toList() },
    restore = { it.toSet() },
)

private val LongListSaver = listSaver<List<Long>, Long>(
    save = { it },
    restore = { it },
)

/** Status codes a search can match by their on-screen label; see [statusLabel]. */
private val SEARCHABLE_STATUSES = listOf(
    "DELIVERED", "OUT_FOR_DELIVERY", "PICKUP_AVAILABLE", "IN_TRANSIT", "LABEL_CREATED", "EXCEPTION", null,
)

/** Shown until the parcels have been read, so a cold start never claims there are none. */
@Composable
private fun LoadingState() {
    val loadingLabel = stringResource(R.string.loading_parcels)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            Modifier
                .testTag("home_loading")
                .semantics { contentDescription = loadingLabel },
        )
    }
}

@Composable
private fun EmptyState(isSearch: Boolean = false, isArchive: Boolean = false) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(32.dp)
            .padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_parcels_v2),
            contentDescription = null,
            modifier = Modifier.size(200.dp)
        )
        Spacer(Modifier.height(16.dp))
        // The archive tab used to say "No Parcels Tracking" and suggest adding one, which reads as
        // if the user's parcels had vanished.
        Text(
            stringResource(
                when {
                    isSearch -> R.string.no_results
                    isArchive -> R.string.no_archived_parcels
                    else -> R.string.no_parcels
                },
            ),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(
                when {
                    isSearch -> R.string.search_empty_hint
                    isArchive -> R.string.no_archived_parcels_hint
                    else -> R.string.no_parcels_hint
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ParcelCard(
    entry: ShipmentWithLegs,
    firstEventMs: Long?,
    latestEvent: EventEntity?,
    hasNewActivity: Boolean,
    newestEventMsByLeg: Map<Long, Long>,
    displayPrefs: DisplayPrefs,
    title: String,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
    onArchive: () -> Unit,
    onRefresh: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(value = false) }
    val context = LocalContext.current
    val selectLabel = stringResource(R.string.select_parcel)
    val shape = RoundedCornerShape(20.dp)
    val shipment = entry.shipment
    val legs = entry.legs
    // The newest leg, not the first added: adding a courier (a hand-off to the local carrier, a
    // second view) is how a parcel's number changes, so this is the one to show and to open.
    val primary = newestLeg(legs)
    val status = overallStatusCode(legs, newestEventMsByLeg)
    val days = daysInTransit(firstEventMs ?: shipment.createdAt)
    val transitColor = daysInTransitColor(
        days,
        greenThreshold = displayPrefs.transitGreenDays,
        yellowThreshold = displayPrefs.transitYellowDays,
        orangeThreshold = displayPrefs.transitOrangeDays,
    )

    // Parcels with tracking changes the user hasn't opened yet get an accent border, a tinted
    // surface, and a bell beside the title. Opening the parcel clears the highlight.
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .combinedClickable(
                role = if (isSelectionMode) Role.Checkbox else Role.Button,
                onLongClickLabel = if (isSelectionMode) null else selectLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics {
                if (isSelectionMode) toggleableState = ToggleableState(isSelected)
            },
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer
                hasNewActivity -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        border = androidx.compose.foundation.BorderStroke(
            when {
                isSelected -> 2.dp
                hasNewActivity -> 1.5.dp
                else -> 1.dp
            },
            if (isSelected || hasNewActivity) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isSelectionMode) {
                    Icon(
                        if (isSelected) Icons.Default.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                } else if (hasNewActivity) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = stringResource(R.string.new_activity),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        primary?.trackingNumber ?: stringResource(R.string.no_tracking_number),
                        style = MonoNumber,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    pluralStringResource(R.plurals.day_count, days, days),
                    style = MaterialTheme.typography.labelSmall,
                    color = transitColor.readableOnSurface(),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(transitColor.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                if (!isSelectionMode) {
                    Spacer(Modifier.width(4.dp))
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.actions), tint = MaterialTheme.colorScheme.outline)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                text = { Text(stringResource(R.string.refresh)) },
                                onClick = { menuOpen = false; onRefresh() },
                            )
                            primary?.let { leg ->
                                Carrier.fromId(leg.carrierId)?.let { carrier ->
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                                        text = { Text(stringResource(R.string.view_on_web)) },
                                        onClick = {
                                            menuOpen = false
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, carrier.publicUrl(leg.trackingNumber).toUri()),
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                            DropdownMenuItem(
                                leadingIcon = { Icon(if (shipment.archived) Icons.Default.Unarchive else Icons.Default.Archive, null) },
                                text = { Text(stringResource(if (shipment.archived) R.string.unarchive else R.string.archive)) },
                                onClick = { menuOpen = false; onArchive() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; onDelete() },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            ShipmentProgressTracker(status)

            latestEvent?.let { event ->
                Spacer(Modifier.height(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.latest_tracking_entry),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        // Formatted like the detail timeline, so a scan shows the same time on both
                        // screens: as the carrier reported it, not shifted into the device zone.
                        TimeUtil.format(event.timeMs, displayPrefs.dateTimeFormat)?.let { time ->
                            Spacer(Modifier.weight(1f))
                            Text(
                                time,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                    Text(
                        event.description,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    event.location?.takeIf { it.isNotBlank() }?.let { location ->
                        Text(
                            location,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(status)
                Spacer(Modifier.width(8.dp))
                // Wraps instead of overflowing: a long status label plus two courier chips did not
                // fit a narrow phone or a large font size, and the last chip was clipped.
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    legs.take(2).forEach { leg ->
                        CarrierChip(leg.carrierId, Carrier.fromId(leg.carrierId)?.displayName ?: stringResource(R.string.courier))
                    }
                    if (legs.size > 2) {
                        Text("+${legs.size - 2}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }

            // Freshness: when this parcel's couriers were last asked, and whether that ask worked.
            // Without it a parcel whose carrier is failing looks exactly like one that simply has
            // not moved.
            val refresh = refreshSummary(legsToCheck(legs, newestEventMsByLeg))
            if (refresh != null) {
                val tint = MaterialTheme.colorScheme.outline
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudSync, null, modifier = Modifier.size(14.dp), tint = tint)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        refreshLabel(refresh, displayPrefs.dateTimeFormat),
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                    )
                }
            }
        }
    }
}

/** One item row in the add-parcel dialog; a parcel can be saved with several of them. */
private data class ItemDraft(val name: String = "", val link: String = "")

@Composable
private fun AddShipmentDialog(
    initialNumber: String? = null,
    activeShipments: List<ShipmentWithLegs> = emptyList(),
    archivedShipments: List<ShipmentWithLegs> = emptyList(),
    viewModel: HomeViewModel,
    onDismiss: () -> Unit,
    onSave: (number: String, items: List<NewItem>, carrier: Carrier?) -> Unit,
) {
    var number by rememberSaveable { mutableStateOf(value = initialNumber ?: "") }
    var itemDrafts by remember { mutableStateOf(listOf(ItemDraft())) }
    var override by rememberSaveable { mutableStateOf<Carrier?>(value = null) }
    var showManual by rememberSaveable { mutableStateOf(value = false) }

    val trimmed = number.trim()
    val normalized = FingerprintUtil.normalize(trimmed)
    val allLegs = (activeShipments + archivedShipments).flatMap { it.legs }
    val duplicate = allLegs.any { it.trackingNumber == normalized }
    val tooShort = normalized.isNotEmpty() && normalized.length < FingerprintUtil.MIN_NUMBER_LENGTH

    val clipboard = LocalClipboard.current
    LaunchedEffect(Unit) {
        if (number.isBlank()) {
            val clipText = clipboard.getClipEntry()?.clipData?.getItemAt(0)?.text?.toString()?.trim()
            // Only prefill when the clipboard actually looks like a tracking number. The
            // clipboard often holds unrelated (and sometimes sensitive) text, and anything put
            // in this field is sent to carrier APIs once the parcel is saved.
            if (!clipText.isNullOrBlank() && CarrierDetector.detectAll(clipText).isNotEmpty()) {
                number = clipText
            }
        }
    }

    val detectedCarriers = remember(number) { CarrierDetector.detectAll(number) }
    val chosen = override

    val needsAusPostKey = (chosen == Carrier.AUSTRALIA_POST || (chosen == null && detectedCarriers.contains(Carrier.AUSTRALIA_POST)))
    // Decrypting the stored key hits the Keystore, so do it once per dialog, not per keystroke.
    val hasAusPostKey = remember { !viewModel.prefs.ausPostApiKey.isNullOrBlank() }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                enabled = normalized.length >= FingerprintUtil.MIN_NUMBER_LENGTH && !duplicate,
                onClick = {
                    onSave(
                        trimmed,
                        itemDrafts
                            .map { NewItem(it.name.trim(), it.link.trim().ifBlank { null }) }
                            .filter { it.name.isNotBlank() || it.link != null },
                        chosen,
                    )
                },
            ) { Text(stringResource(R.string.save_and_track)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.add_parcel)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = number, onValueChange = { number = it },
                    label = { Text(stringResource(R.string.tracking_number_label)) }, singleLine = true,
                    isError = duplicate || tooShort,
                    modifier = Modifier.fillMaxWidth().testTag("add_parcel_number"),
                )
                if (duplicate) {
                    // The number belongs to another parcel here, not "this parcel".
                    Text(stringResource(R.string.number_already_tracked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else if (tooShort) {
                    val minChars = FingerprintUtil.MIN_NUMBER_LENGTH
                    Text(
                        pluralStringResource(R.plurals.tracking_number_too_short, minChars, minChars),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (needsAusPostKey && !hasAusPostKey) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.Warning, null, modifier = Modifier.size(20.dp))
                            Text(
                                stringResource(R.string.auspost_key_missing_warning),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                CourierPicker(
                    detected = detectedCarriers,
                    selected = chosen,
                    hasInput = number.isNotBlank(),
                    showManual = showManual,
                    onShowManual = { showManual = true },
                    onToggle = { carrier ->
                        override = if (override == carrier) null else carrier
                        if (override != null) showManual = true
                    },
                    idleHint = stringResource(R.string.auto_detect_hint),
                )

                Text(
                    stringResource(R.string.items_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                // One outlined block per item, so an item's name and link stay visibly paired and
                // a second item does not read as more fields of the first. No fill: the dialog's
                // own container shows through, so the block reads as a group rather than a second
                // surface stacked on the dialog. outlineVariant would vanish against that
                // container, so the hairline is outline at low alpha.
                itemDrafts.forEachIndexed { index, draft ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = draft.name,
                                    onValueChange = { value ->
                                        itemDrafts = itemDrafts.toMutableList().also {
                                            it[index] = it[index].copy(name = value)
                                        }
                                    },
                                    label = { Text(stringResource(R.string.item_name_optional)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                if (itemDrafts.size > 1) {
                                    IconButton(
                                        onClick = {
                                            itemDrafts = itemDrafts.filterIndexed { i, _ -> i != index }
                                        },
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.remove_item),
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.outline,
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = draft.link,
                                onValueChange = { value ->
                                    itemDrafts = itemDrafts.toMutableList().also {
                                        it[index] = it[index].copy(link = value)
                                    }
                                },
                                label = { Text(stringResource(R.string.order_link_optional)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                TextButton(onClick = { itemDrafts = itemDrafts + ItemDraft() }) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add_item_title))
                }
            }
        },
    )
}
