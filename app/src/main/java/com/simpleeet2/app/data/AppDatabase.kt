package com.simpleeet2.app.data

import android.content.Context
import androidx.room.*
import com.simpleeet2.app.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TrzbaDao {
    @Query("SELECT * FROM tb_trzba ORDER BY datTrzby DESC")
    fun getAllTrzbyFlow(): Flow<List<Trzba>>

    @Query("SELECT * FROM tb_trzba ORDER BY datTrzby DESC")
    suspend fun getAllTrzby(): List<Trzba>

    @Query("SELECT * FROM tb_trzba WHERE id = :id")
    suspend fun getTrzbaById(id: String): Trzba?

    @Query("SELECT * FROM tb_trzba WHERE stavEet = :status")
    suspend fun getTrzbyByStatus(status: EetStatus): List<Trzba>

    @Query("SELECT * FROM tb_trzba WHERE dicPoplatnik = :dic AND cisloDokladu = :cisloDokladu AND celkTrzba = :celkTrzba LIMIT 1")
    suspend fun findDuplicateTriplet(dic: String, cisloDokladu: String, celkTrzba: Double): Trzba?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrzba(trzba: Trzba)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrzby(trzby: List<Trzba>)

    @Update
    suspend fun updateTrzba(trzba: Trzba)

    @Delete
    suspend fun deleteTrzba(trzba: Trzba)
}

@Dao
interface DphBreakdownDao {
    @Query("SELECT * FROM tb_dph_breakdown WHERE trzbaId = :trzbaId")
    suspend fun getByTrzbaId(trzbaId: String): List<DphBreakdown>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(dphList: List<DphBreakdown>)

    @Query("DELETE FROM tb_dph_breakdown WHERE trzbaId = :trzbaId")
    suspend fun deleteByTrzbaId(trzbaId: String)
}

@Dao
interface EetResponseDao {
    @Query("SELECT * FROM tb_eet_response WHERE trzbaId = :trzbaId")
    suspend fun getByTrzbaId(trzbaId: String): EetResponse?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(response: EetResponse)

    @Query("SELECT * FROM tb_eet_response WHERE isOfflineFallback = 1")
    suspend fun getOfflineResponses(): List<EetResponse>
}

@Dao
interface SourceDocDao {
    @Query("SELECT * FROM tb_source_doc WHERE trzbaId = :trzbaId")
    suspend fun getByTrzbaId(trzbaId: String): SourceDoc?

    @Query("SELECT * FROM tb_source_doc WHERE hashSha256 = :hash LIMIT 1")
    suspend fun findByHash(hash: String): SourceDoc?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sourceDoc: SourceDoc)
}

@Database(
    entities = [
        Trzba::class,
        DphBreakdown::class,
        EetResponse::class,
        SourceDoc::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trzbaDao(): TrzbaDao
    abstract fun dphBreakdownDao(): DphBreakdownDao
    abstract fun eetResponseDao(): EetResponseDao
    abstract fun sourceDocDao(): SourceDocDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "seet2_database.db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
