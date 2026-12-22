# Changelog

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
