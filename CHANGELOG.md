# Changelog

## v1.1.0
- Expanded native hooks (`phantom_native.c`, 16 KB aligned `arm64-v8a`): `/proc/version`, `uname()` (`release`/`version`), and `AMediaDrm_getProperty*` (`version`).
- Expanded Java/Framework spoofing: `Build.getRadioVersion()`, `gsm.version.baseband`, `ro.product.first_api_level`, `SECURITY_PATCH`, `BOOTLOADER`, `os.version`, `ro.build.kernel.id`, non-Xiaomi `ro.miui.*` suppression, `MediaDrm` `version`, and expanded `TelephonyManager` / `ServiceState` / `SubscriptionInfo`.
- Added eSIM / eUICC spoofing hook (`FEATURE_TELEPHONY_EUICC`, `EuiccManager.isEnabled` / `getEid`).
- Added live channel diagnostics section with copy-report button in developer settings.
- Removed hardcoded signing path in `app/build.gradle.kts` (configured via environment variables).

## v1.0.0
- Initial release with LSPosed API 102 hooks, native ELF PLT/GOT engine (`libphantom_native.so`), storage sandbox, WebView isolation, and multi-slot profiles.
