package ru.maxrubtsoff.bankagg.data.repository.sample

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import ru.maxrubtsoff.bankagg.domain.model.Debt
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.repository.DebtRepository
import java.time.LocalDate

/** In memory, for the sandbox (tour, showcase); starts empty. */
class SampleDebtRepository(debts: List<Debt> = emptyList()) : DebtRepository {

    private val items = MutableStateFlow(debts)

    override fun observeAll(): Flow<List<Debt>> = items

    override fun observe(id: String): Flow<Debt?> = items.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun get(id: String): Debt? = items.value.firstOrNull { it.id == id }

    override suspend fun upsert(debt: Debt) = items.update { list ->
        val old = list.firstOrNull { it.id == debt.id }
        val next = if (old == null) debt else debt.copy(payments = old.payments)
        list.filterNot { it.id == debt.id } + next
    }

    override suspend fun delete(id: String) = items.update { list -> list.filterNot { it.id == id } }

    override suspend fun setClosed(id: String, date: LocalDate?) =
        items.update { list -> list.map { if (it.id == id) it.copy(closedAt = date) else it } }

    override suspend fun addPayment(debtId: String, payment: DebtPayment) = items.update { list ->
        list.map { d -> if (d.id == debtId) d.copy(payments = d.payments.filterNot { it.id == payment.id } + payment) else d }
    }

    override suspend fun deletePayment(paymentId: String) = items.update { list ->
        list.map { d -> d.copy(payments = d.payments.filterNot { it.id == paymentId }) }
    }
}
