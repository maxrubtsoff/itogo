package ru.maxrubtsoff.bankagg.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import ru.maxrubtsoff.bankagg.domain.model.DebtChart
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.PlanRow
import ru.maxrubtsoff.bankagg.domain.model.RepayPeriod
import ru.maxrubtsoff.bankagg.domain.model.RowState
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate

/** One cell of the grid, laid out once per data: where it stands and what is written in it. */
private class GridSlot(val row: Int, val col: Int, val plan: PlanRow, val text: TextLayoutResult?, val next: Boolean)

/**
 * Plan against fact of a long debt (F-64): a grid, a cell is a payment. Rows are weeks of 7 days,
 * quarters of 13 weeks, years of 12 months or decades of 10 years (the domain lays them out);
 * a cell's look says what became of the payment. A tap picks a cell ([selected]) — the caption
 * is the screen's. [foldOpen] — the leading rows paid in full are one line or open.
 *
 * The grid is one Canvas: the texts are measured once per data, nothing is made while drawing, so a
 * hundred and twenty cells cost one node and scrolling stays smooth.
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
    val gapDp = if (grid.period == RepayPeriod.DAY || grid.period == RepayPeriod.YEAR) 4.dp else 3.dp
    val cellDp = when (grid.period) {
        RepayPeriod.DAY -> 32.dp
        RepayPeriod.YEAR -> 30.dp
        else -> 22.dp
    }
    val fold = grid.fold
    val hidden = if (fold != null && !foldOpen) fold.rows else 0
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall
    val head = remember(grid.period) { DebtText.gridHead(grid.period) }
    val rows = remember(grid, hidden) { grid.rows.drop(hidden) }

    val laid = remember(grid, hidden, today) {
        val next = grid.rows.flatMap { it.cells }.filterNotNull().firstOrNull { it.covered.minor < it.planned.amount.minor }
        val slots = ArrayList<GridSlot>()
        val labels = ArrayList<TextLayoutResult>()
        rows.forEachIndexed { r, row ->
            val hot = DebtText.rowHolds(grid.period, row, today)
            labels += measurer.measure(
                DebtText.gridLabel(grid.period, row, first = r == 0),
                small.copy(color = if (hot) Slitok.Brass2 else Slitok.Muted), maxLines = 1
            )
            row.cells.forEachIndexed { c, cell ->
                if (cell != null) {
                    val t = DebtText.gridCell(grid.period, cell)
                    val ink = when (cell.state) {
                        RowState.ON_TIME, RowState.LATE -> Slitok.OnBrassInk.copy(alpha = 0.7f)
                        RowState.OVERDUE -> Slitok.Coral
                        RowState.PARTIAL -> Slitok.Fg
                        else -> Slitok.Muted
                    }
                    val text = if (t.isEmpty()) null else measurer.measure(t, small.copy(color = ink), maxLines = 1)
                    slots += GridSlot(r, c, cell, text, cell === next && cell.state != RowState.OVERDUE)
                }
            }
        }
        val heads = head?.map { measurer.measure(it, small.copy(color = Slitok.Muted), maxLines = 1) }.orEmpty()
        Triple(slots, labels, heads)
    }
    val (slots, labels, heads) = laid
    val paid = remember(color) { color.copy(alpha = 0.9f) }
    val lag = remember { Slitok.Coral.copy(alpha = 0.14f) }
    val faint = remember { Slitok.Faint.copy(alpha = 0.85f) }
    val headDp = if (head != null) 14.dp else 0.dp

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
        val total = headDp + (if (head != null) gapDp else 0.dp) + (cellDp + gapDp) * rows.size - gapDp
        Canvas(
            Modifier.padding(top = 10.dp).fillMaxWidth().height(total.coerceAtLeast(0.dp))
                .pointerInput(slots, gapDp, cellDp, head) {
                    detectTapGestures { p ->
                        val labelW = 46.dp.toPx()
                        val gap = gapDp.toPx()
                        val cell = cellDp.toPx()
                        val cols = grid.columns
                        val cw = (size.width - labelW - gap * cols) / cols
                        val top0 = if (head != null) headDp.toPx() + gap else 0f
                        if (p.x >= labelW + gap && p.y >= top0) {
                            val col = ((p.x - labelW - gap) / (cw + gap)).toInt()
                            val row = ((p.y - top0) / (cell + gap)).toInt()
                            slots.firstOrNull { it.row == row && it.col == col }?.let { onSelect(it.plan) }
                        }
                    }
                }
        ) {
            val labelW = 46.dp.toPx()
            val gap = gapDp.toPx()
            val cell = cellDp.toPx()
            val cols = grid.columns
            val cw = (size.width - labelW - gap * cols) / cols
            val top0 = if (head != null) headDp.toPx() + gap else 0f
            val radius = CornerRadius(5.dp.toPx())
            val thick = 1.5.dp.toPx()
            val thin = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
            val sz = Size(cw, cell)
            val inner = Size(cw - thick, cell - thick)
            heads.forEachIndexed { c, t ->
                drawText(t, topLeft = Offset(labelW + gap + c * (cw + gap) + (cw - t.size.width) / 2f, 0f))
            }
            labels.forEachIndexed { r, t -> drawText(t, topLeft = Offset(0f, top0 + r * (cell + gap) + (cell - t.size.height) / 2f)) }
            slots.forEach { s ->
                val x = labelW + gap + s.col * (cw + gap)
                val y = top0 + s.row * (cell + gap)
                val tl = Offset(x, y)
                val edge = Offset(x + thick / 2, y + thick / 2)
                when (s.plan.state) {
                    RowState.ON_TIME -> drawRoundRect(paid, tl, sz, radius)
                    RowState.LATE -> {
                        drawRoundRect(paid, tl, sz, radius)
                        val i = 1.dp.toPx()
                        drawRoundRect(Slitok.Brass2, Offset(x + i, y + i), Size(cw - 2 * i, cell - 2 * i), radius, style = Stroke(2.dp.toPx()))
                    }
                    RowState.PARTIAL, RowState.OVERDUE -> {
                        drawRoundRect(lag, tl, sz, radius)
                        if (s.plan.covered.minor > 0L) clipRect(x, y + cell / 2f, x + cw, y + cell) { drawRoundRect(paid, tl, sz, radius) }
                        drawRoundRect(Slitok.Coral, edge, inner, radius, style = Stroke(thick))
                    }
                    RowState.DUE -> drawRoundRect(Slitok.Fg, edge, inner, radius, style = Stroke(thick))
                    RowState.FUTURE ->
                        if (s.next) drawRoundRect(Slitok.Fg, edge, inner, radius, style = Stroke(thick))
                        else drawRoundRect(faint, Offset(x + 0.5.dp.toPx(), y + 0.5.dp.toPx()), Size(cw - 1.dp.toPx(), cell - 1.dp.toPx()), radius, style = thin)
                }
                s.text?.let { t -> drawText(t, topLeft = Offset(x + (cw - t.size.width) / 2f, y + (cell - t.size.height) / 2f)) }
                if (s.plan == selected) {
                    val o = 2.dp.toPx()
                    drawRoundRect(Slitok.Brass2, Offset(x - o * 2, y - o * 2), Size(cw + o * 4, cell + o * 4), CornerRadius(7.dp.toPx()), style = Stroke(o))
                }
            }
        }
        PlanGridLegend(color, Modifier.padding(top = 16.dp))
    }
}
