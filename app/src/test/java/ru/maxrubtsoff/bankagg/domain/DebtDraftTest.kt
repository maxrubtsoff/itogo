package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.DebtDraft
import ru.maxrubtsoff.bankagg.domain.model.DebtDraftError
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.RateText
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import java.time.LocalDate

class DebtDraftTest {

    private val start = LocalDate.of(2026, 1, 1)
    private val ok = DebtDraft(
        side = DebtSide.OWED_TO_ME, title = "Вася", counterparty = " ", principal = Money.ofMinor(100_000L),
        startDate = start, endDate = start.plusMonths(3), period = RepayPeriod.MONTH,
        method = InterestMethod.NONE, rateBp = null, totalToReturn = null
    )

    @Test fun valid_noErrors() {
        assertTrue(ok.errors().isEmpty())
        assertNull(ok.toDebt("x", 1L)!!.counterparty) // blank is none
    }

    @Test fun errors_eachOne() {
        assertEquals(setOf(DebtDraftError.NO_TITLE), ok.copy(title = " ").errors())
        assertEquals(setOf(DebtDraftError.NO_AMOUNT), ok.copy(principal = null).errors())
        assertEquals(setOf(DebtDraftError.NO_AMOUNT), ok.copy(principal = Money.ZERO).errors())
        assertEquals(setOf(DebtDraftError.END_BEFORE_START), ok.copy(endDate = start.minusDays(1)).errors())
        assertEquals(setOf(DebtDraftError.NO_RATE), ok.copy(method = InterestMethod.ANNUITY).errors())
        assertEquals(setOf(DebtDraftError.RATE_TOO_HIGH), ok.copy(method = InterestMethod.FLAT, rateBp = 100_001).errors())
        assertEquals(
            setOf(DebtDraftError.TOTAL_BELOW_PRINCIPAL),
            ok.copy(method = InterestMethod.FIXED_TOTAL, totalToReturn = Money.ofMinor(99_999L)).errors()
        )
        assertNull(ok.copy(title = "").toDebt("x", 1L))
    }

    @Test fun endEqualsStart_onlyOnce() {
        assertEquals(setOf(DebtDraftError.END_BEFORE_START), ok.copy(endDate = start).errors())
        assertTrue(ok.copy(endDate = start, period = RepayPeriod.ONCE).errors().isEmpty())
    }

    @Test fun roundTrip_of_toDebt() {
        val draft = ok.copy(counterparty = null, method = InterestMethod.ANNUITY, rateBp = 1250, firstPaymentDate = start.plusDays(10))
        val debt = draft.toDebt("id", 5L)!!
        assertEquals(draft, DebtDraft.of(debt))
        assertNotNull(debt.terms)
        assertEquals(1250, debt.terms.rateBp)
    }

    @Test fun rateText() {
        assertEquals(1250, RateText.parseBp("12,5"))
        assertEquals(1250, RateText.parseBp("12.5%"))
        assertNull(RateText.parseBp("abc"))
        assertNull(RateText.parseBp("0"))
        assertNull(RateText.parseBp("100.5"))
    }

    @Test fun free_endIsOptional_otherPeriodsNeedIt() {
        assertTrue(ok.copy(period = RepayPeriod.FREE, endDate = null).errors().isEmpty())
        assertEquals(setOf(DebtDraftError.NO_END), ok.copy(endDate = null).errors())
        // No deadline — no term, so a typed rate is not asked for.
        assertTrue(ok.copy(period = RepayPeriod.FREE, endDate = null, method = InterestMethod.FLAT).errors().isEmpty())
    }
}
