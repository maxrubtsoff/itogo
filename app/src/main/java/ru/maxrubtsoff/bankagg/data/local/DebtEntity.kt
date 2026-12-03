package ru.maxrubtsoff.bankagg.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A debt (F-64); enums are kept by name, dates as epoch days. */
@Entity(tableName = "debts")
data class DebtEntity(
    @PrimaryKey val id: String,
    val side: String,
    val title: String,
    val counterparty: String?,
    val principalMinor: Long,
    val startEpochDay: Long,
    val firstEpochDay: Long?,
    val endEpochDay: Long?,
    val period: String,
    val method: String,
    val rateBp: Int,
    val totalMinor: Long?,
    val closedEpochDay: Long?,
    val createdAt: Long
)

@Dao
interface DebtDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(debt: DebtEntity)

    @Query("SELECT * FROM debts ORDER BY createdAt")
    fun observeAll(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts WHERE id = :id")
    fun observe(id: String): Flow<DebtEntity?>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun get(id: String): DebtEntity?

    @Query("DELETE FROM debts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE debts SET closedEpochDay = :epochDay WHERE id = :id")
    suspend fun setClosed(id: String, epochDay: Long?)

    @Query("SELECT * FROM debts")
    suspend fun all(): List<DebtEntity>

    @Query("DELETE FROM debts")
    suspend fun clear()
}
