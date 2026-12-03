# Цикл 21 — планы

## F-64

**Цель:** при включённой опции «Долги» пользователь заводит долги двух сторон («должны мне» / «должен я») с графиком и процентами, вручную отмечает платежи, видит план против факта, остаток и просрочку, закрывает долг; остаток долгов входит в капитал как отдельная карточка `DEBTS` (если выбрана).

Обозначения: `B/` = `app/src/main/java/ru/maxrubtsoff/bankagg/`, `T/` = `app/src/test/java/ru/maxrubtsoff/bankagg/`.

### Решения (выбраны, по строке обоснования)
- **Способы процентов (утверждены пользователем, все 5):** `NONE` (без процентов), `FLAT` (простые на всю сумму за срок), `DIFFERENTIATED` (тело равными долями + проценты на остаток), `ANNUITY` (равные платежи), `FIXED_TOTAL` (вернуть оговорённую сумму — «дал 10 000, вернёт 12 000»). Отдельный «простые на остаток» не вводим — это и есть дифференцированный. Как способы подаются в форме (плашки/переключатель) — по макету.
- **Периодичность:** `ONCE, DAY, WEEK, MONTH, YEAR` (порядок enum = порядок в списке). «Без графика» из макета (`analysis.md` §4) в этот план не входит: добавляется, только если гейт макета его утвердит (тогда `RepayPeriod.FREE`, `endDate` необязательна, строк плана нет — отдельной правкой плана).
- **Первый платёж:** необязательная `firstPaymentDate` (макет: «Первый платёж» / «Последний платёж»); по умолчанию `start + 1 период`.
- **Ставка** — `rateBp: Int` (базисные пункты, годовых), как у вкладов. Промежуточная математика — `BigDecimal`/`Long`, без `Double`; результат строк — `Money`.
- **Остаток для капитала (решение пользователя)** = остаток к выплате по графику, **тело + проценты**: `remainingTotal = max(0, totalToRepay − paid)`; для `FIXED_TOTAL` это `totalToReturn − paid`. «Должны мне» в плюс, «должен я» в минус. (Расходится с `analysis.md` §5 «только тело» — приоритет у пользователя.) Экран показывает то же число.
- **Платёж больше остатка — ошибка** (макет §3); больше планового — гасит следующие строки (FIFO), срок фактически сокращается, размер строк прежний.
- **Платёж** хранит только сумму; деление на проценты/тело — расчётом (`allocate`), не вводом.
- **Закрыть** = `closedAt: LocalDate`; с этого дня долг вне капитала и в архиве. Полностью оплаченный — состояние `REPAID` (вычисляемое), закрывать не обязательно.
- **Опция по умолчанию:** без маркера (в отличие от подписок F-30): у кого набор опций сохранён — долги выключены, у кого не сохранён (`ALL`) — включены. Новая функция не должна сама всплывать у тех, кто настраивал набор.
- **Карточка капитала:** `SettingsStore.readParts` (`SettingsStore.kt:107-110`) уже даёт «все» только без сохранённого выбора → у существующих `DEBTS` не входит в итог, пока не выберут. Совпадает с решением пользователя, правок не надо.
- **История капитала:** точки дня пишутся с колонкой `debtsMinor` вперёд; `CapitalReconstruction.build` получает долги параметром по умолчанию (прошлое считается чисто), но в `BuildCapitalHistory`/`BackfillCapitalParts`/`SyncCapitalPast`/`RepairAccountsPast` долги **в этом пункте не прокидываем** (см. «Вне пункта»).
- **Навигация (решено):** долги — третий раздел «Платежей»: «Кэшбэк · Подписки · Долги», `Routes.CASHBACK_BASE + "?section=2"`, вкладка видна при `showCashback || showSubscriptions || showDebts`; при одной включённой секции переключателя нет (как F-30). Нижняя панель — 4 вкладки без изменений. Список — самостоятельный `@Composable DebtsSection(vm, onOpen, onCreate)` (без шапки) в слоте `PaymentsScreen`; отдельного маршрута списка нет (`Routes.DEBTS` не заводим). Карточка и форма — свои маршруты.
- **Напоминания (решено):** `ReminderKind.DEBT_PAYMENT` для обеих сторон, в день плановой строки, если она не покрыта; заголовок «Сегодня платёж по долгу „<название>“ · <сумма>». Свой переключатель в «Уведомлениях», по умолчанию включён. Новых воркеров нет — существующий ежедневный `ReminderWorker`.

### 1. Домен — модель и математика (`B/domain/model/`)

**Новый `Debt.kt`:**
- `enum DebtSide(sign: Int) { OWED_TO_ME(+1), I_OWE(-1) }`.
- `enum RepayPeriod { ONCE, DAY, WEEK, MONTH, YEAR }` + `periodsPerYear`: DAY 365, WEEK 52, MONTH 12, YEAR 1, ONCE — не используется.
- `enum InterestMethod { NONE, FLAT, DIFFERENTIATED, ANNUITY, FIXED_TOTAL }`.
- `data class DebtTerms(method, rateBp: Int = 0, totalToReturn: Money? = null)` — `rateBp` значим для FLAT/DIFF/ANNUITY, `totalToReturn` только для FIXED_TOTAL.
- `data class DebtPayment(id: String, date: LocalDate, amount: Money, note: String?)`.
- `data class Debt(id, side, title: String, counterparty: String?, principal: Money, startDate, firstPaymentDate: LocalDate?, endDate, period: RepayPeriod, terms: DebtTerms, closedAt: LocalDate?, createdAt: Long, payments: List<DebtPayment>)`.
- `data class PlannedPayment(index: Int, date: LocalDate, amount: Money, body: Money, interest: Money)`.
- `enum RowState { ON_TIME, LATE, PARTIAL, DUE, OVERDUE, FUTURE }` (состояния столбиков `ScheduleBars` из макета; ON_TIME/LATE — покрыта полностью, дата закрывшего платежа ≤ / > плановой); `data class PlanRow(planned: PlannedPayment, covered: Money, coveredOn: LocalDate?, daysLate: Int, state: RowState)`.
- `enum DebtSort { NEXT_PAYMENT, REMAINING, TITLE }` (сортировка списка из макета §2; по умолчанию NEXT_PAYMENT).
- `enum DebtState { ACTIVE, OVERDUE, REPAID, CLOSED }`.
- `data class DebtView(debt, rows: List<PlanRow>, totalToRepay, paid, remainingTotal, remainingBody, plannedToDate: Money /* Σ строк с датой ≤ asOf — риска плана */, aheadBy: Money /* paid − plannedToDate, со знаком: «Опережает/Отстаёт на N» */, overdue: Money, overdueSince: LocalDate?, daysOverdue: Int, next: PlanRow?, paymentsLeft: Int, overpaid: Money, state: DebtState, progress: Float /* paid/total 0..1 */, planProgress: Float /* plannedToDate/total 0..1 */)` — `progress`/`planProgress` только доли для полосы, не деньги.
- `data class DebtSideSummary(side, open: List<DebtView>, archive: List<DebtView>, remainingTotal: Money, overdueTotal: Money, overdueCount: Int)`; `data class DebtBoard(owedToMe: DebtSideSummary, iOwe: DebtSideSummary)`.

**Новый `DebtMath.kt` (`object DebtMath`) — формулы:**
- `dates(debt)`: `ONCE` → `[end]`; иначе `f = firstPaymentDate ?: start + 1 период`, даты `f + k·period` (через `plusDays/plusWeeks/plusMonths/plusYears(k)` от `f`, не накопительно — без дрейфа 31-го), `k ≥ 0`, пока `< end`, плюс `end` последней. `N = dates.size ≥ 1`. Для DIFFERENTIATED `prev_1 = start`; для ANNUITY `i` номинальный за период.
- `schedule(debt): List<PlannedPayment>` (P = principal.minor, r = rateBp/10000):
  - **NONE:** тело `floor(P/N)` в каждой строке, остаток копеек — в последнюю; проценты 0.
  - **FLAT:** `I = round(P · r · days(start,end) / 365)`; тело как NONE; проценты `floor(I/N)`, остаток — в последнюю.
  - **FIXED_TOTAL:** `I = totalToReturn − P` (≥ 0 по валидации), раскладка как FLAT.
  - **DIFFERENTIATED:** тело как NONE; проценты строки k = `round(остаток_до_k · r · days(prev_k, date_k) / 365)`, `prev_1 = start`; фактические дни (практика РФ).
  - **ANNUITY:** `i = r / periodsPerYear` (для ONCE: `i = r · days/365`); `A = round(P · i / (1 − (1+i)^−N))` (`BigDecimal`, `MathContext.DECIMAL128`, `HALF_UP` до копейки); строка: проценты `round(остаток · i)`, тело `A − проценты`; **последняя** — тело = весь остаток, сумма = остаток + проценты. При `rateBp == 0` — как NONE.
  - Округление везде `HALF_UP`; сумма тел строк == P ровно.
- `totalToRepay(debt) = Σ amount`.
- `paid(debt, asOf) = Σ payments.date ≤ asOf`.
- `allocate(debt, asOf)`: платежи (≤ asOf) по дате, каждый гасит самую раннюю непокрытую строку (FIFO; в строке — сначала проценты, потом тело), остаток платежа переходит на следующую. Для строки запоминается `coveredOn` = дата платежа, закрывшего её полностью. → `bodyPaid`, `covered`/`coveredOn` по строкам.
- `remainingTotal = max(0, totalToRepay − paid)` — **это и есть значение для капитала**; `remainingBody = max(0, P − bodyPaid)` — справочно («тело · проценты»); `overpaid = max(0, paid − totalToRepay)` (возможно только после правки плана).
- Состояние строки: покрыта полностью → `coveredOn ≤ date` ON_TIME, иначе LATE (`daysLate`); не покрыта и `date < asOf` → OVERDUE (частично — тоже OVERDUE); `date == asOf` → DUE; `0 < covered < amount` в будущем → PARTIAL; иначе FUTURE.
- `plannedToDate = Σ amount(date ≤ asOf)`; `aheadBy = paid − plannedToDate`; `paymentsLeft` = число непокрытых строк.
- `paymentError(debt, amount, asOf): DebtPaymentError?` — `NOT_POSITIVE`, `ABOVE_REMAINING` (`amount > remainingTotal`). При правке платежа остаток считается без него.
- `suggestedPayment(debt, asOf): Money` = `next.amount − next.covered` (сумма по умолчанию в шторке).
- `pastAsPaid(debt, today): List<Pair<LocalDate, Money>>` — для переключателя формы «Прошлые платежи уже внесены»: каждая строка с `date ≤ today` → платёж на её дату на её сумму (id даёт VM).
- `sort(views, DebtSort)`: NEXT_PAYMENT — просроченные сначала, затем по дате `next`; REMAINING — по убыванию `remainingTotal`; TITLE — по названию (`Collator` ru не нужен, `lowercase()`).
- `overdue = max(0, Σ amount(date < asOf) − paid)`; `overdueSince` = дата первой строки OVERDUE; `daysOverdue = days(overdueSince, asOf)`.
- `state`: `paid ≥ totalToRepay` → REPAID; `closedAt ≤ asOf` → CLOSED; `overdue > 0` → OVERDUE; иначе ACTIVE.
- `isOpen(debt, day) = !start.isAfter(day) && (closedAt == null || closedAt.isAfter(day)) && remainingTotal(day) > 0`.
- `capitalValue(debts, day): Long = Σ side.sign · remainingTotal(debt, day)` по `isOpen` (тело + проценты по графику; FIXED_TOTAL — оговорённая сумма − выплачено).
- `sideTotals(debts, day): Pair<Long, Long>` — «мне X · я Y» для строки «Долги» на «Обзоре» (макет §5).
- `view(debt, asOf): DebtView`; `board(debts, asOf): DebtBoard` — open = ACTIVE/OVERDUE, сортировка: OVERDUE сначала (раньше `overdueSince` выше), затем по дате `next`; archive = REPAID/CLOSED, новые сверху по `closedAt`/дате последнего платежа.

**Новый `DebtDraft.kt`:** `data class DebtDraft(side, title, counterparty, principal: Money?, startDate, endDate, period, method, rateBp: Int?, totalToReturn: Money?)`; `enum DebtDraftError { NO_TITLE, NO_AMOUNT, END_BEFORE_START, NO_RATE, RATE_TOO_HIGH (> 100000 bp), TOTAL_BELOW_PRINCIPAL }`; `fun errors(): Set<DebtDraftError>`; `fun toDebt(id, createdAt, payments = emptyList(), closedAt = null): Debt?` (null при ошибках); `fun of(debt)` — для правки. `end == start` разрешено только для ONCE. Превью графика в форме = `DebtMath.schedule(draft.toDebt(...))`.

**Новый `RateText.kt`:** `object RateText { fun parseBp(text: String): Int? }` — перенос логики из `B/ui/deposits/DepositForm.kt:80` (`parseRateBp`) в домен; `DepositForm.parseRateBp` делегирует (поведение не меняется). Зачем: парсинг — домену, под тест.

**Правки:**
- `Capital.kt:8` — `CapitalPart` + `DEBTS("debts")` последним.
- `Features.kt:10` — `Feature.DEBTS("debts", CapitalPart.DEBTS)` после SUBSCRIPTIONS; `:33-37` — `showDebts = has(DEBTS)`, `showPayments = showCashback || showSubscriptions || showDebts`. `decode/encode` (:95-101) не трогать (у существующих — выкл., решение пользователя).
- `Reminders.kt` (напоминания):
  - `:9-18` `ReminderSettings` + `val debts: Boolean = true`; `any` (:18) `|| debts`.
  - `:26-37` `Reminder` + `val debtId: String? = null`; `Kind` (:36) + `DEBT_PAYMENT`.
  - `:44-49` `ReminderKind` + `DEBT_PAYMENT("Платёж по долгу", "долги")`.
  - `:53-58` `ReminderKinds.of` + `if (features.showDebts) add(DEBT_PAYMENT)` (последним — подпись в настройках «…, подписки, долги»).
  - `:78-88` `due(..., debts: List<Debt> = emptyList())` (последним, именованный); перед `return` (:121): если `settings.debts && DEBT_PAYMENT in kinds` — для каждого долга с `state ∈ {ACTIVE, OVERDUE}` (не CLOSED/REPAID) строки `DebtMath.view(d, today).rows` с `date == today` и `covered < amount`: `id = "debt:${d.id}:$date"` (пропуск, если в `sent`), сумма = `amount − covered` (`format()`, при `hidden` — `"•••• ₽"`), `title = "Сегодня платёж по долгу „${d.title}“ · $sum"`, `text` = «Мне должны» / «Я должен» + `· counterparty`, если есть; `debtId = d.id`. Обе стороны одинаково. Просроченные строки не напоминаются (только день платежа).
- `Capital.kt:19-31` `CapitalSnapshot` — поле `openDebts: List<Debt> = emptyList()`.
- `Capital.kt:89-97` `compute(..., today, debts: List<Debt> = emptyList())` (параметр **последним**, именованный — старые вызовы не ломаются); `:132-137` в `raw` — `Triple(DEBTS, DebtMath.capitalValue(debts, today), debts.any { DebtMath.isOpen(it, today) })`; `openDebts` в снимок; `share` для отрицательной — 0 (уже так, :148).
- `Capital.kt:169` `lastChangeOf(..., debts: List<Debt> = emptyList())` — `createdAt` долга и даты платежей ≤ today (как топ-апы).
- `CapitalReconstruction.kt:62-72` `build(..., debts: List<Debt> = emptyList())`; `:96-99` — `CapitalPart.DEBTS to DebtMath.capitalValue(debts, day)`.
- `CapitalSummary.kt:49` и прочие исчерпывающие `when (CapitalPart)` в домене — ветка `DEBTS` (компилятор покажет; в `CapitalSummary` — как у CASH, без строки-подписи).

### 2. Интерфейс репозитория
Новый `B/domain/repository/DebtRepository.kt`: `observeAll(): Flow<List<Debt>>` (с платежами), `observe(id): Flow<Debt?>`, `get(id): Debt?`, `upsert(debt)` (создание и правка, платежи не трогает), `delete(id)` (с платежами), `setClosed(id, date: LocalDate?)` (null — вернуть в работу), `addPayment(debtId, payment)`, `deletePayment(paymentId)`.

### 3. Use-case
Отдельного нет — оркестрации нет, VM зовёт репозиторий и `DebtMath`. Правится `B/domain/usecase/GetCapital.kt`:
- конструктор `:16-24` + `private val debts: DebtRepository` (последним);
- `:27-29` — `money` комбинировать с `debts.observeAll()` вторым `combine` (у типизированного `combine` максимум 5 потоков), `Inputs` (:38-44) + `debts: List<Debt>`;
- `:33` — `compute(..., day, debts = i.debts)`.

### 4. Room (`B/data/local/`)
- `DebtEntity.kt`: `@Entity(tableName = "debts")` — `id: String @PrimaryKey, side: String, title: String, counterparty: String?, principalMinor: Long, startEpochDay: Long, firstEpochDay: Long?, endEpochDay: Long, period: String, method: String, rateBp: Int, totalMinor: Long?, closedEpochDay: Long?, createdAt: Long`. В том же файле `@Dao DebtDao`: `upsert`, `observeAll(): Flow<List<DebtEntity>>`, `observe(id)`, `get(id)`, `deleteById`, `setClosed(id, epochDay: Long?)` (`@Query UPDATE`), `all()`, `clear()`.
- `DebtPaymentEntity.kt`: `@Entity(tableName = "debt_payments", indices = [Index("debtId")])` — `id: String @PrimaryKey, debtId: String, epochDay: Long, amountMinor: Long, note: String?`. `@Dao DebtPaymentDao`: `upsert`, `observeAll()`, `observeFor(debtId)`, `all()`, `deleteById`, `deleteForDebt`, `clear()` (образец `DepositTopUpEntity.kt:21-40`).
- `DebtMappers.kt`: `DebtEntity.toDomain(payments: List<DebtPayment>)`, `Debt.toEntity()`, `DebtPaymentEntity.toDomain()`, `DebtPayment.toEntity(debtId)`. Enum хранится `name`; неизвестное значение → `ONCE`/`NONE`/`OWED_TO_ME` (`entries.firstOrNull`), не падать.
- `CapitalSnapshotEntity.kt:15-19` + `val debtsMinor: Long = 0`; мапперы `:45-50` (`DEBTS to debtsMinor`), `:55-59` (`valueOf(DEBTS)`).
- `AppDatabase.kt:14-20` — `DebtEntity::class, DebtPaymentEntity::class` в `entities`; `:21` `version = 21`; `:25-34` — `debtDao()`, `debtPaymentDao()`; перед `:38` — `MIGRATION_20_21`; `:166` — добавить в `addMigrations`.

**Миграция 20→21** (имена колонок/NOT NULL строго как в entity — Room сверяет схему):
```
CREATE TABLE IF NOT EXISTS `debts` (`id` TEXT NOT NULL, `side` TEXT NOT NULL, `title` TEXT NOT NULL, `counterparty` TEXT, `principalMinor` INTEGER NOT NULL, `startEpochDay` INTEGER NOT NULL, `firstEpochDay` INTEGER, `endEpochDay` INTEGER NOT NULL, `period` TEXT NOT NULL, `method` TEXT NOT NULL, `rateBp` INTEGER NOT NULL, `totalMinor` INTEGER, `closedEpochDay` INTEGER, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))
CREATE TABLE IF NOT EXISTS `debt_payments` (`id` TEXT NOT NULL, `debtId` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, `amountMinor` INTEGER NOT NULL, `note` TEXT, PRIMARY KEY(`id`))
CREATE INDEX IF NOT EXISTS `index_debt_payments_debtId` ON `debt_payments` (`debtId`)
ALTER TABLE capital_days ADD COLUMN debtsMinor INTEGER NOT NULL DEFAULT 0
```
Внимание: у поля `debtsMinor` в entity default-значение в SQL (`DEFAULT 0`) — Room 2.6 сверяет `defaultValue`; поставить `@ColumnInfo(defaultValue = "0")`, иначе падение валидации миграции.

### 5. Реализация репозитория
- `B/data/repository/DebtRepositoryImpl.kt(debtDao, paymentDao, tx: TransactionRunner или db)`: `observeAll` = `combine(debtDao.observeAll(), paymentDao.observeAll())` → группировка по `debtId` (как `DepositRepositoryImpl`); `delete` — удалить платежи и долг в одной транзакции (образец — как `DepositRepositoryImpl.delete`).
- `B/data/repository/sample/SampleDebtRepository.kt` — in-memory (`MutableStateFlow`) для песочницы; стартовый список пустой (демо-данные — не в этом пункте).

### 6. DI
- `B/di/AppContainer.kt` после `:150` — `val debtRepository: DebtRepository by lazy { DebtRepositoryImpl(db.debtDao(), db.debtPaymentDao(), …) }`; импорты (:36-37, :66-67); `:190` — `GetCapital(..., today, debtRepository)`.
- `B/di/SandboxContainer.kt` после `:60` — `val debtRepository: DebtRepository = SampleDebtRepository()`; `:79` — `GetCapital(..., today, debtRepository)`.

### 7. Бэкап (`B/data/backup/`)
- `AutoBackup.kt:83` — `TABLES` + `"debts", "debt_payments"`.
- `BackupManager.kt:60-69` — геттеры `debts = db.debtDao()`, `debtPayments = db.debtPaymentDao()`; импорты entity (:22-31).
- Экспорт после `:396`: `root.put("debts", …)` (все поля entity, nullable → `JSONObject.NULL`), `root.put("debtPayments", …)`; в `capitalDays` (`:399+`) + `debtsMinor`.
- `parse` (`:584-718`): `debts`, `debtPayments` (`objects(...)`, пусто у старых копий), `capitalDays` — `o.optLong("debtsMinor", 0)` (:665-668); поля в `Snapshot`.
- `import` (`:519-547`): `debts.clear()`, `debtPayments.clear()`, затем upsert из снимка — внутри той же транзакции.
- `:722-725` — `FORMAT_VERSION = 11` (комментарий «v11: debts (F-64)»), `STAT_KEYS` + `"debts"`.

### 7a. Напоминания (`B/data/notify/`, WorkManager)
Новый воркер не нужен: `ReminderWorker` (раз в день ~9:00, `ExistingPeriodicWorkPolicy.KEEP`, `ReminderWorker.kt:32-40`) уже зовёт `checkReminders()`; расписание не трогаем.
- `ReminderWorker.kt:45-57` `checkReminders()`: `val debts = debtRepository.observeAll().first()`; `Reminders.due(..., features, debts = debts)` (:54). Остальное (`notifier.allowed()`, `hidden`, `sent`/`markSent`) — как есть: дедуп по `id` `"debt:<id>:<дата>"` → одно уведомление на строку графика.
- `ReminderStore.kt`: `KEY_DEBT = "debt_payment"`; `set` (:21-27) `.putBoolean(KEY_DEBT, settings.debts)`; `read` (:47-53) `debts = prefs.getBoolean(KEY_DEBT, true)`.
- `AppNotifier.kt`: канал `CH_DEBTS` «Долги» (:31-34); `show` `when` (:46-50) `DEBT_PAYMENT -> CH_DEBTS to (OPEN_DEBT + (r.debtId ?: ""))`; публичный заголовок (:60-64) «Платёж по долгу» (без сумм на заблокированном экране); `companion` (:123-129) `const val OPEN_DEBT = "debt:"`, `CH_DEBTS = "debts"`.
- `MainActivity.kt:582` — рядом с `OPEN_DEPOSIT`: `r.startsWith(AppNotifier.OPEN_DEBT) -> nav.navigate(Routes.debt(r.removePrefix(AppNotifier.OPEN_DEBT)))` (префиксы `deposit:`/`debt:` не пересекаются).
- **Как обходятся настройки напоминаний:** уведомление уходит, только если (1) опция «Долги» включена (`ReminderKinds.of` → `DEBT_PAYMENT`), (2) переключатель `ReminderSettings.debts` включён, (3) система разрешает уведомления (`notifier.allowed()`), (4) id ещё не отправлен; при «скрыть суммы» сумма заменяется на `•••• ₽`. Закрытые и погашенные долги не напоминаются. `daysBefore` вкладов на долги не влияет.
- `B/ui/settings/NotificationsScreen.kt:132` — тройка для `DEBT_PAYMENT` (подпись `kind.label`, иконка и цвет — по макету, токеном); `:141-142` — `ReminderKind.DEBT_PAYMENT.label -> s.debts`; `:149-150` — `… -> s.copy(debts = v)`. Подпись «Уведомления» в настройках пополнится сама (`ReminderKinds.subtitle`).

### 8. ViewModel — `B/ui/debts/DebtsViewModel.kt`
Конструктор `(debts: DebtRepository, today: Today)`.
- `board: StateFlow<DebtBoard?>` = `combine(debts.observeAll(), today.date) { d, day -> DebtMath.board(d, day) }.stateIn<DebtBoard?>(viewModelScope, WhileSubscribed(5000), null)`.
- `fun view(id): Flow<DebtView?>` = `combine(debts.observe(id), today.date) { d, day -> d?.let { DebtMath.view(it, day) } }` (экран — `remember(id)` + `collectAsState(null)`).
- `sort: MutableStateFlow<DebtSort>` (по умолчанию NEXT_PAYMENT, в памяти), `board` учитывает его через `DebtMath.sort`.
- `fun preview(draft): List<PlannedPayment>` — чистый вызов домена для превью в форме.
- Действия (`viewModelScope.launch`): `save(draft, id?, pastPaid: Boolean)` (новый id — `UUID`, `createdAt` — `System.currentTimeMillis()`; при `pastPaid` на создании — платежи из `DebtMath.pastAsPaid`; при правке сохранить платежи и `closedAt`), `delete(id)` (с «Вернуть» — `Undo`, восстановление долга с платежами), `close(id)` (`today`, «Погашен досрочно»), `reopen(id)`, `addPayment(debtId, date, amount, note)` / `editPayment(...)` (проверка `DebtMath.paymentError`, при ошибке — не сохранять, вернуть ошибку экрану), `deletePayment(id)` с отменой через `Undo` как в `B/ui/deposits/DepositTopUps.kt`.

### 9. Factory
`B/ui/common/ViewModelFactory.kt` — две ветки `DebtsViewModel` по образцу `:80-86` (AppContainer) и `:133-139` (SandboxContainer): `DebtsViewModel(c.debtRepository, c.today)`; импорт у `:12`.

### 10. Экраны и навигация (`B/ui/debts/`, вид — по макету designer)
- `DebtsSection.kt` — список без шапки (сводка двух сторон, группы, свёрнутые «Погашенные»), используется в слоте «Платежей».
- `DebtDetailScreen.kt` — карточка: сводка, план/факт, платежи, действия.
- `DebtForm.kt` / `DebtEditScreen.kt` — создание/правка (поля, `SelectRow`+`SheetList` для периода и способа, `SlitokDatePicker`, `AmountField`, превью графика).
- `DebtPaymentSheet.kt` — шторка «отметить платёж» (`SlitokSheet`, `AmountField`, `SlitokDatePicker(latest = today)`, сумма по умолчанию = остаток ближайшей строки `next`).
- `PaymentsScreen.kt:35-46` — параметры `debts: @Composable () -> Unit = {}`, `showDebts: Boolean = false`; `:49` — `2.takeIf { showDebts }`; `:59` — подпись «Долги» для 2; `:66-80` — ветка `2 -> debts()`.
- `MainActivity.kt:202` `Routes`: `DEBT = "debt/{id}"` + `debt(id)`, `DEBT_EDIT = "debt_edit?id={id}&side={side}"` + `debtEdit(id: String? = null, side: DebtSide? = null)`; `composable` рядом с `:803-812`; `:761-801` — `PaymentsScreen(..., debts = { DebtsSection(vm, onOpen = { nav.navigate(Routes.debt(it)) }, onCreate = { side -> nav.navigate(Routes.debtEdit(side = side)) }) }, showDebts = features.showDebts)`; вход в секцию — `Routes.CASHBACK_BASE + "?section=2"`.
- Капитал: `B/ui/capital/CapitalScreen.kt:186` — ветка `CapitalPart.DEBTS -> DebtsCapitalSection(...)` (открытые долги со знаком + переход в карточку); `CapitalUi.kt:48` цвет — токен по решению designer, `:56` «Долги»; `OverviewScreen.kt:492` иконка; `PartArt.kt:34` — ветка; прочие исчерпывающие `when` — по компилятору.
- Настройки «Функции» — строка «Долги» появляется сама по `Feature.entries`; проверить подпись (ищется по `Feature` в `B/ui/settings`, добавить заголовок/описание «Долги»).
- «Обзор»: строка «Долги» (чистая сумма + «мне X · я Y» из `DebtMath.sideTotals`), касание → `Routes.CASHBACK_BASE + "?section=2"` (макет §5); сегмент в полосе долей — только при положительной сумме (уже так в `compute`).
- **Дизайн-система (макет `docs/mockups/cycle-21/F-64/analysis.md`), до экранов:**
  - `ui/common/PlanProgressBar.kt` — `PlanProgressBar(fact: Float, plan: Float, color)`: полоса возврата с латунной риской плана (`DebtView.progress` / `planProgress`).
  - `ui/common/ScheduleBars.kt` — `ScheduleBars(items, selected, onSelect, color)`: лента столбиков план/факт; состояние столбика — `RowState` из домена (ON_TIME/LATE/PARTIAL/OVERDUE/FUTURE, DUE рисуется как FUTURE с акцентом); свёртка по месяцам при > 24 строк — чистая функция домена `DebtMath.barsByMonth(rows)` (под тест). Если гейт выберет «накопленную линию» — вместо `ScheduleBars` компонент линии, домену нужна `DebtMath.cumulative(rows, payments)` (точки план/факт по датам).
  - Токен `Slitok.Rose` / `Slitok.RoseTint` в `ui/theme` (цвет части `DEBTS`, `CapitalUi.kt:48`) — значение по макету, на гейте.
  - На каждый: раздел в `docs/design-system/README.md`, пример в `docs/design-system/showcase.html` и в `B/ui/showcase/ShowcaseScreen.kt` (правило `ui/CLAUDE.md`).
  - «+» в разделе: шторка с двумя `TileButton` «Мне должны» / «Я должен» (отступление от `AddSheet` — на гейте; если не утвердят — `AddSheet` недоступен по смыслу, тогда сторона выбирается в форме).
- Финальный вид экранов утверждается на макете (гейт 2); план фиксирует только данные и маршруты.

### 11. Тесты (`T/domain/`)
- `DebtScheduleTest`: `none_monthly_equalBodies_remainderInLast` (10 000,00 на 3 мес. → 3333,33/3333,33/3333,34); `once_singleRowAtEnd`; `dates_monthEnd_noDrift` (старт 31.01 → 29.02/31.03 и т.п. от старта, конец = endDate); `dates_lastIsEnd_whenNotAligned`; `flat_interestOverTerm` (100 000, 12%, 365 дн. → проценты 12 000, тела = P); `fixedTotal_spreadsDifference`; `differentiated_interestOnBalance_actualDays`; `annuity_equalPayments_lastClosesBalance` (100 000, 12%, 12 мес. → платёж 8 884,88; Σтел == P); `annuity_zeroRate_equalsNone`; `bodiesSumEqualsPrincipal_allMethods` (инвариант по всем способам и периодам).
- `DebtScheduleTest` (доп.): `firstPaymentDate_shiftsRows_endStaysLast`.
- `DebtProgressTest`: `allocate_fifo_earliestRowFirst_interestThenBody`; `overpayment_coversNextRows`; `remainingBody_and_remainingTotal`; `overdue_onlyPastRows` (строка на сегодня — DUE, не OVERDUE); `overdueSince_and_days`; `rowStates_onTime_late_partial_overdue_future` (LATE с `daysLate`); `aheadBy_plannedToDate_sign`; `paymentError_aboveRemaining_and_notPositive`; `suggestedPayment_isRestOfNextRow`; `pastAsPaid_rowsUpToToday`; `state_repaid_beatsClosed`; `state_closed`; `sort_threeModes`; `barsByMonth_over24`.
- `DebtCapitalTest`: `owedToMe_plus_iOwe_minus`; `closed_outOfCapital_fromCloseDay`; `notStarted_outOfCapital`; `interest_inCapital` (ANNUITY без платежей → значение = Σ плана, тело + проценты); `fixedTotal_capitalIsTotalMinusPaid`; `sideTotals`; `calculator_debtsPart_includedOnlyWhenSelected` (через `CapitalCalculator.compute`, `DEBTS` в/вне `included` — итог меняется/нет, `hasData`); `reconstruction_debtsByDay`.
- `DebtBoardTest`: `overdueFirst_thenNextDue`; `archive_repairedAndClosed`; `sideTotals`.
- `DebtDraftTest`: ошибки каждой `DebtDraftError`; `endEqualsStart_onlyOnce`; `roundTrip_of_toDebt`.
- `RemindersTest` (дополнить существующий в `T/domain/`, иначе создать `DebtRemindersTest`): `debtRow_today_uncovered_reminds_bothSides` (текст «Сегодня платёж по долгу „X“ · 5 000 ₽»); `debtRow_covered_noReminder`; `debt_closedOrRepaid_noReminder`; `debt_switchOff_noReminder`; `debts_featureOff_noReminder`; `hidden_amountMasked`; `alreadySent_skipped`; `partialRow_remindsRest`; `ReminderKinds.of` с `DEBTS` → содержит `DEBT_PAYMENT`.
- `RateTextTest`: `"12,5" → 1250`, `"12.5%" → 1250`, мусор → null (поведение прежнего `parseRateBp`).
- `FeaturesTest` (дополнить): `debtsOnly_showsPaymentsTab`; `debts_capitalPart`; `decode_savedSetWithoutDebts_keepsDebtsOff`; `decode_null_includesDebts`. Существующие проверки, завязанные на 6 опций (`keptLabel`), обновить под 7 — не ослаблять.

### Критерии готовности
- `./gradlew testDebugUnitTest assembleDebug` зелёные; `DesignSystemGuardTest` не тронут.
- Инварианты: суммы только `Money`/`Long` минорных, без `Double`/`Float` (кроме `progress` для полосы); Σ тел графика == principal для любого способа/периода; последняя дата графика == endDate; `remainingTotal ∈ [0, totalToRepay]`; капитал = Σ sign·remainingTotal по открытым (тело + проценты); платёж > остатка не сохраняется; одно напоминание на строку графика; выключенная опция или невыбранная карточка — итог капитала не меняется; `domain/` без `android.*`.
- Миграция 20→21 на устройстве поверх существующей установки: данные целы, приложение открывается; старая копия (v10) восстанавливается без долгов, новая (v11) — с долгами и платежами.
- На устройстве: включить «Долги» в «Функциях» → секция в «Платежах»; создать долг каждой стороны с аннуитетом; отметить платёж; просроченный долг виден первым; закрыть — уходит в архив и из капитала; карточка «Долги» в капитале: «должен я» уменьшает итог на остаток с процентами; долг с плановой строкой на сегодня → уведомление «Сегодня платёж по долгу „…“ · …» (проверить запуском воркера или `checkReminders` при старте), тап открывает карточку долга; выключенный переключатель в «Уведомлениях» — уведомления нет.

### Вне пункта (не делаем сейчас)
- «Без графика» (`FREE`) — только если утвердят на гейте.
- Прокидка долгов в `BuildCapitalHistory`/`BackfillCapitalParts`/`SyncCapitalPast` (прошлые дни графика капитала до появления долга останутся без него) и события истории капитала (`CapitalEvents`).
- Тур (`Tour.kt:10-14`), шаг `EmptyStart`, демо-долги в песочнице.

### Для дизайнера — экраны и состояния (без визуала)
0. Сверено с `docs/mockups/cycle-21/F-64/analysis.md`. Отличие по решению пользователя: часть капитала = остаток **с процентами** (не только тело, §5 анализа). Открытые вопросы гейта из анализа: «+» через `TileButton`, цвет просрочки, лента или линия, токен `Rose`, «Без графика»; «Сумма сверху» уже утверждена (`FIXED_TOTAL`).
1. **Точка входа:** третий раздел «Платежей» «Кэшбэк · Подписки · Долги» (решено); список рендерится одним `DebtsSection`. Строка «Долги» на «Обзоре» ведёт сюда.
1a. **Уведомления:** строка «Платёж по долгу» в «Уведомлениях» (иконка, цвет); вид системного уведомления (заголовок с суммой, вторая строка — сторона · контрагент).
2. **Список долгов:** две стороны («Должны мне» / «Должен я») — переключатель или две группы; на стороне: итог остатка, сумма просрочки и число просроченных. Строка долга: название, контрагент (опц.), остаток к выплате, прогресс оплачено/всего, ближайший платёж (дата+сумма) или метка просрочки (дней, сумма), состояние ACTIVE/OVERDUE. Архив (REPAID/CLOSED) — свёрнут.
   - Состояния: пусто на стороне / пусто вообще; только архив; переплата.
   - Действие «+» (`SectionActions`, только «Вручную» — скринов нет): с выбранной стороной.
3. **Форма долга (создание/правка):** сторона, название, контрагент (опц.), сумма, дата выдачи, конечная дата, периодичность (5 вариантов), проценты: переключатель → способ (NONE скрыт при выкл.; FLAT/DIFF/ANNUITY — поле ставки % годовых; FIXED_TOTAL — поле «вернуть всего»). Превью графика: число платежей, размер платежа (или первый/последний для DIFF), переплата, итого. Ошибки валидации по полям.
4. **Карточка долга:** шапка (название, сторона, контрагент), сводка: всего к возврату / оплачено / остаток (тело и с процентами) / просрочка; полоса план против факта; график строк (дата, сумма, тело/проценты, состояние PAID/PARTIAL/DUE/OVERDUE/FUTURE, покрыто); история фактических платежей (дата, сумма, заметка; удаление с отменой); действия: «Отметить платёж», «Изменить», «Закрыть долг» / «Вернуть в работу», «Удалить» (с подтверждением).
   - Состояния: REPAID (полностью вернули, «закрыть» предлагается), CLOSED (закрыт вручную, недоплата видна), переплата.
5. **Шторка платежа:** сумма (по умолчанию — остаток ближайшей строки), дата (≤ сегодня), заметка (опц.).
6. **Капитал:** секция/карточка `DEBTS` — цвет и иконка (новые токен/иконка), список открытых долгов со знаком; значение итога части может быть отрицательным (полоса долей — только положительные).
7. **Настройки «Функции»:** строка «Долги» (заголовок, короткое описание).
