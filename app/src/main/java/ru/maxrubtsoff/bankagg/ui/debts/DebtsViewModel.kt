package ru.maxrubtsoff.bankagg.ui.debts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.maxrubtsoff.bankagg.domain.model.Debt
import ru.maxrubtsoff.bankagg.domain.model.DebtBoard
import ru.maxrubtsoff.bankagg.domain.model.DebtDraft
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtPaymentError
import ru.maxrubtsoff.bankagg.domain.model.DebtSort
import ru.maxrubtsoff.bankagg.domain.model.DebtView
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.PlannedPayment
import ru.maxrubtsoff.bankagg.domain.model.SortOrder
import ru.maxrubtsoff.bankagg.domain.repository.DebtRepository
import ru.maxrubtsoff.bankagg.domain.repository.Today
import ru.maxrubtsoff.bankagg.ui.common.UndoCenter
import java.time.LocalDate
import java.util.UUID

/** Debts (F-64): the list of both sides, one card, the form and the payments. All the counting is in `DebtMath`. */
class DebtsViewModel(
    private val debts: DebtRepository,
    private val today: Today,
    private val undo: UndoCenter
) : ViewModel() {

    val date: StateFlow<LocalDate> get() = today.date

    /** The sort of the list, kept while the app lives. */
    val order = MutableStateFlow(SortOrder(DebtSort.NEXT_PAYMENT))

    val board: StateFlow<DebtBoard?> =
        combine(debts.observeAll(), today.date, order) { all, day, o ->
            val b = DebtMath.board(all, day, o.sort)
            if (!o.reversed) b else b.copy(
                owedToMe = b.owedToMe.copy(open = b.owedToMe.open.reversed()),
                iOwe = b.iOwe.copy(open = b.iOwe.open.reversed())
            )
        }.stateIn<DebtBoard?>(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun pickSort(sort: DebtSort) = order.update { it.pick(sort) }

    fun flipSort() = order.update { it.flipped() }

    fun view(id: String): Flow<DebtView?> =
        combine(debts.observe(id), today.date) { d, day -> d?.let { DebtMath.view(it, day) } }

    /** The schedule of a form, as typed; empty while the form has errors. */
    fun preview(draft: DebtDraft): List<PlannedPayment> =
        draft.toDebt("preview", 0L)?.let { DebtMath.schedule(it) }.orEmpty()

    suspend fun load(id: String): Debt? = debts.get(id)

    /** Saves a new debt or the changes of [id]; with [pastPaid] the rows up to today are marked as paid. */
    fun save(draft: DebtDraft, id: String?, pastPaid: Boolean, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val old = id?.let { debts.get(it) }
            val newId = old?.id ?: UUID.randomUUID().toString()
            val debt = draft.toDebt(
                newId, old?.createdAt ?: System.currentTimeMillis(), old?.payments.orEmpty(), old?.closedAt
            ) ?: return@launch
            debts.upsert(debt)
            if (old == null && pastPaid) {
                DebtMath.pastAsPaid(debt, today.date.value).forEach { (day, sum) ->
                    debts.addPayment(newId, DebtPayment(UUID.randomUUID().toString(), day, sum))
                }
            }
            onDone(newId)
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            val debt = debts.get(id) ?: return@launch
            debts.delete(id)
            undo.offer("Долг удалён", restore = {
                debts.upsert(debt)
                debt.payments.forEach { debts.addPayment(debt.id, it) }
            })
        }
    }

    /** «Погашен досрочно»: out of the capital and into the archive from today. */
    fun close(id: String) {
        viewModelScope.launch {
            debts.setClosed(id, today.date.value)
            undo.say("Долг закрыт")
        }
    }

    fun reopen(id: String) {
        viewModelScope.launch { debts.setClosed(id, null) }
    }

    /**
     * A payment, new ([paymentId] null) or changed. Above the rest of the debt it is not saved:
     * [onResult] gets the reason, null when saved.
     */
    fun savePayment(debtId: String, paymentId: String?, date: LocalDate, amount: Money, note: String?, onResult: (DebtPaymentError?) -> Unit) {
        viewModelScope.launch {
            val debt = debts.get(debtId) ?: return@launch
            val error = DebtMath.paymentError(debt, amount, today.date.value, ignoring = paymentId)
            if (error == null) {
                debts.addPayment(debtId, DebtPayment(paymentId ?: UUID.randomUUID().toString(), date, amount, note?.trim()?.takeIf { it.isNotEmpty() }))
            }
            onResult(error)
        }
    }

    fun deletePayment(debtId: String, payment: DebtPayment) {
        viewModelScope.launch {
            debts.deletePayment(payment.id)
            undo.offer("Платёж удалён", restore = { debts.addPayment(debtId, payment) })
        }
    }
}
