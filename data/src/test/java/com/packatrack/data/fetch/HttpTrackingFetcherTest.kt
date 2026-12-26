package com.packatrack.data.fetch

import com.packatrack.core.model.Carrier
import com.packatrack.core.model.RawResponse
import com.packatrack.core.model.rawResponseKey
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

class HttpTrackingFetcherTest {

    private val recorded = mutableMapOf<String, RawResponse>()

    /** The `mailNos` of every request sent, in order. */
    private val asked = mutableListOf<String>()

    /** A fetcher whose requests are answered by [answer] with a status and a body. */
    private fun fetcher(answer: (mailNos: String) -> Pair<Int, String>) = HttpTrackingFetcher(
        ausPostKey = { null },
        onRawResponse = { key, response -> recorded[key] = response },
        httpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val mailNos = chain.request().url.queryParameter("mailNos").orEmpty()
            asked += mailNos
            val (code, body) = answer(mailNos)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("").body(body.toResponseBody()).build()
        }.build(),
    )

    private fun scans(vararg numbers: String) = numbers.joinToString(",", """{"module":[""", "]}") {
        """{"mailNo":"$it","detailList":[{"time":1755680400000,"desc":"Accepted $it"}]}"""
    }

    private fun numbers(count: Int) = (1..count).map { "AP%014d".format(it) }

    private fun error(carrier: Carrier, number: String) = recorded[rawResponseKey(carrier.id, number)]?.error

    @Test fun `a parcel's Cainiao numbers take one request`() = runBlocking {
        val fetcher = fetcher { 200 to scans(*it.split(",").toTypedArray()) }
        val numbers = numbers(7)

        // Each number is on a UBI and a Cainiao leg.
        fetcher.prepareCainiao(numbers + numbers)
        for (number in numbers) {
            for (carrier in listOf(Carrier.UBI_SMART_PARCEL, Carrier.CAINIAO)) {
                val snapshot = fetcher.fetch(carrier, number)!!
                assertEquals("Accepted $number", snapshot.events.single().description)
                // Each leg shows its own payload only.
                val body = recorded.getValue(rawResponseKey(carrier.id, number)).body!!
                assertEquals(listOf(number), Regex("AP\\d{14}").findAll(body).map { it.value }.distinct().toList())
            }
        }

        assertEquals(listOf(numbers.joinToString(",")), asked)
    }

    @Test fun `a number answered under another one is asked about alone`() = runBlocking {
        val (kept, renumbered) = numbers(2)
        val fetcher = fetcher { if (it == renumbered) 200 to scans("LP0000009") else 200 to scans(kept, "LP0000009") }

        fetcher.prepareCainiao(listOf(kept, renumbered))

        assertEquals(kept, fetcher.fetch(Carrier.CAINIAO, kept)!!.trackingNumber)
        assertEquals("LP0000009", fetcher.fetch(Carrier.CAINIAO, renumbered)!!.trackingNumber)
        assertEquals(listOf("$kept,$renumbered", renumbered), asked)
    }

    @Test fun `a batch answered in the older shape falls back to one request per number`() = runBlocking {
        val numbers = numbers(2)
        val fetcher = fetcher { mailNos ->
            val first = mailNos.substringBefore(",")
            200 to """{"data":{"$first":{"sections":[{"detailList":[{"time":"2026-08-20 09:00","desc":"Accepted"}]}]}}}"""
        }

        fetcher.prepareCainiao(numbers)

        numbers.forEach { assertEquals(it, fetcher.fetch(Carrier.CAINIAO, it)!!.trackingNumber) }
        assertEquals(listOf(numbers.joinToString(",")) + numbers, asked)
    }

    @Test fun `a bot check stops every further Cainiao request of the refresh`() = runBlocking {
        var blocked = true
        val fetcher = fetcher {
            200 to if (blocked) "<html><punish-component/></html>" else scans(*it.split(",").toTypedArray())
        }
        val numbers = numbers(45)

        fetcher.prepareCainiao(numbers)
        numbers.forEach {
            assertNull(fetcher.fetch(Carrier.CAINIAO, it))
            assertTrue(error(Carrier.CAINIAO, it)!!.contains("limiting requests"))
        }
        assertEquals(1, asked.size)

        // The next refresh asks again.
        blocked = false
        val other = "CNG00000000000001"
        fetcher.prepareCainiao(listOf(other))
        assertNotNull(fetcher.fetch(Carrier.CAINIAO, other))
    }

    @Test fun `a dropped connection or gateway error is retried once`() = runBlocking {
        val number = numbers(1).single()
        val dropped = fetcher { if (asked.size == 1) throw IOException("reset") else 200 to scans(number) }
        assertNotNull(dropped.fetch(Carrier.CAINIAO, number))
        assertEquals(2, asked.size)

        asked.clear()
        assertNull(fetcher { 503 to "" }.fetch(Carrier.CAINIAO, number))
        assertEquals(2, asked.size)
        assertEquals("HTTP 503 from global.cainiao.com", error(Carrier.CAINIAO, number))
    }

    @Test fun `offline and refused requests are not retried`() = runBlocking {
        val number = numbers(1).single()
        assertNull(fetcher { throw UnknownHostException("offline") }.fetch(Carrier.CAINIAO, number))
        assertNull(fetcher { 429 to "" }.fetch(Carrier.CAINIAO, number))
        assertEquals(2, asked.size)
    }
}
