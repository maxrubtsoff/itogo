package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.DebtChart
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.DebtTone
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import java.time.LocalDate

class DebtTextTest {

    private fun d(m: Int, day: Int) = LocalDate.of(2026, m, day)
    private fun pay(m: Int, day: Int, minor: Long) = DebtPayment("p$m$day", d(m, day), Money.ofMinor(minor))
    private val nb = " "

    @Test fun listSub_overdue_next_once() {
        val over = DebtMath.view(debt(), d(3, 1))
        assertEquals("Просрочен 1${nb}000 · 28 дней", DebtText.listSub(over, d(3, 1)).text)
        assertEquals(DebtTone.CORAL, DebtText.listSub(over, d(3, 1)).tone)
        assertEquals("1 фев · 1${nb}000", DebtText.listSub(DebtMath.view(debt(), d(1, 10)), d(1, 10)).text)
        assertEquals("разом · до 1 апр", DebtText.listSub(DebtMath.view(debt(period = RepayPeriod.ONCE), d(1, 10)), d(1, 10)).text)
    }

    @Test fun pace_behindAheadOnPlan() {
        val behind = DebtText.pace(DebtMath.view(debt(side = DebtSide.I_OWE), d(2, 15)))!!
        assertEquals(DebtTone.CORAL, behind.tone)
        assertEquals("Отстаю на 1${nb}000${nb}₽ · просрочка 14 дней", behind.text)
        assertEquals("Опережает на 500${nb}₽", DebtText.pace(DebtMath.view(debt(payments = listOf(pay(2, 1, 150_000L))), d(2, 1)))!!.text)
        assertEquals("По графику", DebtText.pace(DebtMath.view(debt(), d(1, 10)))!!.text)
        assertNull(DebtText.pace(DebtMath.view(debt(period = RepayPeriod.FREE, end = null), d(1, 10))))
    }

    @Test fun caption_overdue_partial() {
        val r = DebtMath.view(debt(payments = listOf(pay(2, 1, 40_000L))), d(2, 20)).rows[0]
        assertEquals("1 февраля" to " · 1${nb}000${nb}₽ · пришло 400 · просрочен", DebtText.caption(r, d(2, 20)))
    }

    @Test fun dayGrid_foldsPaidLeadingWeeks() {
        val dbt = debt(start = LocalDate.of(2026, 1, 5), end = LocalDate.of(2026, 2, 14), period = RepayPeriod.DAY, principalMinor = 40_000L)
        val paid = (6..31).map { pay(1, it, 1_000L) } // Jan 6..31, all in time
        val v = DebtMath.view(dbt.copy(payments = paid), LocalDate.of(2026, 2, 3))
        val g = DebtMath.chart(v, LocalDate.of(2026, 2, 3)) as DebtChart.Grid
        assertNotNull(g.fold)
        assertEquals(3, g.fold!!.rows) // weeks of 5, 12, 19 Jan; the 26th still has 1 Feb to pay
    }

    @Test fun caption_iOwe_paidWords() {
        val partial = DebtMath.view(debt(side = DebtSide.I_OWE, payments = listOf(pay(2, 1, 40_000L))), d(2, 20)).rows[0]
        assertEquals(" · 1${nb}000${nb}₽ · заплатил 400 · просрочен", DebtText.caption(partial, d(2, 20), side = DebtSide.I_OWE).second)
        val none = DebtMath.view(debt(side = DebtSide.I_OWE), d(2, 20)).rows[0]
        assertEquals(" · 1${nb}000${nb}₽ · не заплатил · просрочен", DebtText.caption(none, d(2, 20), side = DebtSide.I_OWE).second)
    }
}
