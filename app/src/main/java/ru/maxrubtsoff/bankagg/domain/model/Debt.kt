package ru.maxrubtsoff.bankagg.domain.model

import java.time.LocalDate

/** Whose money it is (F-64): «должны мне» counts for the capital, «должен я» against it. */
enum class DebtSide(val sign: Int) { OWED_TO_ME(1), I_OWE(-1) }

/** How often a part is paid; the order is the order in the list. */
enum class RepayPeriod(val periodsPerYear: Int) {
    ONCE(1), DAY(365), WEEK(52), MONTH(12), YEAR(1),
    /** «Без графика»: no plan; only an optional «вернуть до» makes one row at that day. */
    FREE(1)
}

/** How the interest is counted; all of them make a schedule of planned payments. */
enum class InterestMethod { NONE, FLAT, DIFFERENTIATED, ANNUITY, FIXED_TOTAL }

/** [rateBp] (annual, basis points) matters for FLAT/DIFFERENTIATED/ANNUITY, [totalToReturn] only for FIXED_TOTAL. */
data class DebtTerms(
    val method: InterestMethod = InterestMethod.NONE,
    val rateBp: Int = 0,
    val totalToReturn: Money? = null
)

/** A real payment, marked by hand. It holds only the sum; the split into interest and body is counted. */
data class DebtPayment(val id: String, val date: LocalDate, val amount: Money, val note: String? = null)

data class Debt(
    val id: String,
    val side: DebtSide,
    val title: String,
    val counterparty: String?,
    val principal: Money,
    val startDate: LocalDate,
    /** The first planned payment; null — one period after [startDate]. */
    val firstPaymentDate: LocalDate?,
    /** The last payment, or «вернуть до»; null only for [RepayPeriod.FREE]. */
    val endDate: LocalDate?,
    val period: RepayPeriod,
    val terms: DebtTerms,
    val closedAt: LocalDate?,
    val createdAt: Long,
    val payments: List<DebtPayment> = emptyList(),
    /** The sum of one payment as the condition (F-65); null — the term is given by [endDate]. [endDate] is counted from it. */
    val installment: Money? = null
)

/** The term counted from a payment sum (F-65): how many payments and when the last one falls, or why it cannot be counted. */
sealed interface PaymentTerm {
    data class Ok(val count: Int, val end: LocalDate) : PaymentTerm
    /** The payment does not cover the interest of a period: the debt does not shrink. */
    data object TooSmall : PaymentTerm
    /** More than [DebtMath.MAX_PAYMENTS] payments. */
    data object TooMany : PaymentTerm
}

/** One row of the plan: [amount] = [body] + [interest]. */
data class PlannedPayment(val index: Int, val date: LocalDate, val amount: Money, val body: Money, val interest: Money)

/** State of a plan row on a day. ON_TIME/LATE — covered fully, by a payment not later / later than the plan date. */
enum class RowState { ON_TIME, LATE, PARTIAL, DUE, OVERDUE, FUTURE }

data class PlanRow(
    val planned: PlannedPayment,
    val covered: Money,
    /** The date of the payment that covered the row fully; null while it is not. */
    val coveredOn: LocalDate?,
    /** Days of delay: for LATE — until it was covered, for OVERDUE — until the day asked; else 0. */
    val daysLate: Int,
    val state: RowState
)

enum class DebtSort { NEXT_PAYMENT, REMAINING, TITLE }

enum class DebtState { ACTIVE, OVERDUE, REPAID, CLOSED }

data class DebtView(
    val debt: Debt,
    val rows: List<PlanRow>,
    val totalToRepay: Money,
    val paid: Money,
    /** Body + interest still to pay; this is what counts for the capital. */
    val remainingTotal: Money,
    val remainingBody: Money,
    /** The sum of the rows dated up to the day. */
    val plannedToDate: Money,
    /** paid − plannedToDate: plus — ahead of the plan, minus — behind. */
    val aheadBy: Money,
    val overdue: Money,
    val overdueSince: LocalDate?,
    val daysOverdue: Int,
    /** The first row not covered fully (overdue one too); null when nothing is left. */
    val next: PlanRow?,
    val paymentsLeft: Int,
    val overpaid: Money,
    val state: DebtState,
    /** Shares for the bar only, not money. */
    val progress: Float,
    val planProgress: Float
) {
    /** Where the repay is against the plan (no plan — on it). */
    val pace: DebtPace
        get() = when {
            rows.isEmpty() -> DebtPace.ON_PLAN
            aheadBy.minor > 0 -> DebtPace.AHEAD
            aheadBy.minor < 0 -> DebtPace.BEHIND
            else -> DebtPace.ON_PLAN
        }
}

enum class DebtPace { ON_PLAN, AHEAD, BEHIND }

data class DebtSideSummary(
    val side: DebtSide,
    val open: List<DebtView>,
    val archive: List<DebtView>,
    val remainingTotal: Money,
    val overdueTotal: Money,
    val overdueCount: Int
)

data class DebtBoard(val owedToMe: DebtSideSummary, val iOwe: DebtSideSummary) {
    /** The sides that have any debt, open or repaid; an empty side is not shown (U-83). */
    val visibleSides: List<DebtSideSummary>
        get() = listOf(owedToMe, iOwe).filter { it.open.isNotEmpty() || it.archive.isNotEmpty() }

    fun of(side: DebtSide): DebtSideSummary = if (side == DebtSide.OWED_TO_ME) owedToMe else iOwe
}

enum class DebtPaymentError { NOT_POSITIVE, ABOVE_REMAINING }

/** A point of the cumulative line; [fact] is null in the future. */
data class DebtLinePoint(val date: LocalDate, val planned: Money, val fact: Money?)

/** The leading rows of a day grid that are paid in full: shown as one line, opened by a tap. */
data class DebtGridFold(val rows: Int, val from: LocalDate, val to: LocalDate, val paid: Money, val planned: Money)

/** One row of the grid; [cells] has the grid's width, null — an empty slot. */
data class DebtGridRow(val start: LocalDate, val cells: List<PlanRow?>)

/** How the plan against the fact is drawn: a line up to [DebtMath.LINE_MAX] payments, a grid «cell = payment» above. */
sealed interface DebtChart {
    data class Line(val points: List<DebtLinePoint>, val total: Money) : DebtChart
    /** [columns]: DAY — 7 (a week a row), WEEK — 13 (a quarter), MONTH — 12 (a year), YEAR — 10 (a decade). */
    data class Grid(val period: RepayPeriod, val columns: Int, val rows: List<DebtGridRow>, val fold: DebtGridFold? = null) : DebtChart
}
