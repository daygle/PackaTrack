package com.packatrack.data

/**
 * The settings that change how parcels are drawn: the date pattern and the day thresholds for the
 * transit colour. Observed as one value (see [PrefsStore.observeDisplayPrefs]) so a screen redraws
 * when any of them changes instead of reading SharedPreferences on every recomposition.
 */
data class DisplayPrefs(
    val dateTimeFormat: String,
    val transitGreenDays: Int,
    val transitYellowDays: Int,
    val transitOrangeDays: Int,
)
