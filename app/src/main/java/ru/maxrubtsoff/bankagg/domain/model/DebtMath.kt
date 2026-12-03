package ru.maxrubtsoff.bankagg.domain.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.max
import kotlin.math.min

/**
 * The plan of a debt and the fact against it (F-64). Money is minor units;
 * the interest is counted in BigDecimal and rounded HALF_UP to the kopek, the
 * parts of the principal always add up to the principal exactly.
 */
object DebtMath {

    /** Up to this many payments the plan is a line, above — a grid. */
    const val LINE_MAX = 24

    /** The most payments a payment sum may make (F-65). */
    const val MAX_PAYMENTS = 5000

    private const val SAFETY_ROWS = 40_000
    private val MC = MathContext.DECIMAL128

    // --- plan ---

    private fun step(from: LocalDate, period: RepayPeriod, k: Long): LocalDate = when (period) {
        RepayPeriod.ONCE, RepayPeriod.FREE, RepayPeriod.DAY -> from.plusDays(k)
        RepayPeriod.WEEK -> from.plusWeeks(k)
        RepayPeriod.MONTH -> from.plusMonths(k)
        RepayPeriod.YEAR -> from.plusYears(k)
    }

    /** Where the first payment falls when nobody picked it: one period after the start. */
    fun defaultFirst(start: LocalDate, period: RepayPeriod): LocalDate = step(start, period, 1)

    /** Dates of the planned payments: first one, then one a period, the end date is always the last. */
    fun dates(debt: Debt): List<LocalDate> {
        val end = debt.endDate ?: return emptyList()
        if (debt.period == RepayPeriod.ONCE || debt.period == RepayPeriod.FREE) return listOf(end)
        // Always counted from one anchor, never step by step: no drift after a 31st.
        val base = debt.firstPaymentDate ?: debt.startDate
        val shift = if (debt.firstPaymentDate == null) 1L else 0L
        val out = ArrayList<LocalDate>()
        var k = 0L
        while (out.size < SAFETY_ROWS) {
            val d = step(base, debt.period, k + shift)
            if (!d.isBefore(end)) break
            out += d
            k++
        }
        out += end
        return out
    }

    /** The date of the n-th payment (from 1), counted from one anchor as in [dates]. */
    private fun nthDate(start: LocalDate, first: LocalDate?, period: RepayPeriod, n: Int): LocalDate =
        step(first ?: start, period, (n - 1) + if (first == null) 1L else 0L)

    private fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b

    /**
     * The term for a given payment (F-65). NONE: the payment is the body; DIFFERENTIATED: the body (the interest comes on
     * top); ANNUITY: the whole payment, the balance is run through; FLAT: the whole row, the interest depends on the last
     * date so n is searched; FIXED_TOTAL: the whole row of the agreed total. The last payment is the rest.
     */
    fun termByPayment(
        principal: Money, start: LocalDate, first: LocalDate?, period: RepayPeriod, terms: DebtTerms, payment: Money
    ): PaymentTerm {
        val s = principal.minor
        val pay = payment.minor
        if (s <= 0L || pay <= 0L) return PaymentTerm.TooSmall
        fun ok(n: Int) = PaymentTerm.Ok(n, nthDate(start, first, period, n))
        fun byCount(total: Long): PaymentTerm {
            val n = ceilDiv(total, pay)
            return if (n > MAX_PAYMENTS) PaymentTerm.TooMany else ok(n.toInt())
        }
        val rate = terms.rateBp
        return when (terms.method) {
            InterestMethod.NONE, InterestMethod.DIFFERENTIATED -> byCount(s)
            InterestMethod.FIXED_TOTAL -> byCount(max(s, terms.totalToReturn?.minor ?: s))
            InterestMethod.ANNUITY -> {
                if (rate == 0) return byCount(s)
                val i = BigDecimal(rate).divide(BigDecimal(10_000L * period.periodsPerYear), MC)
                var balance = s
                for (k in 1..MAX_PAYMENTS) {
                    val interest = roundMinor(BigDecimal(balance).multiply(i))
                    if (k == 1 && pay <= interest) return PaymentTerm.TooSmall
                    if (balance + interest <= pay) return ok(k)
                    balance = balance + interest - pay
                }
                PaymentTerm.TooMany
            }
            InterestMethod.FLAT -> {
                if (ceilDiv(s, pay) > MAX_PAYMENTS) return PaymentTerm.TooMany
                var n = max(1L, ceilDiv(s, pay)).toInt()
                while (n <= MAX_PAYMENTS) {
                    val days = max(0L, ChronoUnit.DAYS.between(start, nthDate(start, first, period, n)))
                    if (n.toLong() * pay >= s + interestOf(s, rate, days)) return ok(n)
                    n++
                }
                PaymentTerm.TooSmall
            }
        }
    }

    /** The interest of the first period on the whole sum (F-65): what a payment has to exceed. */
    fun periodInterest(principal: Money, rateBp: Int, period: RepayPeriod): Money =
        Money.ofMinor(BigDecimal(principal.minor).multiply(BigDecimal(rateBp))
            .divide(BigDecimal(10_000L * period.periodsPerYear), 0, RoundingMode.HALF_UP).toLong())

    private fun share(total: Long, n: Int, i: Int): Long {
        val each = total / n
        return if (i == n - 1) total - each * (n - 1) else each
    }

    private fun interestOf(base: Long, rateBp: Int, days: Long): Long =
        BigDecimal(base).multiply(BigDecimal(rateBp)).multiply(BigDecimal(days))
            .divide(BigDecimal(10_000L * 365L), 0, RoundingMode.HALF_UP).toLong()

    private fun roundMinor(v: BigDecimal): Long = v.setScale(0, RoundingMode.HALF_UP).toLong()

    fun schedule(debt: Debt): List<PlannedPayment> {
        val dates = dates(debt)
        val n = dates.size
        if (n == 0) return emptyList()
        val p = debt.principal.minor
        val t = debt.terms
        val rate = t.rateBp
        val termDays = max(0L, ChronoUnit.DAYS.between(debt.startDate, dates.last()))
        // F-65: a payment sum makes every row that sum and the last one the rest.
        val pay = debt.installment?.minor?.takeIf { it > 0L && debt.period != RepayPeriod.ONCE && debt.period != RepayPeriod.FREE }
        val bodies = LongArray(n) { if (pay == null) share(p, n, it) else if (it == n - 1) max(0L, p - pay * (n - 1)) else pay }
        val interests = LongArray(n)
        when (t.method) {
            InterestMethod.NONE -> Unit
            InterestMethod.FLAT, InterestMethod.FIXED_TOTAL -> {
                val total = if (t.method == InterestMethod.FLAT) interestOf(p, rate, termDays)
                else max(0L, (t.totalToReturn?.minor ?: p) - p)
                for (i in 0 until n) interests[i] = share(total, n, i)
                if (pay != null) {
                    var left = p
                    for (i in 0 until n - 1) { bodies[i] = (pay - interests[i]).coerceIn(0L, left); left -= bodies[i] }
                    bodies[n - 1] = left
                }
            }
            InterestMethod.DIFFERENTIATED -> {
                var balance = p
                var prev = debt.startDate
                for (i in 0 until n) {
                    interests[i] = interestOf(balance, rate, max(0L, ChronoUnit.DAYS.between(prev, dates[i])))
                    balance -= bodies[i]
                    prev = dates[i]
                }
            }
            InterestMethod.ANNUITY -> if (rate != 0) {
                val i = if (debt.period == RepayPeriod.ONCE || debt.period == RepayPeriod.FREE) BigDecimal(rate.toLong() * termDays).divide(BigDecimal(10_000L * 365L), MC)
                else BigDecimal(rate).divide(BigDecimal(10_000L * debt.period.periodsPerYear), MC)
                val growth = BigDecimal.ONE.add(i).pow(n, MC)
                val payment = if (i.signum() == 0) BigDecimal(p).divide(BigDecimal(n), MC)
                else BigDecimal(p).multiply(i).divide(BigDecimal.ONE.subtract(BigDecimal.ONE.divide(growth, MC)), MC)
                val a = pay ?: roundMinor(payment)
                var balance = p
                for (k in 0 until n) {
                    val interest = roundMinor(BigDecimal(balance).multiply(i))
                    val body = if (k == n - 1) balance else (a - interest).coerceIn(0L, balance)
                    interests[k] = interest
                    bodies[k] = body
                    balance -= body
                }
            }
        }
        return List(n) { PlannedPayment(it + 1, dates[it], Money.ofMinor(bodies[it] + interests[it]), Money.ofMinor(bodies[it]), Money.ofMinor(interests[it])) }
    }

    fun totalToRepay(debt: Debt): Money = Money.ofMinor(totalOf(debt, schedule(debt)))

    /** Without a plan (no schedule, no deadline) there is only the principal, or the agreed total. */
    private fun totalOf(debt: Debt, plan: List<PlannedPayment>): Long =
        if (plan.isNotEmpty()) plan.sumOf { it.amount.minor }
        else max(debt.principal.minor, debt.terms.totalToReturn?.minor.takeIf { debt.terms.method == InterestMethod.FIXED_TOTAL } ?: 0L)

    fun paid(debt: Debt, asOf: LocalDate): Money =
        Money.ofMinor(debt.payments.filter { !it.date.isAfter(asOf) }.sumOf { it.amount.minor })

    // --- fact against plan ---

    class Allocation(val rows: List<PlanRow>, val bodyPaid: Money, val leftover: Money)

    /** Each payment (up to [asOf]) covers the earliest row not covered yet: interest first, then body; the rest goes on. */
    fun allocate(debt: Debt, asOf: LocalDate): Allocation = allocate(schedule(debt), debt.payments, asOf)

    private fun allocate(plan: List<PlannedPayment>, payments: List<DebtPayment>, asOf: LocalDate): Allocation {
        val covered = LongArray(plan.size)
        val coveredOn = arrayOfNulls<LocalDate>(plan.size)
        var left = 0L
        payments.filter { !it.date.isAfter(asOf) }.sortedBy { it.date }.forEach { pay ->
            var rest = pay.amount.minor
            for (i in plan.indices) {
                if (rest <= 0L) break
                val room = plan[i].amount.minor - covered[i]
                if (room <= 0L) continue
                val take = min(room, rest)
                covered[i] += take
                rest -= take
                if (covered[i] == plan[i].amount.minor) coveredOn[i] = pay.date
            }
            left += max(0L, rest)
        }
        var bodyPaid = 0L
        val rows = plan.mapIndexed { i, pl ->
            bodyPaid += max(0L, covered[i] - pl.interest.minor)
            val full = covered[i] >= pl.amount.minor
            val on = coveredOn[i]
            val late = if (full && on != null && on.isAfter(pl.date)) ChronoUnit.DAYS.between(pl.date, on).toInt() else 0
            val state = when {
                full -> if (late > 0) RowState.LATE else RowState.ON_TIME
                pl.date.isBefore(asOf) -> RowState.OVERDUE
                pl.date == asOf -> RowState.DUE
                covered[i] > 0L -> RowState.PARTIAL
                else -> RowState.FUTURE
            }
            val days = if (state == RowState.OVERDUE) ChronoUnit.DAYS.between(pl.date, asOf).toInt() else late
            PlanRow(pl, Money.ofMinor(covered[i]), on, days, state)
        }
        return Allocation(rows, Money.ofMinor(bodyPaid), Money.ofMinor(left))
    }

    fun remainingTotal(debt: Debt, asOf: LocalDate): Money =
        Money.ofMinor(max(0L, totalToRepay(debt).minor - paid(debt, asOf).minor))

    fun paymentError(debt: Debt, amount: Money, asOf: LocalDate, ignoring: String? = null): DebtPaymentError? {
        if (amount.minor <= 0L) return DebtPaymentError.NOT_POSITIVE
        val others = debt.copy(payments = debt.payments.filter { it.id != ignoring })
        return if (amount.minor > remainingTotal(others, asOf).minor) DebtPaymentError.ABOVE_REMAINING else null
    }

    /** The default sum of a payment: the rest of the first row not covered. */
    fun suggestedPayment(debt: Debt, asOf: LocalDate): Money =
        view(debt, asOf).let { v -> v.next?.let { it.planned.amount - it.covered } ?: v.remainingTotal }

    /** Every row dated up to [today] as a payment of its own sum on its own date (ids are given by the caller). */
    fun pastAsPaid(debt: Debt, today: LocalDate): List<Pair<LocalDate, Money>> =
        schedule(debt).filter { !it.date.isAfter(today) }.map { it.date to it.amount }

    fun view(debt: Debt, asOf: LocalDate): DebtView {
        val plan = schedule(debt)
        val total = totalOf(debt, plan)
        val alloc = allocate(plan, debt.payments, asOf)
        val paid = debt.payments.filter { !it.date.isAfter(asOf) }.sumOf { it.amount.minor }
        val plannedToDate = plan.filter { !it.date.isAfter(asOf) }.sumOf { it.amount.minor }
        val pastSum = plan.filter { it.date.isBefore(asOf) }.sumOf { it.amount.minor }
        val overdue = max(0L, pastSum - paid)
        val since = alloc.rows.firstOrNull { it.state == RowState.OVERDUE }?.planned?.date
        val next = alloc.rows.firstOrNull { it.covered.minor < it.planned.amount.minor }
        val remaining = max(0L, total - paid)
        val state = when {
            paid >= total -> DebtState.REPAID
            debt.closedAt?.let { !it.isAfter(asOf) } == true -> DebtState.CLOSED
            overdue > 0L -> DebtState.OVERDUE
            else -> DebtState.ACTIVE
        }
        fun share(v: Long) = if (total <= 0L) 0f else (v.toFloat() / total).coerceIn(0f, 1f)
        return DebtView(
            debt = debt,
            rows = alloc.rows,
            totalToRepay = Money.ofMinor(total),
            paid = Money.ofMinor(paid),
            remainingTotal = Money.ofMinor(remaining),
            remainingBody = Money.ofMinor(max(0L, debt.principal.minor - if (plan.isEmpty()) paid else alloc.bodyPaid.minor)),
            plannedToDate = Money.ofMinor(plannedToDate),
            aheadBy = Money.ofMinor(paid - plannedToDate),
            overdue = Money.ofMinor(overdue),
            overdueSince = since,
            daysOverdue = since?.let { ChronoUnit.DAYS.between(it, asOf).toInt() } ?: 0,
            next = next,
            paymentsLeft = alloc.rows.count { it.covered.minor < it.planned.amount.minor },
            overpaid = Money.ofMinor(max(0L, paid - total)),
            state = state,
            progress = share(paid),
            planProgress = share(plannedToDate)
        )
    }

    // --- capital ---

    fun isOpen(debt: Debt, day: LocalDate): Boolean =
        !debt.startDate.isAfter(day) && (debt.closedAt == null || debt.closedAt.isAfter(day)) &&
            remainingTotal(debt, day).minor > 0L

    /** Σ sign · remaining (body + interest) over the open debts: «мне» plus, «я» minus. */
    fun capitalValue(debts: List<Debt>, day: LocalDate): Long =
        debts.filter { isOpen(it, day) }.sumOf { it.side.sign * remainingTotal(it, day).minor }

    /** «мне X · я Y», both positive. */
    fun sideTotals(debts: List<Debt>, day: LocalDate): Pair<Long, Long> {
        val open = debts.filter { isOpen(it, day) }
        fun sum(s: DebtSide) = open.filter { it.side == s }.sumOf { remainingTotal(it, day).minor }
        return sum(DebtSide.OWED_TO_ME) to sum(DebtSide.I_OWE)
    }

    // --- lists ---

    fun sort(views: List<DebtView>, by: DebtSort): List<DebtView> = when (by) {
        DebtSort.NEXT_PAYMENT -> views.sortedWith(
            compareBy<DebtView> { it.state != DebtState.OVERDUE }
                .thenBy { it.overdueSince ?: LocalDate.MAX }
                .thenBy { it.next?.planned?.date ?: LocalDate.MAX }
        )
        DebtSort.REMAINING -> views.sortedByDescending { it.remainingTotal.minor }
        DebtSort.TITLE -> views.sortedBy { it.debt.title.lowercase() }
    }

    fun board(debts: List<Debt>, asOf: LocalDate, by: DebtSort = DebtSort.NEXT_PAYMENT): DebtBoard {
        val views = debts.map { view(it, asOf) }
        fun summary(side: DebtSide): DebtSideSummary {
            val mine = views.filter { it.debt.side == side }
            val open = sort(mine.filter { it.state == DebtState.ACTIVE || it.state == DebtState.OVERDUE }, by)
            val archive = mine.filter { it.state == DebtState.REPAID || it.state == DebtState.CLOSED }
                .sortedByDescending { v -> v.debt.closedAt ?: v.debt.payments.maxOfOrNull { it.date } ?: v.debt.startDate }
            return DebtSideSummary(
                side = side, open = open, archive = archive,
                remainingTotal = Money.ofMinor(open.sumOf { it.remainingTotal.minor }),
                overdueTotal = Money.ofMinor(open.sumOf { it.overdue.minor }),
                overdueCount = open.count { it.state == DebtState.OVERDUE }
            )
        }
        return DebtBoard(summary(DebtSide.OWED_TO_ME), summary(DebtSide.I_OWE))
    }

    // --- chart ---

    /** Up to [LINE_MAX] rows — the cumulative line plan/fact, above — the grid «cell = payment». */
    fun chart(view: DebtView, asOf: LocalDate): DebtChart =
        if (view.rows.size <= LINE_MAX) line(view, asOf) else grid(view.rows, view.debt.period)

    fun line(view: DebtView, asOf: LocalDate): DebtChart.Line {
        val pays = view.debt.payments.filter { !it.date.isAfter(asOf) }
        var planned = 0L
        val points = ArrayList<DebtLinePoint>()
        points += DebtLinePoint(view.debt.startDate, Money.ZERO, if (view.debt.startDate.isAfter(asOf)) null else Money.ZERO)
        view.rows.forEach { r ->
            planned += r.planned.amount.minor
            val fact = if (r.planned.date.isAfter(asOf)) null
            else Money.ofMinor(pays.filter { !it.date.isAfter(r.planned.date) }.sumOf { it.amount.minor })
            points += DebtLinePoint(r.planned.date, Money.ofMinor(planned), fact)
        }
        return DebtChart.Line(points, view.totalToRepay)
    }

    fun gridColumns(period: RepayPeriod): Int = when (period) {
        RepayPeriod.DAY -> 7
        RepayPeriod.WEEK -> 13
        RepayPeriod.MONTH, RepayPeriod.ONCE, RepayPeriod.FREE -> 12
        RepayPeriod.YEAR -> 10
    }

    /** The unit (week / quarter / year / decade) of a date as a running number, and the column in it. */
    private fun unitOf(date: LocalDate, period: RepayPeriod): Pair<Long, Int> = when (period) {
        RepayPeriod.DAY -> Math.floorDiv(date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay() - 4, 7L) to (date.dayOfWeek.value - 1)
        RepayPeriod.WEEK -> {
            val q = date.year * 4L + (date.monthValue - 1) / 3
            val start = unitStart(q, period)
            q to min(12, (ChronoUnit.DAYS.between(start, date) / 7).toInt())
        }
        RepayPeriod.MONTH, RepayPeriod.ONCE, RepayPeriod.FREE -> date.year.toLong() to (date.monthValue - 1)
        RepayPeriod.YEAR -> Math.floorDiv(date.year, 10).toLong() to Math.floorMod(date.year, 10)
    }

    private fun unitStart(unit: Long, period: RepayPeriod): LocalDate = when (period) {
        RepayPeriod.DAY -> LocalDate.ofEpochDay(unit * 7 + 4)
        RepayPeriod.WEEK -> LocalDate.of((unit / 4).toInt(), ((unit % 4) * 3 + 1).toInt(), 1)
        RepayPeriod.MONTH, RepayPeriod.ONCE, RepayPeriod.FREE -> LocalDate.of(unit.toInt(), 1, 1)
        RepayPeriod.YEAR -> LocalDate.of((unit * 10).toInt(), 1, 1)
    }

    /**
     * Rows of the grid: a week of 7 days / a quarter of 13 weeks / a year of 12 months /
     * a decade of 10 years; a payment stands in the cell of its date, the empty ones are null.
     * Two payments of one cell (an end date off the step) take the next free one.
     */
    fun grid(rows: List<PlanRow>, period: RepayPeriod): DebtChart.Grid {
        val cols = gridColumns(period)
        if (rows.isEmpty()) return DebtChart.Grid(period, cols, emptyList())
        val first = unitOf(rows.first().planned.date, period).first
        val slots = ArrayList<Int>()
        rows.forEach { r ->
            val (u, c) = unitOf(r.planned.date, period)
            var slot = ((u - first) * cols + c).toInt()
            if (slots.isNotEmpty() && slot <= slots.last()) slot = slots.last() + 1
            slots += slot
        }
        val rowCount = slots.last() / cols + 1
        val cells = Array(rowCount) { arrayOfNulls<PlanRow>(cols) }
        slots.forEachIndexed { i, s -> cells[s / cols][s % cols] = rows[i] }
        val gridRows = List(rowCount) { DebtGridRow(unitStart(first + it, period), cells[it].toList()) }
        return DebtChart.Grid(period, cols, gridRows, fold = if (period == RepayPeriod.DAY) foldOf(gridRows) else null)
    }

    private fun isPaid(r: PlanRow) = r.state == RowState.ON_TIME || r.state == RowState.LATE

    /** Day grid only: the leading weeks all paid in full, but never the whole grid. */
    private fun foldOf(rows: List<DebtGridRow>): DebtGridFold? {
        val n = rows.takeWhile { row -> row.cells.filterNotNull().all(::isPaid) }.size.coerceAtMost(rows.size - 1)
        if (n <= 0) return null
        val cells = rows.take(n).flatMap { it.cells.filterNotNull() }
        if (cells.isEmpty()) return null
        return DebtGridFold(
            rows = n, from = cells.first().planned.date, to = cells.last().planned.date,
            paid = Money.ofMinor(cells.sumOf { it.covered.minor }), planned = Money.ofMinor(cells.sumOf { it.planned.amount.minor })
        )
    }
}
