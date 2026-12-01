package com.packatrack.data

/** Order of a parcel's scan history; [key] is what [PrefsStore.historySortOrder] stores. */
enum class HistorySortOrder(val key: String) {
    NEWEST_FIRST("newest"),
    OLDEST_FIRST("oldest");

    companion object {
        fun fromKey(key: String?): HistorySortOrder =
            entries.find { it.key == key } ?: NEWEST_FIRST
    }
}
