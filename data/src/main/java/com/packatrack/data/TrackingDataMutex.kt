package com.packatrack.data

import kotlinx.coroutines.sync.Mutex

/**
 * Serializes every operation that rewrites parcels, legs and scans together: a refresh reads a leg,
 * waits on the network and then writes its scans, so a backup restore replacing the tables in
 * between would leave scans pointing at legs that no longer exist. Process-wide because
 * [TrackingRepository] and [BackupManager] are separate owners of the same database.
 */
internal val trackingDataMutex = Mutex()
