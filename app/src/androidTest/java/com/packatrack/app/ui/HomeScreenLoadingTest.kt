package com.packatrack.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import com.packatrack.app.MainActivity
import com.packatrack.core.db.ShipmentEntity
import com.packatrack.core.db.ShipmentWithLegs
import com.packatrack.core.db.TrackingLegEntity
import com.packatrack.data.TrackingRepository
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The home screen while the database has not answered yet, as on a cold start. Separate from
 * [HomeScreenTest] because the activity starts before a test body runs, so its parcels are
 * already loaded by then.
 */
@HiltAndroidTest
class HomeScreenLoadingTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    /** Null: the database is still opening. */
    private val activeShipments = MutableStateFlow<List<ShipmentWithLegs>?>(null)

    @BindValue
    @JvmField
    val repository: TrackingRepository = mockk(relaxed = true) {
        every { observeActive() } returns activeShipments.filterNotNull()
        every { observeArchived() } returns flowOf(emptyList())
        every { observeLatestChangeTimes() } returns flowOf(emptyMap())
        every { observeFirstEventTimes() } returns flowOf(emptyMap())
        every { observeLatestEvents() } returns flowOf(emptyMap())
        every { observeLatestEventMsByLeg() } returns flowOf(emptyMap())
    }

    @Before
    fun init() {
        hiltRule.inject()
    }

    private fun assertLoading() {
        composeTestRule.onNodeWithTag("home_loading").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("No Parcels Tracking").assertCountEquals(0)
    }

    private fun waitForText(text: String) {
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithTag("home_loading").assertCountEquals(0)
    }

    @Test
    fun showsLoadingThenParcels() {
        assertLoading()
        activeShipments.value = listOf(
            ShipmentWithLegs(
                shipment = ShipmentEntity(id = 1, title = "Desk Lamp", createdAt = 0L),
                legs = listOf(
                    TrackingLegEntity(id = 1, shipmentId = 1, trackingNumber = "CNLAMP111111", carrierId = "test"),
                ),
                orders = emptyList(),
            ),
        )
        waitForText("Desk Lamp")
    }

    @Test
    fun showsEmptyStateOnlyOnceLoaded() {
        assertLoading()
        activeShipments.value = emptyList()
        waitForText("No Parcels Tracking")
    }
}
