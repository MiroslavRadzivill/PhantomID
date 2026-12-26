# Отчёт по Задаче 001 + Read-Only Causal Bus v1

Исполнитель: Antigravity.

## Коммиты (в `main`)
- `8ca08b6` — **Радар рассинхрона процесса** (`StaleProcessDetector`, `XposedConfigExporter` с `exportedAtMs`/`configVersion`/`payloadHash`, `RootAppController.inspectProcessSync`, `ProcessSyncBanner`, `StaleProcessDetectorTest`). CI `51791283910` = `success`.
- `ff2bed0` — **Read-Only Causal Bus v1** (`docs/agent-bus/CAUSAL_BUS_V1.md`, `CausalBusContract.kt`, `CausalCorrelator.kt`, `CausalBusProvider.kt`, `CausalBusClient.kt`, `CausalBusCard.kt`, `CausalCorrelatorTest.kt`, `AndroidManifest.xml`, `AppSpoofViewModel.kt`, `AppSpoofScreen.kt`). CI [`51818156082`](https://github.com/MiroslavRadzivill/PhantomID/actions/runs/51818156082) = **`completed / success`**.

## Что сделано по Задаче 001
1. `XposedConfigExporter.kt`: добавлены `exportedAtMs`, `configVersion`, канонический SHA-256 `payloadHash`; метаданные сохраняются для неизменившихся приложений.
2. `StaleProcessDetector.kt` + `RootAppController.inspectProcessSync`: чтение `/proc/<pid>/stat` (поле 22 через `lastIndexOf(')')`), `btime`, `CLK_TCK`, проверка при открытии/возврате экрана и после действий (ноль фона).
3. `ProcessSyncBanner.kt`: плашка устаревшего процесса с кнопкой перезапуска (`forceStopTarget()`), возраст самого старого процесса при нескольких PID, честное сообщение при отсутствии root.
4. Отображение `IncompleteRestore` при наличии следов прерванного восстановления слота (`.restore_tmp` / `.rollback_tmp`).
5. Тесты: `StaleProcessDetectorTest.kt` + `CausalCorrelatorTest.kt` — зелёные в CI.

## Дополнительно: Read-Only Causal Bus v1
- Единый контракт: `docs/agent-bus/CAUSAL_BUS_V1.md`.
- Защита: `com.neuromaniac.permission.READ_CAUSAL_BUS` (`protectionLevel="signature"`, общий release-ключ `CN=Neuromaniac AI`), без `sharedUserId`, без демона и опроса.
- Провайдер `com.neuromaniac.phantom.causal`: только `call("causal.v1.query", pkg, null)`, без сырых идентификаторов.
- Клиент `CausalBusClient` + ранжирование `CausalCorrelator` + on-tap карточка `CausalBusCard` в `AppSpoofScreen` (также подмешивает локальный `processSyncState`).

## Границы и проверка на устройстве
- Новых каналов подмены идентификаторов нет, секретов в репо нет.
- На телефоне: обновить все 4 приложения одним release-ключом, открыть приложение в `PhantomID` и нажать «Проверить связи (4 прил.)».

## Задача 002: Сторож auto-reset и гибернации
- `HibernationGuard.kt`: проверка при открытии `AppsScreen` (`isAutoRevokeWhitelisted` на Android 11+, `MATCH_ARCHIVED_PACKAGES`/`isArchived` на Android 15+), строгая валидация имён пакетов.
- `HibernationBanner.kt` + `AppsViewModel.kt` + `AppsScreen.kt`: баннер показывается только при наличии проблем; действия только по тапу (системные настройки или `cmd appops set ... AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore` через `RootAppController.disableAutoReset`).
- `HibernationGuardTest.kt`: unit-тесты классификации, форматирования и фильтрации имён пакетов.

## Обновление: удаление Causal Bus + понятная вкладка «Профили»
- Удалён `Read-Only Causal Bus v1` (`READ_CAUSAL_BUS`, провайдер, клиент, коррелятор, карточка, тесты, `CAUSAL_BUS_V1.md`).
- `RandomDevicePresets.friendlyLabel()` + `ProfilesTabViewModel` + `ProfilesTabScreen`: понятные названия устройств (`Samsung Galaxy S25 Ultra (SM-S938B)` и др.), реальные имена привязанных приложений вместо «Приложений: N», режим (`рандом при запуске` / `фикс. профиль`), поиск по устройству и приложению, краткое пояснение сверху.

## Финальный статус (`1a71dd4` + `9bf930c`, CI `51897227712` = `success`)
- Вкладка «Профили» переделана с группировки на **один профиль = одна строка приложения** (не теряется `ClipLab`, реальная иконка `AppIconBadge`, короткая подпись `Samsung Galaxy S25 Ultra • фикс.` / `• удалено`, поиск по приложению/пакету/модели/коду).
- `ProfileDetailsScreen`: реальная иконка и имя приложения в шапке вместо кружка `V`, человеческое название модели вместо `SM-S938B`, синяя кнопка `buttonColorsPrimary()`, `contentPadding bottom = 24.dp`, красный акцент у очистки данных, понятные формулировки.
- `ProfilesLabelTest.kt`: поправлены именованные аргументы `AppInfo`.
- На обсуждение Muse: перевести CI `PhantomID` с `debug`-APK (22 МБ) на подписанный `release` с R8 (~13 МБ).

## Обновление UX: единый редактор + панель быстрых действий в «Активные»
- `PrivacyKitNavHost.kt` + `ProfilesTabScreen.kt`: вкладка «Профили» теперь открывает тот же `AppSpoofScreen` (`Routes.appSpoof(appId)`), без раздвоения на второй редактор `ProfileDetailsScreen`.
- `AppsViewModel.kt` + `AppsScreen.kt`: фильтр переименован в «Активные (N)» со счётчиком, человеческие названия устройств (`Samsung Galaxy S25 Ultra • фикс.` / `рандом`), и компактные кнопки **`Сменить ID` / `Перезапуск` / `Открыть`** прямо под каждым активным приложением во вкладке «Активные».
