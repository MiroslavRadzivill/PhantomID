# Changelog

## v1.2.4
- **Stale Process Detector (`ProcessSyncBanner`):** flags running spoofed apps whose process started before the latest exported config (`exportedAtMs`, `configVersion`, `payloadHash`) with a 1-tap restart action.
- **Auto-reset & Hibernation Guard (`HibernationBanner`):** checks `isAutoRevokeWhitelisted` (Android 11+) and archived state (Android 15+) on screen open, with tap-only jump to settings.
- **Unified editor & redesigned `Profiles` tab:** one row per spoofed app with real icons, friendly device names (`Samsung Galaxy S25 Ultra • фикс.` / `рандом`), search by app/package/model, direct navigation into `AppSpoofScreen`, and compact **`Сменить ID` / `Перезапуск` / `Открыть`** actions under rows in the `Активные (N)` filter.
- **Hardening:** parallel stream drain & timeout in `execSu`, atomic JSON import, and incomplete-restore detection.

## v1.2.3
- **Opt-in 4K video codec limit toggle (`video_codec_4k`):** added a per-app switch under *Protection & Isolation* (default **OFF**). When enabled, hooks `MediaCodecInfo.VideoCapabilities` (`getSupportedWidths`, `getSupportedHeights`, `isSizeSupported`) to report up to `4096×4096` so cloud-based video editors do not hide the 4K option on `2560×1440`-capped hardware. Hardware encoding limits remain unchanged.

## v1.2.2
- **Prominent "Randomize on every launch" switch:** added a dedicated `Switch` card directly inside the Hero Passport card on `AppSpoofScreen` (visible in both Simple and Expert modes) showing exact status (`On / Partial / Off` + cold-launch note).
- **Coherent per-launch randomization fixes (`PhantomHook.kt`):**
  - `ensureSeedAndPreset()` now ignores stale `build_model` / `deviceModel` values when `build_model` uses `RANDOM_PER_LAUNCH`, picking a fresh `DevicePresetSpec` per cold process start.
  - Cached a single `CarrierSpec` per launch and passed it to `IdentifierValueGenerator.generate()`, preventing mismatched operators across SIM, IMSI, ICCID, phone number, and timezone.
- **Safer master toggle (`ProfileRepository.kt`):** `setRandomPerLaunchEnabled()` preserves explicitly disabled (`REAL`) fields and boolean protection toggles (`storage_sandbox`, `webview_shield`, `proc_virtualize`, `hide_root_apps`, `hide_accounts`, `sensor_noise`).
- **UI consistency:** upgraded `ProfileDetailsScreen` random row to a proper ON/OFF toggle, updated `ProfileDetailsViewModel.clearAppDataAndRandomize()` to use the safe helper, and updated `AppsViewModel` to show *«Рандом при запуске»* instead of stale model names when `build_model` is random.

## v1.2.1
- **Country ISO spoofing:** hooked `TelephonyManager.getNetworkCountryIso()`, `getSimCountryIso()`, and `SubscriptionInfo.getCountryIso()` from `CarrierProfiles` so carrier country flags match the spoofed operator.
- **SoC identity:** added `Build.SOC_MODEL` / `Build.SOC_MANUFACTURER` (Android 12+) and `ro.soc.model` / `ro.soc.manufacturer` matching the selected preset.
- **OpenGL driver version:** hooked `GLES20.GL_VERSION` / `GLES10.GL_VERSION` for Adreno and PowerVR presets so Mali driver strings do not leak.
- **CPU frequency virtualization:** virtualized `/sys/devices/system/cpu/cpu*/cpufreq/(cpuinfo|scaling)_(min|max)_freq` in `phantom_native.c` (`arm64-v8a`, 16 KB aligned) to match `SM8750`, `SM8650`, `Tensor G5/G4`.

## v1.2.0
- **Coherent Carrier & SIM profiles (`CarrierProfiles.kt`):** RU / BY / KZ / US / DE / GB presets generate matching `network_operator` = `sim_operator`, 15-digit IMSI, Luhn-valid ICCID, carrier-prefixed phone number, optional timezone sync, brand-specific TAC IMEI, and realistic Wi-Fi BSSID / Bluetooth OUIs.
- **Operator mismatch fix (`PhantomHook.kt`):** split `network_operator` and `sim_operator` across `getNetworkOperatorName`, `ServiceState`, and `SubscriptionInfo`.
- **Live consistency checker & 1-tap fix:** Hero Passport card displays mismatches and repairs them in one tap.
- **Redesigned App & Slots UI:** `Simple / Expert` mode toggle, 5 clear setup cards, collapsible Expert accordions with `Фикс / Авто` chips, plain-Russian hints, active slot banner, explainer card, and safe **New Clean Image** dialog.

## v1.1.0
- Expanded native hooks (`phantom_native.c`, 16 KB aligned `arm64-v8a`): `/proc/version`, `uname()` (`release`/`version`), and `AMediaDrm_getProperty*` (`version`).
- Expanded Java/Framework spoofing: `Build.getRadioVersion()`, `gsm.version.baseband`, `ro.product.first_api_level`, `SECURITY_PATCH`, `BOOTLOADER`, `os.version`, `ro.build.kernel.id`, non-Xiaomi `ro.miui.*` suppression, `MediaDrm` `version`, and expanded `TelephonyManager` / `ServiceState` / `SubscriptionInfo`.
- Added eSIM / eUICC spoofing hook (`FEATURE_TELEPHONY_EUICC`, `EuiccManager.isEnabled` / `getEid`).
- Added live channel diagnostics section with copy-report button in developer settings.
- Removed hardcoded signing path in `app/build.gradle.kts` (configured via environment variables).

## v1.0.0
- Initial release with LSPosed API 102 hooks, native ELF PLT/GOT engine (`libphantom_native.so`), storage sandbox, WebView isolation, and multi-slot profiles.
