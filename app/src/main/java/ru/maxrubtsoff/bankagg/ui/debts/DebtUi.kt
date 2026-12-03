package ru.maxrubtsoff.bankagg.ui.debts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.maxrubtsoff.bankagg.domain.model.BrandDecor
import ru.maxrubtsoff.bankagg.domain.model.DebtState
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.domain.model.DebtTone
import ru.maxrubtsoff.bankagg.domain.model.DebtView
import androidx.compose.ui.unit.sp
import ru.maxrubtsoff.bankagg.ui.common.AmountText
import ru.maxrubtsoff.bankagg.ui.common.BrandAvatar
import ru.maxrubtsoff.bankagg.ui.common.LocalAmountsHidden
import ru.maxrubtsoff.bankagg.ui.common.MoneyText
import ru.maxrubtsoff.bankagg.ui.common.PlanProgressBar
import ru.maxrubtsoff.bankagg.ui.common.SlitokTag
import ru.maxrubtsoff.bankagg.ui.common.TagTone
import ru.maxrubtsoff.bankagg.ui.theme.Amounts
import ru.maxrubtsoff.bankagg.ui.theme.Slitok
import java.time.LocalDate

/** How loud a line of [DebtText] is, as a token. */
fun DebtTone.color(): Color = when (this) {
    DebtTone.MUTED -> Slitok.Muted
    DebtTone.CORAL -> Slitok.Coral
    DebtTone.BRASS -> Slitok.Brass2
    DebtTone.MINT -> Slitok.Mint
    DebtTone.FAINT -> Slitok.Faint
}

/** One debt of the list: avatar, name, the line under it, the bar, what is left. */
@Composable
fun DebtRow(v: DebtView, today: LocalDate, onClick: () -> Unit) {
    val hide = LocalAmountsHidden.current
    val sub = DebtText.listSub(v, today, hide)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BrandAvatar(BrandDecor.defaultFor(v.debt.title), CircleShape, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    v.debt.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                if (v.state == DebtState.OVERDUE) SlitokTag("просрочен", TagTone.Coral)
            }
            if (sub.text.isNotEmpty()) MoneyText(sub.text, style = MaterialTheme.typography.bodyMedium, color = sub.tone.color())
            if (v.state == DebtState.ACTIVE || v.state == DebtState.OVERDUE) {
                PlanProgressBar(v.progress, v.planProgress, Slitok.Rose, Modifier.padding(top = 4.dp))
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AmountText(DebtText.whole(v.remainingTotal).format(), style = Amounts.Row, minSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            MoneyText(
                "из " + DebtText.whole(v.totalToRepay).let { if (hide) it.format() else DebtText.plain(it) },
                style = Amounts.Small, color = Slitok.Muted, maxLines = 1, softWrap = false
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Slitok.Faint, modifier = Modifier.size(18.dp))
    }
}
