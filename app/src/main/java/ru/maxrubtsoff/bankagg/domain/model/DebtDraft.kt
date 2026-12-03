package ru.maxrubtsoff.bankagg.domain.model

import java.time.LocalDate

enum class DebtDraftError { NO_TITLE, NO_AMOUNT, NO_END, END_BEFORE_START, NO_RATE, RATE_TOO_HIGH, TOTAL_BELOW_PRINCIPAL }

/** What the form holds; [toDebt] gives the debt once there are no errors, the preview is `DebtMath.schedule` of it. */
data class DebtDraft(
    val side: DebtSide,
    val title: String,
    val counterparty: String?,
    val principal: Money?,
    val startDate: LocalDate,
    /** The last payment / «вернуть до»; may be empty only for «Без графика». */
    val endDate: LocalDate?,
    val period: RepayPeriod,
    val method: InterestMethod,
    /** Annual rate in basis points, as typed. */
    val rateBp: Int?,
    val totalToReturn: Money?,
    val firstPaymentDate: LocalDate? = null
) {
    private val usesRate: Boolean
        get() = !(period == RepayPeriod.FREE && endDate == null) && method == InterestMethod.FLAT || method == InterestMethod.DIFFERENTIATED || method == InterestMethod.ANNUITY

    fun errors(): Set<DebtDraftError> = buildSet {
        if (title.isBlank()) add(DebtDraftError.NO_TITLE)
        if (principal == null || principal.minor <= 0L) add(DebtDraftError.NO_AMOUNT)
        // One payment on the start day itself is fine, a schedule of parts is not.
        if (endDate == null) {
            if (period != RepayPeriod.FREE) add(DebtDraftError.NO_END)
        } else if (endDate.isBefore(startDate) || (endDate == startDate && period != RepayPeriod.ONCE && period != RepayPeriod.FREE)) {
            add(DebtDraftError.END_BEFORE_START)
        }
        // «Без графика» without a deadline has no term to count the interest over.
        if (usesRate && !(period == RepayPeriod.FREE && endDate == null)) {
            if (rateBp == null || rateBp <= 0) add(DebtDraftError.NO_RATE)
            else if (rateBp > MAX_RATE_BP) add(DebtDraftError.RATE_TOO_HIGH)
        }
        if (method == InterestMethod.FIXED_TOTAL && principal != null && principal.minor > 0L &&
            (totalToReturn == null || totalToReturn.minor < principal.minor)
        ) add(DebtDraftError.TOTAL_BELOW_PRINCIPAL)
    }

    fun toDebt(id: String, createdAt: Long, payments: List<DebtPayment> = emptyList(), closedAt: LocalDate? = null): Debt? {
        if (errors().isNotEmpty() || principal == null) return null
        return Debt(
            id = id, side = side, title = title.trim(), counterparty = counterparty?.trim()?.takeIf { it.isNotEmpty() },
            principal = principal, startDate = startDate, firstPaymentDate = firstPaymentDate, endDate = endDate, period = period,
            terms = DebtTerms(
                method = method,
                rateBp = if (usesRate) rateBp ?: 0 else 0,
                totalToReturn = if (method == InterestMethod.FIXED_TOTAL) totalToReturn else null
            ),
            closedAt = closedAt, createdAt = createdAt, payments = payments
        )
    }

    companion object {
        const val MAX_RATE_BP = 100_000

        fun of(d: Debt) = DebtDraft(
            side = d.side, title = d.title, counterparty = d.counterparty, principal = d.principal,
            startDate = d.startDate, endDate = d.endDate, period = d.period, method = d.terms.method,
            rateBp = d.terms.rateBp.takeIf { it > 0 }, totalToReturn = d.terms.totalToReturn,
            firstPaymentDate = d.firstPaymentDate
        )
    }
}
