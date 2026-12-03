package ru.maxrubtsoff.bankagg.ui.debts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtPaymentError
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.ui.common.AmountField
import ru.maxrubtsoff.bankagg.ui.common.BrassButton
import ru.maxrubtsoff.bankagg.ui.common.MoneyText
import ru.maxrubtsoff.bankagg.ui.common.SelectRow
import ru.maxrubtsoff.bankagg.ui.common.SlitokDatePicker
import ru.maxrubtsoff.bankagg.ui.common.SlitokSheet
import ru.maxrubtsoff.bankagg.ui.deposits.moneyInput
import ru.maxrubtsoff.bankagg.ui.deposits.parseRubles
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate

/**
 * «Отметить платёж» (F-64): the sum (the rest of the nearest payment by default), the day (today,
 * not later) and one brass button. [editing] — a payment already marked: the same sheet changes it.
 * [caption] is the quiet line under the title: what the payment is for and what is left.
 */
@Composable
fun DebtPaySheet(
    today: LocalDate,
    suggested: Money,
    caption: String,
    editing: DebtPayment?,
    onSave: (date: LocalDate, amount: Money, onResult: (DebtPaymentError?) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val start = moneyInput(editing?.amount ?: suggested)
    var amount by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(start, androidx.compose.ui.text.TextRange(0, start.length))) }
    var date by remember { mutableStateOf(editing?.date ?: today) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<DebtPaymentError?>(null) }
    val money = parseRubles(amount.text)

    SlitokSheet(onDismiss, imeField = true) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (editing == null) "Отметить платёж" else "Платёж", style = MaterialTheme.typography.titleLarge, color = Slitok.Fg)
            MoneyText(caption, style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted)
        }
        // As the other sheets with a field: it takes focus at once and the sheet keeps room for the keyboard.
        AmountField(
            amount, { amount = it; error = null }, "₽", Modifier.fillMaxWidth().padding(top = 8.dp),
            label = "Сумма", autoFocus = true, placeholder = "0"
        )
        if (error == DebtPaymentError.ABOVE_REMAINING) {
            Text("Больше, чем осталось вернуть", style = MaterialTheme.typography.bodySmall, color = Slitok.Coral, modifier = Modifier.padding(start = 4.dp))
        }
        Text("Дата", style = MaterialTheme.typography.labelMedium, color = Slitok.Muted, modifier = Modifier.padding(start = 4.dp))
        SelectRow(DebtText.fieldDate(date, today), "", onClick = { picking = true })
        BrassButton(
            onClick = { money?.let { m -> onSave(date, m) { e -> if (e == null) onDismiss() else error = e } } },
            modifier = Modifier.fillMaxWidth(),
            enabled = money != null && money.minor > 0
        ) { Text("Сохранить") }
    }
    if (picking) SlitokDatePicker(date, onPick = { date = it }, onDismiss = { picking = false }, latest = today)
}
