package dev.midonav.storage

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Local persistence for MidoNav. Everything lives on-device in a single Room
 * database — no account, no server, no uploads. Users can wipe every table
 * from the settings screen ("delete personal data").
 */

@Entity(tableName = "favorite_places")
data class FavoritePlace(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lat: Double,
    val lon: Double,
    val category: String = "place",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "search_history")
data class SearchHistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "saved_routes")
data class SavedRoute(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val mode: String,
    /** "lat,lon;lat,lon;..." polyline of the planned waypoints. */
    val waypoints: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "trip_records")
data class TripRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val mode: String,
)

@Entity(tableName = "installed_regions")
data class InstalledRegion(
    @PrimaryKey val regionId: String,
    val name: String,
    val version: String,
    val dataDate: String,
    val packSha256: String,
    val sizeBytes: Long,
    val installedAt: Long = System.currentTimeMillis(),
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorite_places ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FavoritePlace>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(place: FavoritePlace): Long

    @Delete
    suspend fun delete(place: FavoritePlace)

    @Query("DELETE FROM favorite_places WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM favorite_places")
    suspend fun clearAll()
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY createdAt DESC LIMIT 50")
    fun observeRecent(): Flow<List<SearchHistoryEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: SearchHistoryEntry): Long

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface SavedRouteDao {
    @Query("SELECT * FROM saved_routes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedRoute>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(route: SavedRoute): Long

    @Delete
    suspend fun delete(route: SavedRoute)

    @Query("DELETE FROM saved_routes")
    suspend fun clearAll()
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trip_records ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<TripRecord>>

    @Query("SELECT COALESCE(SUM(distanceMeters), 0.0) FROM trip_records")
    fun observeTotalDistance(): Flow<Double>

    @Query("SELECT COALESCE(SUM(durationSeconds), 0.0) FROM trip_records")
    fun observeTotalDuration(): Flow<Double>

    @Query("SELECT COUNT(*) FROM trip_records")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(trip: TripRecord): Long

    @Query("DELETE FROM trip_records")
    suspend fun clearAll()
}

@Dao
interface RegionDao {
    @Query("SELECT * FROM installed_regions ORDER BY name")
    fun observeAll(): Flow<List<InstalledRegion>>

    @Query("SELECT * FROM installed_regions WHERE regionId = :id")
    suspend fun find(id: String): InstalledRegion?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(region: InstalledRegion)

    @Query("DELETE FROM installed_regions WHERE regionId = :id")
    suspend fun delete(id: String)
}

@Database(
    entities = [
        FavoritePlace::class,
        SearchHistoryEntry::class,
        SavedRoute::class,
        TripRecord::class,
        InstalledRegion::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MidoNavDatabase : RoomDatabase() {
    abstract fun favorites(): FavoriteDao
    abstract fun history(): SearchHistoryDao
    abstract fun savedRoutes(): SavedRouteDao
    abstract fun trips(): TripDao
    abstract fun regions(): RegionDao

    companion object {
        @Volatile
        private var instance: MidoNavDatabase? = null

        fun get(context: Context): MidoNavDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MidoNavDatabase::class.java,
                "midonav.db",
            ).build().also { instance = it }
        }
    }
}
