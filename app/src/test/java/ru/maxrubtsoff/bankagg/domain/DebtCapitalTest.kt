package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.CapitalCalculator
import ru.maxrubtsoff.bankagg.domain.model.CapitalPart
import ru.maxrubtsoff.bankagg.domain.model.CapitalReconstruction
import ru.maxrubtsoff.bankagg.domain.model.CashBalance
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtSort
import ru.maxrubtsoff.bankagg.domain.model.DebtState
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import java.time.LocalDate
import java.time.ZoneId

class DebtCapitalTest {

    private fun d(m: Int, day: Int) = LocalDate.of(2026, m, day)

    @Test fun owedToMe_plus_iOwe_minus() {
        val mine = debt(id = "a", principalMinor = 500_000L)
        val his = debt(id = "b", principalMinor = 200_000L, side = DebtSide.I_OWE)
        assertEquals(300_000L, DebtMath.capitalValue(listOf(mine, his), d(1, 10)))
    }

    @Test fun closed_outOfCapital_fromCloseDay() {
        val c = debt(closedAt = d(3, 1))
        assertEquals(300_000L, DebtMath.capitalValue(listOf(c), d(2, 28)))
        assertEquals(0L, DebtMath.capitalValue(listOf(c), d(3, 1)))
    }

    @Test fun notStarted_outOfCapital() {
        assertEquals(0L, DebtMath.capitalValue(listOf(debt()), LocalDate.of(2025, 12, 31)))
        assertFalse(DebtMath.isOpen(debt(), LocalDate.of(2025, 12, 31)))
    }

    @Test fun interest_inCapital() {
        val a = debt(principalMinor = 10_000_000L, end = LocalDate.of(2027, 1, 1), method = InterestMethod.ANNUITY, rateBp = 1200)
        val plan = DebtMath.schedule(a).sumOf { it.amount.minor }
        assertTrue(plan > 10_000_000L)
        assertEquals(plan, DebtMath.capitalValue(listOf(a), d(1, 2)))
    }

    @Test fun fixedTotal_capitalIsTotalMinusPaid() {
        val f = debt(
            principalMinor = 1_000_000L, method = InterestMethod.FIXED_TOTAL, total = 1_200_000L,
            payments = listOf(DebtPayment("p", d(2, 1), Money.ofMinor(500_000L)))
        )
        assertEquals(700_000L, DebtMath.capitalValue(listOf(f), d(2, 2)))
    }

    @Test fun sideTotals() {
        val list = listOf(
            debt(id = "a", principalMinor = 500_000L), debt(id = "b", principalMinor = 100_000L),
            debt(id = "c", principalMinor = 200_000L, side = DebtSide.I_OWE)
        )
        assertEquals(600_000L to 200_000L, DebtMath.sideTotals(list, d(1, 10)))
    }

    @Test fun calculator_debtsPart_includedOnlyWhenSelected() {
        val list = listOf(debt(principalMinor = 400_000L, side = DebtSide.I_OWE))
        val day = d(1, 10)
        val with = CapitalCalculator.compute(emptyList(), emptyList(), emptyList(), emptyList(), null, setOf(CapitalPart.DEBTS), day, debts = list)
        val without = CapitalCalculator.compute(emptyList(), emptyList(), emptyList(), emptyList(), null, setOf(CapitalPart.CASH), day, debts = list)
        assertEquals(-400_000L, with.totalMinor)
        assertEquals(0L, without.totalMinor)
        val part = without.part(CapitalPart.DEBTS)
        assertEquals(-400_000L, part.valueMinor)
        assertTrue(part.hasData)
        assertFalse(part.included)
        assertEquals(1, with.openDebts.size)
    }

    @Test fun reconstruction_debtsByDay() {
        val zone = ZoneId.of("UTC")
        val list = listOf(debt(principalMinor = 300_000L, closedAt = d(3, 1)))
        val points = CapitalReconstruction.build(
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), CashBalance(Money.ofMinor(1L), 1L),
            setOf(CapitalPart.DEBTS), d(3, 5), zone, debts = list
        )
        fun on(day: LocalDate) = points.first { it.date == day }.parts[CapitalPart.DEBTS]
        assertEquals(300_000L, on(d(2, 20)))
        assertEquals(0L, on(d(3, 2)))
    }

    // --- board ---

    @Test fun board_overdueFirst_thenNextDue() {
        val late = debt(id = "late", end = d(2, 1), period = ru.maxrubtsoff.bankagg.domain.model.RepayPeriod.ONCE)
        val soon = debt(id = "soon", end = d(3, 20), period = ru.maxrubtsoff.bankagg.domain.model.RepayPeriod.ONCE)
        val far = debt(id = "far", end = d(6, 1), period = ru.maxrubtsoff.bankagg.domain.model.RepayPeriod.ONCE)
        val b = DebtMath.board(listOf(far, soon, late), d(3, 1))
        assertEquals(listOf("late", "soon", "far"), b.owedToMe.open.map { it.debt.id })
        assertEquals(1, b.owedToMe.overdueCount)
        assertEquals(300_000L, b.owedToMe.overdueTotal.minor)
        assertEquals(900_000L, b.owedToMe.remainingTotal.minor)
        assertTrue(b.iOwe.open.isEmpty())
    }

    @Test fun board_visibleSides_onlyWithDebts() {
        assertEquals(emptyList<Any>(), DebtMath.board(emptyList(), d(3, 1)).visibleSides)
        val b = DebtMath.board(listOf(debt(id = "a")), d(3, 1))
        assertEquals(listOf(DebtSide.OWED_TO_ME), b.visibleSides.map { it.side })
        val repaid = debt(id = "r", payments = listOf(DebtPayment("p", d(2, 1), Money.ofMinor(300_000L))))
        assertEquals(1, DebtMath.board(listOf(repaid), d(3, 10)).visibleSides.size)
    }

    @Test fun board_archive_repaidAndClosed() {
        val repaid = debt(id = "r", payments = listOf(DebtPayment("p", d(2, 1), Money.ofMinor(300_000L))))
        val closed = debt(id = "c", closedAt = d(3, 5))
        val open = debt(id = "o")
        val b = DebtMath.board(listOf(repaid, closed, open), d(3, 10), DebtSort.NEXT_PAYMENT)
        assertEquals(listOf("o"), b.owedToMe.open.map { it.debt.id })
        assertEquals(listOf("c", "r"), b.owedToMe.archive.map { it.debt.id })
        assertEquals(DebtState.CLOSED, b.owedToMe.archive[0].state)
    }

    /** Money lent or taken on a later date is still on the account: the debt is out of the capital until that day, in it from that day (no double count). */
    @Test fun futureDated_outUntilTheIssueDay_inFromIt() {
        val late = debt(principalMinor = 400_000L, side = DebtSide.I_OWE, start = d(3, 4), end = d(8, 4))
        assertEquals(0L, DebtMath.capitalValue(listOf(late), d(3, 3)))
        assertEquals(-400_000L, DebtMath.capitalValue(listOf(late), d(3, 4)))
        val before = CapitalCalculator.compute(emptyList(), emptyList(), emptyList(), emptyList(), null, setOf(CapitalPart.DEBTS), d(3, 3), debts = listOf(late))
        assertEquals(0L, before.totalMinor)
        assertFalse(before.part(CapitalPart.DEBTS).hasData)
    }
}
