@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.packatrack.feature.detail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import kotlinx.coroutines.flow.map
import com.packatrack.core.db.ChangeEntity
import com.packatrack.core.db.OrderItemEntity
import com.packatrack.core.db.ShipmentWithLegs
import com.packatrack.core.db.TrackingLegEntity
import com.packatrack.feature.common.appChangeText
import com.packatrack.feature.common.timelineChangeTypes
import com.packatrack.feature.common.components.CarrierChip
import com.packatrack.feature.common.components.ConfirmDialog
import com.packatrack.feature.common.components.CourierPicker
import com.packatrack.feature.common.components.copyToClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.packatrack.feature.common.components.CarrierJourneyTracker
import com.packatrack.feature.common.components.ShipmentProgressTracker
import com.packatrack.feature.common.components.StatusPill
import com.packatrack.feature.common.daysInTransit
import com.packatrack.feature.common.formatLocalDateTime
import com.packatrack.feature.common.ParcelNamer
import com.packatrack.feature.common.refreshLabel
import com.packatrack.feature.common.rememberParcelNamer
import com.packatrack.data.DisplayPrefs
import com.packatrack.data.HistorySortOrder
import com.packatrack.feature.common.theme.readableOn
import androidx.compose.ui.graphics.compositeOver
import com.packatrack.feature.common.theme.MonoNumber
import com.packatrack.feature.common.theme.daysInTransitColor
import com.packatrack.feature.common.theme.statusColor
import com.packatrack.core.detect.CarrierDetector
import com.packatrack.core.model.Carrier
import com.packatrack.core.model.CarrierProgress
import com.packatrack.core.model.RawResponse
import com.packatrack.core.model.legsToCheck
import com.packatrack.core.model.overallStatusCode
import com.packatrack.core.model.rawResponseFor
import com.packatrack.core.model.refreshSummary
import com.packatrack.core.util.FingerprintUtil
import com.packatrack.core.util.TimeUtil

import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.packatrack.feature.common.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/** What the database holds for the parcel; a separate type so "gone" differs from "not read yet". */
private class LoadedParcel(val entry: ShipmentWithLegs?)

/** One row of the parcel timeline: a carrier scan, or an event the app recorded itself. */
private sealed interface TimelineItem {
    /** Stable list key, unique across both kinds. */
    val key: String
    val timeMs: Long?

    data class Scan(val event: TimelineDisplayEvent) : TimelineItem {
        override val key: String get() = "ev_${event.id}"
        override val timeMs: Long? get() = event.timeMs
    }

    data class AppEvent(val change: ChangeEntity) : TimelineItem {
        override val key: String get() = "chg_${change.id}"
        override val timeMs: Long? get() = change.createdAt
    }
}

@Composable
fun DetailScreen(
    id: Long,
    onBack: () -> Unit,
    onOpenParcel: (id: Long) -> Unit,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    // Remembered per id: a fresh Flow on each recomposition would restart the query.
    val entryFlow = remember(id) { viewModel.observeShipment(id).map(::LoadedParcel) }
    val eventsFlow = remember(id) { viewModel.observeEvents(id) }
    val changesFlow = remember(id) { viewModel.observeChanges(id) }
    val loaded by entryFlow.collectAsStateWithLifecycle(initialValue = null)
    val entry = loaded?.entry
    val timelineRaw by eventsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val changesRaw by changesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeParcels by viewModel.activeShipments.collectAsStateWithLifecycle(initialValue = emptyList())
    val archivedParcels by viewModel.archivedShipments.collectAsStateWithLifecycle(initialValue = emptyList())
    val displayPrefs by viewModel.displayPrefs.collectAsStateWithLifecycle(initialValue = viewModel.prefs.displayPrefs)
    val namer = rememberParcelNamer()
    val newestEventMsByLeg by viewModel.newestEventMsByLeg.collectAsStateWithLifecycle(initialValue = emptyMap())
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val prefs = viewModel.prefs
    val shipment = entry?.shipment
    val legs = entry?.legs.orEmpty()
    val orders = entry?.orders.orEmpty()
    val legById = remember(legs) { legs.associateBy { it.id } }

    var historySort by rememberSaveable { mutableStateOf(prefs.historySortOrder) }
    var selectedTab by rememberSaveable { mutableIntStateOf(DetailTab.Tracking.ordinal) }
    // One scroll position per tab, so coming back to a tab returns to where you were reading.
    val trackingListState = rememberLazyListState()
    val numbersListState = rememberLazyListState()
    val itemsListState = rememberLazyListState()
    val timeline = remember(timelineRaw, historySort, legById) {
        val sorted = if (historySort == HistorySortOrder.OLDEST_FIRST) timelineRaw.sortedBy { it.timeMs ?: 0L }
        else timelineRaw.sortedByDescending { it.timeMs ?: 0L }
        // Deduplicate scans from multiple carriers reporting the same event
        // (e.g. Cainiao + UBI Smart Parcel share the same API response).
        deduplicateTimeline(sorted, legById)
    }
    // The timeline also shows what the app itself did (a duplicate leg merged away), so the
    // history explains why a tracking number is no longer listed.
    val timelineRows = remember(timeline, changesRaw, historySort) {
        val rows = buildList<TimelineItem> {
            timeline.forEach { add(TimelineItem.Scan(it)) }
            changesRaw.filter { it.type in timelineChangeTypes }
                .forEach { add(TimelineItem.AppEvent(it)) }
        }
        if (historySort == HistorySortOrder.OLDEST_FIRST) {
            rows.sortedBy { it.timeMs ?: Long.MAX_VALUE }
        } else {
            rows.sortedByDescending { it.timeMs ?: Long.MIN_VALUE }
        }
    }
    val firstEventMs = remember(timelineRaw) { timelineRaw.mapNotNull { it.timeMs }.minOrNull() }

    var menuOpen by remember { mutableStateOf(value = false) }
    // Saveable, so an open dialog survives rotation instead of silently closing.
    var showAddCourier by rememberSaveable { mutableStateOf(value = false) }
    var showAddOrder by rememberSaveable { mutableStateOf(value = false) }
    var editingOrder by remember { mutableStateOf<OrderItemEntity?>(null) }
    var showCombine by rememberSaveable { mutableStateOf(value = false) }
    var showEdit by rememberSaveable { mutableStateOf(value = false) }
    var responseLegId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(value = false) }
    var pendingCombineId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingRemoveLegId by rememberSaveable { mutableStateOf<Long?>(null) }

    // A leg that only repeats another courier's scans is left over from the old related-number
    // handling; opening the parcel clears it (see TrackingRepository.removeDuplicateLegs).
    LaunchedEffect(id) { viewModel.removeDuplicateLegs(id) }

    // The parcel can disappear while it is open: a refresh finds it is the same physical parcel as
    // another one, or a restore replaces it. Follow it, or leave, instead of showing an empty page.
    val gone = loaded != null && entry == null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(id, gone) {
        // Resumed means still the current screen: after deleting from here it is already closing,
        // and leaving a second time would close the screen behind it.
        if (gone) lifecycle.withResumed { viewModel.mergedInto(id)?.let(onOpenParcel) ?: onBack() }
    }

    // Everything recorded for this parcel is on screen, however it was opened (the list or a
    // notification) - including what a refresh adds while it is open.
    LaunchedEffect(id, changesRaw) {
        changesRaw.maxOfOrNull { it.createdAt }?.let { prefs.markActivitySeen(id, it) }
    }

    // Troubleshooting: what each courier last returned for this parcel's numbers.
    val rawResponses by viewModel.rawResponses.collectAsStateWithLifecycle(initialValue = emptyMap())
    responseLegId?.let { legId ->
        legById[legId]?.let { leg ->
            RawResponseDialog(
                title = stringResource(
                    R.string.raw_response_title,
                    Carrier.fromId(leg.carrierId)?.displayName ?: stringResource(R.string.courier),
                ),
                trackingNumber = leg.trackingNumber,
                response = rawResponses.rawResponseFor(leg.carrierId, leg.trackingNumber, leg.aliasNumbers),
                datePattern = displayPrefs.dateTimeFormat,
                onDismiss = { responseLegId = null },
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        entry?.let { namer.name(it) } ?: stringResource(R.string.parcel),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { showEdit = true }) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit_parcel))
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallMerge, null) },
                                text = { Text(stringResource(R.string.combine_with_another)) },
                                onClick = { menuOpen = false; showCombine = true },
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                text = { Text(stringResource(R.string.delete_parcel), color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    confirmDelete = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Status and progress describe the whole parcel, not one tab, so they stay put while
            // the tab below changes. Keeping them out of the scrolling list is what puts scans in
            // view without scrolling past the couriers and items first.
            HeroSection(
                entry = entry,
                firstEventMs = firstEventMs,
                newestEventMsByLeg = newestEventMsByLeg,
                displayPrefs = displayPrefs,
                namer = namer,
            )

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                DetailTab.entries.forEachIndexed { index, tab ->
                    val count = when (tab) {
                        DetailTab.Tracking -> timelineRows.size
                        DetailTab.Numbers -> legs.size
                        DetailTab.Items -> orders.size
                    }
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            // The label carries the count, so it is visible whichever tab is open.
                            // It shrinks to the tab's width before it ellipsizes, so a long word or a
                            // four-digit count still shows in every locale.
                            BasicText(
                                text = stringResource(
                                    R.string.tab_label_with_count,
                                    stringResource(tab.labelRes),
                                    count,
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = LocalContentColor.current,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 11.sp,
                                    maxFontSize = 14.sp,
                                ),
                            )
                        },
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = syncing,
                onRefresh = { viewModel.refresh(id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when (DetailTab.entries[selectedTab]) {
                    DetailTab.Tracking -> TrackingTab(
                        rows = timelineRows,
                        sort = historySort,
                        onSortChange = { order ->
                            historySort = order
                            prefs.historySortOrder = order
                        },
                        datePattern = displayPrefs.dateTimeFormat,
                        listState = trackingListState,
                    )

                    DetailTab.Numbers -> NumbersTab(
                        legs = legs,
                        onAdd = { showAddCourier = true },
                        onOpenSite = { leg ->
                            Carrier.fromId(leg.carrierId)?.let { carrier ->
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, carrier.publicUrl(leg.trackingNumber).toUri()),
                                    )
                                }
                            }
                        },
                        onRemove = { leg -> pendingRemoveLegId = leg.id },
                        onShowResponse = { leg -> responseLegId = leg.id },
                        listState = numbersListState,
                    )

                    DetailTab.Items -> ItemsTab(
                        orders = orders,
                        onAdd = { showAddOrder = true },
                        onOpenLink = { order ->
                            order.orderUrl?.let(::webUriOrNull)?.let { uri ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            }
                        },
                        onEdit = { order -> editingOrder = order },
                        onRemove = { order -> viewModel.removeOrder(order.id) },
                        listState = itemsListState,
                    )
                }
            }
        }
    }

    // Both remove history that cannot be brought back, so each is confirmed first.
    val deleteTarget = entry
    if (confirmDelete && deleteTarget != null) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_delete_parcel_title),
            message = stringResource(
                R.string.confirm_delete_parcel_message,
                namer.name(deleteTarget),
            ),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                confirmDelete = false
                viewModel.delete(id)
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    pendingRemoveLegId?.let { legId ->
        val leg = legById[legId]
        if (leg == null) {
            pendingRemoveLegId = null
        } else {
            ConfirmDialog(
                title = stringResource(R.string.confirm_remove_courier_title),
                message = stringResource(R.string.confirm_remove_courier_message, leg.trackingNumber),
                confirmLabel = stringResource(R.string.remove),
                onConfirm = {
                    pendingRemoveLegId = null
                    viewModel.removeCourier(legId)
                },
                onDismiss = { pendingRemoveLegId = null },
            )
        }
    }

    // Archived parcels can be combined too (a parcel archived early often turns out to be the
    // other half of this one); they are listed after the active ones and labelled.
    val combineCandidates = remember(activeParcels, archivedParcels, id) {
        (activeParcels + archivedParcels).filter { it.shipment.id != id }
    }
    if ((showAddCourier) && (shipment != null)) {
        AddCourierDialog(
            existing = legs,
            otherParcels = combineCandidates,
            namer = namer,
            onDismiss = { showAddCourier = false },
            onCombine = { sourceId ->
                showAddCourier = false
                pendingCombineId = sourceId
            },
            onAdd = { number, carrier ->
                showAddCourier = false
                viewModel.addCourier(id, number, carrier)
            },
        )
    }

    if (showCombine) {
        CombineDialog(
            candidates = combineCandidates,
            namer = namer,
            onDismiss = { showCombine = false },
            onCombine = { sourceId ->
                showCombine = false
                pendingCombineId = sourceId
            },
        )
    }
    // Combining moves the other parcel's couriers, scans and items here and deletes it, with no
    // undo, so a tap in the list asks once before doing it.
    pendingCombineId?.let { sourceId ->
        val source = combineCandidates.firstOrNull { it.shipment.id == sourceId }
        if (source == null) {
            pendingCombineId = null
        } else {
            ConfirmDialog(
                title = stringResource(R.string.confirm_combine_title),
                message = stringResource(R.string.confirm_combine_message, namer.name(source)),
                confirmLabel = stringResource(R.string.combine),
                destructive = false,
                onConfirm = {
                    pendingCombineId = null
                    viewModel.combineInto(targetId = id, sourceId = sourceId)
                },
                onDismiss = { pendingCombineId = null },
            )
        }
    }

    if ((showAddOrder) && (shipment != null)) {
        AddOrderDialog(
            onDismiss = { showAddOrder = false },
            onSave = { name, link ->
                showAddOrder = false
                viewModel.addOrder(id, name, link)
            },
        )
    }

    // Editing reuses the add dialog: same two fields, prefilled, saved over the same row.
    editingOrder?.let { order ->
        AddOrderDialog(
            existing = order,
            onDismiss = { editingOrder = null },
            onSave = { name, link ->
                editingOrder = null
                viewModel.updateOrder(order.id, name, link)
            },
        )
    }

    if (showEdit && shipment != null) {
        EditParcelDialog(
            initialTitle = shipment.title.orEmpty(),
            onDismiss = { showEdit = false },
            onSave = { title ->
                showEdit = false
                viewModel.rename(id, title)
            },
        )
    }
}

@Composable
private fun HeroSection(
    entry: ShipmentWithLegs?,
    firstEventMs: Long?,
    newestEventMsByLeg: Map<Long, Long>,
    displayPrefs: DisplayPrefs,
    namer: ParcelNamer,
) {
    val shipment = entry?.shipment
    val legs = entry?.legs.orEmpty()
    val status = overallStatusCode(legs, newestEventMsByLeg)
    val checkedLegs = remember(legs, newestEventMsByLeg) { legsToCheck(legs, newestEventMsByLeg) }
    // The hero stays pinned above the tabs, so on a short window (a phone in landscape, split
    // screen) its full padding left almost no room for the scans. Tighten it there.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val compact = windowHeight < 480.dp
    val outerPadding = if (compact) 8.dp else 16.dp
    val innerPadding = if (compact) 12.dp else 24.dp
    val gap = if (compact) 8.dp else 16.dp
    val heroContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
    val heroBackground = heroContainer.compositeOver(MaterialTheme.colorScheme.background)

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = outerPadding),
        colors = CardDefaults.cardColors(containerColor = heroContainer),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(Modifier.padding(innerPadding), horizontalAlignment = Alignment.CenterHorizontally) {
            StatusPill(status)
            Spacer(Modifier.height(gap))
            Text(
                entry?.let { namer.name(it) } ?: stringResource(R.string.parcel),
                style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            // Wraps onto two lines when "N days in transit" and "Last updated: <date>" do not fit
            // side by side (narrow phones, long dates, larger font sizes); a Row clipped the date.
            FlowRow(
                horizontalArrangement = Arrangement.Center,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                val days = daysInTransit(firstEventMs ?: shipment?.createdAt)
                val transitColor = daysInTransitColor(
                    days,
                    greenThreshold = displayPrefs.transitGreenDays,
                    yellowThreshold = displayPrefs.transitYellowDays,
                    orangeThreshold = displayPrefs.transitOrangeDays,
                )
                // Each icon+label pair is one unit so a wrap never strands an icon on its own.
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                    Icon(Icons.Default.History, null, modifier = Modifier.size(14.dp), tint = transitColor)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.days_in_transit_label, pluralStringResource(R.plurals.day_count, days, days)),
                        style = MaterialTheme.typography.labelMedium,
                        // Measured against the hero's tinted background, not plain white.
                        color = transitColor.readableOn(heroBackground)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                    Icon(Icons.Default.CloudSync, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.last_updated_label, legs.mapNotNull { it.lastSyncAt }.maxOrNull()?.let { formatLocalDateTime(it, displayPrefs.dateTimeFormat) } ?: stringResource(R.string.never)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            // "Last updated" above only moves when a poll returned data, so a failing carrier would
            // otherwise leave the parcel looking merely quiet. A plain note rather than an error:
            // carriers limit how often they answer, the saved scans are still good, and the next
            // refresh asks again without the user having to do anything.
            val refresh = refreshSummary(checkedLegs)
            if (refresh != null && refresh.failed > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    refreshLabel(refresh, displayPrefs.dateTimeFormat),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }

            // The carrier's own route when it reports one (Cainiao/UBI send China -> Australia ->
            // Delivered); the generic four-step bar otherwise.
            val carrierProgress = remember(legs, checkedLegs) {
                // The legs still being checked first: another one's route stopped moving with it.
                (checkedLegs + legs).firstNotNullOfOrNull { leg ->
                    CarrierProgress.fromStored(leg.progressStages, leg.progressRate, leg.progressStageIndex)
                        ?.takeIf { it.stages.isNotEmpty() }
                }
            }
            Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
            if (carrierProgress != null) {
                CarrierJourneyTracker(
                    stages = carrierProgress.stages,
                    rate = carrierProgress.rate,
                    status = status,
                )
            } else {
                ShipmentProgressTracker(status)
            }
        }
    }
}

/** The parcel's tabs: scans first, because that is what a parcel is opened to read. */
private enum class DetailTab(val labelRes: Int) {
    Tracking(R.string.tab_tracking),
    Numbers(R.string.tab_numbers),
    Items(R.string.tab_items),
}

/** The scan history, with the order the app itself recorded mixed in. */
@Composable
private fun TrackingTab(
    rows: List<TimelineItem>,
    sort: HistorySortOrder,
    onSortChange: (HistorySortOrder) -> Unit,
    datePattern: String,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize(), state = listState) {
        item(key = "tracking_toolbar") {
            TabActions {
                HistorySortMenu(sort, onSortChange)
            }
        }
        if (rows.isEmpty()) {
            item(key = "tracking_empty") {
                EmptySectionText(stringResource(R.string.scanning_updates))
            }
        }
        itemsIndexed(rows, key = { _, item -> item.key }) { index, item ->
            val isLast = index == rows.lastIndex
            when (item) {
                is TimelineItem.Scan -> TimelineRow(
                    time = TimeUtil.format(item.timeMs, datePattern)
                        ?: stringResource(R.string.time_unknown),
                    description = item.event.description,
                    location = item.event.location,
                    statusCode = item.event.statusCode,
                    carriers = item.event.carriers,
                    isLast = isLast,
                )
                // The app's own action, labelled as such so it is not mistaken for a scan.
                is TimelineItem.AppEvent -> TimelineRow(
                    time = formatLocalDateTime(item.change.createdAt, datePattern),
                    description = appChangeText(item.change),
                    location = stringResource(R.string.app_name),
                    statusCode = null,
                    carriers = emptyList(),
                    isLast = isLast,
                )
            }
        }
        item(key = "tracking_footer") { Spacer(Modifier.height(40.dp)) }
    }
}

/** This parcel's courier numbers, one card each. */
@Composable
private fun NumbersTab(
    legs: List<TrackingLegEntity>,
    onAdd: () -> Unit,
    onOpenSite: (TrackingLegEntity) -> Unit,
    onRemove: (TrackingLegEntity) -> Unit,
    onShowResponse: (TrackingLegEntity) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize(), state = listState) {
        item(key = "numbers_toolbar") {
            TabActions {
                AddButton(stringResource(R.string.add_courier_title), onAdd)
            }
        }
        items(legs, key = { "leg_${it.id}" }) { leg ->
            CourierRow(
                leg = leg,
                canRemove = legs.size > 1,
                onOpenSite = { onOpenSite(leg) },
                onRemove = { onRemove(leg) },
                onShowResponse = { onShowResponse(leg) },
            )
        }
        item(key = "numbers_footer") { Spacer(Modifier.height(24.dp)) }
    }
}

/** The items carried in this parcel, all in one card. */
@Composable
private fun ItemsTab(
    orders: List<OrderItemEntity>,
    onAdd: () -> Unit,
    onOpenLink: (OrderItemEntity) -> Unit,
    onEdit: (OrderItemEntity) -> Unit,
    onRemove: (OrderItemEntity) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize(), state = listState) {
        item(key = "items_toolbar") {
            TabActions {
                AddButton(stringResource(R.string.add_item_title), onAdd)
            }
        }
        if (orders.isEmpty()) {
            item(key = "items_empty") {
                EmptySectionText(stringResource(R.string.no_items_hint))
            }
        } else {
            item(key = "orders_card") {
                OrderCard(
                    orders = orders,
                    onOpenLink = onOpenLink,
                    onEdit = onEdit,
                    onRemove = onRemove,
                )
            }
        }
        item(key = "items_footer") { Spacer(Modifier.height(24.dp)) }
    }
}

/**
 * The one action a tab's list offers (sort, or add). The tab label above already carries the
 * count, so this row holds nothing else.
 */
@Composable
private fun TabActions(action: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = 2.dp, end = 12.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        action()
    }
}

@Composable
private fun AddButton(label: String, onClick: () -> Unit) {
    // The button keeps its 48dp touch target; only the circle drawn inside it is 32dp.
    IconButton(onClick = onClick) {
        Box(
            Modifier
                .size(32.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Add, contentDescription = label, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun HistorySortMenu(sort: HistorySortOrder, onSortChange: (HistorySortOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort_history), modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.newest_first)) },
                onClick = { onSortChange(HistorySortOrder.NEWEST_FIRST); open = false },
                trailingIcon = { if (sort == HistorySortOrder.NEWEST_FIRST) Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.oldest_first)) },
                onClick = { onSortChange(HistorySortOrder.OLDEST_FIRST); open = false },
                trailingIcon = { if (sort == HistorySortOrder.OLDEST_FIRST) Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp)) }
            )
        }
    }
}

@Composable
private fun EmptySectionText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
    )
}

/**
 * Every item in one card, separated by dividers. A card per item spent ~90dp on a single word and
 * grew by a whole card for each extra item; now the list grows one 48dp row at a time.
 */
@Composable
private fun OrderCard(
    orders: List<OrderItemEntity>,
    onOpenLink: (OrderItemEntity) -> Unit,
    onEdit: (OrderItemEntity) -> Unit,
    onRemove: (OrderItemEntity) -> Unit,
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        orders.forEachIndexed { index, order ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            OrderRow(
                order = order,
                onOpenLink = { onOpenLink(order) },
                onEdit = { onEdit(order) },
                onRemove = { onRemove(order) },
            )
        }
    }
}

@Composable
private fun OrderRow(
    order: OrderItemEntity,
    onOpenLink: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    // No vertical padding of its own: the 48dp icon buttons already set the row height, and inside
    // a shared card a divider is enough separation for a one-line item.
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            order.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!order.orderUrl.isNullOrBlank()) {
            IconButton(onClick = onOpenLink) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = stringResource(R.string.open_order_link),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // Unlabelled icon buttons were read by TalkBack as just "Button", three times per item.
        IconButton(onClick = onEdit) {
            Icon(
                Icons.Default.Edit,
                contentDescription = stringResource(R.string.edit_item_title),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.remove_item),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun CourierRow(
    leg: TrackingLegEntity,
    canRemove: Boolean,
    onOpenSite: () -> Unit,
    onRemove: () -> Unit,
    onShowResponse: () -> Unit,
) {
    val carrier = Carrier.fromId(leg.carrierId)
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CarrierChip(leg.carrierId, carrier?.displayName ?: stringResource(R.string.courier))
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenSite) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.view_on_web),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                if (canRemove) {
                    IconButton(onClick = onRemove) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.remove_courier),
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            val context = LocalContext.current
            val copiedLabel = stringResource(R.string.tracking_number_copied)
            val copyLabel = stringResource(R.string.copy_tracking_number)
            fun copyTrackingNumber() {
                copyToClipboard(context, "tracking number", leg.trackingNumber, copiedLabel)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    leg.trackingNumber,
                    style = MonoNumber,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClickLabel = copyLabel) { copyTrackingNumber() },
                )
                // A real icon button: the bare 18dp icon was far below the 48dp touch target.
                IconButton(onClick = { copyTrackingNumber() }) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = copyLabel,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            if (leg.aliasNumbers.isNotBlank()) {
                Text(
                    stringResource(R.string.aliases_label, leg.aliasNumbers),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // A button rather than clickable text, so it has a usable touch target and is announced
            // as a button.
            TextButton(
                onClick = onShowResponse,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp),
            ) {
                Text(stringResource(R.string.raw_response_action), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/**
 * What this courier actually returned for one number: the payload as received, or why the last
 * request produced nothing, and when it was captured. Monospace and scrollable because these
 * bodies are raw JSON/XML.
 */
@Composable
private fun RawResponseDialog(
    title: String,
    trackingNumber: String,
    response: RawResponse?,
    datePattern: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // Resolved here, not in the click handler: LocalContext.current is not configuration-aware,
    // so reading the resource inside the lambda could show a stale locale.
    val copiedLabel = stringResource(R.string.raw_response_copied)
    val body = response?.body
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(trackingNumber, style = MonoNumber, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (response == null) {
                    Text(
                        stringResource(R.string.raw_response_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        stringResource(
                            R.string.raw_response_captured,
                            formatLocalDateTime(response.capturedAt, datePattern),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    response.error?.let { error ->
                        Text(
                            stringResource(R.string.raw_response_failed, error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    body?.let { payload ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            SelectionContainer {
                                Text(
                                    payload,
                                    style = MaterialTheme.typography.bodySmall
                                        .copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = body != null,
                onClick = {
                    body?.let { copyToClipboard(context, "carrier response", it, copiedLabel) }
                },
            ) { Text(stringResource(R.string.copy_raw_response)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun TimelineRow(
    time: String,
    description: String,
    location: String?,
    statusCode: String?,
    carriers: List<Pair<String?, String?>>,
    isLast: Boolean
) {
    val dotColor = statusColor(statusCode)
    val railColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            // Drawn from under the dot to the row's real bottom edge. A fixed-height rail left a
            // gap under short rows and stopped short on rows whose description wrapped.
            .drawBehind {
                if (!isLast) {
                    val railTop = 12.dp.toPx()
                    drawRect(
                        color = railColor,
                        topLeft = Offset(5.dp.toPx(), railTop),
                        size = Size(2.dp.toPx(), size.height - railTop),
                    )
                }
            },
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(16.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(bottom = 16.dp)
        ) {
            Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(2.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            if (!location.isNullOrBlank() || carriers.isNotEmpty()) {
                // Wraps: a long location beside one or two courier chips pushed the chips off the
                // edge of the screen.
                FlowRow(
                    modifier = Modifier.padding(top = 4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    location?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                    carriers.forEach { (carrierId, carrierName) ->
                        carrierName?.let {
                            CarrierChip(carrierId, it)
                        }
                    }
                }
            }
        }
    }
}

/* ---------------- dialogs ---------------- */

@Composable
private fun AddCourierDialog(
    existing: List<TrackingLegEntity>,
    otherParcels: List<ShipmentWithLegs>,
    namer: ParcelNamer,
    onDismiss: () -> Unit,
    onCombine: (sourceId: Long) -> Unit,
    onAdd: (number: String, carrier: Carrier?) -> Unit,
) {
    var number by rememberSaveable { mutableStateOf(value = "") }
    var override by rememberSaveable { mutableStateOf<Carrier?>(value = null) }
    var showManual by rememberSaveable { mutableStateOf(value = false) }

    val trimmed = number.trim()
    val normalized = FingerprintUtil.normalize(trimmed)
    val detected = remember(trimmed) { CarrierDetector.detect(trimmed) }
    val chosen = override ?: detected
    // Stored numbers are normalized, so compare like with like.
    val duplicate = existing.any { it.trackingNumber == normalized }
    // A number is tracked on one parcel only, so adding it here would do nothing. Two parcels with
    // the same number are one parcel: offer to combine them instead.
    val owner = if (duplicate) null else {
        otherParcels.firstOrNull { parcel -> parcel.legs.any { it.trackingNumber == normalized } }
    }
    // Same feedback as the add-parcel dialog; the button used to just stay disabled with no reason.
    val tooShort = normalized.isNotEmpty() && normalized.length < FingerprintUtil.MIN_NUMBER_LENGTH

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            if (owner != null) {
                Button(onClick = { onCombine(owner.shipment.id) }) { Text(stringResource(R.string.combine)) }
            } else {
                Button(
                    enabled = normalized.length >= FingerprintUtil.MIN_NUMBER_LENGTH && !duplicate,
                    onClick = { onAdd(trimmed, chosen) },
                ) { Text(stringResource(R.string.add_courier_title)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.add_courier_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.add_courier_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = number, onValueChange = { number = it },
                    label = { Text(stringResource(R.string.tracking_number_label)) }, singleLine = true,
                    isError = duplicate || owner != null || tooShort,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (duplicate) {
                    Text(stringResource(R.string.duplicate_number_error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else if (owner != null) {
                    Text(
                        stringResource(R.string.number_on_other_parcel, namer.name(owner)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (tooShort) {
                    val minChars = FingerprintUtil.MIN_NUMBER_LENGTH
                    Text(
                        pluralStringResource(R.plurals.tracking_number_too_short, minChars, minChars),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                CourierPicker(
                    detected = listOfNotNull(detected),
                    selected = chosen,
                    hasInput = trimmed.isNotBlank(),
                    showManual = showManual,
                    onShowManual = { showManual = true },
                    onToggle = { carrier ->
                        override = if (override == carrier) null else carrier
                        if (override != null) showManual = true
                    },
                )
            }
        },
    )
}

@Composable
private fun CombineDialog(
    candidates: List<ShipmentWithLegs>,
    namer: ParcelNamer,
    onDismiss: () -> Unit,
    onCombine: (sourceId: Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.combine_parcels_title)) },
        text = {
            if (candidates.isEmpty()) {
                Text(stringResource(R.string.no_candidates_hint))
            } else {
                // Scrolls: with many parcels the list ran past the bottom of the dialog.
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.combine_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    candidates.forEach { cand ->
                        val label = namer.name(cand)
                        OutlinedButton(
                            onClick = { onCombine(cand.shipment.id) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.CallMerge, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (cand.shipment.archived) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.archived_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun EditParcelDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onSave: (title: String?) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(value = initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    onSave(title.trim().ifBlank { null })
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.edit_parcel)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text(stringResource(R.string.parcel_name_label)) },
                    supportingText = { Text(stringResource(R.string.parcel_name_hint)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

/**
 * Adds an item, or edits one when [existing] is given: the same two fields, prefilled, saved back
 * over the same row so the item keeps its place and its history.
 */
@Composable
private fun AddOrderDialog(
    onDismiss: () -> Unit,
    existing: OrderItemEntity? = null,
    onSave: (name: String, orderUrl: String?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(value = existing?.name.orEmpty()) }
    var link by rememberSaveable { mutableStateOf(value = existing?.orderUrl.orEmpty()) }
    val editing = existing != null

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                enabled = name.isNotBlank() || link.isNotBlank(),
                onClick = { onSave(name.trim(), link.trim().ifBlank { null }) },
            ) { Text(stringResource(if (editing) R.string.save else R.string.add_item_title)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(if (editing) R.string.edit_item_title else R.string.add_item_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!editing) {
                    Text(
                        stringResource(R.string.add_item_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.item_name_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = link, onValueChange = { link = it }, label = { Text(stringResource(R.string.order_link_optional)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
    )
}

/**
 * Order links are free text (typed in, or restored from a backup file), so only ever open them
 * as web links. A link typed without a scheme ("aliexpress.com/item/…") is treated as https.
 */
private fun webUriOrNull(raw: String): Uri? {
    val text = raw.trim().takeIf { it.isNotEmpty() } ?: return null
    val uri = (if ("://" in text) text else "https://$text").toUri()
    return uri.takeIf { it.scheme.equals("https", ignoreCase = true) || it.scheme.equals("http", ignoreCase = true) }
}
