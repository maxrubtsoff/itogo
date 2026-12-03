package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.Debt
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtTerms
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import java.time.LocalDate

/** Shared builder for the debt tests (F-64). */
internal fun debt(
    principalMinor: Long = 300_000L,
    start: LocalDate = LocalDate.of(2026, 1, 1),
    end: LocalDate? = LocalDate.of(2026, 4, 1),
    period: RepayPeriod = RepayPeriod.MONTH,
    method: InterestMethod = InterestMethod.NONE,
    rateBp: Int = 0,
    total: Long? = null,
    side: DebtSide = DebtSide.OWED_TO_ME,
    first: LocalDate? = null,
    id: String = "d",
    title: String = "Долг",
    closedAt: LocalDate? = null,
    payments: List<ru.maxrubtsoff.bankagg.domain.model.DebtPayment> = emptyList()
) = Debt(
    id = id, side = side, title = title, counterparty = null, principal = Money.ofMinor(principalMinor),
    startDate = start, firstPaymentDate = first, endDate = end, period = period,
    terms = DebtTerms(method, rateBp, total?.let { Money.ofMinor(it) }), closedAt = closedAt, createdAt = start.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), payments = payments
)

class DebtScheduleTest {

    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test fun none_monthly_equalBodies_remainderInLast() {
        val rows = DebtMath.schedule(debt(principalMinor = 1_000_000L))
        assertEquals(listOf(333_333L, 333_333L, 333_334L), rows.map { it.amount.minor })
        assertTrue(rows.all { it.interest.minor == 0L })
    }

    @Test fun once_singleRowAtEnd() {
        val rows = DebtMath.schedule(debt(period = RepayPeriod.ONCE))
        assertEquals(1, rows.size)
        assertEquals(d(2026, 4, 1), rows[0].date)
        assertEquals(300_000L, rows[0].amount.minor)
    }

    @Test fun dates_monthEnd_noDrift() {
        val dates = DebtMath.dates(debt(start = d(2028, 1, 31), end = d(2028, 4, 30)))
        assertEquals(listOf(d(2028, 2, 29), d(2028, 3, 31), d(2028, 4, 30)), dates)
    }

    @Test fun dates_lastIsEnd_whenNotAligned() {
        val dates = DebtMath.dates(debt(end = d(2026, 3, 15)))
        assertEquals(listOf(d(2026, 2, 1), d(2026, 3, 1), d(2026, 3, 15)), dates)
    }

    @Test fun firstPaymentDate_shiftsRows_endStaysLast() {
        val dates = DebtMath.dates(debt(first = d(2026, 1, 15)))
        assertEquals(listOf(d(2026, 1, 15), d(2026, 2, 15), d(2026, 3, 15), d(2026, 4, 1)), dates)
    }

    @Test fun flat_interestOverTerm() {
        val rows = DebtMath.schedule(
            debt(principalMinor = 10_000_000L, end = d(2027, 1, 1), method = InterestMethod.FLAT, rateBp = 1200)
        )
        assertEquals(12, rows.size)
        assertEquals(1_200_000L, rows.sumOf { it.interest.minor })
        assertEquals(10_000_000L, rows.sumOf { it.body.minor })
    }

    @Test fun fixedTotal_spreadsDifference() {
        val rows = DebtMath.schedule(debt(principalMinor = 1_000_000L, method = InterestMethod.FIXED_TOTAL, total = 1_200_000L))
        assertEquals(1_200_000L, rows.sumOf { it.amount.minor })
        assertEquals(200_000L, rows.sumOf { it.interest.minor })
        assertEquals(1_200_000L, DebtMath.totalToRepay(debt(principalMinor = 1_000_000L, method = InterestMethod.FIXED_TOTAL, total = 1_200_000L)).minor)
    }

    @Test fun differentiated_interestOnBalance_actualDays() {
        val rows = DebtMath.schedule(
            debt(principalMinor = 1_200_000L, end = d(2026, 3, 1), method = InterestMethod.DIFFERENTIATED, rateBp = 1200)
        )
        assertEquals(2, rows.size)
        assertEquals(600_000L, rows[0].body.minor)
        assertEquals(12_230L, rows[0].interest.minor) // 1 200 000 · 12% · 31/365
        assertEquals(5_523L, rows[1].interest.minor)  // 600 000 · 12% · 28/365
    }

    @Test fun annuity_equalPayments_lastClosesBalance() {
        val rows = DebtMath.schedule(
            debt(principalMinor = 10_000_000L, end = d(2027, 1, 1), method = InterestMethod.ANNUITY, rateBp = 1200)
        )
        assertEquals(12, rows.size)
        assertTrue(rows.take(11).all { it.amount.minor == 888_488L })
        assertEquals(10_000_000L, rows.sumOf { it.body.minor })
    }

    @Test fun annuity_zeroRate_equalsNone() {
        val a = DebtMath.schedule(debt(principalMinor = 1_000_000L, method = InterestMethod.ANNUITY, rateBp = 0))
        val n = DebtMath.schedule(debt(principalMinor = 1_000_000L))
        assertEquals(n.map { it.amount }, a.map { it.amount })
    }

    @Test fun bodiesSumEqualsPrincipal_allMethods() {
        for (method in InterestMethod.entries) for (period in RepayPeriod.entries) {
            val dbt = debt(
                principalMinor = 1_000_001L, start = d(2026, 1, 31), end = d(2027, 3, 17), period = period,
                method = method, rateBp = 1750, total = 1_300_000L
            )
            val rows = DebtMath.schedule(dbt)
            assertEquals("$method/$period", 1_000_001L, rows.sumOf { it.body.minor })
            assertEquals("$method/$period", dbt.endDate, rows.last().date)
            assertTrue("$method/$period", rows.all { it.amount.minor >= 0 })
        }
    }
}
