package com.packatrack.app.data

import android.content.Context
import androidx.room.withTransaction
import com.packatrack.data.PrefsStore
import com.packatrack.data.TrackingRepository
import com.packatrack.data.db.AppDatabase
import com.packatrack.data.db.ChangeDao
import com.packatrack.data.db.EventDao
import com.packatrack.data.db.LegDao
import com.packatrack.data.db.OrderDao
import com.packatrack.data.db.ShipmentDao
import com.packatrack.data.fetch.HttpTrackingFetcher
import com.packatrack.core.db.EventEntity
import com.packatrack.core.db.LegLatestEvent
import com.packatrack.core.db.ShipmentEntity
import com.packatrack.core.db.TrackingLegEntity
import com.packatrack.core.model.Snapshot
import com.packatrack.core.model.TrackingEvent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class TrackingRepositoryTest {

    private val context = mockk<Context>(relaxed = true)
    private val prefs = mockk<PrefsStore>(relaxed = true)
    private val db = mockk<AppDatabase>(relaxed = true)
    private val shipments = mockk<ShipmentDao>(relaxed = true)
    private val legs = mockk<LegDao>(relaxed = true)
    private val orders = mockk<OrderDao>(relaxed = true)
    private val events = mockk<EventDao>(relaxed = true)
    private val changes = mockk<ChangeDao>(relaxed = true)

    private lateinit var repository: TrackingRepository

    @Before
    fun setup() {
        mockkObject(AppDatabase)
        every { AppDatabase.get(any()) } returns db
        every { db.shipmentDao() } returns shipments
        every { db.legDao() } returns legs
        every { db.orderDao() } returns orders
        every { db.eventDao() } returns events
        every { db.changeDao() } returns changes

        // Runs the block directly: the mocked database has no executors for a real transaction.
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { db.withTransaction(any<suspend () -> Any?>()) } coAnswers {
            secondArg<suspend () -> Any?>().invoke()
        }

        repository = TrackingRepository(context, prefs)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `addShipment inserts shipment and leg`() = runTest {
        val number = "7123456789012" // Valid AusPost Consignment
        coEvery { shipments.insert(any()) } returns 1L
        coEvery { legs.findByTrackingNumber(any()) } returns null

        repository.addShipment(number, "My Parcel", null, null)

        coVerify { shipments.insert(match { it.createdAt > 0 }) }
        coVerify { legs.insert(match { it.trackingNumber == number && it.shipmentId == 1L }) }
    }

    @Test
    fun `addShipment returns existing shipment when number matches an alias`() = runTest {
        val number = "33XYZ9876543"
        val existingLeg = TrackingLegEntity(
            id = 10L,
            shipmentId = 42L,
            trackingNumber = "LP0012345678",
            carrierId = "cainiao",
            aliasNumbers = "33XYZ9876543,OLD123",
        )
        coEvery { legs.findByTrackingNumber(number) } returns null
        coEvery { legs.allActiveLegs() } returns listOf(existingLeg)

        val resultId = repository.addShipment(number, null, null, null)

        assertEquals(42L, resultId)
        coVerify(exactly = 0) { shipments.insert(any()) }
    }

    @Test
    fun `archive writes only the archived flag`() = runTest {
        val shipmentId = 123L

        repository.archive(shipmentId)

        coVerify { shipments.setArchived(shipmentId, true) }
    }

    @Test
    fun `rename writes only the title and blanks clear it`() = runTest {
        repository.updateShipment(7L, "  ")

        coVerify { shipments.setTitle(7L, null) }
    }

    /** Leg whose lastSyncAt is "now" so the poll cooldown skips it - no network in tests. */
    private fun skippedLeg(id: Long, shipmentId: Long, statusCode: String?, syncedAt: Long = System.currentTimeMillis()) =
        TrackingLegEntity(
            id = id,
            shipmentId = shipmentId,
            trackingNumber = "NUM$id",
            carrierId = "cainiao",
            lastStatusCode = statusCode,
            lastSyncAt = syncedAt,
        )

    @Test
    fun `auto-archive fires when overall status is delivered`() = runTest {
        every { prefs.autoArchiveDelivered } returns true
        val leg = skippedLeg(10L, shipmentId = 1L, statusCode = "DELIVERED", syncedAt = System.currentTimeMillis())
        coEvery { legs.allActiveLegs() } returns listOf(leg)
        coEvery { legs.legsForShipment(1L) } returns listOf(leg)
        coEvery { events.latestEventMsByLeg() } returns listOf(LegLatestEvent(legId = 10L, latestMs = System.currentTimeMillis()))
        coEvery { shipments.byId(1L) } returns ShipmentEntity(id = 1L, createdAt = 1L, archived = false)

        repository.refreshAll()

        coVerify { shipments.setArchived(1L, true) }
    }

    @Test
    fun `auto-archive does not fire while a fresher leg is still in transit`() = runTest {
        // Regression: the origin carrier's stale DELIVERED beat (3 days old) must not archive
        // a parcel whose destination leg scanned IN_TRANSIT just now - the overall status,
        // not any single leg, decides.
        every { prefs.autoArchiveDelivered } returns true
        val now = System.currentTimeMillis()
        val deliveredLeg = skippedLeg(10L, shipmentId = 1L, statusCode = "DELIVERED", syncedAt = now)
        val transitLeg = skippedLeg(11L, shipmentId = 1L, statusCode = "IN_TRANSIT", syncedAt = now)
        coEvery { legs.allActiveLegs() } returns listOf(deliveredLeg)
        coEvery { legs.legsForShipment(1L) } returns listOf(deliveredLeg, transitLeg)
        coEvery { events.latestEventMsByLeg() } returns listOf(
            LegLatestEvent(legId = 10L, latestMs = now - 3L * 24 * 60 * 60 * 1000),
            LegLatestEvent(legId = 11L, latestMs = now),
        )
        coEvery { shipments.byId(1L) } returns ShipmentEntity(id = 1L, createdAt = 1L, archived = false)

        repository.refreshAll()

        coVerify(exactly = 0) { shipments.setArchived(any(), any()) }
    }

    @Test
    fun `auto-archive leaves a delivered parcel the user unarchived`() = runTest {
        every { prefs.autoArchiveDelivered } returns true
        every { prefs.isKeptActive(1L) } returns true
        val leg = skippedLeg(10L, shipmentId = 1L, statusCode = "DELIVERED")
        coEvery { legs.allActiveLegs() } returns listOf(leg)
        coEvery { legs.legsForShipment(1L) } returns listOf(leg)
        coEvery { shipments.byId(1L) } returns ShipmentEntity(id = 1L)

        repository.unarchive(1L)
        repository.refreshAll()

        coVerify { prefs.setKeptActive(1L, true) }
        coVerify(exactly = 0) { shipments.setArchived(1L, true) }
    }

    @Test
    fun `a parcel unarchived in transit is archived again once delivered`() = runTest {
        every { prefs.autoArchiveDelivered } returns true
        every { prefs.isKeptActive(1L) } returns true
        val leg = skippedLeg(10L, shipmentId = 1L, statusCode = "IN_TRANSIT")
        coEvery { legs.allActiveLegs() } returns listOf(leg)
        coEvery { legs.legsForShipment(1L) } returns listOf(leg)

        repository.refreshAll()

        coVerify { prefs.setKeptActive(1L, false) }
    }

    @Test
    fun `a merged parcel leads to the one it ended up in`() = runTest {
        coEvery { shipments.byId(any()) } answers { ShipmentEntity(id = firstArg(), title = "Parcel") }

        repository.combineInto(targetId = 2L, sourceId = 1L)
        repository.combineInto(targetId = 3L, sourceId = 2L)

        assertEquals(3L, repository.mergedInto(1L))
        assertEquals(3L, repository.mergedInto(2L))
        assertEquals(null, repository.mergedInto(3L))

        // A restored backup can bring a merged parcel back, to be merged the other way round.
        repository.combineInto(targetId = 1L, sourceId = 3L)
        assertEquals(1L, repository.mergedInto(3L))
        assertEquals(1L, repository.mergedInto(2L))
        assertEquals(null, repository.mergedInto(1L))
    }

    @Test
    fun `removing several duplicates of one leg keeps every number as an alias`() = runTest {
        val survivor = TrackingLegEntity(id = 1L, shipmentId = 5L, trackingNumber = "LP0000001", carrierId = "cainiao")
        val parcelLegs = listOf(
            survivor,
            survivor.copy(id = 2L, trackingNumber = "LP0000002"),
            survivor.copy(id = 3L, trackingNumber = "LP0000003"),
        )
        coEvery { legs.legsForShipment(5L) } returns parcelLegs
        coEvery { events.eventsForLegs(any()) } returns parcelLegs.map { leg ->
            EventEntity(shipmentId = 5L, legId = leg.id, trackingNumber = leg.trackingNumber, timeMs = 1L, description = "Accepted")
        }
        val updates = mutableListOf<TrackingLegEntity>()
        coEvery { legs.update(capture(updates)) } returns Unit

        repository.removeDuplicateLegs(5L)

        assertEquals("LP0000002,LP0000003", updates.last().aliasNumbers)
        coVerify { legs.deleteById(2L) }
        coVerify { legs.deleteById(3L) }
    }

    /** A leg that is due for a poll whose carrier answers with [snapshot]. */
    private fun answerPollWith(leg: TrackingLegEntity, snapshot: Snapshot) {
        mockkConstructor(HttpTrackingFetcher::class)
        coEvery { anyConstructed<HttpTrackingFetcher>().prepareCainiao(any()) } returns Unit
        coEvery { anyConstructed<HttpTrackingFetcher>().fetch(any(), any()) } returns snapshot
        repository = TrackingRepository(context, prefs)
        // Active while polling; the shared-number pass after the poll is not under test.
        coEvery { legs.allActiveLegs() } returnsMany listOf(listOf(leg), emptyList())
        coEvery { legs.legsForShipment(leg.shipmentId) } returns listOf(leg)
        coEvery { events.eventsForLeg(any()) } returns emptyList()
        coEvery { legs.findByTrackingNumber(any()) } returns null
    }

    @Test
    fun `consolidating with an archived parcel moves its leg to the visible one`() = runTest {
        // The carrier moved the polled leg onto a number that an archived parcel already tracks.
        val polled = TrackingLegEntity(id = 1L, shipmentId = 10L, trackingNumber = "LP0000001", carrierId = "cainiao")
        val owner = TrackingLegEntity(id = 2L, shipmentId = 20L, trackingNumber = "LP0000002", carrierId = "cainiao")
        answerPollWith(polled, Snapshot("LP0000002", listOf(TrackingEvent("LP0000002", 1L, "Accepted"))))
        coEvery { legs.findByTrackingNumber("LP0000002") } returns owner
        coEvery { legs.byId(1L) } returns polled
        coEvery { legs.byId(2L) } returns owner
        coEvery { shipments.byId(10L) } returns ShipmentEntity(id = 10L, title = "Visible")
        coEvery { shipments.byId(20L) } returns ShipmentEntity(id = 20L, title = "Archived", archived = true)

        repository.refreshAll()

        coVerify { shipments.deleteById(20L) }
        // Never written back under the parcel that was just deleted.
        coVerify { legs.update(match { it.id == 2L && it.shipmentId == 10L && it.aliasNumbers == "LP0000001" }) }
        coVerify(exactly = 0) { legs.update(match { it.shipmentId == 20L }) }
    }

    @Test
    fun `only the Cainiao numbers that are due are asked about together`() = runTest {
        val ubi = TrackingLegEntity(id = 1L, shipmentId = 10L, trackingNumber = "AP00000000000001", carrierId = "ubi_smart_parcel")
        val parcelLegs = listOf(
            ubi,
            ubi.copy(id = 2L, shipmentId = 20L, trackingNumber = "AP00000000000002", carrierId = "cainiao"),
            ubi.copy(id = 3L, shipmentId = 30L, trackingNumber = "AP00000000000003", lastAttemptAt = System.currentTimeMillis()),
            // Combined into parcel 10, whose first number already speaks for it.
            ubi.copy(id = 5L, trackingNumber = "AP00000000000005", lastSyncAt = 1L),
            ubi.copy(id = 4L, trackingNumber = "6120000000001", carrierId = "imile"),
        )
        answerPollWith(ubi, Snapshot("", emptyList()))
        coEvery { anyConstructed<HttpTrackingFetcher>().fetch(any(), any()) } returns null
        coEvery { legs.allActiveLegs() } returnsMany listOf(parcelLegs, emptyList())

        repository.refreshAll(force = true)

        coVerify(exactly = 1) {
            anyConstructed<HttpTrackingFetcher>().prepareCainiao(listOf("AP00000000000001", "AP00000000000002"))
        }
        coVerify(exactly = 3) { anyConstructed<HttpTrackingFetcher>().fetch(any(), any()) }
    }

    @Test
    fun `placeholder related numbers are ignored`() = runTest {
        val leg = TrackingLegEntity(id = 1L, shipmentId = 10L, trackingNumber = "LP0000001", carrierId = "cainiao")
        answerPollWith(
            leg,
            Snapshot(
                "LP0000001",
                listOf(TrackingEvent("LP0000001", 1L, "Accepted")),
                relatedTrackingNumbers = listOf("null", "N/A"),
            ),
        )

        repository.refreshAll()

        coVerify(exactly = 1) { anyConstructed<HttpTrackingFetcher>().fetch(any(), any()) }
        coVerify { legs.update(match { it.id == 1L && it.aliasNumbers == "" }) }
    }
}
