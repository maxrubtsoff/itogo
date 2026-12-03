package ru.maxrubtsoff.bankagg.ui.debts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.maxrubtsoff.bankagg.domain.model.DebtChart
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtPayment
import ru.maxrubtsoff.bankagg.domain.model.DebtState
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.DebtView
import ru.maxrubtsoff.bankagg.domain.model.PlanRow
import ru.maxrubtsoff.bankagg.domain.model.RowState
import ru.maxrubtsoff.bankagg.domain.model.RuPlural
import ru.maxrubtsoff.bankagg.ui.common.BrassButton
import ru.maxrubtsoff.bankagg.ui.common.Dot
import ru.maxrubtsoff.bankagg.ui.common.LocalAmountsHidden
import ru.maxrubtsoff.bankagg.ui.common.LongPressMenu
import ru.maxrubtsoff.bankagg.ui.common.MoneyText
import ru.maxrubtsoff.bankagg.ui.common.MoreAction
import ru.maxrubtsoff.bankagg.ui.common.MoreMenu
import ru.maxrubtsoff.bankagg.ui.common.Panel
import ru.maxrubtsoff.bankagg.ui.common.PlanGrid
import ru.maxrubtsoff.bankagg.ui.common.PlanLineChart
import ru.maxrubtsoff.bankagg.ui.common.PlanLineLegend
import ru.maxrubtsoff.bankagg.ui.common.PlanProgressBar
import ru.maxrubtsoff.bankagg.ui.common.ScreenHeader
import ru.maxrubtsoff.bankagg.ui.common.SlitokTag
import ru.maxrubtsoff.bankagg.ui.common.TagTone
import ru.maxrubtsoff.bankagg.ui.theme.Amounts
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate

/**
 * The card of a debt (F-64): what is left and how the repay stands against the plan, the nearest
 * payment with «Отметить», plan against fact (a line up to 24 payments, a grid above), the plan's
 * rows and the payments marked. «⋮»: change, repaid early / back to work, delete (with «Вернуть»).
 */
@Composable
fun DebtDetailScreen(vm: DebtsViewModel, id: String, onEdit: () -> Unit, onBack: () -> Unit) {
    val view by remember(id) { vm.view(id) }.collectAsStateWithLifecycle(initialValue = null)
    val today by vm.date.collectAsStateWithLifecycle()
    var paying by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<DebtPayment?>(null) }
    val v = view

    Scaffold(
        containerColor = Slitok.Bg,
        topBar = {
            ScreenHeader(onBack, actions = {
                if (v != null) MoreMenu(buildList {
                    add(MoreAction("Изменить", Icons.Filled.Edit, onClick = onEdit))
                    if (v.debt.closedAt == null && v.state != DebtState.REPAID) {
                        add(MoreAction("Погашен досрочно", Icons.Filled.CheckCircle, onClick = { vm.close(id) }))
                    } else if (v.debt.closedAt != null) {
                        add(MoreAction("Вернуть в работу", Icons.Filled.Replay, onClick = { vm.reopen(id) }))
                    }
                    add(MoreAction("Удалить", Icons.Filled.DeleteOutline, danger = true, onClick = { vm.delete(id); onBack() }))
                })
            }) {
                if (v != null) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(v.debt.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(DebtText.subtitle(v.debt, today), style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
                }
            }
        }
    ) { padding ->
        if (v == null) return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(0.dp))
            Hero(v, today)
            if (v.debt.closedAt == null && v.state != DebtState.REPAID) NextPanel(v, today) { paying = true }
            if (v.rows.isNotEmpty()) PlanAndFact(v, today)
            if (v.rows.isNotEmpty()) PlanList(v, today)
            if (v.debt.payments.isNotEmpty()) PaymentsList(v, today, onEdit = { editing = it }, onDelete = { vm.deletePayment(id, it) })
            Spacer(Modifier.height(24.dp))
        }
    }

    if (paying && v != null) DebtPaySheet(
        today = today,
        suggested = DebtMath.suggestedPayment(v.debt, today),
        caption = payCaption(v, today, LocalAmountsHidden.current),
        editing = null,
        onSave = { date, amount, result -> vm.savePayment(id, null, date, amount, null, result) },
        onDismiss = { paying = false }
    )
    editing?.let { p ->
        if (v != null) DebtPaySheet(
            today = today, suggested = p.amount,
            caption = "осталось ${v.remainingTotal.format()} из ${v.totalToRepay.format()}",
            editing = p,
            onSave = { date, amount, result -> vm.savePayment(id, p.id, date, amount, p.note, result) },
            onDismiss = { editing = null }
        )
    }
}

/** «за 15 ноября · осталось 7 000 из 10 000». */
private fun payCaption(v: DebtView, today: LocalDate, hide: Boolean): String {
    val next = v.next ?: return "осталось ${v.remainingTotal.format()} из ${v.totalToRepay.format()}"
    val num = { m: ru.maxrubtsoff.bankagg.domain.model.Money -> if (hide) m.format() else DebtText.plain(m) }
    return "за ${DebtText.date(next.planned.date, today)} · осталось ${num(next.planned.amount - next.covered)} из ${num(next.planned.amount)}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(v: DebtView, today: LocalDate) {
    val hide = LocalAmountsHidden.current
    Panel(Modifier.fillMaxWidth(), radius = 22.dp) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.radialGradient(listOf(Slitok.RoseTint, Color.Transparent), center = Offset.Zero, radius = 700f))
                .padding(20.dp)
        ) {
            MoneyText(v.remainingTotal.format(), style = Amounts.Hero)
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
                Text(DebtText.returned(v.debt.side), style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted)
                MoneyText(if (hide) v.paid.format() else DebtText.plain(v.paid), style = Amounts.Small)
                Text("из", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted)
                MoneyText(v.totalToRepay.format(), style = Amounts.Small)
                if (DebtText.hasInterest(v)) Text("с процентами", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted)
            }
            if (v.rows.isNotEmpty()) PlanProgressBar(v.progress, v.planProgress, Slitok.Rose, Modifier.padding(top = 16.dp), thick = true)
            else PlanProgressBar(v.progress, 0f, Slitok.Rose, Modifier.padding(top = 16.dp), thick = true)
            DebtText.pace(v)?.let { line ->
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(if (line.tone == ru.maxrubtsoff.bankagg.domain.model.DebtTone.CORAL) Slitok.Coral else Slitok.Mint)
                    MoneyText(line.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                }
            }
            DebtText.left(v, today)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Slitok.Muted, modifier = Modifier.padding(top = 6.dp)) }
        }
    }
}

@Composable
private fun NextPanel(v: DebtView, today: LocalDate, onMark: () -> Unit) {
    val hide = LocalAmountsHidden.current
    val next = v.next
    if (next == null && v.remainingTotal.minor <= 0L) return
    Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    next?.let { DebtText.date(it.planned.date, today) } ?: v.debt.endDate?.let { "Вернуть до ${DebtText.date(it, today)}" } ?: "Без срока",
                    style = MaterialTheme.typography.bodySmall, color = Slitok.Muted
                )
                MoneyText((next?.let { it.planned.amount - it.covered } ?: v.remainingTotal).format(), style = Amounts.Row)
                if (next != null) {
                    val st = DebtText.rowStatus(next, isNext = true, today = today, hide = hide)
                    val part = if (next.state == RowState.OVERDUE || next.covered.minor > 0L)
                        "из ${if (hide) next.planned.amount.format() else DebtText.plain(next.planned.amount)}" + if (next.state == RowState.OVERDUE) " · просрочен" else ""
                    else st.text
                    MoneyText(part, style = MaterialTheme.typography.bodySmall, color = if (next.state == RowState.OVERDUE) Slitok.Coral else st.tone.color())
                }
            }
            BrassButton(onClick = onMark) { Text("Отметить") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanAndFact(v: DebtView, today: LocalDate) {
    val hide = LocalAmountsHidden.current
    val chart = remember(v, today) { DebtMath.chart(v, today) }
    var picked by remember(v.debt.id) { mutableStateOf<Int?>(null) }
    var foldOpen by remember(v.debt.id) { mutableStateOf(false) }
    val row = v.rows.firstOrNull { it.planned.index == picked } ?: DebtText.focus(v)
    Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("План и факт", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(DebtText.chartMeta(v, chart), style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
            }
            if (chart is DebtChart.Grid && row != null) {
                val (lead, rest) = DebtText.caption(row, today, hide, v.debt.side)
                FlowRow(Modifier.padding(top = 10.dp).heightIn(min = 18.dp)) {
                    MoneyText(lead, style = MaterialTheme.typography.bodyMedium, color = Slitok.Brass2, maxLines = 1)
                    MoneyText(rest, style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, maxLines = 2)
                }
            }
            when (chart) {
                is DebtChart.Line -> {
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("по плану", style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
                            MoneyText(v.plannedToDate.format(), style = Amounts.Small)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(DebtText.returned(v.debt.side), style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
                            MoneyText(v.paid.format(), style = Amounts.Small, color = Slitok.Rose)
                        }
                    }
                    PlanLineChart(v, today, Slitok.Rose, Modifier.padding(top = 12.dp), description = DebtText.pace(v)?.text.orEmpty())
                    PlanLineLegend(Slitok.Rose, Modifier.padding(top = 8.dp))
                }
                is DebtChart.Grid -> PlanGrid(
                    chart, today, Slitok.Rose, row, onSelect = { picked = it.planned.index },
                    modifier = Modifier.padding(top = 6.dp), foldOpen = foldOpen, onToggleFold = { foldOpen = !foldOpen }
                )
            }
        }
    }
}

/** The rows of the plan: the nearest ones and the last paid, the rest behind «Раньше» / «Ещё». */
@Composable
private fun PlanList(v: DebtView, today: LocalDate) {
    val hide = LocalAmountsHidden.current
    var earlier by remember(v.debt.id) { mutableStateOf(false) }
    var later by remember(v.debt.id) { mutableStateOf(false) }
    val rows = v.rows
    val pivot = rows.indexOfFirst { it === v.next }.takeIf { it >= 0 } ?: (rows.size - 1)
    val from = if (earlier) 0 else (pivot - 2).coerceAtLeast(0)
    val to = if (later) rows.size - 1 else (pivot + 2).coerceAtMost(rows.size - 1)
    Column {
        Text("График", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        Column(Modifier.padding(top = 4.dp)) {
            if (from > 0 || earlier && (pivot - 2) > 0) FoldRow("Раньше · ${RuPlural.payments((pivot - 2).coerceAtLeast(0))}", up = earlier) { earlier = !earlier }
            if (from > 0 || earlier) HorizontalDivider(color = Slitok.Line)
            rows.subList(from, to + 1).forEach { r ->
                PlanRowLine(r, isNext = r === v.next, today, hide)
                HorizontalDivider(color = Slitok.Line)
            }
            val more = rows.size - 1 - to
            if (more > 0 || later) FoldRow("Ещё ${RuPlural.payments(if (later) (rows.size - 1 - (pivot + 2)).coerceAtLeast(0) else more)}", up = later) { later = !later }
        }
    }
}

@Composable
private fun FoldRow(text: String, up: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, modifier = Modifier.weight(1f))
        Icon(if (up) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = Slitok.Muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun PlanRowLine(r: PlanRow, isNext: Boolean, today: LocalDate, hide: Boolean) {
    val st = DebtText.rowStatus(r, isNext, today, hide)
    val dot = when (r.state) {
        RowState.ON_TIME -> Slitok.Mint
        RowState.LATE, RowState.DUE -> Slitok.Brass2
        RowState.OVERDUE -> Slitok.Coral
        else -> Slitok.Faint
    }
    val future = r.state == RowState.FUTURE || r.state == RowState.PARTIAL
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Dot(dot)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(DebtText.date(r.planned.date, today), style = MaterialTheme.typography.bodyLarge)
            if (st.text.isNotEmpty()) MoneyText(st.text, style = MaterialTheme.typography.bodySmall, color = st.tone.color())
        }
        if (r.state == RowState.OVERDUE) SlitokTag("просрочен", TagTone.Coral)
        MoneyText(r.planned.amount.format(), style = Amounts.Small, color = if (future) Slitok.Muted else Slitok.Fg, maxLines = 1, softWrap = false)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaymentsList(v: DebtView, today: LocalDate, onEdit: (DebtPayment) -> Unit, onDelete: (DebtPayment) -> Unit) {
    var all by remember(v.debt.id) { mutableStateOf(false) }
    val pays = v.debt.payments.sortedByDescending { it.date }
    val shown = if (all) pays else pays.take(3)
    Column {
        Text("Платежи", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
        Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
            shown.forEach { p ->
                LongPressMenu(items = listOf("Удалить" to { onDelete(p) }), danger = setOf("Удалить")) { onLong ->
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).combinedClickable(onClick = { onEdit(p) }, onLongClick = onLong).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(DebtText.date(p.date, today), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        MoneyText("+" + p.amount.format(), style = Amounts.Small, color = Slitok.Mint)
                    }
                }
                HorizontalDivider(color = Slitok.Line, modifier = Modifier.padding(horizontal = 16.dp))
            }
            if (pays.size > 3) Row(Modifier.fillMaxWidth().height(44.dp).clickable { all = !all }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (all) "Скрыть" else "Ещё ${pays.size - 3}", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, modifier = Modifier.weight(1f))
                Icon(if (all) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = Slitok.Muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}
