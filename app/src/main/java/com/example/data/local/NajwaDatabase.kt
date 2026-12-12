package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_accounts")
data class CachedAccountEntity(
    @PrimaryKey val cacheKey: String,
    val id: String,
    val username: String,
    val namaOperator: String,
    val jabatan: String,
    val role: String,
    val akunKas: String,
    val divisiId: String,
    val status: String,
    val pinHash: String,
    val hasPassword: Boolean,
    val source: String,
    val updatedAt: String,
    val verifiedAt: Long = 0L,
    val verifiedElapsedMs: Long = 0L
)

@Entity(tableName = "recovery_outbox")
data class RecoveryOutboxEntity(
    @PrimaryKey val id: String,
    val originNode: String,
    val operation: String,
    val operationId: String,
    val deltaRequestJson: String,
    val payloadJson: String,
    val status: String,
    val createdAt: String,
    val retryCount: Int,
    val lastError: String,
    val actorKey: String = "",
    val nextRetryAtMs: Long = 0L
)

@Entity(tableName = "pending_nota_uploads")
data class PendingNotaEntity(
    @PrimaryKey val uploadId: String,
    val orderId: String,
    val jenisNota: String,
    val fileName: String,
    val mimeType: String,
    val base64Data: String,
    val createdAt: String,
    val retryCount: Int,
    val lastError: String,
    val status: String = "CLIENT_PENDING",
    val actorKey: String = "",
    val nextRetryAtMs: Long = 0L
)

@Entity(tableName = "sandbox_store")
data class SandboxStoreEntity(
    @PrimaryKey val storeKey: String = "sandbox_demo",
    val storeJson: String,
    val updatedAt: String
)

@Dao
interface NajwaDao {
    // Cached accounts for offline login verification
    @Query("SELECT * FROM cached_accounts")
    fun observeCachedAccounts(): Flow<List<CachedAccountEntity>>

    @Query("SELECT * FROM cached_accounts")
    suspend fun getAllCachedAccounts(): List<CachedAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedAccounts(entries: List<CachedAccountEntity>)

    @Query("DELETE FROM cached_accounts WHERE role = :role AND (LOWER(username) = LOWER(:identifier) OR LOWER(id) = LOWER(:identifier))")
    suspend fun deleteCachedAccount(role: String, identifier: String)

    // Client recovery outbox (deltas & sync payloads queued while offline)
    @Query("SELECT * FROM recovery_outbox ORDER BY createdAt ASC")
    fun observeOutbox(): Flow<List<RecoveryOutboxEntity>>

    @Query("SELECT * FROM recovery_outbox ORDER BY createdAt ASC")
    suspend fun getAllOutbox(): List<RecoveryOutboxEntity>

    @Query("SELECT * FROM recovery_outbox WHERE actorKey = :actorKey ORDER BY createdAt ASC")
    suspend fun getOutboxForActorExact(actorKey: String): List<RecoveryOutboxEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutboxItem(item: RecoveryOutboxEntity)

    @Query("UPDATE recovery_outbox SET retryCount = retryCount + 1, lastError = :lastError, status = :status, nextRetryAtMs = :nextRetryAtMs WHERE id = :id")
    suspend fun markOutboxAttempt(id: String, lastError: String, status: String, nextRetryAtMs: Long = 0L)

    @Query("UPDATE recovery_outbox SET status = 'CLIENT_PENDING', retryCount = 0, nextRetryAtMs = 0, lastError = 'Menunggu pengiriman ulang manual.' WHERE id = :id")
    suspend fun resetOutboxForRetry(id: String)

    @Query("DELETE FROM recovery_outbox WHERE id = :id")
    suspend fun deleteOutboxById(id: String)

    @Query("DELETE FROM recovery_outbox WHERE id IN (:ids)")
    suspend fun deleteOutboxByIds(ids: List<String>)

    @Query("DELETE FROM recovery_outbox WHERE actorKey = :actorKey OR actorKey = ''")
    suspend fun deleteOutboxForActor(actorKey: String)

    @Query("DELETE FROM recovery_outbox")
    suspend fun clearOutbox()

    // Pending nota uploads (DP / Pelunasan attachments queued offline)
    @Query("SELECT * FROM pending_nota_uploads ORDER BY createdAt ASC")
    fun observePendingNotas(): Flow<List<PendingNotaEntity>>

    @Query("SELECT * FROM pending_nota_uploads ORDER BY createdAt ASC")
    suspend fun getAllPendingNotas(): List<PendingNotaEntity>

    @Query("SELECT * FROM pending_nota_uploads WHERE actorKey = :actorKey ORDER BY createdAt ASC")
    suspend fun getPendingNotasForActorExact(actorKey: String): List<PendingNotaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingNota(item: PendingNotaEntity)

    @Query("UPDATE pending_nota_uploads SET retryCount = retryCount + 1, lastError = :lastError, status = :status, nextRetryAtMs = :nextRetryAtMs WHERE uploadId = :uploadId")
    suspend fun markPendingNotaAttempt(uploadId: String, lastError: String, status: String, nextRetryAtMs: Long = 0L)

    @Query("UPDATE pending_nota_uploads SET status = 'CLIENT_PENDING', retryCount = 0, nextRetryAtMs = 0, lastError = 'Menunggu unggah ulang manual.' WHERE uploadId = :uploadId")
    suspend fun resetPendingNotaForRetry(uploadId: String)

    @Query("DELETE FROM pending_nota_uploads WHERE uploadId = :uploadId")
    suspend fun deletePendingNota(uploadId: String)

    @Query("DELETE FROM pending_nota_uploads WHERE actorKey = :actorKey OR actorKey = ''")
    suspend fun deletePendingNotasForActor(actorKey: String)

    @Query("DELETE FROM pending_nota_uploads")
    suspend fun clearPendingNotas()

    // Sandbox & Offline local dataset snapshot
    @Query("SELECT * FROM sandbox_store WHERE storeKey = :key LIMIT 1")
    suspend fun getSandboxStore(key: String = "sandbox_demo"): SandboxStoreEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSandboxStore(entity: SandboxStoreEntity)

    @Query("DELETE FROM sandbox_store WHERE storeKey IN (:keys)")
    suspend fun deleteSandboxStoresByKeys(keys: List<String>)
}

@Database(
    entities = [
        CachedAccountEntity::class,
        RecoveryOutboxEntity::class,
        PendingNotaEntity::class,
        SandboxStoreEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class NajwaDatabase : RoomDatabase() {
    abstract fun najwaDao(): NajwaDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_accounts ADD COLUMN verifiedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recovery_outbox ADD COLUMN actorKey TEXT NOT NULL DEFAULT ''")
            }
        }

        fun createMigration2To3(crypto: LocalCryptoManager): Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_accounts ADD COLUMN verifiedElapsedMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recovery_outbox ADD COLUMN nextRetryAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pending_nota_uploads ADD COLUMN status TEXT NOT NULL DEFAULT 'CLIENT_PENDING'")
                db.execSQL("ALTER TABLE pending_nota_uploads ADD COLUMN actorKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pending_nota_uploads ADD COLUMN nextRetryAtMs INTEGER NOT NULL DEFAULT 0")

                // Enkripsi kolom pinHash yang masih polos/belum terbungkus AES-GCM dari versi 2
                val updates = mutableListOf<Pair<String, String>>()
                db.query("SELECT cacheKey, pinHash FROM cached_accounts").use { cursor ->
                    val keyIdx = cursor.getColumnIndex("cacheKey")
                    val pinIdx = cursor.getColumnIndex("pinHash")
                    while (cursor.moveToNext()) {
                        if (keyIdx < 0 || pinIdx < 0) continue
                        val key = cursor.getString(keyIdx) ?: continue
                        val pin = cursor.getString(pinIdx) ?: ""
                        if (pin.isNotEmpty() && !crypto.isEncrypted(pin)) {
                            val enc = crypto.encryptOrNull(pin)
                            if (enc != null) updates.add(key to enc)
                        }
                    }
                }
                for ((key, enc) in updates) {
                    db.execSQL("UPDATE cached_accounts SET pinHash = ? WHERE cacheKey = ?", arrayOf(enc, key))
                }
            }
        }

        @Volatile
        private var INSTANCE: NajwaDatabase? = null

        fun getInstance(context: Context, crypto: LocalCryptoManager = LocalCryptoManager()): NajwaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NajwaDatabase::class.java,
                    "najwa_dual_sync.db"
                )
                    .addMigrations(MIGRATION_1_2, createMigration2To3(crypto))
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
