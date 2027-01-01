<div align="center">

# 👻 PhantomID

**100% Open-Source GPL-3.0 LSPosed module (`libxposed` API 102) — zero closed blobs, native C ELF PLT/GOT hook engine (16 KB aligned), storage sandbox, WebView isolation & multi-slot profiles with pinned home-screen shortcuts**

[![Release](https://img.shields.io/github/v/release/MiroslavRadzivill/PhantomID?style=flat-square&color=00B894)](https://github.com/MiroslavRadzivill/PhantomID/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/MiroslavRadzivill/PhantomID/total?style=flat-square&color=0984E3)](https://github.com/MiroslavRadzivill/PhantomID/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](LICENSE)
![LSPosed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-6C5CE7?style=flat-square)
![Open Source](https://img.shields.io/badge/100%25-Open%20Source%20%28no%20closed%20core%29-00B894?style=flat-square)
![Arch](https://img.shields.io/badge/ABI-arm64--v8a%20%2816KB%29-0984E3?style=flat-square)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/MiroslavRadzivill/PhantomID"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" height="44" alt="Get it on Obtainium" /></a>

**English** · [Русский](#-русский)

</div>

---

## 📦 Download & Install

| Asset | Notes |
| --- | --- |
| [`PhantomID.apk`](https://github.com/MiroslavRadzivill/PhantomID/releases/latest) | Signed release APK (`v1.6.2`, CI verified) |

> **Signing certificate SHA-256:** `B9:8B:CA:C7:0D:05:E9:82:2A:70:6C:52:35:C6:1B:3E:19:CF:38:98:CA:65:04:CD:55:6D:4B:F3:08:5E:A1:03` (`CN=Neuromaniac AI`)

1. Download **`PhantomID.apk`** (`v1.6.2`) from [Releases](https://github.com/MiroslavRadzivill/PhantomID/releases/latest) and install it.
2. Enable **PhantomID** in **LSPosed** and select only the target apps you want to profile.
3. Configure a preset or custom profile, pin a **color-badged shortcut** (profile or session slot) to your home screen, and force-stop the target app.

## ✨ Capabilities

| Layer | What is covered |
| --- | --- |
| **Build & System Props** | Model, brand, manufacturer, device, product, board, hardware, fingerprint, serial, `Build.getRadioVersion()` / `gsm.version.baseband`, `ro.product.first_api_level`, `SECURITY_PATCH`, `BOOTLOADER`, `os.version`, `ro.build.kernel.id`, and `ro.miui.*` suppression for non-Xiaomi presets |
| **Native (`libphantom_native.so`)** | 100% open-source C ELF PLT/GOT hooks for `__system_property_*`, `open`/`openat`/`fopen` virtualization (`/proc/cpuinfo`, `/proc/meminfo`, `/proc/version`, `/sys/devices/soc0/serial_number`), `uname()`, `ioctl(SIOCGIFHWADDR)`, `popen("getprop ...")`, and `AMediaDrm_getProperty*` |
| **DRM** | `MediaDrm` `deviceUniqueId` and `version` overrides without altering `securityLevel` |
| **Telephony, VPN & eSIM** | `TelephonyManager`, `ServiceState`, `SubscriptionInfo`, `WifiInfo`, MACs, `hide_vpn` (`TRANSPORT_VPN` / `NET_CAPABILITY_NOT_VPN` / `tun`/`ppp`), `spoof_locale_country`, `hide_wifi_scans`, `spoof_gps_carrier`, `FEATURE_TELEPHONY_EUICC`, `EuiccManager` |
| **Accounts & Identity Roller** | Zero-repack, zero-extra-RAM **same-FS O(1) `mv` account switching** in `user 0` via global mount namespace (`su -M` / `nsenter` fallback), **1-button "+ Новый аккаунт"** with country picker, live preview & reroll, auto-save on switch, clean-slot switching (never fails on empty slots), deduplicated saves, distinct **color-badged home-screen shortcuts** (auto-enables HyperOS `MIUIOP(10017)`), root `am start` launch fallback, on-demand SHA-256 `tar` backups, opt-in `standby-bucket=restricted`, **Profile Audit (`0–100`)**, and **opt-in Pre-Launch Guard (OFF by default)** |
| **Isolation & Diagnostics** | Per-app storage sandbox, WebView Shield, sensors, timezone, and live **Channel Diagnostics** with one-tap report copy |

## 🛠️ Build from Source

Requirements: `compileSdk 37`, `minSdk 26`, Gradle `9.4.1`, AGP `9.2.1`, Kotlin `2.2.10`, JDK `17`/`21`.
CI runs `assembleDebug` and `testDebugUnitTest` via [`.github/workflows/build.yml`](.github/workflows/build.yml).

```bash
clang --target=aarch64-linux-android31 -shared -fPIC -O2 -Wall \
  -Wl,-z,max-page-size=16384 \
  -o app/src/main/jniLibs/arm64-v8a/libphantom_native.so \
  app/src/main/cpp/phantom_native.c -llog -ldl
```

> No signing keys or credentials are stored in this repository.

---

## 🇷🇺 Русский

**PhantomID** — **100% открытый GPL-3.0** модуль **LSPosed (`libxposed` API 102)** без закрытых бинарных ядер: нативный C-движок перехвата ELF PLT/GOT (`libphantom_native.so`, выравнивание 16 KB), песочница хранилища, изоляция WebView и простые **мультиаккаунты с подбором страны/рандома** и **цветными ярлыками на рабочем столе** (без перепаковки APK и без лишних профилей/RAM).

### Что нового в `v1.6.2`
- **Надёжный запуск «Открыть» на HyperOS** — `ProfileLauncher.launch()` теперь запускает целевой `LAUNCHER` через `su -M -c am start` (обходя блокировки HyperOS / `BAL`) с фоллбэком на `context.startActivity`.
- **Авто-разрешение ярлыков на HyperOS (`MIUIOP(10017)`)** — при нажатии «Ярлык» модуль автоматически включает право создания ярлыков через `cmd appops set <pkg> 10017 allow` (и масштабирует иконку до `192 px`).

### Что нового в `v1.6.1`
- **Фикс кнопки «Открыть» в экране «Аккаунты»** — `launchTarget()` теперь всегда получает актуальный профиль через `ensureAppProfile` (ранее тихо выходил, если `profile` StateFlow не был подписан на этом экране) и показывает понятную ошибку при любом сбое запуска.

### Что нового в `v1.6.0`
- **Простой и понятный экран «Аккаунты»** — одна главная кнопка **`+ Новый аккаунт`** (сразу выбираешь страну, крутишь **`Ещё`**, видишь превью и создаёшь карточку, которая сразу становится **`Активен`**). Кнопка «Сохранить текущий вход» появляется только когда в приложении есть несохранённые данные без привязанного аккаунта.
- **Никаких дублей и ошибок «Данные слота отсутствуют»** — повторное сохранение обновляет существующий аккаунт (по `activeSlotId`/`android_id`); пустые `ЧИСТЫЙ` слоты переключаются штатно (без `exit 43`); размер активного аккаунта считается напрямую из живой папки `/data/user/0/<pkg>`.
- **Компактные карточки** — `▶ Открыть` (если активен) / `⇄ Переключиться` (автосохранение прошлого аккаунта в ~50 мс) и чистый ряд `Ярлык` · `Имя` · `Ещё` (смена образа по стране, бэкап `.tar`, перезапись, удаление).

### Что нового в `v1.5.0`
- **Интерактивный подбор образа** — выбор страны (`Любая` / `RU` / `BY` / `KZ` / `US` / `DE` / `GB`), живое превью (**модель + оператор + таймзона + Android ID**), кнопка **`Ещё`**.
- **Уникальные цвета бейджей слотов** (`pickDistinctBadgeColor`).

### Что нового в `v1.4.1`
- **Фикс mount namespace на KernelSU/Magisk/APatch** — `RootAppController.execSu` теперь автоматически работает в глобальном пространстве монтирования PID 1 (`su -M -c`, с фоллбэком на `nsenter -t 1 -m`), чтобы `/data/user/0/.phantom_slots` и `/data/user/0/<pkg>` гарантированно были видны и переносились в реальной ФС.
- **Честные статусы слотов и защита от пустого `meta.json`** — `saveSlot` проверяет наличие `dataDir` и фактическое создание `live/` до записи `meta.json`, а `listSlots` честно помечает слоты без данных как `ПУСТО` вместо ложного `FAST`.
- Подчищена подпись тумблера **`Ограничить фон`** (без лишнего `(opt-in)`).

### Что нового в `v1.4.0`
- **Мгновенный O(1) `mv`-свап слотов (`FAST`)** — слоты живут в `/data/user/0/.phantom_slots` (тот же раздел `/data` и тот же ключ шифрования CE user 0, скрыты от целевых приложений и переживают `pm clear`). Переключение и «Новый образ» больше не гоняют медленный `tar` и **автоматически сохраняют свежую сессию уходящего слота**.
- **Ярлыки слотов на рабочий стол** — кнопка **«Ярлык»** в карточке каждого слота создаёт иконку с цветным бейджем и буквой. Тап: проверка `Pre-Launch Guard` (если включён) → атомарный свап → применение личности → запуск оригинального APK (**0 МБ лишней RAM**, целая подпись, автообновления Play).
- **Бэкап слота (`TAR + SHA-256`) по кнопке** — старые архивные слоты поддерживаются полностью; режим карточки честно подписан (`FAST` / `TAR` / `FAST+TAR`).
- **Опциональное ограничение фона (`standby-bucket=restricted`)** — экономит RAM/батарею для тяжёлых приложений.
- **Фикс безопасности переключения:** сначала выполняется свап данных, и только при успехе меняется профиль/активный слот.

### Что нового в `v1.3.0`
- **Pre-Launch Guard (VPN)** — **выключен по умолчанию** (`Настройки → Pre-Launch Guard`). При включении останавливает запуск профиля с `hide_vpn` / гео / локалью, если VPN не активен, чтобы не раскрыть реальный IP.
- **Аудит согласованности профиля (`0–100`)** — проверка противоречий (`build_model` без `build_fingerprint`/`proc_virtualize`/`webview_shield`, оператор без `timezone_id`/`spoof_locale_country`/`hide_vpn`, реальный `android_id`) с исправлением в 1 тап прямо в карточке профиля.
- **Цветные ярлыки профилей на рабочем столе** — значок цвета тега (`RED` / `BLUE` / `GREEN` / акцент) на иконке закреплённого ярлыка, чтобы быстро различать изолированные профили одного приложения.
- Обновлённый **README** с бейджем **Obtainium** и акцентом на полностью открытый исходный код (без проприетарного runtime-ядра).

### Установка
1. Скачай **`PhantomID.apk`** (`v1.5.0`) из [Releases](https://github.com/MiroslavRadzivill/PhantomID/releases/latest) и установи.
2. Включи **PhantomID** в **LSPosed** и отметь только нужные целевые приложения.
3. Настрой профиль или слоты, закрепи ярлыки на рабочем столе и перезапусти целевое приложение.

### Автор и лицензия
Made by **Neuromaniac** · Лицензия [GPL-3.0](LICENSE)

---

<div align="center">
<sub>If PhantomID is useful to you, consider supporting it with a star ⭐ · Если проект полезен — поддержите его звездой ⭐</sub>
</div>
