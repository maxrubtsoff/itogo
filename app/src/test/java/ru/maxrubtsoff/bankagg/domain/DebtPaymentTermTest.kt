package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.DebtDraft
import ru.maxrubtsoff.bankagg.domain.model.DebtDraftError
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtTerms
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.PaymentTerm
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import java.time.LocalDate

/** F-65: the term counted from a payment sum. */
class DebtPaymentTermTest {

    private fun rub(v: Long) = Money.ofMinor(v * 100)
    private val start = LocalDate.of(2026, 9, 1)

    private fun draft(
        principal: Long = 11_000_000, pay: Long? = 100_000, method: InterestMethod = InterestMethod.NONE, rateBp: Int? = null,
        period: RepayPeriod = RepayPeriod.MONTH, first: LocalDate? = LocalDate.of(2026, 10, 1), byPayment: Boolean = true,
        total: Money? = null, end: LocalDate? = null
    ) = DebtDraft(
        side = DebtSide.I_OWE, title = "Квартира", counterparty = null, principal = rub(principal), startDate = start, endDate = end,
        period = period, method = method, rateBp = rateBp, totalToReturn = total, firstPaymentDate = first,
        byPayment = byPayment, payment = pay?.let { rub(it) }
    )

    private fun plan(d: DebtDraft) = DebtMath.schedule(d.toDebt("x", 0L)!!)

    @Test fun none_11m_by_100k_month_is_110_payments() {
        val d = draft()
        val rows = plan(d)
        assertEquals(110, rows.size)
        assertTrue(rows.all { it.amount == rub(100_000) })
        assertEquals(rub(11_000_000), Money.ofMinor(rows.sumOf { it.amount.minor }))
        assertEquals(LocalDate.of(2026, 10, 1).plusMonths(109), d.resolvedEnd())
    }

    @Test fun none_remainder_goes_to_last() {
        val rows = plan(draft(principal = 1_050_000))
        assertEquals(11, rows.size)
        assertTrue(rows.dropLast(1).all { it.amount == rub(100_000) })
        assertEquals(rub(50_000), rows.last().amount)
    }

    @Test fun payment_above_principal_is_one_row() {
        val rows = plan(draft(principal = 50_000, pay = 100_000))
        assertEquals(1, rows.size)
        assertEquals(rub(50_000), rows[0].amount)
    }

    @Test fun none_month_end_31_no_drift() {
        val d = draft(first = LocalDate.of(2026, 1, 31), principal = 1_000_000)
        val debt = d.toDebt("x", 0L)!!
        assertEquals(DebtMath.dates(debt).last(), debt.endDate)
        assertEquals(DebtMath.dates(debt).size, DebtMath.schedule(debt).size)
    }

    @Test fun differentiated_body_equals_payment() {
        val rows = plan(draft(principal = 1_050_000, method = InterestMethod.DIFFERENTIATED, rateBp = 900))
        assertEquals(11, rows.size)
        assertTrue(rows.dropLast(1).all { it.body == rub(100_000) })
        assertEquals(rub(50_000), rows.last().body)
        assertEquals(rub(1_050_000), Money.ofMinor(rows.sumOf { it.body.minor }))
        assertTrue(rows[0].interest.minor > rows[1].interest.minor)
    }

    @Test fun annuity_term_matches_schedule() {
        for ((s, r, p) in listOf(Triple(1_000_000L, 1200, 90_000L), Triple(5_000_000L, 900, 70_000L), Triple(300_000L, 2400, 30_000L))) {
            val d = draft(principal = s, pay = p, method = InterestMethod.ANNUITY, rateBp = r)
            val term = DebtMath.termByPayment(rub(s), start, d.firstPaymentDate, RepayPeriod.MONTH, DebtTerms(InterestMethod.ANNUITY, r), rub(p)) as PaymentTerm.Ok
            val rows = plan(d)
            assertEquals(term.count, rows.size)
            assertEquals(term.end, rows.last().date)
            assertTrue(rows.last().amount.minor in 1..rub(p).minor)
            assertTrue(rows.dropLast(1).all { it.amount == rub(p) })
            assertEquals(rub(s), Money.ofMinor(rows.sumOf { it.body.minor }))
        }
    }

    @Test fun annuity_payment_not_above_interest_is_error() {
        // 9 % of 11 000 000 a year is 82 500 a month
        val d = draft(pay = 80_000, method = InterestMethod.ANNUITY, rateBp = 900)
        assertEquals(
            PaymentTerm.TooSmall,
            DebtMath.termByPayment(rub(11_000_000), start, d.firstPaymentDate, RepayPeriod.MONTH, DebtTerms(InterestMethod.ANNUITY, 900), rub(80_000))
        )
        assertTrue(DebtDraftError.PAYMENT_TOO_SMALL in d.errors())
        assertNull(d.toDebt("x", 0L))
        assertEquals("Меньше процентов за месяц — ${rub(82_500).format()}", DebtText.paymentError(d))
        assertEquals("Долг не уменьшается", DebtText.paymentIssue(d)!!.first)
    }

    @Test fun flat_term_converges() {
        val d = draft(principal = 1_000_000, pay = 100_000, method = InterestMethod.FLAT, rateBp = 1000)
        val rows = plan(d)
        val total = rows.sumOf { it.amount.minor }
        assertEquals(rub(1_000_000).minor + rows.sumOf { it.interest.minor }, total)
        assertTrue(rows.dropLast(1).all { it.amount == rub(100_000) })
        assertTrue(rows.last().amount.minor in 1..rub(100_000).minor)
        assertEquals(rub(1_000_000), Money.ofMinor(rows.sumOf { it.body.minor }))
        assertTrue(rows.size >= 11)
    }

    @Test fun flat_small_payment_error() {
        val d = draft(principal = 1_000_000, pay = 1_000, method = InterestMethod.FLAT, rateBp = 3000)
        assertNotNull(d.errors().firstOrNull { it == DebtDraftError.PAYMENT_TOO_SMALL || it == DebtDraftError.TOO_MANY_PAYMENTS })
    }

    @Test fun fixed_total_by_payment() {
        val rows = plan(draft(principal = 1_000_000, pay = 100_000, method = InterestMethod.FIXED_TOTAL, total = rub(1_200_000)))
        assertEquals(12, rows.size)
        assertEquals(rub(1_200_000), Money.ofMinor(rows.sumOf { it.amount.minor }))
        assertEquals(rub(1_000_000), Money.ofMinor(rows.sumOf { it.body.minor }))
    }

    @Test fun too_many_payments_error() {
        val d = draft(principal = 11_000_000, pay = 1_000)
        assertEquals(PaymentTerm.TooMany, DebtMath.termByPayment(rub(11_000_000), start, d.firstPaymentDate, RepayPeriod.MONTH, DebtTerms(), rub(1_000)))
        assertTrue(DebtDraftError.TOO_MANY_PAYMENTS in d.errors())
    }

    @Test fun draft_errors_payment_mode() {
        val empty = draft(pay = null)
        assertTrue(DebtDraftError.NO_PAYMENT in empty.errors())
        assertTrue(DebtDraftError.NO_END !in empty.errors())
        // the old mode asks for the end date as before
        assertTrue(DebtDraftError.NO_END in draft(byPayment = false, end = null).errors())
        // ONCE does not take a payment
        assertTrue(DebtDraftError.NO_PAYMENT !in draft(period = RepayPeriod.ONCE, pay = null, end = LocalDate.of(2027, 1, 1)).errors())
    }

    @Test fun draft_roundtrip_keeps_mode() {
        val debt = draft().toDebt("x", 0L)!!
        assertEquals(rub(100_000), debt.installment)
        val back = DebtDraft.of(debt)
        assertTrue(back.byPayment)
        assertEquals(rub(100_000), back.payment)
        val old = draft(byPayment = false, end = LocalDate.of(2027, 9, 1)).toDebt("x", 0L)!!
        assertNull(old.installment)
        assertTrue(!DebtDraft.of(old).byPayment)
    }

    @Test fun without_installment_schedule_is_unchanged() {
        val d = draft(byPayment = false, end = LocalDate.of(2027, 9, 1), principal = 1_200_000)
        val rows = plan(d)
        assertEquals(12, rows.size)
        assertTrue(rows.all { it.amount == rub(100_000) })
    }

    @Test fun edit_principal_recomputes_end() {
        val debt = draft().toDebt("x", 0L)!!
        val bigger = DebtDraft.of(debt).copy(principal = rub(12_000_000)).toDebt("x", 0L)!!
        assertEquals(120, DebtMath.schedule(bigger).size)
        assertTrue(bigger.endDate!!.isAfter(debt.endDate!!))
    }

    @Test fun draft_error_texts() {
        assertNull(DebtText.paymentError(draft()))
        assertNotNull(DebtText.paymentError(draft(pay = 1_000)))
        assertNotNull(DebtText.paymentIssue(draft(pay = 1_000)))
    }

    @Test fun flat_too_many_payments_is_too_many() {
        val d = draft(principal = 11_000_000, pay = 1_000, method = InterestMethod.FLAT, rateBp = 900)
        assertTrue(DebtDraftError.TOO_MANY_PAYMENTS in d.errors())
    }

    @Test fun payment_from_end_gives_same_term() {
        for (m in listOf(InterestMethod.NONE, InterestMethod.DIFFERENTIATED, InterestMethod.ANNUITY)) {
            val byDate = draft(principal = 1_200_000, byPayment = false, end = LocalDate.of(2027, 9, 1), method = m, rateBp = if (m == InterestMethod.NONE) null else 900)
            val pay = byDate.paymentFromEnd()!!
            val back = byDate.copy(byPayment = true, payment = pay)
            assertEquals(m.name, byDate.endDate, back.resolvedEnd())
        }
        // DIFFERENTIATED shows the body, not the body with interest
        val diff = draft(principal = 1_200_000, byPayment = false, end = LocalDate.of(2027, 9, 1), method = InterestMethod.DIFFERENTIATED, rateBp = 900)
        assertEquals(rub(100_000), diff.paymentFromEnd())
    }

    @Test fun payment_from_end_uneven_division_keeps_term() {
        // 11 000 000 over 104 months, no interest: does not divide evenly
        val end = LocalDate.of(2026, 10, 1).plusMonths(103)
        val none = draft(byPayment = false, end = end)
        assertEquals(104, plan(none).size)
        val back = none.copy(byPayment = true, payment = none.paymentFromEnd())
        assertEquals(104, plan(back).size)
        assertEquals(end, back.resolvedEnd())
        for (m in listOf(InterestMethod.DIFFERENTIATED, InterestMethod.FLAT)) {
            val d = draft(principal = 1_000_007, byPayment = false, end = LocalDate.of(2027, 7, 1), method = m, rateBp = 1000)
            val n = plan(d).size
            val again = d.copy(byPayment = true, payment = d.paymentFromEnd())
            assertTrue(m.name, plan(again).size <= n)
            assertTrue(m.name, !again.resolvedEnd()!!.isAfter(d.endDate!!))
        }
    }
}
