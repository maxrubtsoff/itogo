package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.Feature
import ru.maxrubtsoff.bankagg.domain.model.Features
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.ReminderKind
import ru.maxrubtsoff.bankagg.domain.model.ReminderKinds
import ru.maxrubtsoff.bankagg.domain.model.ReminderSettings
import ru.maxrubtsoff.bankagg.domain.model.Reminders
import ru.maxrubtsoff.bankagg.domain.model.Debt
import java.time.LocalDate

class DebtRemindersTest {

    private val today = LocalDate.of(2026, 2, 1)
    /** One row of 5 000 ₽ on 1 Feb 2026. */
    private val dbt = debt(principalMinor = 500_000L, end = today, title = "X")

    private fun due(
        debts: List<Debt> = listOf(dbt), s: ReminderSettings = ReminderSettings(), hidden: Boolean = false,
        sent: Set<String> = emptySet(), features: Features = Features.ALL
    ) = Reminders.due(today, emptyList(), true, s, hidden, sent, features = features, debts = debts)

    @Test fun debtRow_today_uncovered_reminds_bothSides() {
        val r = due().single()
        assertEquals("Сегодня платёж по долгу „X“ · 5 000 ₽", r.title)
        assertEquals("Мне должны", r.text)
        assertEquals("d", r.debtId)
        assertEquals("debt:d:2026-02-01", r.id)
        assertEquals("Я должен", due(listOf(dbt.copy(side = DebtSide.I_OWE, counterparty = "Петя"))).single().text.substringBefore(" ·"))
        assertEquals("Я должен · Петя", due(listOf(dbt.copy(side = DebtSide.I_OWE, counterparty = "Петя"))).single().text)
    }

    @Test fun debtRow_covered_noReminder() {
        val paid = dbt.copy(payments = listOf(DebtPayment("p", today, Money.ofMinor(500_000L))))
        assertTrue(due(listOf(paid)).isEmpty())
    }

    @Test fun debt_closedOrRepaid_noReminder() {
        assertTrue(due(listOf(dbt.copy(closedAt = today))).isEmpty())
    }

    @Test fun debt_switchOff_noReminder() {
        assertTrue(due(s = ReminderSettings(debts = false)).isEmpty())
    }

    @Test fun debts_featureOff_noReminder() {
        assertTrue(due(features = Features(setOf(Feature.DEPOSITS))).isEmpty())
    }

    @Test fun hidden_amountMasked() {
        assertEquals("Сегодня платёж по долгу „X“ · •••• ₽", due(hidden = true).single().title)
    }

    @Test fun alreadySent_skipped() {
        assertTrue(due(sent = setOf("debt:d:2026-02-01")).isEmpty())
    }

    @Test fun partialRow_remindsRest() {
        val part = dbt.copy(payments = listOf(DebtPayment("p", today.minusDays(5), Money.ofMinor(200_000L))))
        assertEquals("Сегодня платёж по долгу „X“ · 3 000 ₽", due(listOf(part)).single().title)
    }

    @Test fun kinds_withDebts_containPayment() {
        assertTrue(ReminderKind.DEBT_PAYMENT in ReminderKinds.of(Features(setOf(Feature.DEBTS))))
        assertTrue(ReminderKind.DEBT_PAYMENT !in ReminderKinds.of(Features(setOf(Feature.DEPOSITS))))
    }
}
