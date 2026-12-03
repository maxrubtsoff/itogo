package ru.maxrubtsoff.bankagg.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A payment on a debt (F-64), marked by hand. */
@Entity(tableName = "debt_payments", indices = [Index(value = ["debtId"])])
data class DebtPaymentEntity(
    @PrimaryKey val id: String,
    val debtId: String,
    val epochDay: Long,
    val amountMinor: Long,
    val note: String?
)

@Dao
interface DebtPaymentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(payment: DebtPaymentEntity)

    @Query("SELECT * FROM debt_payments ORDER BY epochDay")
    fun observeAll(): Flow<List<DebtPaymentEntity>>

    @Query("SELECT * FROM debt_payments WHERE debtId = :debtId ORDER BY epochDay")
    fun observeFor(debtId: String): Flow<List<DebtPaymentEntity>>

    @Query("SELECT * FROM debt_payments")
    suspend fun all(): List<DebtPaymentEntity>

    @Query("DELETE FROM debt_payments WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM debt_payments WHERE debtId = :debtId")
    suspend fun deleteForDebt(debtId: String)

    @Query("DELETE FROM debt_payments")
    suspend fun clear()
}
