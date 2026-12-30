package com.packatrack.data.db

import com.packatrack.core.db.*
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.packatrack.data.DatabaseKey
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ShipmentEntity::class,
        TrackingLegEntity::class,
        OrderItemEntity::class,
        EventEntity::class,
        ChangeEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun shipmentDao(): ShipmentDao
    abstract fun legDao(): LegDao
    abstract fun orderDao(): OrderDao
    abstract fun eventDao(): EventDao
    abstract fun changeDao(): ChangeDao

    companion object {
        internal const val DB_NAME = "packatrack.db"

        @Volatile private var instance: AppDatabase? = null

        // Schema baseline is version 1: the app has no released installs, so the historical
        // 1->4 migrations were dead code. Future schema changes add migrations from here.

        /** Adds the carrier's journey stages and percentage to each courier leg. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracking_legs ADD COLUMN progressStages TEXT")
                db.execSQL("ALTER TABLE tracking_legs ADD COLUMN progressRate REAL")
                db.execSQL("ALTER TABLE tracking_legs ADD COLUMN progressStageIndex INTEGER")
            }
        }

        /** Adds the last poll attempt, its failure (if any) and the failure streak to each leg. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracking_legs ADD COLUMN lastAttemptAt INTEGER")
                db.execSQL("ALTER TABLE tracking_legs ADD COLUMN lastError TEXT")
                db.execSQL("ALTER TABLE tracking_legs ADD COLUMN consecutiveFailures INTEGER")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: run {
                    val appContext = context.applicationContext
                    // The database file is encrypted at rest with SQLCipher. The key is random,
                    // generated once and wrapped by the Android Keystore (see DatabaseKey).
                    System.loadLibrary("sqlcipher")
                    // The already derived key when there is one, as deriving it is what makes
                    // opening slow; otherwise the passphrase, which always works.
                    val key = DatabaseKey.rawKeyPassword(appContext, appContext.getDatabasePath(DB_NAME))
                        ?: DatabaseKey.getOrCreate(appContext) {
                            // Encrypted under a key that no longer exists: unreadable, so start over.
                            appContext.deleteDatabase(DB_NAME)
                        }
                    val factory = SupportOpenHelperFactory(key)
                    Room.databaseBuilder(appContext, AppDatabase::class.java, DB_NAME)
                        .openHelperFactory(factory)
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                        .addCallback(object : RoomDatabase.Callback() {
                            override fun onOpen(db: SupportSQLiteDatabase) {
                                // Older scans stored a missing station as the literal text "null"
                                // (Android's org.json renders a JSON null that way), which the
                                // timeline showed as a location. Re-syncing cannot replace them:
                                // the (legId, timeMs, description) index ignores the duplicate.
                                db.execSQL("UPDATE events SET location = NULL WHERE location = 'null'")
                            }
                        })
                        .build()
                        .also { instance = it }
                }
            }
    }
}

/**
 * Opens the encrypted database (SQLCipher load, Keystore key unwrap, key derivation) ahead of first
 * use. Building the Room object alone opens nothing: SQLCipher's deliberately slow key derivation
 * would then only start with the first screen's queries. Afterwards the derived key is remembered,
 * so that later launches skip the derivation.
 * Blocking - call it off the main thread.
 */
fun warmUpDatabase(context: Context) {
    AppDatabase.get(context).openHelper.writableDatabase
    DatabaseKey.rememberRawKey(context, context.getDatabasePath(AppDatabase.DB_NAME))
}
