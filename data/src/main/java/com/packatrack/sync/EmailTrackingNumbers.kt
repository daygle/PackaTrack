package com.packatrack.sync

import com.packatrack.core.detect.CarrierDetector
import com.packatrack.core.model.Carrier

private const val MIN_DIGITS = 6
private val CANDIDATE = Regex("\\b[A-Z0-9]{8,25}\\b", RegexOption.IGNORE_CASE)

/**
 * Tracking numbers in an email's [snippet].
 *
 * @param headers the message's other visible text (sender, subject). Aramex numbers are 10-12 plain
 *        digits, exactly like a phone or order number, so one only counts when the message names
 *        Aramex somewhere.
 */
internal fun trackingNumbersInEmail(snippet: String, headers: List<String>): List<String> {
    val namesAramex = (headers + snippet).any { it.contains(Carrier.ARAMEX.displayName, ignoreCase = true) }
    return CANDIDATE.findAll(snippet)
        .map { it.value.uppercase() }
        // Real tracking numbers are digit-heavy; this keeps ordinary words such as
        // "IMPORTANT" (which fits the iMile pattern) from becoming parcels.
        .filter { candidate -> candidate.count(Char::isDigit) >= MIN_DIGITS }
        .filter { candidate ->
            val carriers = CarrierDetector.detectAll(candidate)
            carriers.any { it != Carrier.ARAMEX } || (namesAramex && carriers.isNotEmpty())
        }
        .distinct()
        .toList()
}
