package ru.maxrubtsoff.bankagg.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.maxrubtsoff.bankagg.domain.model.Debt
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import java.time.LocalDate

/** Debts with their payments (F-64). */
interface DebtRepository {
    fun observeAll(): Flow<List<Debt>>
    fun observe(id: String): Flow<Debt?>
    suspend fun get(id: String): Debt?
    /** Create or change; the payments of the debt are not touched. */
    suspend fun upsert(debt: Debt)
    /** The debt with its payments. */
    suspend fun delete(id: String)
    /** null — back to work. */
    suspend fun setClosed(id: String, date: LocalDate?)
    suspend fun addPayment(debtId: String, payment: DebtPayment)
    suspend fun deletePayment(paymentId: String)
}
