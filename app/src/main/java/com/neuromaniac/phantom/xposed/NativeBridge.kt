package com.neuromaniac.phantom.xposed

internal object NativeBridge {
    @Volatile
    private var loaded = false

    fun tryLoadAndHook(
        nativeLibDir: String?,
        propKeys: Array<String>,
        propValues: Array<String>,
        wifiMac: String?,
        pkgName: String,
        sandboxRoot: String?,
        sandboxMode: Int,
        procVirtualize: Int,
        socHardware: String,
        ramMb: Int,
        mediaDrmBytes: ByteArray?,
        mediaDrmHex: String?,
        kernelRelease: String? = null,
        widevineVersion: String? = null,
    ): Int {
        if (nativeLibDir.isNullOrBlank()) return -1
        if (!loaded) {
            val soPath = "$nativeLibDir/libphantom_native.so"
            val file = java.io.File(soPath)
            if (!file.isFile) return -1
            System.load(soPath)
            loaded = true
        }
        return nativeInitAndHook(
            propKeys,
            propValues,
            wifiMac,
            pkgName,
            sandboxRoot,
            sandboxMode,
            procVirtualize,
            socHardware,
            ramMb,
            mediaDrmBytes,
            mediaDrmHex,
            kernelRelease,
            widevineVersion,
        )
    }

    @JvmStatic
    private external fun nativeInitAndHook(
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
    ): Int
}
