package ru.maxrubtsoff.bankagg.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import ru.maxrubtsoff.bankagg.data.local.DebtDao
import ru.maxrubtsoff.bankagg.data.local.DebtEntity
import ru.maxrubtsoff.bankagg.data.local.DebtPaymentDao
import ru.maxrubtsoff.bankagg.data.local.DebtPaymentEntity
import ru.maxrubtsoff.bankagg.data.local.toDomain
import ru.maxrubtsoff.bankagg.data.local.toEntity
import ru.maxrubtsoff.bankagg.domain.model.Debt
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.repository.DebtRepository
import java.time.LocalDate

class DebtRepositoryImpl(
    private val dao: DebtDao,
    private val payments: DebtPaymentDao
) : DebtRepository {

    private fun join(list: List<DebtEntity>, pays: List<DebtPaymentEntity>): List<Debt> {
        val byDebt = pays.groupBy { it.debtId }
        return list.map { e -> e.toDomain(byDebt[e.id].orEmpty().map { it.toDomain() }) }
    }

    override fun observeAll(): Flow<List<Debt>> =
        combine(dao.observeAll(), payments.observeAll()) { list, pays -> join(list, pays) }

    override fun observe(id: String): Flow<Debt?> =
        combine(dao.observe(id), payments.observeFor(id)) { e, pays -> e?.toDomain(pays.map { it.toDomain() }) }

    override suspend fun get(id: String): Debt? =
        dao.get(id)?.let { e -> e.toDomain(payments.all().filter { it.debtId == id }.map { it.toDomain() }) }

    override suspend fun upsert(debt: Debt) = dao.upsert(debt.toEntity())

    override suspend fun delete(id: String) {
        dao.deleteById(id)
        payments.deleteForDebt(id)
    }

    override suspend fun setClosed(id: String, date: LocalDate?) = dao.setClosed(id, date?.toEpochDay())

    override suspend fun addPayment(debtId: String, payment: DebtPayment) = payments.upsert(payment.toEntity(debtId))

    override suspend fun deletePayment(paymentId: String) = payments.deleteById(paymentId)
}
