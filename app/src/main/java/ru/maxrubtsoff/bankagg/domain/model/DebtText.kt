package ru.maxrubtsoff.bankagg.domain.model

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A line of text and how loud it is: the screen maps the tone to a token. */
enum class DebtTone { MUTED, CORAL, BRASS, MINT, FAINT }

data class DebtLine(val text: String, val tone: DebtTone)

/** The words of the debt screens (F-64), under test: the screens only show them. */
object DebtText {

    private val RU = Locale("ru")
    private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", RU)
    private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", RU)
    private val SHORT_MONTHS = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")

    fun side(side: DebtSide): String = if (side == DebtSide.OWED_TO_ME) "Мне должны" else "Я должен"

    /** «15 ноября»; the year is added only when it isn't this one. */
    fun date(d: LocalDate, today: LocalDate): String =
        d.format(if (d.year == today.year) DAY_MONTH else DAY_MONTH_YEAR)

    /** «15 дек». */
    fun short(d: LocalDate): String = "${d.dayOfMonth} ${SHORT_MONTHS[d.monthValue - 1]}"

    /** «17 фев 2036»: a date with the year that fits a half-width field without an ellipsis. */
    fun shortYear(d: LocalDate): String = "${short(d)} ${d.year}"

    fun plain(m: Money): String = m.formatNumber()

    /** Whole rubles for the compact places (a list row, the summary, hints): kopecks only on the card and the plan. */
    fun whole(m: Money): Money = Money.ofMinor(Math.floorDiv(m.minor + 50, 100L) * 100)

    /** A sum without the sign; while amounts are hidden it keeps the ₽ so the screen turns it into dust. */
    private fun p(m: Money, hide: Boolean): String = if (hide) m.format() else m.formatNumber()

    /** «Мне должны · с 15 июля». */
    fun subtitle(debt: Debt, today: LocalDate): String = "${side(debt.side)} · с ${date(debt.startDate, today)}"

    /** «вернули» / «вернул». */
    fun returned(side: DebtSide): String = if (side == DebtSide.OWED_TO_ME) "вернули" else "вернул"

    fun hasInterest(v: DebtView): Boolean = v.totalToRepay.minor > v.debt.principal.minor

    /** The line under a name in the list. */
    fun listSub(v: DebtView, today: LocalDate, hide: Boolean = false): DebtLine = when {
        v.state == DebtState.REPAID -> DebtLine("погашен", DebtTone.MUTED)
        v.state == DebtState.CLOSED -> DebtLine("закрыт ${v.debt.closedAt?.let { short(it) }.orEmpty()}".trim(), DebtTone.MUTED)
        v.state == DebtState.OVERDUE -> DebtLine("Просрочен ${p(whole(v.overdue), hide)} · ${RuPlural.days(v.daysOverdue)}", DebtTone.CORAL)
        v.debt.period == RepayPeriod.ONCE -> DebtLine("разом · до ${v.debt.endDate?.let { short(it) }.orEmpty()}", DebtTone.MUTED)
        v.debt.period == RepayPeriod.FREE ->
            DebtLine(listOfNotNull("без графика", v.debt.endDate?.let { "до ${short(it)}" }).joinToString(" · "), DebtTone.MUTED)
        v.next != null -> DebtLine("${short(v.next.planned.date)} · ${p(whole(v.next.planned.amount - v.next.covered), hide)}", DebtTone.MUTED)
        else -> DebtLine("", DebtTone.MUTED)
    }

    /** «ближайший 15 дек · 10 000» over the open debts of a side; null when none has a plan. */
    fun nearest(s: DebtSideSummary, hide: Boolean = false): String? {
        val next = s.open.mapNotNull { it.next }.minByOrNull { it.planned.date } ?: return null
        return "ближайший ${short(next.planned.date)} · ${p(whole(next.planned.amount - next.covered), hide)}"
    }

    /** The status under the bar of the card. */
    fun pace(v: DebtView): DebtLine? {
        val mine = v.debt.side == DebtSide.I_OWE
        return when {
            v.state == DebtState.REPAID -> DebtLine("Погашен", DebtTone.MINT)
            v.rows.isEmpty() -> null
            v.overdue.minor > 0L -> DebtLine(
                "${if (mine) "Отстаю" else "Отстаёт"} на ${v.overdue.format()} · просрочка ${RuPlural.days(v.daysOverdue)}", DebtTone.CORAL
            )
            v.aheadBy.minor > 0L -> DebtLine("${if (mine) "Опережаю" else "Опережает"} на ${v.aheadBy.format()}", DebtTone.MINT)
            else -> DebtLine("По графику", DebtTone.MINT)
        }
    }

    /** «Ещё 8 платежей · до 15 июня». */
    fun left(v: DebtView, today: LocalDate): String? {
        val last = v.rows.lastOrNull()?.planned?.date
        return when {
            v.state == DebtState.REPAID -> null
            v.rows.isEmpty() -> "Без графика"
            v.paymentsLeft == 0 -> null
            else -> "Ещё ${RuPlural.payments(v.paymentsLeft)} · до ${date(last!!, today)}"
        }
    }

    /** «через 12 дней» / «сегодня» for the next row. */
    fun inDays(row: PlanRow, today: LocalDate): String {
        val n = ChronoUnit.DAYS.between(today, row.planned.date).toInt()
        return if (n == 0) "сегодня" else "через ${RuPlural.days(n)}"
    }

    /** The second line of a row of the plan list; [isNext] — the first row not covered. */
    fun rowStatus(r: PlanRow, isNext: Boolean, today: LocalDate, hide: Boolean = false): DebtLine {
        val split = if (r.planned.interest.minor > 0L) "долг ${p(r.planned.body, hide)} · проценты ${p(r.planned.interest, hide)}" else ""
        return when (r.state) {
            RowState.ON_TIME -> DebtLine("Оплачен", DebtTone.MUTED)
            RowState.LATE -> DebtLine(
                "Оплачен ${r.coveredOn?.let { date(it, today) }.orEmpty()} · на ${RuPlural.days(r.daysLate)} позже", DebtTone.BRASS
            )
            RowState.OVERDUE ->
                if (r.covered.minor > 0L) DebtLine("${p(r.covered, hide)} из ${p(r.planned.amount, hide)}", DebtTone.CORAL)
                else DebtLine("Не оплачен", DebtTone.CORAL)
            RowState.PARTIAL -> DebtLine("${p(r.covered, hide)} из ${p(r.planned.amount, hide)}", DebtTone.MUTED)
            RowState.DUE -> DebtLine("сегодня", DebtTone.BRASS)
            RowState.FUTURE -> DebtLine(if (isNext) inDays(r, today) else split, DebtTone.MUTED)
        }
    }

    /** The caption of a picked row of the chart: the date, then what is known about it. */
    fun caption(r: PlanRow, today: LocalDate, hide: Boolean = false, side: DebtSide = DebtSide.OWED_TO_ME): Pair<String, String> {
        // «пришло» is what is owed to me; what I owe, I «заплатил».
        val got = if (side == DebtSide.OWED_TO_ME) "пришло" else "заплатил"
        val none = if (side == DebtSide.OWED_TO_ME) "не пришло" else "не заплатил"
        val head = " · ${r.planned.amount.format()}"
        val rest = when (r.state) {
            RowState.ON_TIME -> "$head · оплачен"
            RowState.LATE -> "$head · оплачен ${r.coveredOn?.let { short(it) }.orEmpty()} · на ${RuPlural.days(r.daysLate)} позже"
            RowState.PARTIAL -> "$head · $got ${p(r.covered, hide)}"
            RowState.OVERDUE ->
                if (r.covered.minor > 0L) "$head · $got ${p(r.covered, hide)} · просрочен" else "$head · $none · просрочен"
            RowState.DUE -> "$head · сегодня"
            RowState.FUTURE -> "$head · впереди"
        }
        return date(r.planned.date, today) to rest
    }

    /** The row the chart opens on: the first one overdue, else the next one, else the last. */
    fun focus(v: DebtView): PlanRow? =
        v.rows.firstOrNull { it.state == RowState.OVERDUE } ?: v.next ?: v.rows.lastOrNull()

    /** «Апрель · 15 000 из 15 000» of a folded block of the day grid. */
    fun fold(f: DebtGridFold, hide: Boolean = false): String {
        val month = { d: LocalDate -> d.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, RU).replaceFirstChar { it.uppercase() } }
        val name = if (f.from.month == f.to.month && f.from.year == f.to.year) month(f.from) else "${month(f.from)} – ${month(f.to).lowercase()}"
        return "$name · ${p(f.paid, hide)} из ${p(f.planned, hide)}"
    }

    // --- the grid ---

    private val LABEL_MONTHS = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    private val ROMAN = listOf("I", "II", "III", "IV")

    /** The month's three letters, for the axis of the line. */
    fun monthShort(d: LocalDate): String = LABEL_MONTHS[d.monthValue - 1]

    /** Letters over the columns: months of a year, days of a week; none for weeks and years. */
    fun gridHead(period: RepayPeriod): List<String>? = when (period) {
        RepayPeriod.MONTH -> listOf("я", "ф", "м", "а", "м", "и", "и", "а", "с", "о", "н", "д")
        RepayPeriod.DAY -> listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")
        else -> null
    }

    /** The label at the start of a grid row: «2026», «I ’28», «май», «2010-е». */
    fun gridLabel(period: RepayPeriod, row: DebtGridRow, first: Boolean): String = when (period) {
        RepayPeriod.WEEK -> "${ROMAN[(row.start.monthValue - 1) / 3]} ’${(row.start.year % 100).toString().padStart(2, '0')}"
        RepayPeriod.YEAR -> "${row.start.year}-е"
        RepayPeriod.DAY -> {
            val cells = row.cells.filterNotNull()
            val firstOfMonth = cells.firstOrNull { it.planned.date.dayOfMonth == 1 }
            when {
                firstOfMonth != null -> LABEL_MONTHS[firstOfMonth.planned.date.monthValue - 1]
                first && cells.isNotEmpty() -> LABEL_MONTHS[cells.first().planned.date.monthValue - 1]
                else -> ""
            }
        }
        else -> row.start.year.toString()
    }

    /** Does the grid row hold today (its label is brass). */
    fun rowHolds(period: RepayPeriod, row: DebtGridRow, today: LocalDate): Boolean {
        val dates = row.cells.filterNotNull().map { it.planned.date }
        if (dates.isEmpty()) return false
        return !today.isBefore(dates.first()) && !today.isAfter(dates.last())
    }

    /** What is written in a cell: the day of the month for days, two digits of the year for years. */
    fun gridCell(period: RepayPeriod, r: PlanRow): String = when (period) {
        RepayPeriod.DAY -> r.planned.date.dayOfMonth.toString()
        RepayPeriod.YEAR -> (r.planned.date.year % 100).toString().padStart(2, '0')
        else -> ""
    }

    /** The quiet word at the right of «План и факт». */
    fun chartMeta(v: DebtView, chart: DebtChart): String = when (chart) {
        is DebtChart.Line -> "накоплено"
        is DebtChart.Grid -> "${RuPlural.payments(v.rows.size)} · " + when (chart.period) {
            RepayPeriod.DAY -> "каждый день"
            RepayPeriod.WEEK -> "по неделям"
            RepayPeriod.YEAR -> "раз в год"
            else -> "по месяцам"
        }
    }

    /** «Сегодня, 3 декабря» for today, else «15 ноября». */
    fun fieldDate(d: LocalDate, today: LocalDate): String = if (d == today) "Сегодня, ${d.format(DAY_MONTH)}" else date(d, today)

    /**
     * The preview of the form: «12 платежей по 10 662 ₽» over «всего … · переплата … · до …».
     * When the payments differ the headline names the first and the sub the last (F-64).
     */
    fun preview(draft: DebtDraft, plan: List<PlannedPayment>, today: LocalDate): Pair<String, String> {
        val principal = draft.principal?.minor ?: 0L
        if (plan.isEmpty()) {
            val total = if (draft.method == InterestMethod.FIXED_TOTAL) draft.totalToReturn?.minor ?: principal else principal
            return "Без графика" to "вернуть ${Money.ofMinor(total).format()}"
        }
        val total = plan.sumOf { it.amount.minor }
        val over = total - principal
        val first = plan.first().amount
        val same = plan.dropLast(1).all { it.amount == first }
        val head = when {
            plan.size == 1 -> "Один платёж ${first.format()}"
            same -> "${RuPlural.payments(plan.size)} по ${first.format()}"
            else -> "${RuPlural.payments(plan.size)} · первый ${first.format()}"
        }
        val parts = listOfNotNull(
            "последний ${plan.last().amount.format()}".takeIf { plan.size > 1 && (!same || plan.last().amount != first) },
            "всего ${Money.ofMinor(total).format()}",
            "переплата ${Money.ofMinor(over).format()}".takeIf { over > 0L },
            "до ${date(plan.last().date, today)}"
        )
        return head to parts.joinToString(" · ")
    }

    private fun perWhat(p: RepayPeriod) = when (p) {
        RepayPeriod.DAY -> "день"; RepayPeriod.WEEK -> "неделю"; RepayPeriod.YEAR -> "год"; else -> "месяц"
    }

    private fun perFirst(p: RepayPeriod) = when (p) {
        RepayPeriod.DAY -> "первый день"; RepayPeriod.WEEK -> "первую неделю"; RepayPeriod.YEAR -> "первый год"; else -> "первый месяц"
    }

    private fun interestOfPeriod(draft: DebtDraft): String =
        DebtMath.periodInterest(draft.principal ?: Money.ZERO, draft.rateBp ?: 0, draft.period).format()

    /** The text under the payment field, once a save was tried: «Меньше процентов за месяц — 82 500 ₽» (F-65). */
    fun paymentError(draft: DebtDraft): String? {
        val errors = draft.errors()
        return when {
            DebtDraftError.PAYMENT_TOO_SMALL in errors -> "Меньше процентов за ${perWhat(draft.period)} — ${interestOfPeriod(draft)}"
            DebtDraftError.TOO_MANY_PAYMENTS in errors -> "Слишком много платежей — увеличьте платёж"
            else -> null
        }
    }

    /** What the preview says while the payment cannot make a schedule (F-65), or null when it can. */
    fun paymentIssue(draft: DebtDraft): Pair<String, String>? {
        val errors = draft.errors()
        return when {
            DebtDraftError.PAYMENT_TOO_SMALL in errors ->
                "Долг не уменьшается" to "Платёж ${draft.payment?.format().orEmpty()} меньше процентов за ${perFirst(draft.period)} — ${interestOfPeriod(draft)}"
            DebtDraftError.TOO_MANY_PAYMENTS in errors -> "Слишком много платежей" to "Больше ${DebtMath.MAX_PAYMENTS} — увеличьте платёж"
            else -> null
        }
    }

    /** One row of the preview: the date and, with interest, «долг · проценты». */
    fun previewSplit(row: PlannedPayment, hide: Boolean = false): String? =
        if (row.interest.minor > 0L) "долг ${p(row.body, hide)} · проценты ${p(row.interest, hide)}" else null
}
