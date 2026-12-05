package fuel.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FuelDao {
    @Insert suspend fun insertTrip(t: TripEntity): Long
    @Insert suspend fun insertTrips(t: List<TripEntity>)
    @Query("DELETE FROM trips WHERE id = :id") suspend fun deleteTrip(id: Long)
    @Query("SELECT * FROM trips ORDER BY startMs") fun tripsFlow(): Flow<List<TripEntity>>
    @Query("SELECT * FROM trips ORDER BY startMs") suspend fun trips(): List<TripEntity>
    @Query("DELETE FROM trips") suspend fun clearTrips()
    @Query("UPDATE trips SET needsConfirm = 0 WHERE id = :id") suspend fun confirmTrip(id: Long)

    @Insert suspend fun insertRefuel(r: RefuelEntity): Long
    @Insert suspend fun insertRefuels(r: List<RefuelEntity>)
    @Query("DELETE FROM refuels WHERE id = :id") suspend fun deleteRefuel(id: Long)
    @Query("SELECT * FROM refuels ORDER BY timeMs") fun refuelsFlow(): Flow<List<RefuelEntity>>
    @Query("SELECT * FROM refuels ORDER BY timeMs") suspend fun refuels(): List<RefuelEntity>
    @Query("DELETE FROM refuels") suspend fun clearRefuels()

    @Upsert suspend fun upsertItem(m: MaintenanceEntity): Long
    @Insert suspend fun insertItems(m: List<MaintenanceEntity>)
    @Query("DELETE FROM maintenance WHERE id = :id") suspend fun deleteItem(id: Long)
    @Query("SELECT * FROM maintenance WHERE id = :id") suspend fun item(id: Long): MaintenanceEntity?
    @Query("SELECT * FROM maintenance ORDER BY id") fun itemsFlow(): Flow<List<MaintenanceEntity>>
    @Query("SELECT * FROM maintenance ORDER BY id") suspend fun items(): List<MaintenanceEntity>
    @Query("DELETE FROM maintenance") suspend fun clearItems()
}
