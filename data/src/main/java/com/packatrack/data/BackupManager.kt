package com.packatrack.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.packatrack.data.db.AppDatabase
import com.packatrack.core.db.ChangeEntity
import com.packatrack.core.db.EventEntity
import com.packatrack.core.db.OrderItemEntity
import com.packatrack.core.db.ShipmentEntity
import com.packatrack.core.db.TrackingLegEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

class BackupManager(context: Context) {
    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val backupMutex = Mutex()

    // Key derivation (PBKDF2), JSON building and file I/O are all blocking, so both entry points
    // move off the caller's (usually Main) dispatcher.
    suspend fun export(uri: Uri, passphrase: CharArray) = backupMutex.withLock {
        withContext(Dispatchers.IO) { exportLocked(uri, passphrase) }
    }

    suspend fun import(uri: Uri, passphrase: CharArray, replaceExisting: Boolean = false) = backupMutex.withLock {
        withContext(Dispatchers.IO) { importLocked(uri, passphrase, replaceExisting) }
    }

    private suspend fun exportLocked(uri: Uri, passphrase: CharArray) {
        // Read every table in one transaction so a concurrent refresh can't leave the backup
        // referencing a leg or parcel that is missing from it (which import would reject).
        val payload = db.withTransaction {
            JSONObject()
                .put("format", FORMAT)
                .put("version", BackupCodec.VERSION)
                .put("createdAt", System.currentTimeMillis())
                .put("shipments", JSONArray(db.shipmentDao().all().map(ShipmentEntity::toJson)))
                .put("legs", JSONArray(db.legDao().all().map(TrackingLegEntity::toJson)))
                .put("orders", JSONArray(db.orderDao().all().map(OrderItemEntity::toJson)))
                .put("events", JSONArray(db.eventDao().all().map(EventEntity::toJson)))
                .put("changes", JSONArray(db.changeDao().all().map(ChangeEntity::toJson)))
        }
        val fileBytes = BackupCodec.seal(payload.toString().toByteArray(Charsets.UTF_8), passphrase)
        // "wt" truncates: plain "w" may keep the tail of a longer file being overwritten, and those
        // extra bytes would fail the authentication check when the backup is opened.
        appContext.contentResolver.openOutputStream(uri, "wt")?.use { output -> output.write(fileBytes) }
            ?: throw IOException("Unable to open backup destination")
    }

    private suspend fun importLocked(uri: Uri, passphrase: CharArray, replaceExisting: Boolean) {
        val fileBytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBounded() }
            ?: throw IOException("Unable to open backup file")
        val root = JSONObject(String(BackupCodec.open(fileBytes, passphrase), Charsets.UTF_8))
        require(root.optString("format") == FORMAT && root.optInt("version") == BackupCodec.VERSION) {
            "Unsupported backup format"
        }

        val shipments = root.requiredArray("shipments").map { it.toShipment() }
        val legs = root.requiredArray("legs").map { it.toLeg() }
        val orders = root.requiredArray("orders").map { it.toOrder() }
        val events = root.requiredArray("events").map { it.toEvent() }
        val changes = root.requiredArray("changes").map { it.toChange() }
        BackupMerger.validate(shipments, legs, orders, events, changes)

        // Waits for a running refresh, so none of its scans land on legs replaced here.
        trackingDataMutex.withLock {
            db.withTransaction {
                // Delete through the DAOs rather than RoomDatabase.clearAllTables(): that call
                // checks the connection out again through runBlockingUninterruptible and opens a
                // nested transaction; that relies on Room's internal guards rather than on any
                // documented contract for being called inside a caller's transaction.
                // Plain deletes keep the wipe atomic with the restore, so a restore that fails
                // part-way leaves the existing data intact.
                if (replaceExisting) {
                    db.eventDao().deleteAll()
                    db.changeDao().deleteAll()
                    db.orderDao().deleteAll()
                    db.legDao().deleteAll()
                    db.shipmentDao().deleteAll()
                }

                val existingLegs = db.legDao().all()
                // tracking number -> existing shipment already carrying a leg with that number.
                val existingShipmentIdByTrackingNumber = existingLegs.associate { it.trackingNumber to it.shipmentId }

                val targets: Map<Long, Long?> = if (replaceExisting) {
                    emptyMap()
                } else {
                    BackupMerger.resolveShipmentTargets(shipments, legs, existingShipmentIdByTrackingNumber)
                }

                // Insert shipments that don't merge into an existing one, then build a complete
                // source-id -> target-id map (existing target, or the freshly inserted row).
                val newShipments = shipments.filter { targets[it.id] == null }
                val insertedIds = db.shipmentDao().insertAll(newShipments.map { it.copy(id = 0) })
                val insertedIdBySource = newShipments
                    .mapIndexed { index, shipment -> shipment.id to insertedIds[index] }
                    .toMap()
                val shipmentMap = shipments.associate { shipment ->
                    shipment.id to (targets[shipment.id] ?: insertedIdBySource.getValue(shipment.id))
                }

                // A leg whose (number, courier) pair already exists is a duplicate: skip it (its
                // events stay with the leg already in the database). Only newly inserted legs receive
                // events. The pair is what the table's unique index enforces, so the same number under
                // another courier (e.g. the UBI twin of a Cainiao leg) is still restored, into the
                // parcel its number merged with.
                val existingLegKeys = existingLegs.mapTo(HashSet()) { it.trackingNumber to it.carrierId }
                val newLegs = legs.filter { (it.trackingNumber to it.carrierId) !in existingLegKeys }
                val newLegIds = db.legDao().insertAll(
                    newLegs.map { it.copy(id = 0, shipmentId = shipmentMap.getValue(it.shipmentId)) },
                )
                val legMap = newLegs.mapIndexed { index, leg -> leg.id to newLegIds[index] }.toMap()

                // Load the existing rows once. Asking the database per row (as this used to) turns a
                // restore of a few thousand orders/change entries into as many queries inside the
                // transaction; the set is also what de-duplicates the incoming batch against itself.
                val seenOrders = db.orderDao().all()
                    .mapTo(HashSet()) { Triple(it.shipmentId, it.name, it.orderUrl) }
                val seenChanges = db.changeDao().all()
                    .mapTo(HashSet()) { Triple(it.shipmentId, it.type, it.message) }
                db.orderDao().insertAll(
                    orders.map { it.copy(id = 0, shipmentId = shipmentMap.getValue(it.shipmentId)) }
                        .filter { seenOrders.add(Triple(it.shipmentId, it.name, it.orderUrl)) },
                )
                // Events only go to newly inserted legs, so none can already exist in the database;
                // the unique index (IGNORE) drops any duplicates within the backup itself.
                db.eventDao().insertAll(
                    events.mapNotNull { source ->
                        val mappedLeg = legMap[source.legId] ?: return@mapNotNull null
                        source.copy(id = 0, shipmentId = shipmentMap.getValue(source.shipmentId), legId = mappedLeg)
                    },
                )
                db.changeDao().insertAll(
                    changes.map { it.copy(id = 0, shipmentId = shipmentMap.getValue(it.shipmentId)) }
                        .filter { seenChanges.add(Triple(it.shipmentId, it.type, it.message)) },
                )
            }
        }
    }

    /** The whole stream, refusing anything too large to be a backup instead of running out of memory. */
    private fun InputStream.readBounded(): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > MAX_BACKUP_BYTES) throw IOException("Backup file is too large")
            output.write(buffer, 0, count)
        }
    }

    private fun JSONObject.requiredArray(key: String): List<JSONObject> {
        val array = optJSONArray(key) ?: throw IllegalArgumentException("Missing backup section: $key")
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    companion object {
        private const val FORMAT = "packatrack-backup"

        /** Largest file accepted for import (64 MiB), far above what the app can export in practice. */
        private const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    }
}

private fun ShipmentEntity.toJson() = JSONObject().put("id", id).put("title", title).put("orderUrl", orderUrl).put("archived", archived).put("createdAt", createdAt)
private fun TrackingLegEntity.toJson() = JSONObject().put("id", id).put("shipmentId", shipmentId).put("trackingNumber", trackingNumber).put("carrierId", carrierId).put("aliasNumbers", aliasNumbers).put("pollCount", pollCount).put("lastSyncAt", lastSyncAt).put("lastStatusCode", lastStatusCode).put("createdAt", createdAt).put("progressStages", progressStages).put("progressRate", progressRate).put("progressStageIndex", progressStageIndex).put("lastAttemptAt", lastAttemptAt).put("lastError", lastError).put("consecutiveFailures", consecutiveFailures)
private fun OrderItemEntity.toJson() = JSONObject().put("id", id).put("shipmentId", shipmentId).put("name", name).put("orderUrl", orderUrl).put("createdAt", createdAt)
private fun EventEntity.toJson() = JSONObject().put("id", id).put("shipmentId", shipmentId).put("legId", legId).put("trackingNumber", trackingNumber).put("timeMs", timeMs).put("description", description).put("location", location).put("statusCode", statusCode)
private fun ChangeEntity.toJson() = JSONObject().put("id", id).put("shipmentId", shipmentId).put("type", type).put("message", message).put("createdAt", createdAt)

private fun JSONObject.toShipment() = ShipmentEntity(getLong("id"), optString("title").takeIf { !isNull("title") }, optString("orderUrl").takeIf { !isNull("orderUrl") }, getBoolean("archived"), getLong("createdAt"))
private fun JSONObject.toLeg() = TrackingLegEntity(getLong("id"), getLong("shipmentId"), getString("trackingNumber"), getString("carrierId"), optString("aliasNumbers"), getInt("pollCount"), optLong("lastSyncAt").takeIf { !isNull("lastSyncAt") }, optString("lastStatusCode").takeIf { !isNull("lastStatusCode") }, getLong("createdAt"), progressStages = optString("progressStages").takeIf { !isNull("progressStages") }, progressRate = optDouble("progressRate").takeIf { !isNull("progressRate") }, progressStageIndex = optInt("progressStageIndex", -1).takeIf { !isNull("progressStageIndex") }, lastAttemptAt = optLong("lastAttemptAt").takeIf { !isNull("lastAttemptAt") }, lastError = optString("lastError").takeIf { !isNull("lastError") }, consecutiveFailures = optInt("consecutiveFailures", -1).takeIf { !isNull("consecutiveFailures") })
private fun JSONObject.toOrder() = OrderItemEntity(getLong("id"), getLong("shipmentId"), getString("name"), optString("orderUrl").takeIf { !isNull("orderUrl") }, getLong("createdAt"))
private fun JSONObject.toEvent() = EventEntity(getLong("id"), getLong("shipmentId"), getLong("legId"), getString("trackingNumber"), optLong("timeMs").takeIf { !isNull("timeMs") }, getString("description"), optString("location").takeIf { !isNull("location") }, optString("statusCode").takeIf { !isNull("statusCode") })
private fun JSONObject.toChange() = ChangeEntity(getLong("id"), getLong("shipmentId"), getString("type"), getString("message"), getLong("createdAt"))
