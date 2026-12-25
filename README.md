<div align="center">

# 👻 PhantomID

**LSPosed module (`libxposed` API 102) with native ELF PLT/GOT hook engine, storage sandbox, WebView isolation, and multi-slot profiles**

[![Release](https://img.shields.io/github/v/release/MiroslavRadzivill/PhantomID?style=flat-square&color=00B894)](https://github.com/MiroslavRadzivill/PhantomID/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/MiroslavRadzivill/PhantomID/total?style=flat-square&color=0984E3)](https://github.com/MiroslavRadzivill/PhantomID/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](LICENSE)
![LSPosed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-6C5CE7?style=flat-square)
![Arch](https://img.shields.io/badge/ABI-arm64--v8a%20%2816KB%29-0984E3?style=flat-square)

**English** · [Русский](#-русский)

</div>

---

## 📦 Download & Install

| Asset | Size | SHA-256 |
| --- | --- | --- |
| [`PhantomID-v1.2.2.apk`](https://github.com/MiroslavRadzivill/PhantomID/releases/latest/download/PhantomID-v1.2.2.apk) | 13.0 MB (`13 004 394` B) | `d741f646ec37fce6399bcf5f74ad540e53b8f5f8dae07d4d7510ebcf7d942bd8` |
| [`PhantomID-v1.2.2-SHA256SUMS`](https://github.com/MiroslavRadzivill/PhantomID/releases/latest/download/PhantomID-v1.2.2-SHA256SUMS) | 87 B | Checksum file |

> **Signing certificate SHA-256:** `B9:8B:CA:C7:0D:05:E9:82:2A:70:6C:52:35:C6:1B:3E:19:CF:38:98:CA:65:04:CD:55:6D:4B:F3:08:5E:A1:03` (`CN=Neuromaniac AI`)

1. Download **`PhantomID-v1.2.2.apk`** from [Releases](https://github.com/MiroslavRadzivill/PhantomID/releases/latest) and install it.
   *(If upgrading from a build signed with a different key, uninstall the old copy once.)*
2. Enable **PhantomID** in **LSPosed** and select only the target apps you want to profile.
3. Configure a preset or custom profile inside the app, then force-stop the target app.

See [CHANGELOG.md](CHANGELOG.md) for what changed in each release.

## ✨ Capabilities

| Layer | What is covered |
| --- | --- |
| **Build & System Props** | Model, brand, manufacturer, device, product, board, hardware, fingerprint, serial, `Build.getRadioVersion()` / `gsm.version.baseband`, `ro.product.first_api_level`, `SECURITY_PATCH`, `BOOTLOADER`, `os.version`, `ro.build.kernel.id`, and `ro.miui.*` suppression for non-Xiaomi presets |
| **Native (`libphantom_native.so`)** | ELF PLT/GOT hooks for `__system_property_*`, `open`/`openat`/`fopen` virtualization (`/proc/cpuinfo`, `/proc/meminfo`, `/proc/version`, `/sys/devices/soc0/serial_number`), `uname()` (`nodename`, `release`, `version`), `ioctl(SIOCGIFHWADDR)`, `popen("getprop ...")`, and `AMediaDrm_getProperty*` |
| **DRM** | `MediaDrm` `deviceUniqueId` and `version` overrides without altering `securityLevel` |
| **Telephony & eSIM** | `TelephonyManager` (`getImei`, `getMeid`, `getDeviceId`, `getSubscriberId`, `getSimSerialNumber`, `getLine1Number`, operator/carrier IDs), `ServiceState`, `SubscriptionInfo`, `WifiInfo`, `NetworkInterface.getHardwareAddress()`, `FEATURE_TELEPHONY_EUICC`, `EuiccManager.isEnabled` / `getEid` |
| **Isolation** | Per-app storage sandbox, WebView Shield, sensors, timezone, and multi-slot session profiles |
| **Diagnostics** | Live **Channel Diagnostics** view with one-tap report copy in Developer Settings |

## 🛠️ Build from Source

Requirements: `compileSdk 37`, `minSdk 26`, Gradle `9.4.1`, AGP `9.2.1`, Kotlin `2.2.10`, JDK `17`/`21`.
CI runs `assembleDebug` and `testDebugUnitTest` via [`.github/workflows/build.yml`](.github/workflows/build.yml).

```bash
export KEYSTORE_PATH=/path/to/release.keystore
export KEY_ALIAS=your_alias
export KEYSTORE_PASS=your_store_pass
export KEY_PASS=your_key_pass

./gradlew assembleRelease
```

Native library (`arm64-v8a`, 16 KB page aligned):

```bash
clang --target=aarch64-linux-android31 -shared -fPIC -O2 -Wall \
  -Wl,-z,max-page-size=16384 \
  -o app/src/main/jniLibs/arm64-v8a/libphantom_native.so \
  app/src/main/cpp/phantom_native.c -llog -ldl
```

> No signing keys or credentials are stored in this repository.

---

## 🇷🇺 Русский

**PhantomID** — модуль **LSPosed (`libxposed` API 102)** с нативным движком перехвата ELF PLT/GOT (`libphantom_native.so`), песочницей хранилища, изоляцией WebView и мультислотовыми профилями устройств.

### Основные возможности
- **Build и системные свойства:** согласованный профиль устройства (`model`, `brand`, `fingerprint`, `serial`, `baseband`/`radio`, `first_api_level`, `SECURITY_PATCH`, `BOOTLOADER`, `kernel.id`) и скрытие `ro.miui.*` для не-Xiaomi пресетов.
- **Нативный слой (`phantom_native.c`):** `__system_property_*`, виртуализация `/proc/cpuinfo`, `/proc/meminfo`, `/proc/version`, `/sys/devices/soc0/serial_number`, `uname()`, `ioctl(SIOCGIFHWADDR)`, `popen("getprop ...")` и `AMediaDrm_getProperty*`.
- **DRM, телефония и eSIM:** `MediaDrm` (`deviceUniqueId`, `version` без подмены `securityLevel`), расширенные хуки `TelephonyManager` / `ServiceState` / `SubscriptionInfo`, `WifiInfo`, MAC-адреса, а также `FEATURE_TELEPHONY_EUICC` и `EuiccManager`.
- **Изоляция и диагностика:** песочница хранилища, WebView Shield, сенсоры, часовой пояс, транзакционные мультислотовые профили (SHA-256 + откат при ошибке) и живая **«Диагностика каналов»** с копированием отчёта.

### Установка
1. Скачай **`PhantomID-v1.2.3.apk`** из [Releases](https://github.com/MiroslavRadzivill/PhantomID/releases/latest) и установи *(при переходе со сборки с другим ключом — один раз удали старую версию)*.
2. Включи **PhantomID** в **LSPosed** и отметь только нужные целевые приложения.
3. Выбери пресет или настрой профиль, затем принудительно останови целевое приложение.

### Автор и лицензия
Made by **Neuromaniac** · Лицензия [GPL-3.0](LICENSE)
