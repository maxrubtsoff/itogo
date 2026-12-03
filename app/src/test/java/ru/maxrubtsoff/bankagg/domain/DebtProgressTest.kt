package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.DebtChart
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtPace
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtPaymentError
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtSort
import ru.maxrubtsoff.bankagg.domain.model.DebtState
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import ru.maxrubtsoff.bankagg.domain.model.RowState
import java.time.LocalDate

/** Three rows of 1 000 ₽ on 1 Feb, 1 Mar, 1 Apr 2026 unless said otherwise. */
class DebtProgressTest {

    private fun d(m: Int, day: Int) = LocalDate.of(2026, m, day)
    private fun pay(m: Int, day: Int, minor: Long, id: String = "p$m$day") = DebtPayment(id, d(m, day), Money.ofMinor(minor))
    private val diff = debt(principalMinor = 1_200_000L, end = d(3, 1), method = InterestMethod.DIFFERENTIATED, rateBp = 1200)

    @Test fun allocate_fifo_earliestRowFirst_interestThenBody() {
        // First row: 600 000 body + 12 230 interest.
        val dbt = diff.copy(payments = listOf(pay(2, 1, 12_330L)))
        val a = DebtMath.allocate(dbt, d(2, 5))
        assertEquals(12_330L, a.rows[0].covered.minor)
        assertEquals(0L, a.rows[1].covered.minor)
        assertEquals(100L, a.bodyPaid.minor) // interest went first
    }

    @Test fun overpayment_coversNextRows() {
        val rows = DebtMath.view(debt(payments = listOf(pay(2, 1, 250_000L))), d(2, 1)).rows
        assertEquals(RowState.ON_TIME, rows[0].state)
        assertEquals(RowState.ON_TIME, rows[1].state)
        assertEquals(d(2, 1), rows[1].coveredOn)
        assertEquals(50_000L, rows[2].covered.minor)
        assertEquals(RowState.PARTIAL, rows[2].state)
    }

    @Test fun remainingBody_and_remainingTotal() {
        val v = DebtMath.view(diff.copy(payments = listOf(pay(2, 1, 12_330L))), d(2, 5))
        assertEquals(1_200_000L - 100L, v.remainingBody.minor)
        assertEquals(1_217_753L - 12_330L, v.remainingTotal.minor)
        assertEquals(12_330L, v.paid.minor)
    }

    @Test fun overdue_onlyPastRows() {
        val v = DebtMath.view(debt(), d(3, 1))
        assertEquals(RowState.OVERDUE, v.rows[0].state)
        assertEquals(RowState.DUE, v.rows[1].state)
        assertEquals(100_000L, v.overdue.minor)
    }

    @Test fun overdueSince_and_days() {
        val v = DebtMath.view(debt(), d(3, 1))
        assertEquals(d(2, 1), v.overdueSince)
        assertEquals(28, v.daysOverdue)
        assertEquals(DebtState.OVERDUE, v.state)
        assertNull(DebtMath.view(debt(), d(1, 15)).overdueSince)
    }

    @Test fun rowStates_onTime_late_partial_overdue_future() {
        val late = DebtMath.view(debt(payments = listOf(pay(2, 10, 100_000L))), d(3, 10)).rows
        assertEquals(RowState.LATE, late[0].state)
        assertEquals(9, late[0].daysLate)
        assertEquals(RowState.OVERDUE, late[1].state)
        assertEquals(RowState.FUTURE, late[2].state)
        val onTime = DebtMath.view(debt(payments = listOf(pay(2, 1, 100_000L))), d(2, 2)).rows
        assertEquals(RowState.ON_TIME, onTime[0].state)
        val partial = DebtMath.view(debt(payments = listOf(pay(1, 15, 50_000L))), d(1, 20)).rows
        assertEquals(RowState.PARTIAL, partial[0].state)
        // Part-paid and past the date — still overdue.
        assertEquals(RowState.OVERDUE, DebtMath.view(debt(payments = listOf(pay(2, 1, 50_000L))), d(2, 15)).rows[0].state)
    }

    @Test fun aheadBy_plannedToDate_sign() {
        val ahead = DebtMath.view(debt(payments = listOf(pay(2, 1, 150_000L))), d(2, 1))
        assertEquals(100_000L, ahead.plannedToDate.minor)
        assertEquals(50_000L, ahead.aheadBy.minor)
        assertEquals(DebtPace.AHEAD, ahead.pace)
        val behind = DebtMath.view(debt(), d(2, 15))
        assertEquals(-100_000L, behind.aheadBy.minor)
        assertEquals(DebtPace.BEHIND, behind.pace)
    }

    @Test fun paymentError_aboveRemaining_and_notPositive() {
        val dbt = debt(payments = listOf(pay(2, 1, 100_000L, "x")))
        assertEquals(DebtPaymentError.NOT_POSITIVE, DebtMath.paymentError(dbt, Money.ZERO, d(2, 5)))
        assertEquals(DebtPaymentError.ABOVE_REMAINING, DebtMath.paymentError(dbt, Money.ofMinor(200_001L), d(2, 5)))
        assertNull(DebtMath.paymentError(dbt, Money.ofMinor(200_000L), d(2, 5)))
        // Editing a payment: the remainder is counted without it.
        assertNull(DebtMath.paymentError(dbt, Money.ofMinor(300_000L), d(2, 5), ignoring = "x"))
    }

    @Test fun suggestedPayment_isRestOfNextRow() {
        val dbt = debt(payments = listOf(pay(2, 1, 40_000L)))
        assertEquals(60_000L, DebtMath.suggestedPayment(dbt, d(2, 1)).minor)
    }

    @Test fun pastAsPaid_rowsUpToToday() {
        val list = DebtMath.pastAsPaid(debt(), d(3, 1))
        assertEquals(listOf(d(2, 1) to Money.ofMinor(100_000L), d(3, 1) to Money.ofMinor(100_000L)), list)
    }

    @Test fun state_repaid_beatsClosed() {
        val dbt = debt(closedAt = d(2, 20), payments = listOf(pay(2, 1, 300_000L)))
        assertEquals(DebtState.REPAID, DebtMath.view(dbt, d(4, 1)).state)
    }

    @Test fun state_closed() {
        val dbt = debt(closedAt = d(3, 5))
        assertEquals(DebtState.CLOSED, DebtMath.view(dbt, d(3, 10)).state)
        assertEquals(DebtState.OVERDUE, DebtMath.view(dbt, d(3, 4)).state)
    }

    @Test fun sort_threeModes() {
        val a = debt(id = "a", title = "Бета", principalMinor = 100_000L, end = d(5, 1), period = RepayPeriod.ONCE)
        val b = debt(id = "b", title = "альфа", principalMinor = 900_000L, end = d(4, 1), period = RepayPeriod.ONCE)
        val c = debt(id = "c", title = "Гамма", principalMinor = 500_000L, end = d(2, 1), period = RepayPeriod.ONCE) // overdue on 1 Mar
        val views = listOf(a, b, c).map { DebtMath.view(it, d(3, 1)) }
        assertEquals(listOf("c", "b", "a"), DebtMath.sort(views, DebtSort.NEXT_PAYMENT).map { it.debt.id })
        assertEquals(listOf("b", "c", "a"), DebtMath.sort(views, DebtSort.REMAINING).map { it.debt.id })
        assertEquals(listOf("b", "a", "c"), DebtMath.sort(views, DebtSort.TITLE).map { it.debt.id })
    }

    // --- chart ---

    @Test fun chart_upTo24_isLine_planAndFact() {
        val v = DebtMath.view(debt(payments = listOf(pay(2, 1, 100_000L))), d(3, 10))
        val line = DebtMath.chart(v, d(3, 10)) as DebtChart.Line
        assertEquals(4, line.points.size)
        assertEquals(listOf(0L, 100_000L, 200_000L, 300_000L), line.points.map { it.planned.minor })
        assertEquals(listOf(0L, 100_000L, 100_000L, null), line.points.map { it.fact?.minor })
    }

    @Test fun grid_day_weekBy7() {
        val v = DebtMath.view(debt(start = LocalDate.of(2026, 1, 5), end = LocalDate.of(2026, 2, 14), period = RepayPeriod.DAY), d(1, 1))
        assertEquals(40, v.rows.size)
        val g = DebtMath.chart(v, d(1, 1)) as DebtChart.Grid
        assertEquals(7, g.columns)
        assertEquals(6, g.rows.size)
        assertEquals(LocalDate.of(2026, 1, 5), g.rows[0].start)
        assertNull(g.rows[0].cells[0])           // the start day itself is no payment, 6 Jan is Tuesday
        assertEquals(LocalDate.of(2026, 1, 6), g.rows[0].cells[1]!!.planned.date)
        assertEquals(LocalDate.of(2026, 2, 14), g.rows[5].cells[5]!!.planned.date)
        assertEquals(40, g.rows.sumOf { r -> r.cells.count { it != null } })
    }

    @Test fun grid_week_quarterBy13() {
        val v = DebtMath.view(debt(start = LocalDate.of(2026, 1, 1), end = LocalDate.of(2027, 1, 1), period = RepayPeriod.WEEK), d(1, 1))
        val g = DebtMath.chart(v, d(1, 1)) as DebtChart.Grid
        assertEquals(13, g.columns)
        assertEquals(v.rows.size, g.rows.sumOf { r -> r.cells.count { it != null } })
        assertEquals(LocalDate.of(2026, 1, 1), g.rows[0].start)
        assertEquals(LocalDate.of(2026, 4, 1), g.rows[1].start)
    }

    @Test fun grid_month_yearBy12() {
        val v = DebtMath.view(debt(start = LocalDate.of(2026, 1, 1), end = LocalDate.of(2028, 7, 1), period = RepayPeriod.MONTH), d(1, 1))
        assertEquals(30, v.rows.size)
        val g = DebtMath.chart(v, d(1, 1)) as DebtChart.Grid
        assertEquals(12, g.columns)
        assertEquals(3, g.rows.size)
        assertNull(g.rows[0].cells[0])
        assertEquals(LocalDate.of(2026, 2, 1), g.rows[0].cells[1]!!.planned.date)
        assertEquals(LocalDate.of(2028, 7, 1), g.rows[2].cells[6]!!.planned.date)
    }

    @Test fun grid_year_decadeBy10() {
        val v = DebtMath.view(debt(start = LocalDate.of(2000, 1, 1), end = LocalDate.of(2030, 1, 1), period = RepayPeriod.YEAR), d(1, 1))
        assertEquals(30, v.rows.size)
        val g = DebtMath.chart(v, d(1, 1)) as DebtChart.Grid
        assertEquals(10, g.columns)
        assertEquals(4, g.rows.size)
        assertEquals(LocalDate.of(2000, 1, 1), g.rows[0].start)
        assertEquals(LocalDate.of(2001, 1, 1), g.rows[0].cells[1]!!.planned.date)
        assertEquals(LocalDate.of(2030, 1, 1), g.rows[3].cells[0]!!.planned.date)
    }

    @Test fun side_isKept() {
        assertTrue(debt(side = DebtSide.I_OWE).side.sign < 0)
    }

    // --- «Без графика» ---

    @Test fun free_noDeadline_noPlan_neverOverdue() {
        val free = debt(period = RepayPeriod.FREE, end = null, payments = listOf(pay(2, 1, 100_000L)))
        val v = DebtMath.view(free, LocalDate.of(2030, 1, 1))
        assertTrue(v.rows.isEmpty())
        assertEquals(300_000L, v.totalToRepay.minor)
        assertEquals(200_000L, v.remainingTotal.minor)
        assertEquals(200_000L, v.remainingBody.minor)
        assertEquals(0L, v.overdue.minor)
        assertEquals(DebtState.ACTIVE, v.state)
        assertEquals(DebtPace.ON_PLAN, v.pace)
        assertEquals(200_000L, DebtMath.suggestedPayment(free, d(3, 1)).minor)
        assertEquals(DebtPaymentError.ABOVE_REMAINING, DebtMath.paymentError(free, Money.ofMinor(200_001L), d(3, 1)))
        assertEquals(200_000L, DebtMath.capitalValue(listOf(free), d(3, 1)))
    }

    @Test fun free_withDeadline_oneRow_overdueOnlyAfter() {
        val free = debt(period = RepayPeriod.FREE, end = d(3, 1))
        assertEquals(1, DebtMath.view(free, d(2, 1)).rows.size)
        assertEquals(DebtState.ACTIVE, DebtMath.view(free, d(3, 1)).state)
        assertEquals(DebtState.OVERDUE, DebtMath.view(free, d(3, 2)).state)
    }
}
