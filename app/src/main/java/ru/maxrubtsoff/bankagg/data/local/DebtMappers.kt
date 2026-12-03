package ru.maxrubtsoff.bankagg.data.local

import ru.maxrubtsoff.bankagg.domain.model.Debt
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtTerms
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import java.time.LocalDate

/** An unknown name in the base (a newer copy) does not crash: it falls back to the plainest value. */
fun DebtEntity.toDomain(payments: List<DebtPayment> = emptyList()) = Debt(
    id = id,
    side = DebtSide.entries.firstOrNull { it.name == side } ?: DebtSide.OWED_TO_ME,
    title = title,
    counterparty = counterparty,
    principal = Money.ofMinor(principalMinor),
    startDate = LocalDate.ofEpochDay(startEpochDay),
    firstPaymentDate = firstEpochDay?.let { LocalDate.ofEpochDay(it) },
    endDate = endEpochDay?.let { LocalDate.ofEpochDay(it) },
    period = RepayPeriod.entries.firstOrNull { it.name == period } ?: RepayPeriod.ONCE,
    terms = DebtTerms(
        method = InterestMethod.entries.firstOrNull { it.name == method } ?: InterestMethod.NONE,
        rateBp = rateBp,
        totalToReturn = totalMinor?.let { Money.ofMinor(it) }
    ),
    closedAt = closedEpochDay?.let { LocalDate.ofEpochDay(it) },
    createdAt = createdAt,
    payments = payments,
    installment = paymentMinor?.let { Money.ofMinor(it) }
)

fun Debt.toEntity() = DebtEntity(
    id = id, side = side.name, title = title, counterparty = counterparty,
    principalMinor = principal.minor, startEpochDay = startDate.toEpochDay(), firstEpochDay = firstPaymentDate?.toEpochDay(),
    endEpochDay = endDate?.toEpochDay(), period = period.name, method = terms.method.name, rateBp = terms.rateBp,
    totalMinor = terms.totalToReturn?.minor, closedEpochDay = closedAt?.toEpochDay(), createdAt = createdAt,
    paymentMinor = installment?.minor
)

fun DebtPaymentEntity.toDomain() = DebtPayment(id, LocalDate.ofEpochDay(epochDay), Money.ofMinor(amountMinor), note)

fun DebtPayment.toEntity(debtId: String) = DebtPaymentEntity(id, debtId, date.toEpochDay(), amount.minor, note)
