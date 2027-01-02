package com.neuromaniac.phantom.xposed

import android.accounts.Account
import android.accounts.AccountManager
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.media.MediaDrm
import android.net.Uri
import android.opengl.GLES10
import android.opengl.GLES20
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.IInterface
import android.os.Parcel
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import android.telephony.SubscriptionInfo
import android.telephony.TelephonyManager
import android.util.Log
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.neuromaniac.phantom.data.model.CarrierProfiles
import com.neuromaniac.phantom.data.model.CarrierSpec
import com.neuromaniac.phantom.data.model.DevicePresetSpec
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.IdentifierValueGenerator
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import org.json.JSONObject
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.net.NetworkInterface
import java.util.Collections
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executor
import kotlin.math.abs

private const val HOST_PACKAGE = "io.github.neuromaniacai.phantomid"
private const val TAG = "PhantomIDHook"

class PhantomHook : XposedModule() {

    private val resolvedCache = ConcurrentHashMap<String, String>()
    private val hookedWebClients = ConcurrentHashMap.newKeySet<Class<*>>()
    private val hookedBinderStubs = ConcurrentHashMap.newKeySet<Class<*>>()
    private val earlyInstalled = AtomicBoolean(false)
    private val readyInstalled = AtomicBoolean(false)
    private val insideNativeHook = ThreadLocal.withInitial { false }

    @Volatile
    private var cachedRoot: JSONObject? = null

    @Volatile
    private var cachedSeed: Long = 0L

    @Volatile
    private var cachedPreset: DevicePresetSpec? = null

    @Volatile
    private var cachedCarrier: CarrierSpec? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        logInfo("onModuleLoaded process=${param.processName} api=$apiVersion")
    }

    override fun onPackageLoaded(param: PackageLoadedParam) {
        val packageName = param.packageName
        if (packageName == HOST_PACKAGE) return
        val root = readRootConfig() ?: return
        cachedRoot = root
        val config = root.optJSONObject(packageName) ?: return
        val identifiers = config.optJSONObject("identifiers") ?: return
        val classLoader = param.defaultClassLoader ?: return

        ensureSeedAndPreset(packageName, identifiers, config)
        if (earlyInstalled.compareAndSet(false, true)) {
            installCoreHooks(packageName, identifiers, classLoader, cachedSeed, cachedPreset!!)
        }
    }

    override fun onPackageReady(param: PackageReadyParam) {
        val packageName = param.packageName
        if (packageName == HOST_PACKAGE) return

        val root = cachedRoot ?: readRootConfig() ?: return
        cachedRoot = root
        val classLoader = param.classLoader
        applyCustomHooks(root, packageName, classLoader)

        val config = root.optJSONObject(packageName) ?: return
        val identifiers = config.optJSONObject("identifiers") ?: return

        ensureSeedAndPreset(packageName, identifiers, config)
        val seed = cachedSeed
        val preset = cachedPreset!!

        if (earlyInstalled.compareAndSet(false, true)) {
            installCoreHooks(packageName, identifiers, classLoader, seed, preset)
        }
        if (readyInstalled.compareAndSet(false, true)) {
            hookAppSdkClasses(identifiers, classLoader, seed, preset)
            hookWebViewShield(identifiers, seed, preset)
            installNativeHooks(packageName, identifiers, classLoader, seed, preset)
            logInfo("Phantom hooks active for $packageName (native=${isNativeConfigured(identifiers)})")
        }
    }

    private fun ensureSeedAndPreset(
        packageName: String,
        identifiers: JSONObject,
        config: JSONObject,
    ) {
        if (cachedPreset == null) {
            val seed = System.nanoTime() xor Process.myPid().toLong() xor packageName.hashCode().toLong()
            cachedSeed = seed
            val buildModelEntry = identifiers.optJSONObject("build_model")
            val isModelRandom = buildModelEntry?.optString("rule") == IdentifierRuleType.RANDOM_PER_LAUNCH.name
            val configuredModel = if (isModelRandom) {
                null
            } else {
                buildModelEntry?.optString("value")?.takeIf { it.isNotBlank() }
                    ?: config.optString("deviceModel").takeIf { it.isNotBlank() }
            }
            cachedPreset = RandomDevicePresets.presets.firstOrNull {
                configuredModel != null && it.model.equals(configuredModel, ignoreCase = true)
            } ?: RandomDevicePresets.pick(seed)

            val simOpEntry = identifiers.optJSONObject("sim_operator")
                ?: identifiers.optJSONObject("network_operator")
            val isCarrierRandom = simOpEntry?.optString("rule") == IdentifierRuleType.RANDOM_PER_LAUNCH.name
            val configuredOp = if (isCarrierRandom) {
                null
            } else {
                simOpEntry?.optString("value")?.takeIf { it.isNotBlank() }
            }
            cachedCarrier = CarrierProfiles.byOpCode(configuredOp)
                ?: CarrierProfiles.pick(seed xor 0x5A5A5A5AL)
        }
    }

    private fun installCoreHooks(
        packageName: String,
        identifiers: JSONObject,
        classLoader: ClassLoader,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        hookAdvertisingIdBinder(identifiers, seed, preset)
        hookGmsBinderCallbacks(identifiers, seed, preset)
        hookAndroidId(identifiers, seed, preset)
        hookGsfId(identifiers, seed, preset)
        hookMediaDrm(identifiers, seed, preset)

        hookBuildAndSystemProps(identifiers, classLoader, seed, preset)
        hookUserAgent(identifiers, seed, preset)
        hookGpu(identifiers, seed, preset)
        hookWifiAndNetwork(identifiers, classLoader, seed, preset)
        hookHideWifiScans(identifiers, classLoader, seed, preset)
        hookHideVpn(identifiers, classLoader, seed, preset)
        hookLocaleCountry(identifiers, seed, preset)
        hookCarrierGps(identifiers, classLoader, seed, preset)
        hookBluetooth(identifiers, seed, preset)
        hookTelephony(identifiers, seed, preset)
        hookEsim(identifiers, classLoader, seed, preset)

        hookPackageManagerLayer(packageName, identifiers, classLoader, seed, preset)
        hookAccountIsolation(identifiers, seed, preset)
        hookHardwareSizes(identifiers, seed, preset)
        hookVideoCodec4k(identifiers, seed, preset)
        hookSensors(identifiers, classLoader, seed, preset)
        hookTimezone(identifiers, seed, preset)
        hookStorageSandboxJava(packageName, identifiers, seed, preset)

        logInfo("Core hooks installed for $packageName")
    }

    private fun hookSafe(id: String, method: Method, hooker: XposedInterface.Hooker) {
        hookWithMode(id, method, XposedInterface.ExceptionMode.PROTECTIVE, hooker)
    }

    private fun hookWithMode(
        id: String,
        method: Method,
        exceptionMode: XposedInterface.ExceptionMode,
        hooker: XposedInterface.Hooker,
    ) {
        runCatching { deoptimize(method) }
        hook(method)
            .setId("phantom.$id")
            .setExceptionMode(exceptionMode)
            .intercept(hooker)
    }

    // ==================== Build + SystemProperties ====================

    private fun hookBuildAndSystemProps(
        identifiers: JSONObject,
        classLoader: ClassLoader,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val model = resolveValue(identifiers, "build_model", seed, preset)
        val brand = resolveValue(identifiers, "build_brand", seed, preset)
        val manufacturer = resolveValue(identifiers, "build_manufacturer", seed, preset)
        val device = resolveValue(identifiers, "build_device", seed, preset)
        val product = resolveValue(identifiers, "build_product", seed, preset)
        val fingerprint = resolveValue(identifiers, "build_fingerprint", seed, preset)
        val hardware = resolveValue(identifiers, "build_hardware", seed, preset)
        val board = resolveValue(identifiers, "build_board", seed, preset)
        val serial = resolveValue(identifiers, "build_serial", seed, preset)
        val btName = resolveValue(identifiers, "bt_name", seed, preset)
        val timezoneId = resolveValue(identifiers, "timezone_id", seed, preset)

        model?.let { setBuildField("MODEL", it) }
        brand?.let { setBuildField("BRAND", it) }
        manufacturer?.let { setBuildField("MANUFACTURER", it) }
        device?.let { setBuildField("DEVICE", it) }
        product?.let { setBuildField("PRODUCT", it) }
        fingerprint?.let { fp ->
            setBuildField("FINGERPRINT", fp)
            setBuildField("TAGS", "release-keys")
            setBuildField("TYPE", "user")
            setBuildField("HOST", "android-build")
            extractBuildId(fp)?.let { buildId ->
                setBuildField("ID", buildId)
                setBuildField("DISPLAY", buildId)
            }
            extractBuildIncremental(fp)?.let { inc ->
                runCatching { setStaticFinalField(Build.VERSION::class.java, "INCREMENTAL", inc) }
            }
        }
        hardware?.let { setBuildField("HARDWARE", it) }
        board?.let { setBuildField("BOARD", it) }
        if (serial != null) {
            setBuildField("SERIAL", serial)
            runCatching {
                hookSafe("Build.getSerial", Build::class.java.getMethod("getSerial"), XposedInterface.Hooker { serial })
            }.onFailure { logWarn("failed to hook Build.getSerial", it) }
        }

        val isProfileSpoofed = model != null || brand != null || manufacturer != null ||
            device != null || product != null || fingerprint != null || hardware != null || board != null
        val isNonXiaomi = manufacturer != null &&
            !manufacturer.equals("Xiaomi", ignoreCase = true) &&
            !manufacturer.equals("Redmi", ignoreCase = true)
        val procStr = resolveValue(identifiers, "proc_virtualize", seed, preset)
        val procVirtOn = procStr != null && !procStr.equals("off", ignoreCase = true) && procStr != "0"

        val (socManufacturer, socModel) = deriveSocInfo(preset)
        if (isProfileSpoofed) {
            setBuildField("BOOTLOADER", "unknown")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setBuildField("SOC_MODEL", socModel)
                setBuildField("SOC_MANUFACTURER", socManufacturer)
            }
            runCatching {
                setStaticFinalField(Build.VERSION::class.java, "SECURITY_PATCH", preset.securityPatch)
            }.onFailure { logWarn("failed to spoof Build.VERSION.SECURITY_PATCH", it) }
            runCatching {
                hookSafe("Build.getRadioVersion", Build::class.java.getMethod("getRadioVersion"), XposedInterface.Hooker { preset.baseband })
            }.onFailure { logWarn("failed to hook Build.getRadioVersion", it) }
        }

        if (isProfileSpoofed || procVirtOn) {
            hookOsVersionProperty(preset.kernelRelease)
        }

        val simOpCode = resolveValue(identifiers, "sim_operator", seed, preset)
            ?: resolveValue(identifiers, "network_operator", seed, preset)
        val netOpCode = resolveValue(identifiers, "network_operator", seed, preset)
            ?: simOpCode
        val simCarrier = CarrierProfiles.byOpCode(simOpCode)
        val netCarrier = CarrierProfiles.byOpCode(netOpCode)

        val propMap = buildSystemPropMap(
            model = model,
            brand = brand,
            manufacturer = manufacturer,
            device = device,
            product = product,
            fingerprint = fingerprint,
            hardware = hardware,
            board = board,
            serial = serial,
            btName = btName,
            timezoneId = timezoneId,
            baseband = if (isProfileSpoofed) preset.baseband else null,
            firstApiLevel = if (isProfileSpoofed) preset.firstApiLevel.toString() else null,
            securityPatch = if (isProfileSpoofed) preset.securityPatch else null,
            kernelRelease = if (isProfileSpoofed || procVirtOn) preset.kernelRelease else null,
            socModel = if (isProfileSpoofed) socModel else null,
            socManufacturer = if (isProfileSpoofed) socManufacturer else null,
            simOpCode = simOpCode,
            simOpName = simCarrier?.name,
            simIso = simCarrier?.countryCode?.lowercase(),
            netOpCode = netOpCode,
            netOpName = netCarrier?.name,
            netIso = netCarrier?.countryCode?.lowercase(),
            hideMiuiProps = isNonXiaomi,
        )
        if (propMap.isNotEmpty() || isNonXiaomi) {
            hookSystemProperties(propMap, isNonXiaomi, classLoader)
        }
    }

    private fun hookOsVersionProperty(kernelRelease: String) {
        runCatching {
            val sys = System::class.java
            hookSafe("System.getProperty1", sys.getMethod("getProperty", String::class.java)) { chain ->
                if (chain.getArg(0) == "os.version") kernelRelease else chain.proceed()
            }
            hookSafe("System.getProperty2", sys.getMethod("getProperty", String::class.java, String::class.java)) { chain ->
                if (chain.getArg(0) == "os.version") kernelRelease else chain.proceed()
            }
        }.onFailure { logWarn("failed to hook System.getProperty(os.version)", it) }
    }

    private fun buildSystemPropMap(
        model: String?,
        brand: String?,
        manufacturer: String?,
        device: String?,
        product: String?,
        fingerprint: String?,
        hardware: String?,
        board: String?,
        serial: String?,
        btName: String?,
        timezoneId: String?,
        baseband: String? = null,
        firstApiLevel: String? = null,
        securityPatch: String? = null,
        kernelRelease: String? = null,
        socModel: String? = null,
        socManufacturer: String? = null,
        simOpCode: String? = null,
        simOpName: String? = null,
        simIso: String? = null,
        netOpCode: String? = null,
        netOpName: String? = null,
        netIso: String? = null,
        hideMiuiProps: Boolean = false,
    ): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        if (model != null) {
            listOf(
                "ro.product.model", "ro.product.odm.model", "ro.product.system.model",
                "ro.product.vendor.model", "ro.product.system_ext.model", "ro.config.marketing_name",
                "persist.sys.device_name",
            ).forEach { map[it] = model }
        }
        if (brand != null) {
            listOf(
                "ro.product.brand", "ro.product.odm.brand", "ro.product.system.brand",
                "ro.product.vendor.brand", "ro.product.system_ext.brand",
            ).forEach { map[it] = brand }
        }
        if (manufacturer != null) {
            listOf(
                "ro.product.manufacturer", "ro.product.odm.manufacturer", "ro.product.system.manufacturer",
                "ro.product.vendor.manufacturer", "ro.product.system_ext.manufacturer",
            ).forEach { map[it] = manufacturer }
        }
        if (device != null) {
            listOf(
                "ro.product.device", "ro.product.odm.device", "ro.product.system.device",
                "ro.product.vendor.device", "ro.product.system_ext.device", "ro.build.product",
            ).forEach { map[it] = device }
        }
        if (product != null) {
            listOf(
                "ro.product.name", "ro.product.odm.name", "ro.product.system.name",
                "ro.product.vendor.name", "ro.product.system_ext.name",
            ).forEach { map[it] = product }
        }
        if (fingerprint != null) {
            listOf(
                "ro.build.fingerprint", "ro.odm.build.fingerprint", "ro.system.build.fingerprint",
                "ro.vendor.build.fingerprint", "ro.bootimage.build.fingerprint", "ro.system_ext.build.fingerprint",
            ).forEach { map[it] = fingerprint }
            map["ro.build.tags"] = "release-keys"
            map["ro.build.type"] = "user"
            extractBuildId(fingerprint)?.let {
                map["ro.build.id"] = it
                map["ro.build.display.id"] = it
            }
            extractBuildIncremental(fingerprint)?.let {
                map["ro.build.version.incremental"] = it
            }
        }
        if (hardware != null) {
            map["ro.hardware"] = hardware
            map["ro.hardware.chipname"] = hardware
        }
        if (board != null) {
            map["ro.board.platform"] = board
            map["ro.product.board"] = board
        }
        if (serial != null) {
            map["ro.serialno"] = serial
            map["ro.boot.serialno"] = serial
        }
        if (btName != null) {
            map["persist.sys.device_name"] = btName
        }
        if (timezoneId != null) {
            map["persist.sys.timezone"] = timezoneId
        }
        if (baseband != null) {
            map["gsm.version.baseband"] = baseband
            map["ro.baseband"] = baseband
            map["ro.boot.baseband"] = baseband
        }
        if (firstApiLevel != null) {
            map["ro.product.first_api_level"] = firstApiLevel
            map["ro.board.first_api_level"] = firstApiLevel
            map["ro.vendor.api_level"] = firstApiLevel
        }
        if (securityPatch != null) {
            map["ro.build.version.security_patch"] = securityPatch
            map["ro.vendor.build.security_patch"] = securityPatch
        }
        if (kernelRelease != null) {
            map["ro.build.kernel.id"] = kernelRelease
        }
        if (socModel != null) {
            map["ro.soc.model"] = socModel
        }
        if (socManufacturer != null) {
            map["ro.soc.manufacturer"] = socManufacturer
        }
        if (simOpCode != null) {
            map["gsm.sim.operator.numeric"] = simOpCode
        }
        if (simOpName != null) {
            map["gsm.sim.operator.alpha"] = simOpName
            map["gsm.sim.operator.orig.alpha"] = simOpName
        }
        if (simIso != null) {
            map["gsm.sim.operator.iso-country"] = simIso.lowercase()
        }
        if (netOpCode != null) {
            map["gsm.operator.numeric"] = netOpCode
        }
        if (netOpName != null) {
            map["gsm.operator.alpha"] = netOpName
        }
        if (netIso != null) {
            map["gsm.operator.iso-country"] = netIso.lowercase()
        }
        val regionIsoUpper = (simIso ?: netIso)?.uppercase()
        if (regionIsoUpper != null) {
            map["ro.boot.wificountrycode"] = regionIsoUpper
            if (!hideMiuiProps) {
                map["ro.miui.region"] = regionIsoUpper
            }
        }
        return map
    }

    private fun deriveSocInfo(preset: DevicePresetSpec): Pair<String, String> {
        val hw = preset.socHardware
        return when {
            hw.contains("SM8750-AB", ignoreCase = true) -> "QTI" to "SM8750-AB"
            hw.contains("SM8750", ignoreCase = true) -> "QTI" to "SM8750"
            hw.contains("SM8650-AB", ignoreCase = true) -> "QTI" to "SM8650-AB"
            hw.contains("SM8650", ignoreCase = true) -> "QTI" to "SM8650"
            hw.contains("Tensor G5", ignoreCase = true) -> "Google" to "Tensor G5"
            hw.contains("Tensor G4", ignoreCase = true) -> "Google" to "Tensor G4"
            hw.contains("MediaTek", ignoreCase = true) -> "Mediatek" to preset.hardware.uppercase()
            hw.contains("Qualcomm", ignoreCase = true) -> "QTI" to hw.substringAfterLast(' ')
            else -> preset.manufacturer to preset.hardware
        }
    }

    private fun hookSystemProperties(
        propMap: Map<String, String>,
        hideMiuiProps: Boolean,
        classLoader: ClassLoader,
    ) {
        val miuiHiddenKeys = setOf(
            "ro.miui.ui.version.name",
            "ro.miui.ui.version.code",
            "ro.mi.os.version.name",
            "ro.mi.os.version.code",
            "ro.miui.region",
        )
        runCatching {
            val spClass = Class.forName("android.os.SystemProperties", false, classLoader)
            spClass.getDeclaredMethod("get", String::class.java).apply { isAccessible = true }.let { m ->
                hookSafe("SystemProperties.get1", m) { chain ->
                    val key = chain.getArg(0) as? String
                    if (hideMiuiProps && key in miuiHiddenKeys) "" else propMap[key] ?: chain.proceed()
                }
            }
            spClass.getDeclaredMethod("get", String::class.java, String::class.java).apply { isAccessible = true }.let { m ->
                hookSafe("SystemProperties.get2", m) { chain ->
                    val key = chain.getArg(0) as? String
                    if (hideMiuiProps && key in miuiHiddenKeys) {
                        (chain.getArg(1) as? String) ?: ""
                    } else {
                        propMap[key] ?: chain.proceed()
                    }
                }
            }
        }.onFailure { logWarn("failed to hook SystemProperties", it) }
    }

    private fun extractBuildId(fingerprint: String): String? {
        val parts = fingerprint.split('/')
        return parts.getOrNull(3)?.takeIf { it.isNotBlank() }
    }

    private fun extractBuildIncremental(fingerprint: String): String? {
        val parts = fingerprint.split('/')
        return parts.getOrNull(4)?.substringBefore(':')?.takeIf { it.isNotBlank() }
    }

    private fun setBuildField(fieldName: String, value: Any) {
        runCatching {
            setStaticFinalField(Build::class.java, fieldName, value)
        }.onFailure { logWarn("failed to spoof Build.$fieldName", it) }
    }

    // ==================== GPU / GLES ====================

    private fun hookGpu(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val vendor = resolveValue(identifiers, "gl_vendor", seed, preset)
        val renderer = resolveValue(identifiers, "gl_renderer", seed, preset)
        if (vendor == null && renderer == null) return

        val glVersion = when {
            renderer?.contains("Adreno", ignoreCase = true) == true || vendor?.contains("Qualcomm", ignoreCase = true) == true ->
                "OpenGL ES 3.2 V@0800.0 (GIT@8a4d2c1f, I3f2a9b1e4c, 1732104820) (Date:11/20/24)"
            renderer?.contains("PowerVR", ignoreCase = true) == true ->
                "OpenGL ES 3.2 build 1.19@6542100"
            else -> null
        }

        val glHooker = XposedInterface.Hooker { chain ->
            when (chain.getArg(0) as? Int) {
                GLES20.GL_VENDOR -> vendor ?: chain.proceed()
                GLES20.GL_RENDERER -> renderer ?: chain.proceed()
                GLES20.GL_VERSION -> glVersion ?: chain.proceed()
                else -> chain.proceed()
            }
        }
        runCatching {
            hookSafe("GLES20.glGetString", GLES20::class.java.getMethod("glGetString", Int::class.javaPrimitiveType), glHooker)
        }.onFailure { logWarn("failed to hook GLES20.glGetString", it) }

        runCatching {
            hookSafe("GLES10.glGetString", GLES10::class.java.getMethod("glGetString", Int::class.javaPrimitiveType), glHooker)
        }.onFailure { logWarn("failed to hook GLES10.glGetString", it) }
    }

    // ==================== Android ID & Settings ====================

    private fun hookAndroidId(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val androidId = resolveValue(identifiers, "android_id", seed, preset)
        val btName = resolveValue(identifiers, "bt_name", seed, preset)
        val model = resolveValue(identifiers, "build_model", seed, preset)
        val btMac = resolveValue(identifiers, "bt_mac", seed, preset)
        val deviceName = btName ?: model
        if (androidId == null && deviceName == null && btMac == null) return

        val settingsHandler = XposedInterface.Hooker { chain ->
            val key = chain.getArg(1) as? String
            when (key) {
                Settings.Secure.ANDROID_ID -> androidId ?: chain.proceed()
                "device_name", "bluetooth_name" -> deviceName ?: chain.proceed()
                "bluetooth_address" -> btMac ?: chain.proceed()
                else -> chain.proceed()
            }
        }

        val settingsClasses = listOf(Settings.Secure::class.java, Settings.System::class.java, Settings.Global::class.java)
        for (cls in settingsClasses) {
            runCatching {
                val m = cls.getMethod("getString", ContentResolver::class.java, String::class.java)
                hookSafe("${cls.simpleName}.getString", m, settingsHandler)
            }.onFailure { logWarn("failed to hook ${cls.simpleName}.getString", it) }

            runCatching {
                val m = cls.getDeclaredMethod(
                    "getStringForUser",
                    ContentResolver::class.java,
                    String::class.java,
                    Int::class.javaPrimitiveType,
                ).apply { isAccessible = true }
                hookSafe("${cls.simpleName}.getStringForUser", m, settingsHandler)
            }
        }

        val callHooker = XposedInterface.Hooker { chain ->
            val methodArg = chain.getArg(1) as? String
            val keyArg = chain.getArg(2) as? String
            val spoofedVal = if (methodArg == "GET_secure" || methodArg == "GET_system" || methodArg == "GET_global") {
                when (keyArg) {
                    Settings.Secure.ANDROID_ID -> androidId
                    "device_name", "bluetooth_name" -> deviceName
                    "bluetooth_address" -> btMac
                    else -> null
                }
            } else {
                null
            }
            if (spoofedVal != null) {
                Bundle(1).apply { putString("value", spoofedVal) }
            } else {
                chain.proceed()
            }
        }
        runCatching {
            val m = ContentResolver::class.java.getMethod(
                "call",
                Uri::class.java,
                String::class.java,
                String::class.java,
                Bundle::class.java,
            )
            hookSafe("ContentResolver.call.uri", m, callHooker)
        }
        runCatching {
            val m = ContentResolver::class.java.getMethod(
                "call",
                String::class.java,
                String::class.java,
                String::class.java,
                Bundle::class.java,
            )
            hookSafe("ContentResolver.call.str", m, callHooker)
        }
    }

    // ==================== GSF / MediaDRM ====================

    private fun hookGsfId(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        hookMethod(identifiers, "gsf_id", "ContentResolver.query.gsf", seed, preset) { spoofed ->
            val method = ContentResolver::class.java.getMethod(
                "query",
                Uri::class.java,
                Array<String>::class.java,
                String::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method to XposedInterface.Hooker { chain ->
                val uri = chain.getArg(0) as? Uri
                val selArgs = chain.getArg(3) as? Array<*>
                if (uri != null &&
                    uri.toString().startsWith("content://com.google.android.gsf.gservices") &&
                    selArgs != null &&
                    selArgs.any { it == "android_id" }
                ) {
                    val cursor = MatrixCursor(arrayOf("key", "value"))
                    cursor.addRow(arrayOf("android_id", spoofed))
                    cursor
                } else {
                    chain.proceed()
                }
            }
        }
    }

    private fun hookMediaDrm(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        hookMethod(identifiers, "mediadrm_id", "MediaDrm.getPropertyByteArray", seed, preset) { spoofed ->
            val method = MediaDrm::class.java.getMethod("getPropertyByteArray", String::class.java)
            val bytes = hexToBytes(spoofed)
            method to XposedInterface.Hooker { chain ->
                if (chain.getArg(0) == MediaDrm.PROPERTY_DEVICE_UNIQUE_ID) {
                    bytes.copyOf()
                } else {
                    chain.proceed()
                }
            }
        }
        hookMethod(identifiers, "mediadrm_id", "MediaDrm.getPropertyString", seed, preset) { spoofed ->
            val method = MediaDrm::class.java.getMethod("getPropertyString", String::class.java)
            method to XposedInterface.Hooker { chain ->
                when (chain.getArg(0)) {
                    MediaDrm.PROPERTY_DEVICE_UNIQUE_ID -> spoofed
                    "version" -> preset.widevineVersion
                    else -> chain.proceed()
                }
            }
        }
    }

    // ==================== WebView / User-Agent + WebView Shield ====================

    private fun hookUserAgent(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val spoofed = resolveValue(identifiers, "user_agent", seed, preset) ?: return
        runCatching { System.setProperty("http.agent", spoofed) }
        runCatching {
            val m = WebSettings::class.java.getMethod("getDefaultUserAgent", Context::class.java)
            hookSafe("WebSettings.getDefaultUserAgent", m, XposedInterface.Hooker { spoofed })
        }.onFailure { logWarn("failed to hook WebSettings.getDefaultUserAgent", it) }

        runCatching {
            val m = WebSettings::class.java.getMethod("getUserAgentString")
            hookSafe("WebSettings.getUserAgentString", m, XposedInterface.Hooker { spoofed })
        }
        runCatching {
            val m = WebSettings::class.java.getMethod("setUserAgentString", String::class.java)
            hookSafe("WebSettings.setUserAgentString", m) { chain ->
                chain.proceed(arrayOf<Any?>(spoofed))
            }
        }
    }

    private fun hookWebViewShield(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val shieldSetting = resolveValue(identifiers, "webview_shield", seed, preset) ?: return
        if (shieldSetting.equals("off", ignoreCase = true) || shieldSetting == "0") return

        val glVendor = resolveValue(identifiers, "gl_vendor", seed, preset) ?: preset.glVendor
        val glRenderer = resolveValue(identifiers, "gl_renderer", seed, preset) ?: preset.glRenderer
        val ramMb = resolveValue(identifiers, "ram_mb", seed, preset)?.toIntOrNull() ?: preset.ramMb
        val devMemGb = (ramMb / 1024).coerceIn(2, 16)
        val model = resolveValue(identifiers, "build_model", seed, preset) ?: preset.model
        val noiseSeed = ((seed xor packageHash(model)) and 0xFFL).toInt().coerceAtLeast(1)

        val shieldJs = buildWebViewShieldScript(
            glVendor = glVendor,
            glRenderer = glRenderer,
            devMemGb = devMemGb,
            cpuCores = preset.cpuCores,
            model = model,
            androidVersion = preset.androidVersion,
            noiseSeed = noiseSeed,
        )

        runCatching {
            val onPageStarted = WebViewClient::class.java.getMethod(
                "onPageStarted",
                WebView::class.java,
                String::class.java,
                Bitmap::class.java,
            )
            hookSafe("WebViewClient.onPageStarted", onPageStarted) { chain ->
                val webView = chain.getArg(0) as? WebView
                runCatching { webView?.evaluateJavascript(shieldJs, null) }
                chain.proceed()
            }
        }.onFailure { logWarn("failed to hook WebViewClient.onPageStarted", it) }

        runCatching {
            val setClient = WebView::class.java.getMethod("setWebViewClient", WebViewClient::class.java)
            hookSafe("WebView.setWebViewClient", setClient) { chain ->
                val client = chain.getArg(0) as? WebViewClient
                if (client != null && hookedWebClients.add(client.javaClass)) {
                    runCatching {
                        val m = client.javaClass.getMethod(
                            "onPageStarted",
                            WebView::class.java,
                            String::class.java,
                            Bitmap::class.java,
                        )
                        if (m.declaringClass != WebViewClient::class.java) {
                            hookSafe("WebViewClient.${client.javaClass.simpleName}.onPageStarted", m) { c2 ->
                                val wv = c2.getArg(0) as? WebView
                                runCatching { wv?.evaluateJavascript(shieldJs, null) }
                                c2.proceed()
                            }
                        }
                    }
                }
                chain.proceed()
            }
        }

        runCatching {
            val loadUrl1 = WebView::class.java.getMethod("loadUrl", String::class.java)
            hookSafe("WebView.loadUrl", loadUrl1) { chain ->
                val wv = chain.thisObject as? WebView
                val url = chain.getArg(0) as? String
                val res = chain.proceed()
                if (url != null && !url.startsWith("javascript:")) {
                    runCatching { wv?.evaluateJavascript(shieldJs, null) }
                }
                res
            }
        }
    }

    private fun buildWebViewShieldScript(
        glVendor: String,
        glRenderer: String,
        devMemGb: Int,
        cpuCores: Int,
        model: String,
        androidVersion: String,
        noiseSeed: Int,
    ): String {
        val escVendor = glVendor.replace("'", "\\'")
        val escRenderer = glRenderer.replace("'", "\\'")
        val escModel = model.replace("'", "\\'")
        return """
            (function(){
              if (window.__phantomShielded) return;
              window.__phantomShielded = true;
              try {
                Object.defineProperty(navigator, 'hardwareConcurrency', { get: () => $cpuCores, configurable: true });
                Object.defineProperty(navigator, 'deviceMemory', { get: () => $devMemGb, configurable: true });
                Object.defineProperty(navigator, 'webdriver', { get: () => false, configurable: true });
                if (navigator.userAgentData) {
                  const uaData = {
                    brands: [{brand:'Chromium',version:'135'},{brand:'Google Chrome',version:'135'}],
                    mobile: true,
                    platform: 'Android',
                    getHighEntropyValues: async () => ({
                      model: '$escModel',
                      platform: 'Android',
                      platformVersion: '$androidVersion.0.0',
                      architecture: 'arm',
                      bitness: '64',
                      uaFullVersion: '135.0.7049.111'
                    })
                  };
                  Object.defineProperty(navigator, 'userAgentData', { get: () => uaData, configurable: true });
                }
              } catch(e) {}
              try {
                const patchGL = (proto) => {
                  if (!proto || !proto.getParameter) return;
                  const orig = proto.getParameter;
                  proto.getParameter = function(p) {
                    if (p === 37445) return '$escVendor';
                    if (p === 37446) return '$escRenderer';
                    if (p === 7936) return '$escVendor';
                    if (p === 7937) return '$escRenderer';
                    return orig.call(this, p);
                  };
                };
                if (window.WebGLRenderingContext) patchGL(WebGLRenderingContext.prototype);
                if (window.WebGL2RenderingContext) patchGL(WebGL2RenderingContext.prototype);
              } catch(e) {}
              try {
                const dNoise = (($noiseSeed % 5) + 1) * 0.00017;
                if (window.HTMLCanvasElement) {
                  const origToDataUrl = HTMLCanvasElement.prototype.toDataURL;
                  HTMLCanvasElement.prototype.toDataURL = function() {
                    try {
                      const ctx = this.getContext('2d');
                      if (ctx && this.width > 0 && this.height > 0) {
                        const img = ctx.getImageData(0, 0, 1, 1);
                        img.data[0] = (img.data[0] ^ ($noiseSeed & 3)) & 255;
                        ctx.putImageData(img, 0, 0);
                      }
                    } catch(e) {}
                    return origToDataUrl.apply(this, arguments);
                  };
                }
                if (window.AudioBuffer) {
                  const origChan = AudioBuffer.prototype.getChannelData;
                  AudioBuffer.prototype.getChannelData = function(c) {
                    const arr = origChan.apply(this, arguments);
                    if (arr && arr.length > 0) arr[0] += dNoise;
                    return arr;
                  };
                }
              } catch(e) {}
            })();
        """.trimIndent()
    }

    // ==================== Wi-Fi & NetworkInterface ====================

    private fun hookWifiAndNetwork(identifiers: JSONObject, classLoader: ClassLoader, seed: Long, preset: DevicePresetSpec) {
        hookMethod(identifiers, "wifi_mac", "WifiInfo.getMacAddress", seed, preset) { spoofed ->
            val clazz = Class.forName("android.net.wifi.WifiInfo", false, classLoader)
            clazz.getMethod("getMacAddress") to XposedInterface.Hooker { spoofed }
        }
        hookMethod(identifiers, "wifi_bssid", "WifiInfo.getBSSID", seed, preset) { spoofed ->
            val clazz = Class.forName("android.net.wifi.WifiInfo", false, classLoader)
            clazz.getMethod("getBSSID") to XposedInterface.Hooker { spoofed }
        }
        hookMethod(identifiers, "wifi_ssid", "WifiInfo.getSSID", seed, preset) { spoofed ->
            val clazz = Class.forName("android.net.wifi.WifiInfo", false, classLoader)
            clazz.getMethod("getSSID") to XposedInterface.Hooker { "\"$spoofed\"" }
        }

        val wifiMac = resolveValue(identifiers, "wifi_mac", seed, preset)
        if (wifiMac != null) {
            val macBytes = macToBytes(wifiMac)
            if (macBytes != null) {
                runCatching {
                    val m = NetworkInterface::class.java.getMethod("getHardwareAddress")
                    hookSafe("NetworkInterface.getHardwareAddress", m) { chain ->
                        val iface = chain.thisObject as? NetworkInterface
                        val name = iface?.name.orEmpty()
                        if (name.startsWith("wlan") || (iface != null && !iface.isLoopback)) {
                            macBytes.copyOf()
                        } else {
                            chain.proceed()
                        }
                    }
                }.onFailure { logWarn("failed to hook NetworkInterface.getHardwareAddress", it) }
            }
        }
    }

    // ==================== Opt-in Hide VPN ====================

    @Suppress("DEPRECATION")
    private fun hookHideVpn(identifiers: JSONObject, classLoader: ClassLoader, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "hide_vpn", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return

        runCatching {
            val nc = Class.forName("android.net.NetworkCapabilities", false, classLoader)
            nc.getMethod("hasTransport", Int::class.java).let { m ->
                hookSafe("NetworkCapabilities.hasTransport", m) { chain ->
                    if (chain.getArg(0) == android.net.NetworkCapabilities.TRANSPORT_VPN) false else chain.proceed()
                }
            }
            nc.getMethod("hasCapability", Int::class.java).let { m ->
                hookSafe("NetworkCapabilities.hasCapability", m) { chain ->
                    if (chain.getArg(0) == android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN) true else chain.proceed()
                }
            }
        }.onFailure { logWarn("failed to hook NetworkCapabilities for hide_vpn", it) }

        runCatching {
            val ni = Class.forName("android.net.NetworkInfo", false, classLoader)
            ni.getMethod("getType").let { m ->
                hookSafe("NetworkInfo.getType", m) { chain ->
                    val orig = chain.proceed() as? Int
                    if (orig == android.net.ConnectivityManager.TYPE_VPN) android.net.ConnectivityManager.TYPE_WIFI else orig
                }
            }
            ni.getMethod("getTypeName").let { m ->
                hookSafe("NetworkInfo.getTypeName", m) { chain ->
                    val orig = chain.proceed() as? String
                    if (orig.equals("VPN", ignoreCase = true)) "WIFI" else orig
                }
            }
        }.onFailure { logWarn("failed to hook NetworkInfo for hide_vpn", it) }

        runCatching {
            val cm = Class.forName("android.net.ConnectivityManager", false, classLoader)
            cm.getMethod("getNetworkInfo", Int::class.java).let { m ->
                hookSafe("ConnectivityManager.getNetworkInfo", m) { chain ->
                    if (chain.getArg(0) == android.net.ConnectivityManager.TYPE_VPN) null else chain.proceed()
                }
            }
        }.onFailure { logWarn("failed to hook ConnectivityManager.getNetworkInfo for hide_vpn", it) }

        runCatching {
            val netIf = NetworkInterface::class.java
            netIf.getMethod("getNetworkInterfaces").let { m ->
                hookSafe("NetworkInterface.getNetworkInterfaces", m) { chain ->
                    @Suppress("UNCHECKED_CAST")
                    val orig = chain.proceed() as? java.util.Enumeration<NetworkInterface> ?: return@hookSafe null
                    val filtered = ArrayList<NetworkInterface>()
                    while (orig.hasMoreElements()) {
                        val iface = orig.nextElement()
                        if (!isVpnInterfaceName(iface.name)) {
                            filtered.add(iface)
                        }
                    }
                    Collections.enumeration(filtered)
                }
            }
            netIf.getMethod("getByName", String::class.java).let { m ->
                hookSafe("NetworkInterface.getByName", m) { chain ->
                    val name = chain.getArg(0) as? String
                    if (name != null && isVpnInterfaceName(name)) null else chain.proceed()
                }
            }
        }.onFailure { logWarn("failed to hook NetworkInterface for hide_vpn", it) }
    }

    private fun isVpnInterfaceName(name: String?): Boolean {
        if (name.isNullOrEmpty()) return false
        val lower = name.lowercase()
        return lower.startsWith("tun") ||
            lower.startsWith("utun") ||
            lower.startsWith("ppp") ||
            lower.startsWith("pptp") ||
            lower.startsWith("tap") ||
            lower.startsWith("wg") ||
            lower.startsWith("ipsec")
    }

    // ==================== Opt-in Hide Wi-Fi Scans ====================

    private fun hookHideWifiScans(identifiers: JSONObject, classLoader: ClassLoader, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "hide_wifi_scans", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return

        runCatching {
            val wm = Class.forName("android.net.wifi.WifiManager", false, classLoader)
            hookSafe("WifiManager.getScanResults", wm.getMethod("getScanResults"), XposedInterface.Hooker { ArrayList<Any>() })
        }.onFailure { logWarn("failed to hook WifiManager.getScanResults", it) }
    }

    // ==================== Opt-in Locale Country (language kept) ====================

    private fun resolveSpoofedCarrierIso(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec): String? {
        val opCode = resolveValue(identifiers, "sim_operator", seed, preset)
            ?: resolveValue(identifiers, "network_operator", seed, preset)
            ?: return null
        return CarrierProfiles.byOpCode(opCode)?.countryCode?.uppercase()
    }

    private fun replaceLocaleCountry(orig: java.util.Locale, countryIso: String): java.util.Locale {
        if (orig.country.equals(countryIso, ignoreCase = true)) return orig
        return runCatching {
            java.util.Locale.Builder()
                .setLocale(orig)
                .setRegion(countryIso)
                .build()
        }.getOrElse {
            @Suppress("DEPRECATION")
            java.util.Locale(orig.language, countryIso)
        }
    }

    private fun hookLocaleCountry(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "spoof_locale_country", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return
        val countryIso = resolveSpoofedCarrierIso(identifiers, seed, preset) ?: return
        val inHook = ThreadLocal.withInitial { false }

        runCatching {
            val locCls = java.util.Locale::class.java
            hookSafe("Locale.getDefault0", locCls.getMethod("getDefault")) { chain ->
                if (inHook.get() == true) return@hookSafe chain.proceed()
                inHook.set(true)
                try {
                    val orig = chain.proceed() as? java.util.Locale ?: return@hookSafe null
                    replaceLocaleCountry(orig, countryIso)
                } finally {
                    inHook.set(false)
                }
            }
            hookSafe("Locale.getDefault1", locCls.getMethod("getDefault", java.util.Locale.Category::class.java)) { chain ->
                if (inHook.get() == true) return@hookSafe chain.proceed()
                inHook.set(true)
                try {
                    val orig = chain.proceed() as? java.util.Locale ?: return@hookSafe null
                    replaceLocaleCountry(orig, countryIso)
                } finally {
                    inHook.set(false)
                }
            }
        }.onFailure { logWarn("failed to hook Locale.getDefault for spoof_locale_country", it) }

        runCatching {
            val cfgCls = android.content.res.Configuration::class.java
            hookSafe("Configuration.getLocales", cfgCls.getMethod("getLocales")) { chain ->
                val origList = chain.proceed() as? android.os.LocaleList ?: return@hookSafe null
                val size = origList.size()
                if (size == 0) return@hookSafe origList
                var changed = false
                val updated = Array(size) { i ->
                    val loc = origList.get(i)
                    val rep = replaceLocaleCountry(loc, countryIso)
                    if (rep !== loc) changed = true
                    rep
                }
                if (changed) android.os.LocaleList(*updated) else origList
            }
        }.onFailure { logWarn("failed to hook Configuration.getLocales for spoof_locale_country", it) }
    }

    // ==================== Opt-in Carrier GPS ====================

    private fun carrierCityCoords(countryIso: String): Pair<Double, Double>? = when (countryIso.uppercase()) {
        "RU" -> 55.7558 to 37.6173
        "BY" -> 53.9006 to 27.5590
        "KZ" -> 43.2389 to 76.8897
        "DE" -> 50.1109 to 8.6821
        "GB" -> 51.5074 to -0.1278
        "US" -> 40.7128 to -74.0060
        else -> null
    }

    private fun hookCarrierGps(identifiers: JSONObject, classLoader: ClassLoader, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "spoof_gps_carrier", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return
        val countryIso = resolveSpoofedCarrierIso(identifiers, seed, preset) ?: return
        val (baseLat, baseLon) = carrierCityCoords(countryIso) ?: return

        val latJitter = ((((seed xor 0x3C6EF372FE94F82AL) and 0xFFFFL) / 65535.0) - 0.5) * 0.03
        val lonJitter = ((((seed.rotateLeft(17) xor 0x9E3779B97F4A7C15UL.toLong()) and 0xFFFFL) / 65535.0) - 0.5) * 0.03
        val spoofLat = baseLat + latJitter
        val spoofLon = baseLon + lonJitter

        runCatching {
            val locCls = Class.forName("android.location.Location", false, classLoader)
            hookSafe("Location.getLatitude", locCls.getMethod("getLatitude"), XposedInterface.Hooker { spoofLat })
            hookSafe("Location.getLongitude", locCls.getMethod("getLongitude"), XposedInterface.Hooker { spoofLon })
        }.onFailure { logWarn("failed to hook Location lat/lon for spoof_gps_carrier", it) }

        runCatching {
            val lmCls = Class.forName("android.location.LocationManager", false, classLoader)
            hookSafe("LocationManager.getLastKnownLocation", lmCls.getMethod("getLastKnownLocation", String::class.java)) { chain ->
                val orig = chain.proceed() as? android.location.Location ?: return@hookSafe null
                android.location.Location(orig).apply {
                    latitude = spoofLat
                    longitude = spoofLon
                }
            }
        }.onFailure { logWarn("failed to hook LocationManager.getLastKnownLocation for spoof_gps_carrier", it) }
    }

    // ==================== Bluetooth ====================

    private fun hookBluetooth(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        hookMethod(identifiers, "bt_mac", "BluetoothAdapter.getAddress", seed, preset) { spoofed ->
            BluetoothAdapter::class.java.getMethod("getAddress") to XposedInterface.Hooker { spoofed }
        }
        hookMethod(identifiers, "bt_name", "BluetoothAdapter.getName", seed, preset) { spoofed ->
            BluetoothAdapter::class.java.getMethod("getName") to XposedInterface.Hooker { spoofed }
        }
    }

    // ==================== Telephony + SubscriptionInfo ====================

    private fun hookTelephony(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val tm = TelephonyManager::class.java
        hookTelephonyMethod(tm, identifiers, "imei", "getImei", seed, preset)
        hookTelephonyMethod(tm, identifiers, "imei", "getMeid", seed, preset)
        hookTelephonyMethod(tm, identifiers, "imei", "getDeviceId", seed, preset)
        hookTelephonyMethod(tm, identifiers, "subscriber_id", "getSubscriberId", seed, preset)
        hookTelephonyMethod(tm, identifiers, "iccid", "getSimSerialNumber", seed, preset)
        hookTelephonyMethod(tm, identifiers, "phone_number", "getLine1Number", seed, preset)
        hookTelephonyMethod(tm, identifiers, "network_operator", "getNetworkOperator", seed, preset)
        hookTelephonyMethod(tm, identifiers, "sim_operator", "getSimOperator", seed, preset)

        val simOpCode = resolveValue(identifiers, "sim_operator", seed, preset)
            ?: resolveValue(identifiers, "network_operator", seed, preset)
        val netOpCode = resolveValue(identifiers, "network_operator", seed, preset)
            ?: simOpCode
        val simCarrier = com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(simOpCode)
        val netCarrier = com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(netOpCode)
        val simOpName = simCarrier?.name
        val netOpName = netCarrier?.name
        val simIso = simCarrier?.countryCode?.lowercase()
        val netIso = netCarrier?.countryCode?.lowercase()
        val mccStr = simOpCode?.takeIf { it.length >= 5 }?.substring(0, 3)
        val mncStr = simOpCode?.takeIf { it.length >= 5 }?.substring(3)
        if (netOpName != null) {
            hookZeroAndInt(tm, "getNetworkOperatorName", netOpName)
        }
        if (netIso != null) {
            hookZeroAndInt(tm, "getNetworkCountryIso", netIso)
        }
        if (simIso != null) {
            hookZeroAndInt(tm, "getSimCountryIso", simIso)
        }
        if (simOpName != null) {
            hookZeroAndInt(tm, "getSimOperatorName", simOpName)
            runCatching {
                hookSafe("TM.getSimCarrierIdName", tm.getMethod("getSimCarrierIdName"), XposedInterface.Hooker { simOpName })
            }
            runCatching {
                hookSafe("TM.getSimSpecificCarrierIdName", tm.getMethod("getSimSpecificCarrierIdName"), XposedInterface.Hooker { simOpName })
            }
        }
        if (netOpCode != null || netOpName != null) {
            runCatching {
                val ss = Class.forName("android.telephony.ServiceState")
                if (netOpName != null) {
                    hookSafe("ServiceState.getOperatorAlphaLong", ss.getMethod("getOperatorAlphaLong"), XposedInterface.Hooker { netOpName })
                    hookSafe("ServiceState.getOperatorAlphaShort", ss.getMethod("getOperatorAlphaShort"), XposedInterface.Hooker { netOpName })
                }
                if (netOpCode != null) {
                    hookSafe("ServiceState.getOperatorNumeric", ss.getMethod("getOperatorNumeric"), XposedInterface.Hooker { netOpCode })
                }
            }
        }

        val iccid = resolveValue(identifiers, "iccid", seed, preset)
        val phone = resolveValue(identifiers, "phone_number", seed, preset)
        runCatching {
            val sub = SubscriptionInfo::class.java
            if (iccid != null) {
                hookSafe("SubscriptionInfo.getIccId", sub.getMethod("getIccId"), XposedInterface.Hooker { iccid })
            }
            if (phone != null) {
                hookSafe("SubscriptionInfo.getNumber", sub.getMethod("getNumber"), XposedInterface.Hooker { phone })
            }
            if (simIso != null) {
                runCatching { hookSafe("SubscriptionInfo.getCountryIso", sub.getMethod("getCountryIso"), XposedInterface.Hooker { simIso }) }
            }
            if (simOpName != null) {
                hookSafe("SubscriptionInfo.getCarrierName", sub.getMethod("getCarrierName"), XposedInterface.Hooker { simOpName })
                hookSafe("SubscriptionInfo.getDisplayName", sub.getMethod("getDisplayName"), XposedInterface.Hooker { simOpName })
            }
            if (mccStr != null) {
                runCatching { hookSafe("SubscriptionInfo.getMccString", sub.getMethod("getMccString"), XposedInterface.Hooker { mccStr }) }
                mccStr.toIntOrNull()?.let { mccInt ->
                    runCatching { hookSafe("SubscriptionInfo.getMcc", sub.getMethod("getMcc"), XposedInterface.Hooker { mccInt }) }
                }
            }
            if (mncStr != null) {
                runCatching { hookSafe("SubscriptionInfo.getMncString", sub.getMethod("getMncString"), XposedInterface.Hooker { mncStr }) }
                mncStr.toIntOrNull()?.let { mncInt ->
                    runCatching { hookSafe("SubscriptionInfo.getMnc", sub.getMethod("getMnc"), XposedInterface.Hooker { mncInt }) }
                }
            }
        }

        if (simOpCode != null || netOpCode != null) {
            runCatching {
                hookSafe("TM.getAllCellInfo", tm.getMethod("getAllCellInfo"), XposedInterface.Hooker { ArrayList<Any>() })
            }
            @Suppress("DEPRECATION")
            runCatching {
                hookSafe("TM.getCellLocation", tm.getMethod("getCellLocation"), XposedInterface.Hooker { null })
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    val cbCls = Class.forName("android.telephony.TelephonyManager\$CellInfoCallback")
                    val onCellInfo = cbCls.getMethod("onCellInfo", List::class.java)
                    val reqMethod = tm.getMethod("requestCellInfoUpdate", Executor::class.java, cbCls)
                    hookSafe("TM.requestCellInfoUpdate", reqMethod) { chain ->
                        val executor = chain.getArg(0) as? Executor
                        val callback = chain.getArg(1)
                        if (executor != null && callback != null) {
                            executor.execute {
                                runCatching { onCellInfo.invoke(callback, ArrayList<Any>()) }
                            }
                            null
                        } else {
                            chain.proceed()
                        }
                    }
                }.onFailure { logWarn("failed to hook TM.requestCellInfoUpdate", it) }
            }
        }
    }

    private fun hookTelephonyMethod(
        tm: Class<TelephonyManager>,
        identifiers: JSONObject,
        key: String,
        methodName: String,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val spoofed = resolveValue(identifiers, key, seed, preset) ?: return
        hookZeroAndInt(tm, methodName, spoofed)
    }

    private fun hookZeroAndInt(clazz: Class<*>, methodName: String, spoofed: String) {
        runCatching {
            val m0 = clazz.getMethod(methodName)
            hookSafe("${clazz.simpleName}.$methodName", m0, XposedInterface.Hooker { spoofed })
        }
        runCatching {
            val m1 = clazz.getMethod(methodName, Int::class.javaPrimitiveType)
            hookSafe("${clazz.simpleName}.$methodName(int)", m1, XposedInterface.Hooker { spoofed })
        }
    }

    private fun operatorNameFor(code: String?): String? =
        com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(code)?.name

    // ==================== eSIM / EID ====================

    private fun hookEsim(
        identifiers: JSONObject,
        classLoader: ClassLoader,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val isProfileSpoofed = listOf(
            "build_model", "build_brand", "build_manufacturer", "build_device",
            "build_product", "build_fingerprint", "build_hardware", "build_board",
        ).any { resolveValue(identifiers, it, seed, preset) != null }
        if (!isProfileSpoofed) return

        val euiccFeature = PackageManager.FEATURE_TELEPHONY_EUICC
        runCatching {
            val apm = Class.forName("android.app.ApplicationPackageManager", false, classLoader)
            hookSafe("APM.hasSystemFeature1", apm.getMethod("hasSystemFeature", String::class.java)) { chain ->
                if (chain.getArg(0) == euiccFeature) preset.supportsEsim else chain.proceed()
            }
            hookSafe(
                "APM.hasSystemFeature2",
                apm.getMethod("hasSystemFeature", String::class.java, Int::class.javaPrimitiveType),
            ) { chain ->
                if (chain.getArg(0) == euiccFeature) preset.supportsEsim else chain.proceed()
            }
        }.onFailure { logWarn("failed to hook hasSystemFeature(euicc)", it) }

        if (preset.supportsEsim) {
            val rng = java.util.Random(seed xor 0xE1D0_2026L)
            val sb = StringBuilder("89049032")
            while (sb.length < 32) {
                sb.append(rng.nextInt(10))
            }
            val spoofedEid = sb.toString()
            runCatching {
                val em = Class.forName("android.telephony.euicc.EuiccManager", false, classLoader)
                hookSafe("EuiccManager.isEnabled", em.getMethod("isEnabled"), XposedInterface.Hooker { true })
                hookSafe("EuiccManager.getEid", em.getMethod("getEid"), XposedInterface.Hooker { spoofedEid })
            }.onFailure { logWarn("failed to hook EuiccManager", it) }
        }
    }

    // ==================== Mini-HMA + Install Timestamp Spoof ====================

    private fun hookPackageManagerLayer(
        targetPackage: String,
        identifiers: JSONObject,
        classLoader: ClassLoader,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val hideSetting = resolveValue(identifiers, "hide_root_apps", seed, preset)
        val hideRoot = hideSetting != null && !hideSetting.equals("off", ignoreCase = true) && hideSetting != "0"
        val installTime = resolveValue(identifiers, "install_time_spoof", seed, preset)?.toLongOrNull()

        if (!hideRoot && installTime == null) return

        val hiddenPrefixes = listOf(
            "io.github.lsposed", "org.lsposed", "me.weishu.kernelsu",
            "com.rifsxd.ksunext", "com.topjohnwu.magisk", "io.github.huskydg.magisk",
            "moe.shizuku.privileged.api", "rikka.shizuku", "de.robv.android.xposed",
            "com.tsng.hidemyapplist", "io.github.neuromaniacai.phantomid", "com.neuromaniac.phantom", "com.sal.privacykit",
            "com.android1500.androidfaker", "com.saurik.substrate",
        )
        fun isHiddenPkg(pkg: String?): Boolean {
            if (pkg.isNullOrBlank() || pkg == targetPackage) return false
            return hiddenPrefixes.any { pkg == it || pkg.startsWith("$it.") }
        }

        runCatching {
            val apm = Class.forName("android.app.ApplicationPackageManager", false, classLoader)

            for (m in apm.declaredMethods) {
                when (m.name) {
                    "getPackageInfo" -> if (m.parameterCount == 2 && m.parameterTypes[0] == String::class.java) {
                        hookWithMode(
                            "APM.getPackageInfo.${m.parameterTypes[1].simpleName}",
                            m,
                            XposedInterface.ExceptionMode.PASSTHROUGH,
                        ) { chain ->
                            val queryPkg = chain.getArg(0) as? String
                            if (hideRoot && isHiddenPkg(queryPkg)) {
                                throw PackageManager.NameNotFoundException(queryPkg)
                            }
                            val res = chain.proceed() as? PackageInfo
                            if (res != null && installTime != null && res.packageName == targetPackage) {
                                runCatching {
                                    res.firstInstallTime = installTime
                                    res.lastUpdateTime = installTime
                                }
                            }
                            res
                        }
                    }
                    "getApplicationInfo" -> if (hideRoot && m.parameterCount == 2 && m.parameterTypes[0] == String::class.java) {
                        hookWithMode(
                            "APM.getApplicationInfo.${m.parameterTypes[1].simpleName}",
                            m,
                            XposedInterface.ExceptionMode.PASSTHROUGH,
                        ) { chain ->
                            val queryPkg = chain.getArg(0) as? String
                            if (isHiddenPkg(queryPkg)) {
                                throw PackageManager.NameNotFoundException(queryPkg)
                            }
                            chain.proceed()
                        }
                    }
                    "getInstalledPackages" -> if (hideRoot && m.parameterCount == 1) {
                        hookSafe("APM.getInstalledPackages.${m.parameterTypes[0].simpleName}", m) { chain ->
                            @Suppress("UNCHECKED_CAST")
                            val list = (chain.proceed() as? List<PackageInfo>)?.toMutableList() ?: return@hookSafe null
                            list.removeAll { isHiddenPkg(it.packageName) }
                            list
                        }
                    }
                    "getInstalledApplications" -> if (hideRoot && m.parameterCount == 1) {
                        hookSafe("APM.getInstalledApplications.${m.parameterTypes[0].simpleName}", m) { chain ->
                            @Suppress("UNCHECKED_CAST")
                            val list = (chain.proceed() as? List<ApplicationInfo>)?.toMutableList() ?: return@hookSafe null
                            list.removeAll { isHiddenPkg(it.packageName) }
                            list
                        }
                    }
                    "queryIntentActivities" -> if (hideRoot && m.parameterCount == 2 && m.parameterTypes[0] == Intent::class.java) {
                        hookSafe("APM.queryIntentActivities.${m.parameterTypes[1].simpleName}", m) { chain ->
                            @Suppress("UNCHECKED_CAST")
                            val list = (chain.proceed() as? List<ResolveInfo>)?.toMutableList() ?: return@hookSafe null
                            list.removeAll { isHiddenPkg(it.activityInfo?.packageName) }
                            list
                        }
                    }
                }
            }
        }.onFailure { logWarn("failed to hook ApplicationPackageManager", it) }
    }

    // ==================== MemoryInfo & StatFs ====================

    private fun hookHardwareSizes(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val ramMb = resolveValue(identifiers, "ram_mb", seed, preset)?.toLongOrNull()
        if (ramMb != null && ramMb > 256L) {
            val totalBytes = ramMb * 1024L * 1024L
            runCatching {
                val m = ActivityManager::class.java.getMethod("getMemoryInfo", ActivityManager.MemoryInfo::class.java)
                hookSafe("ActivityManager.getMemoryInfo", m) { chain ->
                    val out = chain.getArg(0) as? ActivityManager.MemoryInfo
                    val res = chain.proceed()
                    if (out != null) {
                        out.totalMem = totalBytes
                        out.availMem = minOf(out.availMem, (totalBytes * 6L) / 10L)
                    }
                    res
                }
            }.onFailure { logWarn("failed to hook ActivityManager.getMemoryInfo", it) }
        }

        val storageGb = resolveValue(identifiers, "storage_gb", seed, preset)?.toLongOrNull()
        if (storageGb != null && storageGb > 4L) {
            val totalStorage = storageGb * 1024L * 1024L * 1024L
            val availStorage = (totalStorage * 65L) / 100L
            val blockSize = 4096L
            val fourGb = 4L * 1024L * 1024L * 1024L
            val cls = StatFs::class.java

            runCatching {
                hookSafe("StatFs.getTotalBytes", cls.getMethod("getTotalBytes")) { chain ->
                    val orig = (chain.proceed() as? Long) ?: 0L
                    if (orig > fourGb) totalStorage else orig
                }
                hookSafe("StatFs.getAvailableBytes", cls.getMethod("getAvailableBytes")) { chain ->
                    val orig = (chain.proceed() as? Long) ?: 0L
                    if (orig > fourGb / 2L) availStorage else orig
                }
                hookSafe("StatFs.getFreeBytes", cls.getMethod("getFreeBytes")) { chain ->
                    val orig = (chain.proceed() as? Long) ?: 0L
                    if (orig > fourGb / 2L) availStorage else orig
                }
                hookSafe("StatFs.getBlockCountLong", cls.getMethod("getBlockCountLong")) { chain ->
                    val orig = (chain.proceed() as? Long) ?: 0L
                    if (orig * blockSize > fourGb) totalStorage / blockSize else orig
                }
                hookSafe("StatFs.getAvailableBlocksLong", cls.getMethod("getAvailableBlocksLong")) { chain ->
                    val orig = (chain.proceed() as? Long) ?: 0L
                    if (orig * blockSize > fourGb / 2L) availStorage / blockSize else orig
                }
            }.onFailure { logWarn("failed to hook StatFs", it) }
        }
    }

    // ==================== Opt-in VideoCapabilities 4K ====================

    private fun hookVideoCodec4k(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "video_codec_4k", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return

        runCatching {
            val vcCls = android.media.MediaCodecInfo.VideoCapabilities::class.java
            val maxDim = 4096

            vcCls.getMethod("getSupportedWidths").let { m ->
                hookSafe("VideoCapabilities.getSupportedWidths", m) { chain ->
                    @Suppress("UNCHECKED_CAST")
                    val orig = chain.proceed() as? android.util.Range<Int>
                    if (orig != null && orig.upper < maxDim) {
                        android.util.Range.create(orig.lower, maxDim)
                    } else {
                        orig
                    }
                }
            }
            vcCls.getMethod("getSupportedHeights").let { m ->
                hookSafe("VideoCapabilities.getSupportedHeights", m) { chain ->
                    @Suppress("UNCHECKED_CAST")
                    val orig = chain.proceed() as? android.util.Range<Int>
                    if (orig != null && orig.upper < maxDim) {
                        android.util.Range.create(orig.lower, maxDim)
                    } else {
                        orig
                    }
                }
            }
            vcCls.getMethod("isSizeSupported", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).let { m ->
                hookSafe("VideoCapabilities.isSizeSupported", m) { chain ->
                    val w = (chain.getArg(0) as? Int) ?: 0
                    val h = (chain.getArg(1) as? Int) ?: 0
                    if (w in 16..maxDim && h in 16..maxDim) {
                        true
                    } else {
                        chain.proceed()
                    }
                }
            }
        }
    }

    // ==================== Sensor Noise ====================

    private fun hookSensors(identifiers: JSONObject, classLoader: ClassLoader, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "sensor_noise", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return

        runCatching {
            val queueCls = Class.forName("android.hardware.SystemSensorManager\$SensorEventQueue", false, classLoader)
            val m = queueCls.declaredMethods.firstOrNull {
                it.name == "dispatchSensorEvent" && it.parameterCount >= 2 && it.parameterTypes[1] == FloatArray::class.java
            } ?: return@runCatching
            m.isAccessible = true
            hookSafe("SensorEventQueue.dispatchSensorEvent", m) { chain ->
                val handle = (chain.getArg(0) as? Int) ?: 0
                val values = chain.getArg(1) as? FloatArray
                if (values != null && values.size >= 3) {
                    val absSum = abs(values[0]) + abs(values[1]) + abs(values[2])
                    if (absSum > 1e-5f) {
                        val h = (seed xor (handle.toLong() * 0x9E3779B97F4A7C15uL.toLong()))
                        val dx = (((h and 0xFL) - 8L) * 0.0017f)
                        val dy = ((((h ushr 4) and 0xFL) - 8L) * 0.0017f)
                        val dz = ((((h ushr 8) and 0xFL) - 8L) * 0.0017f)
                        values[0] += dx
                        values[1] += dy
                        values[2] += dz
                    }
                }
                chain.proceed()
            }
        }.onFailure { logWarn("failed to hook SensorEventQueue.dispatchSensorEvent", it) }
    }

    // ==================== TimeZone ====================

    private fun hookTimezone(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val tzId = resolveValue(identifiers, "timezone_id", seed, preset) ?: return
        val fakeTz = runCatching { TimeZone.getTimeZone(tzId) }.getOrNull() ?: return
        runCatching {
            hookSafe("TimeZone.getDefault", TimeZone::class.java.getMethod("getDefault"), XposedInterface.Hooker { fakeTz.clone() })
            runCatching {
                val getDefaultRef = TimeZone::class.java.getDeclaredMethod("getDefaultRef").apply { isAccessible = true }
                hookSafe("TimeZone.getDefaultRef", getDefaultRef, XposedInterface.Hooker { fakeTz })
            }
        }.onFailure { logWarn("failed to hook TimeZone", it) }
    }

    // ==================== Storage Sandbox Java Belt-and-Suspenders ====================

    private fun hookStorageSandboxJava(
        targetPackage: String,
        identifiers: JSONObject,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val modeStr = resolveValue(identifiers, "storage_sandbox", seed, preset) ?: return
        if (modeStr.equals("off", ignoreCase = true) || modeStr == "0") return
        val strict = modeStr.equals("strict", ignoreCase = true)
        val sandboxRoot = "/data/user/0/$targetPackage/files/.phantom_sd"
        runCatching { File(sandboxRoot).mkdirs() }

        runCatching {
            val ioBridge = Class.forName("libcore.io.IoBridge")
            val openMethod = ioBridge.getMethod("open", String::class.java, Int::class.javaPrimitiveType)
            hookSafe("IoBridge.open", openMethod) { chain ->
                val origPath = chain.getArg(0) as? String
                val rewritten = origPath?.let { rewriteStoragePath(it, targetPackage, sandboxRoot, strict) }
                if (rewritten != null) {
                    ensureParentDir(rewritten)
                    chain.proceed(arrayOf(rewritten, chain.getArg(1)))
                } else {
                    chain.proceed()
                }
            }
        }.onFailure { logWarn("IoBridge.open hook skipped", it) }
    }

    private fun ensureParentDir(path: String) {
        runCatching {
            File(path).parentFile?.takeIf { !it.exists() }?.mkdirs()
        }
    }

    private fun rewriteStoragePath(
        path: String,
        pkg: String,
        sandboxRoot: String,
        strict: Boolean,
    ): String? {
        if (path.startsWith(sandboxRoot)) return null
        val rel = when {
            path.startsWith("/storage/emulated/0/") -> path.removePrefix("/storage/emulated/0/")
            path.startsWith("/sdcard/") -> path.removePrefix("/sdcard/")
            path.startsWith("/storage/self/primary/") -> path.removePrefix("/storage/self/primary/")
            else -> return null
        }
        if (rel.startsWith("Android/obb/")) return null
        if (rel.startsWith("Android/data/") && rel.contains("/cache")) return null

        val shouldIsolate = if (strict) {
            true
        } else {
            val isHiddenRootFile = rel.startsWith(".")
            val isHiddenSubFile = rel.contains("/.")
            val isVendorMarker = rel.startsWith("Android/.system") ||
                rel.startsWith("UTDID/") ||
                rel.startsWith(".DataStorage") ||
                rel.startsWith("backups/") ||
                rel.startsWith("tencent/msflogs")
            isHiddenRootFile || isHiddenSubFile || isVendorMarker
        }
        return if (shouldIsolate) "$sandboxRoot/$rel" else null
    }

    // ==================== App-ClassLoader SDK Hooks (OAID, AppSetId, AAID) ====================

    private fun hookAppSdkClasses(
        identifiers: JSONObject,
        classLoader: ClassLoader,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val oaid = resolveValue(identifiers, "oaid", seed, preset)
        if (oaid != null) {
            runCatching {
                val idProvider = Class.forName("com.android.id.impl.IdProviderImpl", false, classLoader)
                for (name in listOf("getOAID", "getVAID", "getAAID", "getUDID")) {
                    runCatching {
                        val m = idProvider.getMethod(name, Context::class.java)
                        hookSafe("IdProviderImpl.$name", m, XposedInterface.Hooker { oaid })
                    }
                }
            }
        }

        val appSetId = resolveValue(identifiers, "app_set_id", seed, preset)
        if (appSetId != null) {
            runCatching {
                val infoCls = Class.forName("com.google.android.gms.appset.AppSetIdInfo", false, classLoader)
                val m = infoCls.getMethod("getId")
                hookSafe("AppSetIdInfo.getId", m, XposedInterface.Hooker { appSetId })
            }
            hookAdServicesAppSetId(appSetId, classLoader)
        }

        val adId = resolveValue(identifiers, "advertising_id", seed, preset)
        if (adId != null) {
            runCatching {
                val adInfoCls = Class.forName(
                    "com.google.android.gms.ads.identifier.AdvertisingIdClient\$Info",
                    false,
                    classLoader,
                )
                hookSafe("AdvertisingIdInfo.getId", adInfoCls.getMethod("getId"), XposedInterface.Hooker { adId })
                hookSafe(
                    "AdvertisingIdInfo.isLimitAdTrackingEnabled",
                    adInfoCls.getMethod("isLimitAdTrackingEnabled"),
                    XposedInterface.Hooker { true },
                )
            }
            hookAdServicesAdId(adId, classLoader)
        }

        if (appSetId != null || resolveValue(identifiers, "android_id", seed, preset) != null) {
            hookGmsBlockStore(classLoader)
        }

        val firebaseId = resolveValue(identifiers, "firebase_id", seed, preset)
        if (firebaseId != null) {
            runCatching {
                val fidCls = Class.forName("com.google.firebase.installations.FirebaseInstallations", false, classLoader)
                val tasksCls = Class.forName("com.google.android.gms.tasks.Tasks", false, classLoader)
                val forResult = tasksCls.getMethod("forResult", Any::class.java)
                hookSafe("FirebaseInstallations.getId", fidCls.getMethod("getId")) { chain ->
                    runCatching { forResult.invoke(null, firebaseId) }.getOrElse { chain.proceed() }
                }
            }
            runCatching {
                val iidCls = Class.forName("com.google.firebase.iid.FirebaseInstanceId", false, classLoader)
                hookSafe("FirebaseInstanceId.getId", iidCls.getMethod("getId"), XposedInterface.Hooker { firebaseId })
            }
        }
    }

    private fun hookAdServicesAdId(adId: String, classLoader: ClassLoader) {
        runCatching {
            val adIdCls = Class.forName("android.adservices.adid.AdId", false, classLoader)
            hookSafe("AdServices.AdId.getAdId", adIdCls.getMethod("getAdId"), XposedInterface.Hooker { adId })
            hookSafe(
                "AdServices.AdId.isLimitAdTrackingEnabled",
                adIdCls.getMethod("isLimitAdTrackingEnabled"),
                XposedInterface.Hooker { false },
            )
            val spoofedAdIdObj = adIdCls.getConstructor(String::class.java, Boolean::class.javaPrimitiveType)
                .newInstance(adId, false)

            val mgrCls = Class.forName("android.adservices.adid.AdIdManager", false, classLoader)
            for (m in mgrCls.declaredMethods) {
                if (m.name == "getAdId" && m.parameterCount == 2 && m.parameterTypes[0] == Executor::class.java) {
                    hookSafe("AdServices.AdIdManager.getAdId.${m.parameterTypes[1].simpleName}", m) { chain ->
                        if (!deliverOutcomeResult(chain.getArg(0) as? Executor, chain.getArg(1), spoofedAdIdObj)) {
                            chain.proceed()
                        } else {
                            null
                        }
                    }
                }
            }
        }
    }

    private fun hookAdServicesAppSetId(appSetId: String, classLoader: ClassLoader) {
        runCatching {
            val appSetCls = Class.forName("android.adservices.appsetid.AppSetId", false, classLoader)
            hookSafe("AdServices.AppSetId.getId", appSetCls.getMethod("getId"), XposedInterface.Hooker { appSetId })
            val spoofedObj = appSetCls.getConstructor(String::class.java, Int::class.javaPrimitiveType)
                .newInstance(appSetId, 2)

            val mgrCls = Class.forName("android.adservices.appsetid.AppSetIdManager", false, classLoader)
            for (m in mgrCls.declaredMethods) {
                if (m.name == "getAppSetId" && m.parameterCount == 2 && m.parameterTypes[0] == Executor::class.java) {
                    hookSafe("AdServices.AppSetIdManager.getAppSetId.${m.parameterTypes[1].simpleName}", m) { chain ->
                        if (!deliverOutcomeResult(chain.getArg(0) as? Executor, chain.getArg(1), spoofedObj)) {
                            chain.proceed()
                        } else {
                            null
                        }
                    }
                }
            }
        }
    }

    private fun deliverOutcomeResult(executor: Executor?, receiver: Any?, result: Any): Boolean {
        if (executor == null || receiver == null) return false
        val onResult = receiver.javaClass.methods.firstOrNull {
            it.name == "onResult" && it.parameterCount == 1
        } ?: return false
        return runCatching {
            executor.execute {
                runCatching { onResult.invoke(receiver, result) }
            }
            true
        }.getOrDefault(false)
    }

    private fun hookGmsBlockStore(classLoader: ClassLoader) {
        runCatching {
            val respCls = Class.forName("com.google.android.gms.auth.blockstore.RetrieveBytesResponse", false, classLoader)
            runCatching {
                hookSafe(
                    "Blockstore.getBlockstoreDataMap",
                    respCls.getMethod("getBlockstoreDataMap"),
                    XposedInterface.Hooker { Collections.emptyMap<String, Any>() },
                )
            }
            runCatching {
                hookSafe(
                    "Blockstore.getBlockstoreDataBytes",
                    respCls.getMethod("getBlockstoreDataBytes"),
                    XposedInterface.Hooker { ByteArray(0) },
                )
            }
        }
        runCatching {
            val dataCls = Class.forName(
                "com.google.android.gms.auth.blockstore.RetrieveBytesResponse\$BlockstoreData",
                false,
                classLoader,
            )
            hookSafe("BlockstoreData.getBytes", dataCls.getMethod("getBytes"), XposedInterface.Hooker { ByteArray(0) })
        }
    }

    // ==================== Native ELF PLT/GOT Layer ====================

    private fun isNativeConfigured(identifiers: JSONObject): Boolean {
        val keys = listOf(
            "build_model", "build_brand", "build_manufacturer", "build_device",
            "build_product", "build_fingerprint", "build_hardware", "build_board",
            "build_serial", "wifi_mac", "bt_name", "mediadrm_id",
            "storage_sandbox", "proc_virtualize", "ram_mb", "timezone_id",
        )
        return keys.any { key ->
            val rule = identifiers.optJSONObject(key)?.optString("rule")
            rule != null && rule != IdentifierRuleType.REAL.name
        }
    }

    private fun installNativeHooks(
        pkgName: String,
        identifiers: JSONObject,
        classLoader: ClassLoader,
        seed: Long,
        preset: DevicePresetSpec,
    ) {
        val model = resolveValue(identifiers, "build_model", seed, preset)
        val brand = resolveValue(identifiers, "build_brand", seed, preset)
        val manufacturer = resolveValue(identifiers, "build_manufacturer", seed, preset)
        val device = resolveValue(identifiers, "build_device", seed, preset)
        val product = resolveValue(identifiers, "build_product", seed, preset)
        val fingerprint = resolveValue(identifiers, "build_fingerprint", seed, preset)
        val hardware = resolveValue(identifiers, "build_hardware", seed, preset)
        val board = resolveValue(identifiers, "build_board", seed, preset)
        val serial = resolveValue(identifiers, "build_serial", seed, preset)
        val btName = resolveValue(identifiers, "bt_name", seed, preset)
        val timezoneId = resolveValue(identifiers, "timezone_id", seed, preset)
        val isProfileSpoofed = model != null || brand != null || manufacturer != null ||
            device != null || product != null || fingerprint != null || hardware != null || board != null

        val sandboxStr = resolveValue(identifiers, "storage_sandbox", seed, preset)
        val sandboxMode = when {
            sandboxStr.equals("strict", ignoreCase = true) -> 2
            sandboxStr != null && !sandboxStr.equals("off", ignoreCase = true) && sandboxStr != "0" -> 1
            else -> 0
        }
        val sandboxRoot = if (sandboxMode > 0) "/data/user/0/$pkgName/files/.phantom_sd" else null

        val procStr = resolveValue(identifiers, "proc_virtualize", seed, preset)
        val procVirtualize = if (procStr != null && !procStr.equals("off", ignoreCase = true) && procStr != "0") 1 else 0
        val ramMb = resolveValue(identifiers, "ram_mb", seed, preset)?.toIntOrNull() ?: preset.ramMb
        val kernelRelease = if (isProfileSpoofed || procVirtualize == 1) preset.kernelRelease else null

        val propMap = buildSystemPropMap(
            model = model,
            brand = brand,
            manufacturer = manufacturer,
            device = device,
            product = product,
            fingerprint = fingerprint,
            hardware = hardware,
            board = board,
            serial = serial,
            btName = btName,
            timezoneId = timezoneId,
            baseband = if (isProfileSpoofed) preset.baseband else null,
            firstApiLevel = if (isProfileSpoofed) preset.firstApiLevel.toString() else null,
            securityPatch = if (isProfileSpoofed) preset.securityPatch else null,
            kernelRelease = kernelRelease,
        )
        val wifiMac = resolveValue(identifiers, "wifi_mac", seed, preset)?.lowercase()

        val mediaDrmHex = resolveValue(identifiers, "mediadrm_id", seed, preset)
        val mediaDrmBytes = mediaDrmHex?.let { hexToBytes(it) }
        val widevineVersion = if (mediaDrmHex != null) preset.widevineVersion else null

        val nativeLibDir = runCatching { moduleApplicationInfo.nativeLibraryDir }.getOrNull() ?: return
        val keys = propMap.keys.toTypedArray()
        val values = propMap.values.toTypedArray()

        runCatching {
            val count = NativeBridge.tryLoadAndHook(
                nativeLibDir = nativeLibDir,
                propKeys = keys,
                propValues = values,
                wifiMac = wifiMac,
                pkgName = pkgName,
                sandboxRoot = sandboxRoot,
                sandboxMode = sandboxMode,
                procVirtualize = procVirtualize,
                socHardware = preset.socHardware,
                ramMb = ramMb,
                mediaDrmBytes = mediaDrmBytes,
                mediaDrmHex = mediaDrmHex,
                kernelRelease = kernelRelease,
                widevineVersion = widevineVersion,
            )
            if (count >= 0) {
                logInfo("Native Phantom hooks active (entries=$count, sandbox=$sandboxMode, proc=$procVirtualize)")
                hookLateLibraryLoads(
                    nativeLibDir = nativeLibDir,
                    keys = keys,
                    values = values,
                    wifiMac = wifiMac,
                    pkgName = pkgName,
                    sandboxRoot = sandboxRoot,
                    sandboxMode = sandboxMode,
                    procVirtualize = procVirtualize,
                    socHardware = preset.socHardware,
                    ramMb = ramMb,
                    mediaDrmBytes = mediaDrmBytes,
                    mediaDrmHex = mediaDrmHex,
                    kernelRelease = kernelRelease,
                    widevineVersion = widevineVersion,
                    classLoader = classLoader,
                )
            }
        }.onFailure { logWarn("failed to install native Phantom hooks", it) }
    }

    private fun hookLateLibraryLoads(
        nativeLibDir: String,
        keys: Array<String>,
        values: Array<String>,
        wifiMac: String?,
        pkgName: String,
        sandboxRoot: String?,
        sandboxMode: Int,
        procVirtualize: Int,
        socHardware: String,
        ramMb: Int,
        mediaDrmBytes: ByteArray?,
        mediaDrmHex: String?,
        kernelRelease: String?,
        widevineVersion: String?,
        classLoader: ClassLoader,
    ) {
        fun repatch() {
            if (insideNativeHook.get() != true) {
                insideNativeHook.set(true)
                try {
                    NativeBridge.tryLoadAndHook(
                        nativeLibDir = nativeLibDir,
                        propKeys = keys,
                        propValues = values,
                        wifiMac = wifiMac,
                        pkgName = pkgName,
                        sandboxRoot = sandboxRoot,
                        sandboxMode = sandboxMode,
                        procVirtualize = procVirtualize,
                        socHardware = socHardware,
                        ramMb = ramMb,
                        mediaDrmBytes = mediaDrmBytes,
                        mediaDrmHex = mediaDrmHex,
                        kernelRelease = kernelRelease,
                        widevineVersion = widevineVersion,
                    )
                } catch (_: Throwable) {
                } finally {
                    insideNativeHook.set(false)
                }
            }
        }

        runCatching {
            val runtime = Runtime::class.java
            for (m in runtime.declaredMethods) {
                if (m.name == "loadLibrary0" || m.name == "load0") {
                    m.isAccessible = true
                    hookSafe("Runtime.${m.name}", m) { chain ->
                        val res = chain.proceed()
                        repatch()
                        res
                    }
                }
            }
        }
        runCatching {
            val appCls = Class.forName("android.app.Application", false, classLoader)
            hookSafe("Application.onCreate", appCls.getMethod("onCreate")) { chain ->
                val res = chain.proceed()
                repatch()
                res
            }
        }
    }

    // ==================== Advertising ID Binder ====================

    private fun hookAdvertisingIdBinder(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val spoofed = resolveValue(identifiers, "advertising_id", seed, preset) ?: return
        runCatching {
            val binderProxy = Class.forName("android.os.BinderProxy")
            val transact = binderProxy.getDeclaredMethod(
                "transact",
                Int::class.javaPrimitiveType,
                Parcel::class.java,
                Parcel::class.java,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            hookSafe("advertising_id.binder", transact) { chain ->
                val code = chain.getArg(0) as? Int ?: return@hookSafe chain.proceed()
                val reply = chain.getArg(2) as? Parcel
                val flags = chain.getArg(3) as? Int ?: return@hookSafe chain.proceed()
                val interfaceDescriptor = runCatching {
                    (chain.thisObject as? IBinder)?.interfaceDescriptor
                }.getOrNull()
                val transaction = AdvertisingIdBinderProtocol.classify(code, flags, interfaceDescriptor, reply)
                    ?: return@hookSafe chain.proceed()
                try {
                    when (transaction) {
                        AdvertisingIdTransaction.GET_ID ->
                            AdvertisingIdBinderProtocol.writeIdReply(reply!!, spoofed)
                        AdvertisingIdTransaction.IS_LIMIT_AD_TRACKING_ENABLED ->
                            AdvertisingIdBinderProtocol.writeLimitAdTrackingReply(reply!!, limited = true)
                    }
                    true
                } catch (error: Throwable) {
                    logWarn("failed to spoof Advertising ID Binder transaction $code", error)
                    chain.proceed()
                }
            }
        }.onFailure { logWarn("failed to hook Advertising ID binder", it) }
    }

    // ==================== GMS Binder Callbacks (AppSetId / BlockStore R8-safe) ====================

    private fun hookGmsBinderCallbacks(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val appSetId = resolveValue(identifiers, "app_set_id", seed, preset)
        val blockstoreActive = appSetId != null || resolveValue(identifiers, "android_id", seed, preset) != null
        if (appSetId == null && !blockstoreActive) return

        runCatching {
            val m = Binder::class.java.getMethod("attachInterface", IInterface::class.java, String::class.java)
            hookSafe("Binder.attachInterface", m) { chain ->
                val res = chain.proceed()
                val desc = chain.getArg(1) as? String ?: return@hookSafe res
                val binderObj = chain.thisObject as? Binder ?: return@hookSafe res
                when {
                    desc == "com.google.android.gms.appset.internal.IAppSetIdCallback" && appSetId != null -> {
                        val cls = binderObj.javaClass
                        if (hookedBinderStubs.add(cls)) {
                            hookGmsStubCallbackClass(cls, isBlockstore = false, appSetId = appSetId)
                        }
                    }
                    desc == "com.google.android.gms.auth.blockstore.internal.IRetrieveBytesCallback" && blockstoreActive -> {
                        val cls = binderObj.javaClass
                        if (hookedBinderStubs.add(cls)) {
                            hookGmsStubCallbackClass(cls, isBlockstore = true, appSetId = appSetId)
                        }
                    }
                }
                res
            }
        }.onFailure { logWarn("failed to hook Binder.attachInterface", it) }
    }

    private fun hookGmsStubCallbackClass(stubCls: Class<*>, isBlockstore: Boolean, appSetId: String?) {
        var cur: Class<*>? = stubCls
        while (cur != null && cur != Binder::class.java && cur != Any::class.java) {
            for (m in cur.declaredMethods) {
                if (Modifier.isStatic(m.modifiers) || Modifier.isAbstract(m.modifiers)) continue
                if (m.parameterCount != 2) continue
                val p0 = m.parameterTypes[0]
                if (p0 == Parcel::class.java || p0 == IBinder::class.java || p0 == IInterface::class.java) continue
                runCatching {
                    m.isAccessible = true
                    val hookId = if (isBlockstore) "GMS.BlockStoreStub.${cur.simpleName}.${m.name}" else "GMS.AppSetStub.${cur.simpleName}.${m.name}"
                    hookSafe(hookId, m) { chain ->
                        val payload = chain.getArg(1)
                        if (isBlockstore) {
                            if (payload is ByteArray) {
                                return@hookSafe chain.proceedWith(chain.thisObject, arrayOf(chain.getArg(0), ByteArray(0)))
                            }
                            if (payload != null) sanitizeBlockstorePayload(payload)
                        } else if (payload != null && appSetId != null) {
                            rewriteAppSetPayload(payload, appSetId)
                        }
                        chain.proceed()
                    }
                }
            }
            cur = cur.superclass
        }
    }

    private fun rewriteAppSetPayload(payload: Any, appSetId: String) {
        var cur: Class<*>? = payload.javaClass
        while (cur != null && cur != Any::class.java) {
            for (f in cur.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || f.type != String::class.java) continue
                runCatching {
                    f.isAccessible = true
                    if (f.get(payload) != null) {
                        f.set(payload, appSetId)
                    }
                }
            }
            cur = cur.superclass
        }
    }

    private fun sanitizeBlockstorePayload(payload: Any) {
        var cur: Class<*>? = payload.javaClass
        while (cur != null && cur != Any::class.java) {
            for (f in cur.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                runCatching {
                    f.isAccessible = true
                    val v = f.get(payload) ?: return@runCatching
                    when (v) {
                        is MutableMap<*, *> -> runCatching { v.clear() }.onFailure { f.set(payload, Collections.emptyMap<Any, Any>()) }
                        is Map<*, *> -> f.set(payload, Collections.emptyMap<Any, Any>())
                        is MutableList<*> -> runCatching { v.clear() }.onFailure { f.set(payload, Collections.emptyList<Any>()) }
                        is List<*> -> f.set(payload, Collections.emptyList<Any>())
                        is ByteArray -> f.set(payload, ByteArray(0))
                        is Bundle -> v.clear()
                    }
                }
            }
            cur = cur.superclass
        }
    }

    // ==================== AccountManager Isolation ====================

    private fun hookAccountIsolation(identifiers: JSONObject, seed: Long, preset: DevicePresetSpec) {
        val setting = resolveValue(identifiers, "hide_accounts", seed, preset) ?: return
        if (setting.equals("off", ignoreCase = true) || setting == "0") return

        val am = AccountManager::class.java
        runCatching {
            hookSafe("AccountManager.getAccounts", am.getMethod("getAccounts"), XposedInterface.Hooker { emptyArray<Account>() })
            hookSafe(
                "AccountManager.getAccountsByType",
                am.getMethod("getAccountsByType", String::class.java),
                XposedInterface.Hooker { emptyArray<Account>() },
            )
            hookSafe(
                "AccountManager.getAccountsByTypeForPackage",
                am.getMethod("getAccountsByTypeForPackage", String::class.java, String::class.java),
                XposedInterface.Hooker { emptyArray<Account>() },
            )
            hookSafe(
                "AccountManager.getAccountsAndVisibilityForPackage",
                am.getMethod("getAccountsAndVisibilityForPackage", String::class.java, String::class.java),
                XposedInterface.Hooker { Collections.emptyMap<Account, Int>() },
            )
            hookSafe(
                "AccountManager.getUserData",
                am.getMethod("getUserData", Account::class.java, String::class.java),
                XposedInterface.Hooker { null },
            )
            hookSafe(
                "AccountManager.peekAuthToken",
                am.getMethod("peekAuthToken", Account::class.java, String::class.java),
                XposedInterface.Hooker { null },
            )
        }.onFailure { logWarn("failed to hook AccountManager", it) }
    }

    // ==================== Helpers ====================

    private fun hookMethod(
        identifiers: JSONObject,
        key: String,
        description: String,
        seed: Long,
        preset: DevicePresetSpec,
        builder: (String) -> Pair<Method, XposedInterface.Hooker>,
    ) {
        val spoofed = resolveValue(identifiers, key, seed, preset) ?: return
        runCatching {
            val (method, hooker) = builder(spoofed)
            hookSafe(description, method, hooker)
        }.onFailure { logWarn("failed to hook $description", it) }
    }

    private fun resolveValue(
        identifiers: JSONObject,
        key: String,
        seed: Long,
        preset: DevicePresetSpec,
    ): String? {
        resolvedCache[key]?.let { return it }
        val entry = identifiers.optJSONObject(key) ?: return null
        val rule = runCatching { IdentifierRuleType.valueOf(entry.optString("rule")) }.getOrNull() ?: return null
        val resolved = when (rule) {
            IdentifierRuleType.REAL -> null
            IdentifierRuleType.STATIC, IdentifierRuleType.CUSTOM ->
                entry.optString("value").takeIf { it.isNotBlank() }
            IdentifierRuleType.RANDOM_PER_LAUNCH ->
                IdentifierValueGenerator.generate(
                    key = key,
                    seed = seed xor key.hashCode().toLong(),
                    preset = preset,
                    carrier = cachedCarrier,
                )
        }
        if (resolved != null) {
            resolvedCache[key] = resolved
        }
        return resolved
    }

    private fun packageHash(s: String): Long = s.hashCode().toLong()

    private fun macToBytes(mac: String): ByteArray? {
        val parts = mac.trim().split(':')
        if (parts.size != 6) return null
        val out = ByteArray(6)
        for (i in 0 until 6) {
            out[i] = parts[i].toIntOrNull(16)?.toByte() ?: return null
        }
        return out
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().lowercase()
        val len = clean.length / 2
        if (len <= 0) return ByteArray(32)
        val out = ByteArray(len)
        for (i in 0 until len) {
            val idx = i * 2
            out[i] = clean.substring(idx, idx + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return out
    }

    private fun readRootConfig(): JSONObject? {
        val prefs = getRemotePreferences(XposedConfigExporter.PREFS_GROUP)
        val raw = prefs.getString(XposedConfigExporter.KEY_CONFIG, null) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    private fun applyCustomHooks(root: JSONObject?, packageName: String, classLoader: ClassLoader) {
        val rules = root?.optJSONObject(XposedConfigExporter.KEY_GLOBAL_SETTINGS)
            ?.optJSONArray(XposedConfigExporter.KEY_CUSTOM_HOOKS) ?: return
        for (i in 0 until rules.length()) {
            val rule = rules.optJSONObject(i) ?: continue
            if (!rule.optBoolean("enabled", true)) continue
            val targetPackage = rule.optString("packageName").trim()
            if (targetPackage.isNotEmpty() && targetPackage != packageName) continue

            val className = rule.optString("className").trim()
            val member = rule.optString("member").trim()
            val type = rule.optString("type").trim()
            val value = rule.optString("value")
            runCatching {
                val clazz = Class.forName(className, false, classLoader)
                when (type) {
                    "field" -> {
                        val field = clazz.getDeclaredField(member)
                        setStaticFinalField(clazz, member, coerceValue(field.type, value))
                    }
                    "method" -> {
                        val argTypes = rule.optString("argTypes")
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .map(::resolveType)
                            .toTypedArray()
                        val method = clazz.getMethod(member, *argTypes)
                        val coerced = coerceValue(method.returnType, value)
                        hookSafe("custom.$className.$member", method, XposedInterface.Hooker { coerced })
                    }
                    else -> error("unknown custom hook type '$type'")
                }
            }.onFailure { logWarn("failed to apply custom hook $className.$member", it) }
        }
    }

    private fun resolveType(name: String): Class<*> = when (name) {
        "int" -> Int::class.javaPrimitiveType!!
        "long" -> Long::class.javaPrimitiveType!!
        "boolean" -> Boolean::class.javaPrimitiveType!!
        "byte" -> Byte::class.javaPrimitiveType!!
        "short" -> Short::class.javaPrimitiveType!!
        "float" -> Float::class.javaPrimitiveType!!
        "double" -> Double::class.javaPrimitiveType!!
        "char" -> Char::class.javaPrimitiveType!!
        "String" -> String::class.java
        else -> Class.forName(name)
    }

    private fun coerceValue(targetType: Class<*>, value: String): Any = when (targetType) {
        Int::class.javaPrimitiveType, Integer::class.java -> value.toInt()
        Long::class.javaPrimitiveType, java.lang.Long::class.java -> value.toLong()
        Boolean::class.javaPrimitiveType, java.lang.Boolean::class.java -> value.toBoolean()
        Float::class.javaPrimitiveType, java.lang.Float::class.java -> value.toFloat()
        Double::class.javaPrimitiveType, java.lang.Double::class.java -> value.toDouble()
        else -> value
    }

    private fun setStaticFinalField(clazz: Class<*>, fieldName: String, value: Any) {
        val field = clazz.getDeclaredField(fieldName)
        field.isAccessible = true
        runCatching {
            val accessFlags: Field = Field::class.java.getDeclaredField("accessFlags")
            accessFlags.isAccessible = true
            accessFlags.setInt(field, field.modifiers and Modifier.FINAL.inv())
        }
        field.set(null, value)
    }

    private fun logInfo(message: String) {
        runCatching { log(Log.INFO, TAG, message) }.onFailure { Log.i(TAG, message) }
    }

    private fun logWarn(message: String, throwable: Throwable? = null) {
        runCatching {
            if (throwable == null) log(Log.WARN, TAG, message) else log(Log.WARN, TAG, message, throwable)
        }.onFailure {
            if (throwable == null) Log.w(TAG, message) else Log.w(TAG, message, throwable)
        }
    }
}
