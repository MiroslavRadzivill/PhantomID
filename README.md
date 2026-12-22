# Phantom ID

LSPosed module (libxposed API 102) with a native ELF PLT/GOT hook engine (`libphantom_native.so`), per-app profiles, storage sandbox, WebView isolation, and multi-slot session support.

## Highlights

- **Build & System properties:** model, brand, manufacturer, device, product, board, hardware, fingerprint, serial, `Build.getRadioVersion()` / `gsm.version.baseband`, `ro.product.first_api_level`, `ro.build.version.security_patch` / `Build.VERSION.SECURITY_PATCH`, `BOOTLOADER`, and MIUI property suppression for non-Xiaomi presets.
- **Native layer (`phantom_native.c`):** `__system_property_*`, `open`/`openat`/`fopen` virtualization for `/proc/cpuinfo`, `/proc/meminfo`, `/proc/version`, `/sys/devices/soc0/serial_number`, `uname()` (`nodename`, `release`, `version`), `ioctl(SIOCGIFHWADDR)`, `popen("getprop ...")`, and `AMediaDrm_getProperty*`.
- **DRM:** `MediaDrm` `deviceUniqueId` and `version` string overrides without altering `securityLevel`.
- **Telephony & Network:** `TelephonyManager` (`getImei`, `getMeid`, `getDeviceId`, `getSubscriberId`, `getSimSerialNumber`, `getLine1Number`, `getNetworkOperator*`, `getSimOperator*`, `getSimCarrierIdName`, `getSimSpecificCarrierIdName`), `ServiceState`, `SubscriptionInfo`, `WifiInfo`, and `NetworkInterface.getHardwareAddress()`.
- **Storage sandbox, WebView Shield, sensors, timezone, and multi-slot profiles.**

## Build

```bash
export KEYSTORE_PATH=/path/to/release.keystore
export KEY_ALIAS=your_alias
export KEYSTORE_PASS=your_store_pass
export KEY_PASS=your_key_pass

./gradlew assembleRelease
```

Native library (`arm64-v8a`, 16 KB aligned):

```bash
clang --target=aarch64-linux-android31 -shared -fPIC -O2 -Wall \
  -Wl,-z,max-page-size=16384 \
  -o app/src/main/jniLibs/arm64-v8a/libphantom_native.so \
  app/src/main/cpp/phantom_native.c -llog -ldl
```
