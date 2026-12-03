# Карта кода — цикл 21 (F-64 «Учёт долгов»)

Базовый путь: `app/src/main/java/ru/maxrubtsoff/bankagg/` (далее `B/`). Тесты: `app/src/test/java/ru/maxrubtsoff/bankagg/` (далее `T/`).

## 1. Функциональные опции (Features)

| Где | Что |
|-----|-----|
| `B/domain/model/Features.kt:4-10` | `enum Feature(key, capitalPart)`: ACCOUNTS, DEPOSITS, CURRENCY, CASH (с `CapitalPart`), CASHBACK, SUBSCRIPTIONS (без капитала). Новая опция = новая константа + ключ |
| `B/domain/model/Features.kt:18` | `enum AppTab { OVERVIEW, CAPITAL, PAYMENTS, SETTINGS }` |
| `B/domain/model/Features.kt:25-37` | `data class Features(enabled)`, `has(f)`, `capitalParts`, `showCapital`, `showCashback`, `showSubscriptions`, `showPayments` (=cashback||subscriptions) |
| `B/domain/model/Features.kt:43-55` | `showOverview`, `tabs` (порядок вкладок), `firstTab` |
| `B/domain/model/Features.kt:58-76` | `showCaptureLog`, `collectsNotifications`, `needsBanks` (ACCOUNTS||DEPOSITS||CASHBACK), `showNewBanksPrompt`, `showNotifAccessOn*` |
| `B/domain/model/Features.kt:79-87` | `keptLabel` («Всё» / «N из M» через `Feature.entries.size`), `toggle(f)` (последнюю опцию выключить нельзя) |
| `B/domain/model/Features.kt:90-101` | `ALL`, `decode(keys)` / `encode(f)`; подписки кодируются маркером `no:subscriptions` (F-30). Для новой опции: пустой набор → ALL, т.е. новая опция по умолчанию включена у старых пользователей — проверить, нужен ли аналогичный маркер |
| `B/data/settings/SettingsStore.kt:84-92` | `_features` StateFlow из prefs (`KEY_FEATURES`=`"features"`, строка 272), `setFeatures`, `currentFeatures()` |
| `B/domain/repository/SettingsRepository.kt:9-31` | интерфейс: `features`, `capitalParts` («все по умолчанию»), онбординг-флаг |
| `B/data/repository/sample/SampleSettings.kt:19-38` | подмена для песочницы (тур/витрина) |
| `B/di/SandboxContainer.kt:44-49` | песочница получает `Features` через `SampleSettings(features)` |
| Включение в UI | `B/ui/MainActivity.kt:537` (`features` из `settings.features`), `:861` (`onOpenFeatures` → `Routes.SETTINGS_FEATURES`), `:953` (экран `SETTINGS_FEATURES`) |
| Онбординг | `B/domain/model/EmptyStart.kt:28-39` — `plan(features,…)` добавляет шаги по DEPOSITS/CURRENCY/CASH; `B/ui/MainActivity.kt:1020-1022` (`LEARNING`, `features`, `toursDone`) |
| Туры | `B/domain/model/Tour.kt:10-14` — `TourSection` ↔ `Feature` (новой секции для долгов нужна запись здесь) |
| Проверки по опции | `B/domain/model/BankSummary.kt:35-39`, `B/domain/model/Reminders.kt:53-57` (`ReminderKinds.of`: DEPOSIT_ENDING, SUBSCRIPTION — для долгов напоминания сюда), `B/domain/model/HiddenAmounts.kt:93-94`, `B/data/notify/ReminderWorker.kt:53-54` |
| Вкладки | `B/ui/MainActivity.kt:541` (`tabs = topDests.filter { it.tab in features.tabs }`), `:595-600` (уход со скрытой вкладки → `startRouteOf`), `:254-266` (`TopDest`, `topDests`, `startRouteOf`) |
| Кандидаты в тесты | `T/domain/` — тестов на `Features` в выборке не смотрел (искать `FeaturesTest*` при планировании) |

## 2. Аналог — вклады (Deposit*)

| Слой | Файл:строка | Что |
|------|-------------|-----|
| Модель | `B/domain/model/Deposit.kt:14` | `enum AccrualMethod { LINEAR, CAPITALIZATION, PAYOUT }` |
| Модель | `B/domain/model/Deposit.kt:24-55` | `data class Deposit(id, brand, title?, principal: Money, rateBp: Int, startDate, endDate, exitAmount?, method, createdAt, topUps)`; `investedAt`, `countedTopUps`, `investedTotal`, `ratePercent`, `termDays` |
| Модель | `B/domain/model/Deposit.kt:57` | `data class DepositTopUp(id, date, amount: Money)` — образец «платежа» для долгов (ручная отметка) |
| Чистая математика | `B/domain/model/DepositMath.kt:19` | `object DepositMath`: `project` :49, `isActive` :121, `valueOn` :124, `summary` :146, `completed` :171, `currentValueByBank` :178, `monthBars` :216, `nextAccrual` :256; приватные `computedIncome` :274, `fraction` :286, `monthly` :317 |
| Прочие модели | `B/domain/model/DepositGroups.kt`, `DepositSort.kt`, `DepositBatch.kt`, `DepositShot.kt`, `DepositMatch.kt`, `DepositParser.kt` | группы, сортировка, пакетное распознавание скринов, парсер |
| Интерфейс репо | `B/domain/repository/DepositRepository.kt:8-18` | `observeAll`, `observe(id)`, `get`, `add`, `update`, `delete`, `addTopUp(depositId, topUp)` :17, `deleteTopUp(id)` :18 |
| Интерфейс репо (скрины) | `B/domain/repository/DepositShotRepository.kt:8-24` | для долгов не нужен |
| Use-case | `B/domain/usecase/RecognizeDepositShot.kt` (OCR-распознавание, для долгов не нужен) | |
| Entity | `B/data/local/DepositEntity.kt:11` | `@Entity(tableName = "deposits")` |
| Entity | `B/data/local/DepositTopUpEntity.kt:13` | `@Entity(tableName = "deposit_topups", indices = [depositId])` — колонки: `id TEXT, depositId TEXT, epochDay INTEGER, amountMinor INTEGER` (см. миграцию :139) |
| DAO | `B/data/local/DepositDao.kt:9-31` | `upsert`, `observeAll`, `get`, `observe`, `deleteById`, `all`, `clear` |
| DAO | `B/data/local/DepositTopUpEntity.kt:21-40` | `upsert`, `observeAll`, `all`, `deleteById`, `deleteForDeposit`, `clear` |
| Mappers | `B/data/local/DepositMappers.kt:9` `DepositEntity.toDomain()`, `:22` `Deposit.toEntity()` (топ-апы мапятся в репо, не здесь) |
| Реализация репо | `B/data/repository/` — `DepositRepositoryImpl(depositDao, depositTopUpDao)` (вызов в `di/AppContainer.kt:127`); сам файл — искать `DepositRepositoryImpl.kt` |
| Scope-обёртка | `B/domain/usecase/MyBanksScope.kt` — `MyBanksScope.Deposits(repo, banks)` (AppContainer.kt:127) — фильтр «мои банки»; для долгов решить, нужна ли |
| Room DB | `B/data/local/AppDatabase.kt:14-22` entities; `:21` **`version = 20`**; `:25-34` DAO-геттеры (`depositDao():30`, `depositTopUpDao():33`, `subscriptionDao():25`) |
| Миграции | `B/data/local/AppDatabase.kt:39` `MIGRATION_19_20` (тело :40-45), `:46` `MIGRATION_18_19`, `:53` 17→18 (cash_changes :56), `:63` 16→17, `:74` 15→16 (capital_days :77), `:85` 14→15, `:92` 13→14, `:102` 12→13 (subscriptions :105), `:114`, `:123`, `:137` 9→10 (deposit_topups :139) |
| Регистрация миграций | `B/data/local/AppDatabase.kt:166` `.addMigrations(MIGRATION_9_10 … MIGRATION_19_20)` — **новая миграция 20→21 сюда и `version = 21`** |
| Шифрование | `B/data/local/DatabaseCipher.kt` (SQLCipher, без изменений при новой таблице) |
| DI | `B/di/AppContainer.kt:126-128` `depositRepository` (`MyBanksScope.Deposits(DepositRepositoryImpl(db.depositDao(), db.depositTopUpDao()), banks)`); `:110` `eventRepository`, `:150` `subscriptionRepository` (`SubscriptionRepositoryImpl(db.subscriptionDao())`) — образец для нового репо: `by lazy` |
| DI import | `di/AppContainer.kt:36-37, 66-67` (импорты репо) |
| Use-case по капиталу | `B/domain/usecase/GetCapital.kt:16` (конструктор получает `depositRepository`, AppContainer.kt:189-190) |
| ViewModel | `B/ui/deposits/DepositsViewModel.kt` (конструктор: depositRepository, depositShotRepository, …, recognizeDepositShot, depositShotImageStore) |
| ViewModelFactory | `B/ui/common/ViewModelFactory.kt:12` (импорт), `:80-86` и `:133-139` — две ветки `DepositsViewModel` (`isAssignableFrom`). Для долгов: новая ветка по образцу, `:44`, `:59` — прочие VM |
| Экраны | `B/ui/deposits/DepositsScreen.kt` (список), `DepositDetailScreen.kt` (карточка, график `DepositMonthsChart.kt`, платежи `DepositTopUps.kt`), `DepositForm.kt` (форма), `DepositManualScreen.kt` (ручной ввод), `DepositAddScreen.kt`, `DepositBatchScreen.kt`, `DepositShotPreviewScreen.kt`, `DepositUi.kt` (общие UI-части) |
| Ручная отметка-образец | `B/ui/deposits/DepositTopUps.kt` — секция «пополнения» в карточке вклада (готовый шаблон для «платежей по долгу») |
| Маршруты (MainActivity) | `B/ui/MainActivity.kt:202` `private object Routes`; `DEPOSITS_ADD`:904, `DEPOSITS_SHOT`:913, `DEPOSITS_BATCH`:923, `DEPOSITS_MANUAL`:933, `DEPOSITS_MANUAL_EDIT`:936, `DEPOSITS_DETAIL`:941 (`depositDetail(id)` с аргументом); шаблон `Routes.depositDetail/depositManualEdit` — в объекте Routes |
| Deep link | `MainActivity.kt:582` (`AppNotifier.OPEN_DEPOSIT` → depositDetail) |
| Уведомления | `B/data/notify/AppNotifier.kt` (`OPEN_DEPOSIT`), `B/domain/model/Reminders.kt:55` (`DEPOSIT_ENDING`) |
| Тесты домена (образец) | `T/domain/DepositMathTest.kt`, `DepositTopUpTest.kt`, `DepositSortTest.kt`, `DepositBatchTest.kt`, `DepositMatchTest.kt`, `DepositParserTest.kt`, `DepositViewsTest.kt`, `DepositScreensTest.kt` |

## 3. Капитал

| Где | Что |
|-----|-----|
| `B/domain/model/CapitalCalculator.kt` | **файл не найден по этому пути** — класс `CapitalCalculator` с `compute(accounts, deposits, fx, rates, cash, parts, day)` вызывается из `GetCapital.kt:33`; искать `grep "object CapitalCalculator"` в `B/domain/model/` (в правилах домена назван как тестируемый) |
| `B/domain/usecase/GetCapital.kt:16` | `class GetCapital(ledger, deposits, fx, rates, cash, settings, today)`; `:27` combine по счетам/вкладам/валюте/курсам/наличным |
| `GetCapital.kt:31-33` | `combine(money, settings.capitalParts, settings.features, today.date)`; `kept = features.capitalParts`; `CapitalCalculator.compute(…, parts intersect kept, day)` — **флаг «карточка выбрана»** = `SettingsRepository.capitalParts: Set<CapitalPart>` (`domain/repository/SettingsRepository.kt:30-31`), реализация `SettingsStore.kt:114` (`_parts`) |
| `GetCapital.kt:39` | `data class` входа (accounts, deposits, fx, rates, cash) |
| `B/domain/model/Features.kt:30` | `capitalParts` по опциям (`Feature.capitalPart`) |
| Enum `CapitalPart` | определён в `B/domain/model/` (grep `enum class CapitalPart`); значения ACCOUNTS, DEPOSITS, CURRENCY, CASH (используется в `Features.kt:4`) — для долгов **нужен новый `CapitalPart`** (например DEBTS) + `Feature.DEBTS(…, CapitalPart.DEBTS)` |
| Снимки истории | `B/domain/usecase/BuildCapitalHistory`, `RecordCapitalDay`, `BackfillCapitalParts`, `SyncCapitalPast` (AppContainer.kt:206-223) — при новом `CapitalPart` учесть backfill/историю |
| Экран | `MainActivity.kt:813-833` (`Routes.CAPITAL`, `parts = CapitalPart.entries.filter { it in features.capitalParts }`) |
| Настройка «что входит в итог» | `SettingsRepository.capitalParts` — UI-переключатель искать по `setCapitalParts` / `capitalParts` в `B/ui/settings` |

## 4. Раздел «Платежи» (ui/subscriptions)

| Файл:строка | Что |
|-------------|-----|
| `B/ui/subscriptions/PaymentsScreen.kt:34-37` | `@Composable fun PaymentsScreen(cashback: @Composable (monthOffset, byCategory, …) -> Unit, subscriptions: @Composable () -> Unit, …)` — слоты-секции; кэшбэк и подписки передаются как composable-лямбды. Новая секция «долги» = ещё один слот |
| `B/ui/subscriptions/SubscriptionsSection.kt` | секция подписок (содержимое вкладки) |
| `B/ui/subscriptions/SubscriptionScreens.kt` | экраны подписок (карточка/редактирование) |
| `B/ui/subscriptions/SubscriptionsViewModel.kt` | VM подписок: `SubscriptionRepository`, `LedgerRepository`, `CashbackRepository`, `today`, `undo` (AppContainer/ViewModelFactory.kt:59) |
| `B/ui/MainActivity.kt:761-801` | `composable(Routes.CASHBACK, …)`: `PaymentsScreen` получает `showCashback = features.showCashback` (:795), `showSubscriptions` (:796), `showNotifAccess = features.showNotifAccessOnPayments` (:797); подписки :788-789 (`onOpen`, `onCreate`) |
| `MainActivity.kt:803-812` | `Routes.SUBSCRIPTION_EDIT`, `Routes.SUBSCRIPTION` (`onEdit`) |
| Маршрут Платежей | `TopDest(AppTab.PAYMENTS, Routes.CASHBACK, Routes.CASHBACK_BASE, "Платежи", Icons.Filled.Percent)` — `MainActivity.kt:260`; секции по индексу: `Routes.CASHBACK_BASE + "?section=1"` = подписки (:982, :1113) |
| Сейчас показывается | кэшбэк (по месяцам, `monthOffset`, `byCategory`) и подписки (активные, `HiddenAmounts.kt:93-94`) |
| Добавление секции | 1) слот в `PaymentsScreen` (:34), 2) вызов в `MainActivity` (:761-801), 3) индекс секции `?section=N` (как :1113), 4) видимость через `Features` (`showPayments` = cashback||subscriptions — **расширить**, Features.kt:37), 5) `Features.tabs` (:46-52) |
| Пустое состояние | `B/domain/model/EmptyStart.kt:28-39` (план «что добавить») |

## 5. Навигация

| Файл:строка | Что |
|-------------|-----|
| `B/ui/MainActivity.kt:202` | `private object Routes` (все маршруты, константы + функции-билдеры) |
| `B/ui/MainActivity.kt:227` | `SETTINGS_FEATURES` |
| `B/ui/MainActivity.kt:254-262` | `class TopDest` + `topDests` (4 вкладки: OVERVIEW, CAPITAL, PAYMENTS, SETTINGS) — **сейчас 4 вкладки максимум** |
| `B/ui/MainActivity.kt:265-266` | `startRouteOf(features)` |
| `B/ui/MainActivity.kt:537-541` | `features` + `tabs` (фильтр по `features.tabs`) |
| `B/ui/MainActivity.kt:595-602` | `LaunchedEffect`: если текущий маршрут — скрытая вкладка, уход на стартовую |
| `B/ui/MainActivity.kt:698-705` | `bottomBar = {…}` (нижняя панель) |
| `B/ui/MainActivity.kt:1130-1139` | `BottomBar` в стиле «Слиток» (плавающая, брасовый активный «pill») |
| `B/ui/MainActivity.kt:1106-1113` | `tourScreenOf(section, features)` — маршруты туров |
| `B/ui/MainActivity.kt:613` | B-36: тап по вкладке открывает её сверху (`jumpTo`/`openTab`) |
| `B/ui/MainActivity.kt:1122-1123` | `jumpTo`/`popBackStack` до `CAPITAL` |
| Варианты для долгов (к решению на анализе) | отдельная вкладка (сейчас max 4 — требует пересмотра `AppTab`/`TopDest`/`tabs`) или секция внутри PAYMENTS (`Features.showPayments`, `PaymentsScreen`) |

## 6. Бэкап (data/backup)

| Файл:строка | Что |
|-------------|-----|
| `B/data/backup/AutoBackup.kt:83` | `TABLES = arrayOf("accounts","transactions","cashback","deposits","deposit_topups","fx_operations","cash","cash_changes","subscriptions")` — список таблик для авто-триггера (`onInvalidated` :45). **Новые таблицы долгов добавить сюда** |
| `B/data/backup/BackupManager.kt:60-69` | геттеры DAO (`deposits`, `topUps`, `subscriptions`, …) — добавить геттер нового DAO |
| `B/data/backup/BackupManager.kt:302-311` | «v8/v10» — блок `subscriptions` в JSON; формат версионирован комментариями → новая версия формата (`v11`?) + запись `root.put("debts", …)` |
| `B/data/backup/BackupManager.kt:354-390` | кэшбэк и вклады (`deposits.all()` :381, `root.put("deposits")` :390) — образец экспорта; импорт — искать `deposits` в том же файле (восстановление) |
| `B/data/backup/BackupManager.kt:4, 22-31` | импорты Entity |
| Шифрование копии | `B/data/backup/BackupCipher.kt`, `BackupPassword` (AppContainer.kt:149) — без изменений |
| Тесты | поиск `T/**/Backup*Test*` — не проверял |

## 7. UI-компоненты (ui/common)

| Файл:строка | Компонент |
|-------------|-----------|
| `ui/common/Fields.kt:70` | `SlitokField(…)` — текстовое поле |
| `ui/common/Fields.kt:144` и `:207` | `AmountField(…)` (две перегрузки) — **ввод суммы** |
| `ui/common/Sheets.kt:90` | `SlitokSheet(onDismiss, scroll, imeField, content)` — шторка (bottom sheet) |
| `ui/common/Sheets.kt:365` | `SlitokDatePicker(initial, onPick, onDismiss, latest)` — **выбор даты** |
| `ui/common/Sheets.kt:308` | `InlineSheetLayer(host, …)` — встроенная шторка |
| `ui/common/SheetList.kt:42` | `SheetList(…)`, `:57` `SheetRow(…)`, `:104` `SheetIconTile` — **списки в шторке** (для выбора периодичности/способа процентов) |
| `ui/common/BankPickSheet.kt:22` | `BankPickSheet(selected, onPick, onDismiss, onClear, banks)` — выбор банка/кредитора |
| `ui/common/BankSheet.kt:50` | `BankSheet(…)` |
| `ui/common/Buttons.kt:257` | `AddSheet(title, onShots, onManual, onDismiss)` — шторка «добавить» |
| `ui/common/AmountText.kt:36,57` | `AmountText(…)` — вывод суммы |
| `ui/common/HiddenAmounts.kt:118` | `MoneyText(…)` — вывод денег с учётом «скрыть суммы» |
| `ui/common/ScreenHeader.kt` | заголовок экрана |
| `ui/common/SearchField.kt:38` | `SearchField` |
| `ui/common/SummaryRow.kt`, `DeltaLine.kt`, `Sparkline.kt`, `ChartOverview.kt`, `CapitalChart.kt` | сводки/графики (для план-vs-факт графика долга — кандидаты) |
| `ui/common/Controls.kt`, `PeriodChips.kt` | переключатели/чипы периода |
| `ui/common/LongPressMenu.kt`, `MoreMenu.kt` | меню |
| `ui/common/Undo.kt`, `Snackbars.kt` | отмена/снек |
| `ui/common/Collapse.kt`, `PagerTabs.kt`, `SectionPager.kt` | секции/вкладки внутри экрана |
| `ui/common/ViewModelFactory.kt` | фабрика VM — ветки `isAssignableFrom` (см. §2) |

Тема: `B/ui/theme/` (Slitok, AppTypography, Motion) — цвет/шрифт только токенами (`DesignSystemGuardTest`).

## 8. Состояние слоёв для долгов (чего нет)

| Слой | Статус |
|------|--------|
| Модель `Debt*` в домене | **нет** |
| Чистая логика (график, план/факт, проценты) | **нет** (образец — `DepositMath.kt`) |
| Интерфейс репо | **нет** (образец — `domain/repository/DepositRepository.kt`) |
| Use-case | **нет** (образец — `GetCapital.kt`, `MyBanksScope.kt`) |
| Entity/DAO/Mappers + миграция 20→21 | **нет** (`AppDatabase.kt:21, :166`) |
| Реализация репо | **нет** |
| DI `by lazy` | **нет** (`AppContainer.kt:126-150`) |
| ViewModel + Factory-ветка | **нет** |
| Экраны | **нет** |
| Маршруты | **нет** (`MainActivity.kt:202-262`) |
| Opция `Feature` + `CapitalPart` | **нет** (`Features.kt:4-10`, `Features.kt` `CapitalPart`) |
| Бэкап | **нет** (`AutoBackup.kt:83`, `BackupManager.kt`) |
| Тесты домена | **нет** |

## 9. Открытые места, не проверены
- Точный путь `CapitalCalculator`, `CapitalPart`, `DepositRepositoryImpl`, `DepositShot*` в `data/repository` и `Features`-тестов — не вычитывались (найти `Glob`).
- Тело миграций `MIGRATION_19_20` (AppDatabase.kt:40-45) не читал.
- Тела `BackupManager` для импорта и `DepositTopUps.kt` не читал.
