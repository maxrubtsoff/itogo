package ru.maxrubtsoff.bankagg.ui.debts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.maxrubtsoff.bankagg.domain.model.BrandDecor
import ru.maxrubtsoff.bankagg.domain.model.CapitalPart
import ru.maxrubtsoff.bankagg.domain.model.CapitalSnapshot
import ru.maxrubtsoff.bankagg.domain.model.DebtMath
import ru.maxrubtsoff.bankagg.domain.model.DebtText
import ru.maxrubtsoff.bankagg.ui.capital.SectionHeroText
import ru.maxrubtsoff.bankagg.ui.capital.signedRub
import ru.maxrubtsoff.bankagg.ui.common.BrandAvatar
import ru.maxrubtsoff.bankagg.ui.common.MoneyText
import ru.maxrubtsoff.bankagg.ui.common.Panel
import ru.maxrubtsoff.bankagg.ui.common.SectionActions
import ru.maxrubtsoff.bankagg.ui.common.heroGlow
import ru.maxrubtsoff.bankagg.ui.common.rememberTabScrollState
import ru.maxrubtsoff.bankagg.ui.theme.Amounts
import ru.maxrubtsoff.bankagg.ui.theme.Slitok

/**
 * «Долги» in the capital (F-64): what is owed to me counts plus, what I owe — minus, the rest to be
 * repaid with interest as the schedule has it. The list is the open debts; a tap opens the card.
 */
@Composable
fun DebtsCapitalSection(snap: CapitalSnapshot, onOpenDebt: (String) -> Unit) {
    val part = snap.part(CapitalPart.DEBTS)
    val rows = snap.openDebts.map { DebtMath.view(it, snap.today) }
        .sortedWith(compareBy({ -it.debt.side.sign }, { -it.remainingTotal.minor }))
    Column(Modifier.fillMaxSize().verticalScroll(rememberTabScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionActions(summary = "Долги")
        Panel(Modifier.fillMaxWidth(), radius = 22.dp) {
            Box(Modifier.fillMaxWidth().heroGlow(Slitok.Rose)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeroText("Долги", signedRub(part.valueMinor).removePrefix("+"))
                    if (!part.included) Text("не входит в капитал", style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
                }
            }
        }
        if (rows.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, v ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = Slitok.Line)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpenDebt(v.debt.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BrandAvatar(BrandDecor.defaultFor(v.debt.title), CircleShape, 40.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(v.debt.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(DebtText.side(v.debt.side), style = MaterialTheme.typography.bodySmall, color = Slitok.Muted)
                    }
                    MoneyText(signedRub(v.debt.side.sign * v.remainingTotal.minor), style = Amounts.Small, maxLines = 1, softWrap = false)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Slitok.Faint, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
