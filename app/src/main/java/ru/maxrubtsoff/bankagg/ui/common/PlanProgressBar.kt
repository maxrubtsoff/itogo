package ru.maxrubtsoff.bankagg.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.maxrubtsoff.bankagg.ui.theme.Slitok

/**
 * How much of a debt is returned against the plan (F-64): a track, the returned part
 * in [color], and a brass tick where the plan stands today. [fact] and [plan] are shares
 * 0..1, not money. [thick] — the bar of the card (6 dp), else the one of a list row (4 dp).
 * No tick while the plan has not started.
 */
@Composable
fun PlanProgressBar(fact: Float, plan: Float, color: Color, modifier: Modifier = Modifier, thick: Boolean = false) {
    val h = if (thick) 6.dp else 4.dp
    val shape = RoundedCornerShape(h / 2)
    BoxWithConstraints(modifier.fillMaxWidth().height(h)) {
        Box(Modifier.fillMaxWidth().fillMaxHeight().background(Slitok.Inset, shape))
        // A fill narrower than the bar is tall turns into a dot: keep at least [h] wide.
        val factW = if (fact > 0f) maxOf(h, maxWidth * fact.coerceIn(0f, 1f)) else 0.dp
        if (fact > 0f) Box(Modifier.fillMaxHeight().width(factW).background(color, shape))
        if (plan > 0f) {
            val tickH = if (thick) 14.dp else 10.dp
            val planX = maxWidth * plan.coerceIn(0f, 1f)
            // Fact on the plan (or within a few dp): the tick stands at the end of the fill, not beside it.
            val tickX = if (fact > 0f && (planX - factW).value.let { it < 4f && it > -4f }) factW else planX
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(x = tickX - 1.dp, y = if (thick) (-4).dp else (-3).dp)
                    .width(2.dp).height(tickH)
                    .background(Slitok.Brass2, RoundedCornerShape(1.dp))
            )
        }
    }
}
