package ru.maxrubtsoff.bankagg.domain.model

import java.time.LocalDate

enum class DebtDraftError { NO_TITLE, NO_AMOUNT, NO_END, END_BEFORE_START, NO_RATE, RATE_TOO_HIGH, TOTAL_BELOW_PRINCIPAL, NO_PAYMENT, PAYMENT_TOO_SMALL, TOO_MANY_PAYMENTS }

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
    val firstPaymentDate: LocalDate? = null,
    /** F-65: the term is given by the payment sum, [endDate] is counted from it; only for DAY/WEEK/MONTH/YEAR. */
    val byPayment: Boolean = false,
    /** The payment sum as typed; matters only with [byPayment]. */
    val payment: Money? = null
) {
    /** The mode of the payment sum is on (and the period allows it). */
    val paymentMode: Boolean
        get() = byPayment && period != RepayPeriod.ONCE && period != RepayPeriod.FREE

    private fun termTerms() = DebtTerms(method, if (usesRate) rateBp ?: 0 else 0, if (method == InterestMethod.FIXED_TOTAL) totalToReturn else null)

    private fun paymentTerm(): PaymentTerm? =
        if (!paymentMode || principal == null || principal.minor <= 0L || payment == null || payment.minor <= 0L) null
        else DebtMath.termByPayment(principal, startDate, firstPaymentDate, period, termTerms(), payment)

    /**
     * The payment the typed end date makes (F-65), for the form to show as counted: the first row of that schedule
     * (the body for DIFFERENTIATED, where the payment is the body); null while the draft has errors.
     */
    fun paymentFromEnd(): Money? {
        val rows = copy(byPayment = false).toDebt("preview", 0L)?.let { DebtMath.schedule(it) }.orEmpty()
        val first = rows.firstOrNull() ?: return null
        return when (method) {
            InterestMethod.DIFFERENTIATED -> first.body
            // The last row may carry the kopeks of rounding above the others: the payment is the largest row, so it fits the same term.
            InterestMethod.ANNUITY -> Money.ofMinor(rows.maxOf { it.amount.minor })
            else -> first.amount
        }
    }

    /** The last payment: typed, or counted from the payment sum; null while it cannot be counted. */
    fun resolvedEnd(): LocalDate? =
        if (!paymentMode) endDate else (paymentTerm() as? PaymentTerm.Ok)?.end

    private val usesRate: Boolean
        get() = !(period == RepayPeriod.FREE && endDate == null) && method == InterestMethod.FLAT || method == InterestMethod.DIFFERENTIATED || method == InterestMethod.ANNUITY

    fun errors(): Set<DebtDraftError> = buildSet {
        if (title.isBlank()) add(DebtDraftError.NO_TITLE)
        if (principal == null || principal.minor <= 0L) add(DebtDraftError.NO_AMOUNT)
        // One payment on the start day itself is fine, a schedule of parts is not.
        if (paymentMode) {
            if (payment == null || payment.minor <= 0L) add(DebtDraftError.NO_PAYMENT)
        } else if (endDate == null) {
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
        // The rate and the total are checked above: without them the term is not counted.
        if (paymentMode && none { it == DebtDraftError.NO_AMOUNT || it == DebtDraftError.NO_RATE || it == DebtDraftError.RATE_TOO_HIGH || it == DebtDraftError.TOTAL_BELOW_PRINCIPAL || it == DebtDraftError.NO_PAYMENT }) {
            when (paymentTerm()) {
                PaymentTerm.TooSmall -> add(DebtDraftError.PAYMENT_TOO_SMALL)
                PaymentTerm.TooMany -> add(DebtDraftError.TOO_MANY_PAYMENTS)
                else -> Unit
            }
        }
    }

    fun toDebt(id: String, createdAt: Long, payments: List<DebtPayment> = emptyList(), closedAt: LocalDate? = null): Debt? {
        if (errors().isNotEmpty() || principal == null) return null
        return Debt(
            id = id, side = side, title = title.trim(), counterparty = counterparty?.trim()?.takeIf { it.isNotEmpty() },
            principal = principal, startDate = startDate, firstPaymentDate = firstPaymentDate, endDate = resolvedEnd(), period = period,
            terms = DebtTerms(
                method = method,
                rateBp = if (usesRate) rateBp ?: 0 else 0,
                totalToReturn = if (method == InterestMethod.FIXED_TOTAL) totalToReturn else null
            ),
            closedAt = closedAt, createdAt = createdAt, payments = payments,
            installment = if (paymentMode) payment else null
        )
    }

    companion object {
        const val MAX_RATE_BP = 100_000

        fun of(d: Debt) = DebtDraft(
            side = d.side, title = d.title, counterparty = d.counterparty, principal = d.principal,
            startDate = d.startDate, endDate = d.endDate, period = d.period, method = d.terms.method,
            rateBp = d.terms.rateBp.takeIf { it > 0 }, totalToReturn = d.terms.totalToReturn,
            firstPaymentDate = d.firstPaymentDate, byPayment = d.installment != null, payment = d.installment
        )
    }
}
