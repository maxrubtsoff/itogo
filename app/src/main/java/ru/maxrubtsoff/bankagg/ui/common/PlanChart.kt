package ru.maxrubtsoff.bankagg.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.maxrubtsoff.bankagg.domain.model.DebtChart
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.DebtView
import ru.maxrubtsoff.bankagg.domain.model.PlanRow
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import ru.maxrubtsoff.bankagg.domain.model.RowState
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

/**
 * Plan against fact of a debt with up to 24 payments (F-64): two staircases of the
 * accumulated sum — the plan dashed, the fact in [color] — a coral fill where the fact lags
 * behind, a brass mark at the first overdue payment and a line for today. The picture is
 * 150 dp high, the axis has the first month, «сегодня» and the last month.
 */
@Composable
fun PlanLineChart(view: DebtView, today: LocalDate, color: Color, modifier: Modifier = Modifier, description: String = "") {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall
    Canvas(modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }) {
        val rows = view.rows
        if (rows.isEmpty()) return@Canvas
        val total = max(1L, view.totalToRepay.minor).toFloat()
        val start = view.debt.startDate
        val end = rows.last().planned.date
        val span = max(1f, ChronoUnit.DAYS.between(start, end) * 1.05f)
        fun x(d: LocalDate) = (size.width * ChronoUnit.DAYS.between(start, d) / span).coerceIn(0f, size.width)
        val top = 10.dp.toPx()
        val base = 130.dp.toPx()
        fun y(v: Long) = base - (base - top) * (v / total)

        drawLine(Slitok.Line, Offset(0f, base), Offset(size.width, base))
        listOf(70.dp.toPx(), top).forEach { drawLine(Slitok.Line.copy(alpha = 0.6f), Offset(0f, it), Offset(size.width, it)) }

        val pays = view.debt.payments.filter { !it.date.isAfter(today) }.sortedBy { it.date }
        // The coral fill: wherever the plan stands above the fact up to today.
        val xs = (rows.map { x(it.planned.date) } + pays.map { x(it.date) } + x(today) + 0f).distinct().sorted().filter { it <= x(today) }
        xs.zipWithNext().forEach { (a, b) ->
            val planned = rows.filter { x(it.planned.date) <= a }.sumOf { it.planned.amount.minor }
            val fact = pays.filter { x(it.date) <= a }.sumOf { it.amount.minor }
            if (planned > fact) drawRect(Slitok.Coral.copy(alpha = 0.22f), Offset(a, y(planned)), Size(b - a, y(fact) - y(planned)))
        }
        // The plan.
        val plan = Path().apply {
            var level = 0L
            moveTo(0f, y(0))
            rows.forEach { r ->
                lineTo(x(r.planned.date), y(level))
                level += r.planned.amount.minor
                lineTo(x(r.planned.date), y(level))
            }
            lineTo(size.width, y(level))
        }
        drawPath(plan, Slitok.Faint, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
        // The first overdue payment.
        rows.firstOrNull { it.state == RowState.OVERDUE }?.let { r ->
            val cx = x(r.planned.date)
            val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))
            drawLine(Slitok.Brass2, Offset(cx, 4.dp.toPx()), Offset(cx, base), strokeWidth = 1.dp.toPx(), pathEffect = dash)
            val upTo = rows.takeWhile { it !== r }.sumOf { it.planned.amount.minor } + r.planned.amount.minor
            drawCircle(Slitok.Brass2, 4.dp.toPx(), Offset(cx, y(upTo)), style = Stroke(2.dp.toPx()))
        }
        // The fact up to today.
        val tx = x(today)
        var paid = 0L
        val fact = Path().apply {
            moveTo(0f, y(0))
            pays.forEach { p ->
                lineTo(x(p.date), y(paid))
                paid += p.amount.minor
                lineTo(x(p.date), y(paid))
            }
            lineTo(tx, y(paid))
        }
        drawPath(fact, color, style = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round))
        drawLine(Slitok.Fg.copy(alpha = 0.35f), Offset(tx, 4.dp.toPx()), Offset(tx, base))
        drawCircle(color, 4.dp.toPx(), Offset(tx, y(paid)))
        drawCircle(Slitok.Bg, 4.dp.toPx(), Offset(tx, y(paid)), style = Stroke(2.dp.toPx()))

        // The axis: the first month, today, the last month.
        val axisY = 136.dp.toPx()
        val gap = 6.dp.toPx()
        val first = measurer.measure(DebtText.monthShort(start), label)
        val last = measurer.measure(DebtText.monthShort(end), label)
        val now = measurer.measure("сегодня", label)
        val nowX = (tx - 6.dp.toPx()).coerceIn(0f, size.width - now.size.width)
        // «Сегодня» is always there; an edge label it would run into is left out.
        if (nowX >= first.size.width + gap) drawText(first, Slitok.Muted, Offset(0f, axisY))
        if (nowX + now.size.width + gap <= size.width - last.size.width) drawText(last, Slitok.Muted, Offset(size.width - last.size.width, axisY))
        drawText(now, Slitok.Fg.copy(alpha = 0.7f), Offset(nowX, axisY))
    }
}

/** The legend under [PlanLineChart]: the fact, the plan, the lag. */
@Composable
fun PlanLineLegend(color: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem("вернули") { Box(Modifier.width(14.dp).height(2.dp).background(color)) }
        LegendItem("план") {
            Canvas(Modifier.width(14.dp).height(2.dp)) {
                drawLine(Slitok.Faint, Offset(0f, 1.dp.toPx()), Offset(size.width, 1.dp.toPx()), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
            }
        }
        LegendItem("отставание") { Box(Modifier.width(10.dp).height(10.dp).background(Slitok.Coral.copy(alpha = 0.22f), RoundedCornerShape(3.dp))) }
    }
}

@Composable
private fun LegendItem(text: String, mark: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        mark()
        Text(text, style = MaterialTheme.typography.bodySmall, color = Slitok.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --- the grid ---

/**
 * Plan against fact of a long debt (F-64): a grid, a cell is a payment. Rows are weeks of 7 days,
 * quarters of 13 weeks, years of 12 months or decades of 10 years (the domain lays them out);
 * a cell's look says what became of the payment. A tap picks a cell ([selected]) — the caption
 * is the screen's. [folded] — the leading rows paid in full, kept as one line.
 */
@Composable
fun PlanGrid(
    grid: DebtChart.Grid,
    today: LocalDate,
    color: Color,
    selected: PlanRow?,
    onSelect: (PlanRow) -> Unit,
    modifier: Modifier = Modifier,
    foldOpen: Boolean = false,
    onToggleFold: () -> Unit = {}
) {
    val gap = if (grid.period == RepayPeriod.DAY || grid.period == RepayPeriod.YEAR) 4.dp else 3.dp
    val cellHeight = when (grid.period) {
        RepayPeriod.DAY -> 32.dp
        RepayPeriod.YEAR -> 30.dp
        else -> 22.dp
    }
    val fold = grid.fold
    val hidden = if (fold != null && !foldOpen) fold.rows else 0
    val next = remember(grid) { grid.rows.flatMap { it.cells }.filterNotNull().firstOrNull { it.covered.minor < it.planned.amount.minor } }
    Column(modifier.fillMaxWidth()) {
        if (fold != null) {
            Row(
                Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onToggleFold),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(Slitok.Mint)
                    MoneyText(DebtText.fold(fold, LocalAmountsHidden.current), style = MaterialTheme.typography.bodyMedium, color = Slitok.Fg, maxLines = 1)
                }
                Icon(
                    if (foldOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null, tint = Slitok.Muted, modifier = Modifier.width(16.dp).height(16.dp)
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Slitok.Line))
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
            DebtText.gridHead(grid.period)?.let { head ->
                Row(Modifier.fillMaxWidth().padding(start = 46.dp + gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    head.forEach {
                        Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Slitok.Muted, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            grid.rows.forEachIndexed { index, row ->
                if (index < hidden) return@forEachIndexed
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        DebtText.gridLabel(grid.period, row, first = index == hidden),
                        Modifier.width(46.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (DebtText.rowHolds(grid.period, row, today)) Slitok.Brass2 else Slitok.Muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    row.cells.forEach { cell ->
                        Box(Modifier.weight(1f).height(cellHeight)) {
                            if (cell != null) GridCell(cell, DebtText.gridCell(grid.period, cell), color, cell === next && cell.state != RowState.OVERDUE, cell == selected) { onSelect(cell) }
                        }
                    }
                }
            }
        }
        PlanGridLegend(color, Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun GridCell(row: PlanRow, text: String, color: Color, isNext: Boolean, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    val paid = color.copy(alpha = 0.9f)
    val lag = Slitok.Coral.copy(alpha = 0.14f)
    val ink = when (row.state) {
        RowState.ON_TIME, RowState.LATE -> Slitok.OnBrassInk.copy(alpha = 0.7f)
        RowState.OVERDUE -> Slitok.Coral
        RowState.PARTIAL -> Slitok.Fg
        else -> Slitok.Muted
    }
    val look = when (row.state) {
        RowState.ON_TIME -> Modifier.background(paid, shape)
        RowState.LATE -> Modifier.background(paid, shape).border(2.dp, Slitok.Brass2, shape)
        RowState.PARTIAL -> Modifier
            .background(Brush.verticalGradient(0f to lag, 0.5f to lag, 0.5f to paid, 1f to paid), shape)
            .border(1.5.dp, Slitok.Coral, shape)
        RowState.OVERDUE ->
            if (row.covered.minor > 0L) Modifier
                .background(Brush.verticalGradient(0f to lag, 0.5f to lag, 0.5f to paid, 1f to paid), shape)
                .border(1.5.dp, Slitok.Coral, shape)
            else Modifier.background(lag, shape).border(1.5.dp, Slitok.Coral, shape)
        RowState.DUE -> Modifier.border(1.5.dp, Slitok.Fg, shape)
        RowState.FUTURE ->
            if (isNext) Modifier.border(1.5.dp, Slitok.Fg, shape)
            else Modifier.drawBehind {
                drawRoundRect(
                    Slitok.Faint.copy(alpha = 0.85f), cornerRadius = CornerRadius(5.dp.toPx()),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
                )
            }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(onClick = onClick)
            .then(if (selected) Modifier.drawBehind { outline() } else Modifier)
            .then(look),
        contentAlignment = Alignment.Center
    ) {
        if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun DrawScope.outline() {
    val o = 2.dp.toPx()
    drawRoundRect(Slitok.Brass2, Offset(-o * 2, -o * 2), Size(size.width + o * 4, size.height + o * 4), CornerRadius(7.dp.toPx()), style = Stroke(o))
}

/** The five looks of a cell, named. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanGridLegend(color: Color, modifier: Modifier = Modifier) {
    FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val shape = RoundedCornerShape(3.dp)
        val lag = Slitok.Coral.copy(alpha = 0.14f)
        val paid = color.copy(alpha = 0.9f)
        LegendItem("оплачен") { Box(Modifier.width(12.dp).height(12.dp).background(color, shape)) }
        LegendItem("позже") { Box(Modifier.width(12.dp).height(12.dp).background(color, shape).border(2.dp, Slitok.Brass2, shape)) }
        LegendItem("частично") {
            Box(Modifier.width(12.dp).height(12.dp).background(Brush.verticalGradient(0f to lag, 0.5f to lag, 0.5f to paid, 1f to paid), shape).border(1.5.dp, Slitok.Coral, shape))
        }
        LegendItem("просрочен") { Box(Modifier.width(12.dp).height(12.dp).background(lag, shape).border(1.5.dp, Slitok.Coral, shape)) }
        LegendItem("впереди") {
            Canvas(Modifier.width(12.dp).height(12.dp)) {
                drawRoundRect(Slitok.Faint.copy(alpha = 0.85f), cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
            }
        }
    }
}
