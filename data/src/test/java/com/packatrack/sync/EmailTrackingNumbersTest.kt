package com.packatrack.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class EmailTrackingNumbersTest {

    @Test
    fun plainDigitsNeedAramexInTheMessage() {
        val snippet = "Order 1234567890 has shipped. Questions? Call 0412345678."
        assertEquals(emptyList<String>(), trackingNumbersInEmail(snippet, listOf("shop@example.com", "Shipped")))
        assertEquals(
            listOf("1234567890"),
            trackingNumbersInEmail("Your shipment 1234567890 is on its way", listOf("ARAMEX <no-reply@example.com>")),
        )
        assertEquals(
            listOf("1234567890"),
            trackingNumbersInEmail("Aramex shipment 1234567890 is on its way", emptyList()),
        )
    }

    @Test
    fun recognisableFormatsNeedNoCarrierName() {
        assertEquals(
            listOf("EV938507560AU", "AP00839790702074"),
            trackingNumbersInEmail("Tracking: ev938507560au, AP00839790702074 and EV938507560AU", emptyList()),
        )
    }

    @Test
    fun ordinaryWordsAreIgnored() {
        assertEquals(emptyList<String>(), trackingNumbersInEmail("IMPORTANT information about CNDELIVERY", emptyList()))
    }
}
