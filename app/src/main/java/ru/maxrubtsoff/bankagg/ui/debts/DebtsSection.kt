package ru.maxrubtsoff.bankagg.ui.debts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.maxrubtsoff.bankagg.domain.model.CapitalPart
import ru.maxrubtsoff.bankagg.domain.model.DebtSide
import ru.maxrubtsoff.bankagg.domain.model.DebtSideSummary
import ru.maxrubtsoff.bankagg.domain.model.DebtSort
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.RuPlural
import ru.maxrubtsoff.bankagg.domain.model.SortOrder
import ru.maxrubtsoff.bankagg.ui.capital.signedRub
import androidx.compose.ui.unit.sp
import ru.maxrubtsoff.bankagg.ui.common.AmountText
import ru.maxrubtsoff.bankagg.ui.common.BrassButton
import ru.maxrubtsoff.bankagg.ui.common.LocalAmountsHidden
import ru.maxrubtsoff.bankagg.ui.common.MoneyText
import ru.maxrubtsoff.bankagg.ui.common.Panel
import ru.maxrubtsoff.bankagg.ui.common.SectionActions
import ru.maxrubtsoff.bankagg.ui.common.SlitokSheet
import ru.maxrubtsoff.bankagg.ui.common.SortControl
import ru.maxrubtsoff.bankagg.ui.common.SortSheet
import ru.maxrubtsoff.bankagg.ui.common.TileButton
import ru.maxrubtsoff.bankagg.ui.common.rememberTabScrollState
import ru.maxrubtsoff.bankagg.ui.overview.CapitalPartArt
import ru.maxrubtsoff.bankagg.ui.theme.Amounts
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate

private fun sortTitle(s: DebtSort) = when (s) {
    DebtSort.NEXT_PAYMENT -> "Ближайший"
    DebtSort.REMAINING -> "Остаток"
    DebtSort.TITLE -> "Название"
}

private fun orderLabel(o: SortOrder<DebtSort>) = when (o.sort) {
    DebtSort.NEXT_PAYMENT -> if (o.reversed) "сначала дальние" else "сначала ближайшие"
    DebtSort.REMAINING -> if (o.reversed) "от меньшего" else "от большего"
    DebtSort.TITLE -> if (o.reversed) "Я — А" else "А — Я"
}

/**
 * «Долги» in the «Платежи» tab (F-64): the actions row, the two sides in one plate, the
 * groups «Мне должны» / «Я должен» (overdue first), the repaid ones folded at the end.
 */
@Composable
fun DebtsSection(vm: DebtsViewModel, onOpen: (String) -> Unit, onCreate: (DebtSide) -> Unit) {
    val board by vm.board.collectAsStateWithLifecycle()
    val order by vm.order.collectAsStateWithLifecycle()
    val today by vm.date.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf(false) }
    var archiveOpen by remember { mutableStateOf(false) }
    val b = board ?: return
    val openCount = b.owedToMe.open.size + b.iOwe.open.size
    val archive = b.owedToMe.archive + b.iOwe.archive
    val empty = openCount == 0 && archive.isEmpty()

    Column(Modifier.fillMaxSize().verticalScroll(rememberTabScrollState())) {
        SectionActions(
            summary = if (empty) "Долгов пока нет" else RuPlural.debts(openCount),
            controls = {
                if (openCount > 1) SortControl(
                    label = sortTitle(order.sort).lowercase(), reversed = order.reversed, directionLabel = orderLabel(order),
                    onFlip = vm::flipSort, onOpen = { sorting = true }
                )
            },
            onAdd = { adding = true },
            addDescription = "Добавить долг",
            summaryColor = if (empty) Slitok.Muted else Slitok.Fg
        )
        if (empty) {
            Column(
                Modifier.fillMaxWidth().padding(top = 96.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CapitalPartArt(CapitalPart.DEBTS, Modifier.size(width = 168.dp, height = 128.dp))
                Text("Пока нет долгов", style = MaterialTheme.typography.bodyLarge)
                BrassButton(onClick = { adding = true }, Modifier.width(220.dp)) { Text("Добавить") }
            }
        } else {
            Spacer(Modifier.height(12.dp))
            val one = b.visibleSides.size < 2
            SidesPanel(b.owedToMe, b.iOwe, b.visibleSides)
            if (b.owedToMe.open.isNotEmpty()) SideGroup(b.owedToMe, Modifier.padding(top = if (one) 8.dp else 22.dp), today, onOpen, header = !one)
            if (b.iOwe.open.isNotEmpty()) SideGroup(b.iOwe, Modifier.padding(top = if (one) 8.dp else if (b.owedToMe.open.isNotEmpty()) 14.dp else 22.dp), today, onOpen, header = !one)
            if (archive.isNotEmpty()) {
                Column(Modifier.padding(top = 6.dp)) {
                    HorizontalDivider(color = Slitok.Line)
                    Row(
                        Modifier.fillMaxWidth().height(52.dp).clickable { archiveOpen = !archiveOpen },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Погашенные · ${archive.size}", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, modifier = Modifier.weight(1f))
                        Icon(
                            if (archiveOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null, tint = Slitok.Muted, modifier = Modifier.size(18.dp)
                        )
                    }
                    if (archiveOpen) archive.forEachIndexed { i, v ->
                        if (i > 0) HorizontalDivider(color = Slitok.Line)
                        DebtRow(v, today) { onOpen(v.debt.id) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (adding) SlitokSheet(onDismiss = { adding = false }) {
        Text("Новый долг", style = MaterialTheme.typography.titleLarge, color = Slitok.Fg)
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TileButton(
                Icons.Filled.Download, "Мне должны", Modifier.weight(1f), subtitle = "дал в долг", tint = Slitok.RoseTint, iconTint = Slitok.Rose
            ) { adding = false; onCreate(DebtSide.OWED_TO_ME) }
            TileButton(
                Icons.Filled.Upload, "Я должен", Modifier.weight(1f), subtitle = "взял в долг", tint = Slitok.Line, iconTint = Slitok.Fg
            ) { adding = false; onCreate(DebtSide.I_OWE) }
        }
    }
    if (sorting) SortSheet(
        options = DebtSort.entries, order = order, title = ::sortTitle, direction = ::orderLabel,
        onPick = { vm.pickSort(it); sorting = false }, onDismiss = { sorting = false }
    )
}

/** Both sides in one plate: what is left, the nearest payment, and the net at the bottom. */
@Composable
private fun SidesPanel(toMe: DebtSideSummary, byMe: DebtSideSummary, visible: List<DebtSideSummary>) {
    val hide = LocalAmountsHidden.current
    Panel(Modifier.fillMaxWidth(), radius = 20.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp)) {
            if (visible.size < 2) {
                // One side — one plate across the width, no net (it would repeat the sum).
                SideHalf(visible.firstOrNull() ?: return@Column, hide, Modifier.fillMaxWidth())
            } else {
                // No intrinsic height: the sums shrink to fit (AmountText measures in a subcompose), so the
                // divider is drawn on the left edge of the right half instead.
                Row(Modifier.fillMaxWidth()) {
                    SideHalf(toMe, hide, Modifier.weight(1f).padding(end = 12.dp))
                    SideHalf(byMe, hide, Modifier.weight(1f).drawBehind { drawLine(Slitok.Line, Offset.Zero, Offset(0f, size.height), 1.dp.toPx()) }.padding(start = 12.dp))
                }
                HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 10.dp), color = Slitok.Line)
                val net = toMe.remainingTotal.minor - byMe.remainingTotal.minor
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Итого", style = MaterialTheme.typography.bodyMedium, color = Slitok.Muted, modifier = Modifier.weight(1f))
                    MoneyText(signedRub(DebtText.whole(ru.maxrubtsoff.bankagg.domain.model.Money.ofMinor(net)).minor), style = Amounts.Small, color = if (net > 0) Slitok.Mint else Slitok.Fg)
                }
            }
        }
    }
}

@Composable
private fun SideHalf(s: DebtSideSummary, hide: Boolean, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(DebtText.side(s.side), style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
        if (s.open.isEmpty()) Text("—", style = Amounts.Large, color = Slitok.Muted)
        else AmountText(DebtText.whole(s.remainingTotal).format(), style = Amounts.Large, minSize = 12.sp)
        DebtText.nearest(s, hide)?.let { MoneyText(it, style = MaterialTheme.typography.bodySmall, color = Slitok.Muted) }
    }
}

@Composable
private fun SideGroup(s: DebtSideSummary, modifier: Modifier, today: LocalDate, onOpen: (String) -> Unit, header: Boolean) {
    Column(modifier) {
        if (header) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(DebtText.side(s.side).uppercase(), style = MaterialTheme.typography.labelSmall, color = Slitok.Muted, modifier = Modifier.weight(1f))
            MoneyText(DebtText.whole(s.remainingTotal).format(), style = MaterialTheme.typography.labelSmall, color = Slitok.Muted)
        }
        s.open.forEachIndexed { i, v ->
            if (i > 0) HorizontalDivider(color = Slitok.Line)
            DebtRow(v, today) { onOpen(v.debt.id) }
        }
    }
}
