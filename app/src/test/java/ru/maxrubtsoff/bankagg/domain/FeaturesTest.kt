package ru.maxrubtsoff.bankagg.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.maxrubtsoff.bankagg.domain.model.CapitalPart
import ru.maxrubtsoff.bankagg.domain.model.Feature
import ru.maxrubtsoff.bankagg.domain.model.Features

class FeaturesTest {

    @Test fun noAccounts_noNotifications_butBanksForDeposits() {
        val f = Features(setOf(Feature.DEPOSITS, Feature.CASHBACK))
        assertFalse(f.collectsNotifications)
        assertTrue(f.needsBanks)
        assertTrue(f.showCapital)
        assertEquals(setOf(CapitalPart.DEPOSITS), f.capitalParts)
    }

    @Test fun onlyCashback_noCapitalTab() {
        val f = Features(setOf(Feature.CASHBACK))
        assertFalse(f.showCapital)
        assertTrue(f.showCashback)
    }

    @Test fun onlyCash_noBanks() {
        assertFalse(Features(setOf(Feature.CASH)).needsBanks)
    }

    @Test fun lastSectionStays() {
        val one = Features(setOf(Feature.CASH))
        assertEquals(one, one.toggle(Feature.CASH))
        assertEquals(Features(setOf(Feature.CASH, Feature.CASHBACK)), one.toggle(Feature.CASHBACK))
    }

    @Test fun storedKeys_roundTrip_unknownMeansAll() {
        val f = Features(setOf(Feature.ACCOUNTS, Feature.CURRENCY))
        assertEquals(f, Features.decode(Features.encode(f)))
        assertEquals(Features.ALL, Features.decode(null))
        assertEquals(Features.ALL, Features.decode(setOf("junk")))
    }

    /** F-30: a choice saved before subscriptions existed keeps them on; switching them off is remembered. */
    @Test fun subscriptions_onForOldChoices_offWhenSwitchedOff() {
        assertTrue(Features.decode(setOf("deposits", "cashback")).showSubscriptions)
        val off = Features(setOf(Feature.DEPOSITS))
        assertEquals(off, Features.decode(Features.encode(off)))
        assertFalse(Features.decode(Features.encode(off)).showSubscriptions)
    }

    @Test fun subscriptions_needNotifications_andThePaymentsTab() {
        val f = Features(setOf(Feature.SUBSCRIPTIONS))
        assertTrue(f.collectsNotifications)
        assertTrue(f.showPayments)
        assertFalse(f.showCashback)
    }

    @Test fun keptLabel_allOrCount() {
        assertEquals("Всё", Features.ALL.keptLabel)
        assertEquals("2 из 7", Features(setOf(Feature.DEPOSITS, Feature.CASH)).keptLabel)
    }

    @Test fun debtsOnly_showsPaymentsTab() {
        val f = Features(setOf(Feature.DEBTS))
        assertTrue(f.showDebts)
        assertTrue(f.showPayments)
    }

    @Test fun debts_capitalPart() {
        assertEquals(setOf(CapitalPart.DEBTS), Features(setOf(Feature.DEBTS)).capitalParts)
    }

    /** F-64: a choice saved before debts existed keeps them off. */
    @Test fun decode_savedSetWithoutDebts_keepsDebtsOff() {
        assertFalse(Features.decode(setOf("deposits", "cashback", "subscriptions")).showDebts)
        val on = Features(setOf(Feature.DEPOSITS, Feature.DEBTS))
        assertTrue(Features.decode(Features.encode(on)).showDebts)
    }

    @Test fun decode_null_includesDebts() {
        assertTrue(Features.decode(null).showDebts)
    }

    @Test fun initial_newInstall_allOn_existingInstall_debtsOff() {
        assertTrue(Features.initial(null, existingInstall = false).showDebts)
        val old = Features.initial(null, existingInstall = true)
        assertFalse(old.showDebts)
        assertEquals(Feature.entries.size - 1, old.enabled.size)
        // A saved choice is decoded as it is.
        assertTrue(Features.initial(Features.encode(Features(setOf(Feature.DEBTS, Feature.CASH))), existingInstall = true).showDebts)
    }

    @Test fun partsOnEnable_debtsJoinTheCapital_othersStay() {
        val saved = setOf(CapitalPart.ACCOUNTS, CapitalPart.CASH)
        assertEquals(saved + CapitalPart.DEBTS, Features.partsOnEnable(saved, Feature.DEBTS))
        assertEquals(saved, Features.partsOnEnable(saved, Feature.DEPOSITS))
    }
}
