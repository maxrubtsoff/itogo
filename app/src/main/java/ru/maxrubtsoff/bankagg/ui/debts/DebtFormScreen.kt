package ru.maxrubtsoff.bankagg.ui.debts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.maxrubtsoff.bankagg.domain.model.DebtDraft
import ru.maxrubtsoff.bankagg.domain.model.DebtDraftError
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.InterestMethod
import ru.maxrubtsoff.bankagg.domain.model.Money
import ru.maxrubtsoff.bankagg.domain.model.RateText
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import ru.maxrubtsoff.bankagg.domain.model.RuPlural
import ru.maxrubtsoff.bankagg.ui.common.AmountField
import ru.maxrubtsoff.bankagg.ui.common.BrassButton
import ru.maxrubtsoff.bankagg.ui.common.LocalAmountsHidden
import ru.maxrubtsoff.bankagg.ui.common.MoneyText
import ru.maxrubtsoff.bankagg.ui.common.Panel
import ru.maxrubtsoff.bankagg.ui.common.ScreenHeader
import ru.maxrubtsoff.bankagg.ui.common.SelectRow
import ru.maxrubtsoff.bankagg.ui.common.SlitokChip
import ru.maxrubtsoff.bankagg.ui.common.SlitokTag
import ru.maxrubtsoff.bankagg.ui.common.SlitokDatePicker
import ru.maxrubtsoff.bankagg.ui.common.SlitokField
import ru.maxrubtsoff.bankagg.ui.common.SlitokSwitch
import ru.maxrubtsoff.bankagg.ui.common.SwitchRow
import ru.maxrubtsoff.bankagg.ui.common.aboveKeyboard
import ru.maxrubtsoff.bankagg.ui.deposits.moneyInput
import ru.maxrubtsoff.bankagg.ui.deposits.parseRubles
import ru.maxrubtsoff.bankagg.ui.deposits.rateInput
import ru.maxrubtsoff.bankagg.ui.theme.Amounts
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate

private fun periodTitle(p: RepayPeriod) = when (p) {
    RepayPeriod.ONCE -> "Разом"
    RepayPeriod.DAY -> "Каждый день"
    RepayPeriod.WEEK -> "Каждую неделю"
    RepayPeriod.MONTH -> "Каждый месяц"
    RepayPeriod.YEAR -> "Каждый год"
    RepayPeriod.FREE -> "Без графика"
}

private fun methodTitle(m: InterestMethod) = when (m) {
    InterestMethod.ANNUITY -> "Равными платежами"
    InterestMethod.DIFFERENTIATED -> "Тело поровну"
    InterestMethod.FLAT -> "Простые на сумму"
    InterestMethod.FIXED_TOTAL -> "Сумма сверху"
    InterestMethod.NONE -> ""
}

/** A day to start from when the end date wasn't picked by hand: a term the schedule makes sense over. */
private fun defaultEnd(period: RepayPeriod, start: LocalDate): LocalDate? = when (period) {
    RepayPeriod.FREE -> null
    RepayPeriod.ONCE, RepayPeriod.DAY -> start.plusMonths(1)
    RepayPeriod.WEEK -> start.plusMonths(3)
    RepayPeriod.MONTH -> start.plusYears(1)
    RepayPeriod.YEAR -> start.plusYears(5)
}

/** Which ways of counting interest make sense: for one payment or none the schedule has nothing to level out. */
private fun methodsFor(period: RepayPeriod, hasEnd: Boolean): List<InterestMethod> = when {
    period == RepayPeriod.FREE && !hasEnd -> listOf(InterestMethod.FIXED_TOTAL)
    period == RepayPeriod.ONCE || period == RepayPeriod.FREE -> listOf(InterestMethod.FLAT, InterestMethod.FIXED_TOTAL)
    else -> listOf(InterestMethod.ANNUITY, InterestMethod.DIFFERENTIATED, InterestMethod.FLAT, InterestMethod.FIXED_TOTAL)
}

private enum class Picking { NONE, START, FIRST, END }

/** What the form took last as the term (F-65): the payment sum or the last date; the other one is counted. */
private enum class Lead { PAY, DATE }

/**
 * The form of a debt, new or changed (F-64). What is typed makes the schedule at once: the preview
 * under the form is `DebtMath.schedule` of the draft. The payments already marked stay when a debt is changed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebtFormScreen(vm: DebtsViewModel, id: String?, newSide: DebtSide?, onBack: () -> Unit) {
    val today by vm.date.collectAsStateWithLifecycle()
    val hide = LocalAmountsHidden.current
    var side by remember { mutableStateOf(newSide ?: DebtSide.OWED_TO_ME) }
    var title by remember { mutableStateOf("") }
    var counterparty by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var start by remember { mutableStateOf(today) }
    var period by remember { mutableStateOf(RepayPeriod.MONTH) }
    var first by remember { mutableStateOf<LocalDate?>(null) }
    var end by remember { mutableStateOf<LocalDate?>(defaultEnd(RepayPeriod.MONTH, today)) }
    var endTouched by remember { mutableStateOf(false) }
    var lead by remember { mutableStateOf(Lead.PAY) }
    var payment by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    var interest by remember { mutableStateOf(false) }
    var method by remember { mutableStateOf(InterestMethod.ANNUITY) }
    var rate by remember { mutableStateOf("") }
    var total by remember { mutableStateOf("") }
    var pastPaid by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(Picking.NONE) }
    var rowsOpen by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(id == null) }

    LaunchedEffect(id) {
        val d = id?.let { vm.load(it) } ?: return@LaunchedEffect
        side = d.side; title = d.title; counterparty = d.counterparty; amount = moneyInput(d.principal)
        start = d.startDate; period = d.period; first = d.firstPaymentDate; end = d.endDate; endTouched = true
        lead = if (d.installment != null) Lead.PAY else Lead.DATE
        payment = d.installment?.let { moneyInput(it) }.orEmpty()
        interest = d.terms.method != InterestMethod.NONE
        method = d.terms.method.takeIf { it != InterestMethod.NONE } ?: InterestMethod.ANNUITY
        rate = if (d.terms.rateBp > 0) rateInput(d.terms.rateBp) else ""
        total = d.terms.totalToReturn?.let { moneyInput(it) }.orEmpty()
        loaded = true
    }

    val methods = methodsFor(period, end != null || lead == Lead.PAY)
    val activeMethod = if (!interest) InterestMethod.NONE else if (method in methods) method else methods.first()
    val draft = DebtDraft(
        side = side, title = title, counterparty = counterparty, principal = parseRubles(amount), startDate = start,
        endDate = end, period = period, method = activeMethod, rateBp = RateText.parseBp(rate),
        totalToReturn = parseRubles(total), firstPaymentDate = first.takeIf { period != RepayPeriod.ONCE && period != RepayPeriod.FREE },
        byPayment = lead == Lead.PAY, payment = parseRubles(payment)
    )
    val errors = draft.errors()
    // A payment that cannot make a schedule is said only after a save was tried; before that the preview says it.
    val valid = errors.isEmpty() && loaded
    val canTry = loaded && errors.all { it == DebtDraftError.PAYMENT_TOO_SMALL || it == DebtDraftError.TOO_MANY_PAYMENTS }
    // The payment counted from the last date: the first row of the schedule that date makes.
    val derivedPayment = if (lead == Lead.DATE) remember(draft) { draft.paymentFromEnd()?.let { moneyInput(it).replace('.', ',') }.orEmpty() } else ""
    val resolvedEnd = draft.resolvedEnd()
    val plan = remember(draft) { vm.preview(draft) }
    val pastRows = if (id == null) plan.filter { !it.date.isAfter(today) } else emptyList()

    Scaffold(
        containerColor = Slitok.Bg,
        topBar = { ScreenHeader(DebtText.side(side), onBack) }
    ) { padding ->
        Column(Modifier.fillMaxSize().aboveKeyboard(padding)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                SlitokField(title, { title = it.take(60) }, Modifier.fillMaxWidth(), label = "Название")
                AmountField(amount, { amount = it.take(14) }, Modifier.fillMaxWidth(), unit = "₽", label = "Сумма", placeholder = "0")
                Labeled(if (side == DebtSide.OWED_TO_ME) "Когда дали" else "Когда взял") {
                    SelectRow(DebtText.fieldDate(start, today), "", onClick = { picking = Picking.START })
                }

                Labeled("Как возвращать") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RepayPeriod.entries.forEach { p ->
                            SlitokChip(periodTitle(p), selected = p == period, onClick = {
                                period = p
                                if (p == RepayPeriod.ONCE || p == RepayPeriod.FREE) lead = Lead.DATE
                                first = null
                                if (!endTouched || p == RepayPeriod.FREE) end = defaultEnd(p, start)
                                if (p == RepayPeriod.FREE) endTouched = false
                            })
                        }
                    }
                }

                when (period) {
                    RepayPeriod.ONCE -> Labeled("Вернуть до") { SelectRow(end?.let { DebtText.date(it, today) }, "Выбрать", onClick = { picking = Picking.END }) }
                    RepayPeriod.FREE -> Labeled("Вернуть до (необязательно)") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SelectRow(end?.let { DebtText.date(it, today) }, "Без срока", onClick = { picking = Picking.END }, modifier = Modifier.weight(1f))
                            if (end != null) SlitokChip("Без срока", selected = false, onClick = { end = null; endTouched = false })
                        }
                    }
                    else -> {
                        // Both are fields: the one touched last sets the term, the other is counted and drawn dashed (F-65).
                        AmountField(
                            if (lead == Lead.PAY) payment else derivedPayment, { payment = it.take(14); lead = Lead.PAY; tried = false },
                            Modifier.fillMaxWidth(), unit = "₽",
                            label = if (activeMethod == InterestMethod.DIFFERENTIATED) "Тело платежа" else "Платёж", placeholder = "0",
                            derived = lead == Lead.DATE, error = if (tried && lead == Lead.PAY) DebtText.paymentError(draft) else null
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Labeled("Первый платёж") {
                                    SelectRow((first ?: DebtMath.defaultFirst(start, period)).let { DebtText.shortYear(it) }, "Выбрать", onClick = { picking = Picking.FIRST })
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Labeled("Последний платёж") {
                                    if (lead == Lead.PAY) SelectRow(resolvedEnd?.let { DebtText.shortYear(it) } ?: "—", "—", onClick = { picking = Picking.END }, derived = true)
                                    else SelectRow(end?.let { DebtText.shortYear(it) }, "Выбрать", onClick = { picking = Picking.END })
                                }
                            }
                        }
                    }
                }

                Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
                    Column(Modifier.padding(bottom = if (interest) 16.dp else 0.dp)) {
                        SwitchRow("Проценты", interest, { interest = it })
                        if (interest) Column(Modifier.padding(horizontal = 16.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                methods.forEach { m -> SlitokChip(methodTitle(m), selected = m == activeMethod, onClick = { method = m }) }
                            }
                            if (activeMethod == InterestMethod.FIXED_TOTAL) {
                                AmountField(total, { total = it.take(14) }, Modifier.fillMaxWidth().padding(top = 14.dp), unit = "₽", label = "Вернуть всего", placeholder = "0")
                            } else {
                                AmountField(rate, { rate = it.take(6) }, Modifier.width(200.dp).padding(top = 14.dp), unit = "% год.", label = "Ставка", placeholder = "0")
                            }
                        }
                    }
                }

                if (valid || plan.isNotEmpty() || draft.principal != null) Preview(draft, plan, today, hide, rowsOpen) { rowsOpen = !rowsOpen }

                if (pastRows.isNotEmpty()) Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
                    SwitchRow(
                        "Прошлые платежи уже внесены", pastPaid, { pastPaid = it },
                        hint = "${RuPlural.payments(pastRows.size)} на ${Money.ofMinor(pastRows.sumOf { it.amount.minor }).format()}"
                    )
                }
                Spacer(Modifier.height(0.dp))
            }
            BrassButton(
                onClick = { if (valid) vm.save(draft, id, pastPaid) { onBack() } else tried = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                enabled = canTry
            ) { Text("Сохранить") }
        }
    }

    when (picking) {
        Picking.START -> SlitokDatePicker(start, onPick = { start = it; if (!endTouched) end = defaultEnd(period, it) }, onDismiss = { picking = Picking.NONE })
        Picking.FIRST -> SlitokDatePicker(first ?: start, onPick = { first = it }, onDismiss = { picking = Picking.NONE })
        Picking.END -> SlitokDatePicker(resolvedEnd ?: end ?: start, onPick = { end = it; endTouched = true; lead = Lead.DATE; tried = false }, onDismiss = { picking = Picking.NONE })
        Picking.NONE -> Unit
    }
}

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Slitok.Muted, modifier = Modifier.padding(start = 4.dp))
        content()
    }
}

/** «График»: the headline, what it adds up to, the first three payments and a fold for the rest. */
@Composable
private fun Preview(draft: DebtDraft, plan: List<ru.maxrubtsoff.bankagg.domain.model.PlannedPayment>, today: LocalDate, hide: Boolean, open: Boolean, onToggle: () -> Unit) {
    val issue = DebtText.paymentIssue(draft)
    val (head, sub) = issue ?: DebtText.preview(draft, plan, today)
    Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.radialGradient(listOf(Slitok.RoseTint, Color.Transparent), center = Offset.Zero, radius = 700f))
                .padding(16.dp)
        ) {
            Text("ГРАФИК", style = MaterialTheme.typography.labelSmall, color = Slitok.Muted)
            if (issue == null && (draft.principal == null || plan.isEmpty() && draft.period != RepayPeriod.FREE)) {
                Text("Заполните сумму и даты", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, modifier = Modifier.padding(top = 8.dp))
                return@Column
            }
            MoneyText(head, style = Amounts.Row, modifier = Modifier.padding(top = 8.dp))
            MoneyText(sub, style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, maxLines = 3, modifier = Modifier.padding(top = 6.dp))
            if (plan.size > 1) {
                HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 4.dp), color = Slitok.Line)
                val shown = if (open) plan else plan.take(3)
                shown.forEach { r ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(DebtText.date(r.date, today), style = MaterialTheme.typography.bodyMedium)
                            DebtText.previewSplit(r, hide)?.let { MoneyText(it, style = MaterialTheme.typography.bodySmall, color = Slitok.Muted) }
                        }
                        MoneyText(r.amount.format(), style = Amounts.Small)
                    }
                    HorizontalDivider(color = Slitok.Line)
                }
                if (plan.size > 3) Row(Modifier.fillMaxWidth().height(40.dp).clickable(onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (open) "Скрыть" else "Ещё ${RuPlural.payments(plan.size - 3)}", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = Slitok.Muted, modifier = Modifier.size(18.dp))
                }
                if (plan.size > 3 && !open) {
                    HorizontalDivider(color = Slitok.Line)
                    val last = plan.last()
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(DebtText.date(last.date, today), style = MaterialTheme.typography.bodyMedium)
                                SlitokTag("последний")
                            }
                            DebtText.previewSplit(last, hide)?.let { MoneyText(it, style = MaterialTheme.typography.bodySmall, color = Slitok.Muted) }
                        }
                        MoneyText(last.amount.format(), style = Amounts.Small)
                    }
                }
            }
        }
    }
}
