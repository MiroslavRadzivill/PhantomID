package com.neuromaniac.phantom.data.model

import java.util.Random

object IdentifierValueGenerator {
    fun generate(
        key: String,
        seed: Long,
        preset: DevicePresetSpec? = null,
        carrier: CarrierSpec? = null,
    ): String {
        val random = Random(seed)
        val device = preset ?: RandomDevicePresets.pick(seed)
        val op = carrier ?: CarrierProfiles.pick(seed)
        return when (key) {
            "storage_sandbox" -> "markers"
            "webview_shield", "proc_virtualize", "hide_root_apps", "hide_accounts", "sensor_noise", "video_codec_4k", "hide_vpn", "hide_wifi_scans", "spoof_locale_country", "spoof_gps_carrier" -> "on"
            "install_time_spoof" -> {
                val now = System.currentTimeMillis()
                val offsetMs = (random.nextInt(45) + 1) * 60_000L
                (now - offsetMs).toString()
            }
            "ram_mb" -> device.ramMb.toString()
            "storage_gb" -> device.storageGb.toString()
            "timezone_id" -> op.timezones[random.nextInt(op.timezones.size)]
            "android_id" -> hex(random, 8)
            "advertising_id", "oaid", "app_set_id" -> uuid(random)
            "firebase_id" -> firebaseId(random)
            "gsf_id" -> hex(random, 8)
            "mediadrm_id" -> hex(random, 32)
            "build_model" -> device.model
            "build_brand" -> device.brand
            "build_manufacturer" -> device.manufacturer
            "build_device" -> device.device
            "build_product" -> device.product
            "build_fingerprint" -> device.fingerprint
            "build_hardware" -> device.hardware
            "build_board" -> device.board
            "build_serial" -> hex(random, 6).uppercase()
            "gl_vendor" -> device.glVendor
            "gl_renderer" -> device.glRenderer
            "user_agent" -> "Mozilla/5.0 (Linux; Android ${device.androidVersion}; ${device.model}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.7049.111 Mobile Safari/537.36"
            "wifi_mac" -> randomLocalMac(random)
            "wifi_bssid" -> macWithOui(random, routerOuis)
            "bt_mac" -> macWithOui(random, btOuisFor(device.manufacturer))
            "wifi_ssid" -> "WiFi-${hex(random, 3).uppercase()}"
            "bt_name" -> "${device.model} (${hex(random, 2).uppercase()})"
            "imei" -> imeiForDevice(random, device.manufacturer, device.model)
            "subscriber_id" -> CarrierProfiles.generateImsi(op, random)
            "iccid" -> CarrierProfiles.generateIccid(op, random)
            "phone_number" -> CarrierProfiles.generatePhone(op, random)
            "network_operator", "sim_operator" -> op.opCode
            else -> hex(random, 8)
        }
    }

    fun generateCoherentBundle(
        seed: Long,
        preset: DevicePresetSpec = RandomDevicePresets.pick(seed),
        carrier: CarrierSpec = CarrierProfiles.pick(seed xor 0x5A5A5A5AL),
    ): Map<String, String> = IdentifierCatalog.allItems.associate { item ->
        val itemSeed = seed xor item.key.hashCode().toLong()
        item.key to generate(item.key, itemSeed, preset = preset, carrier = carrier)
    }

    fun generateCarrierBundle(
        seed: Long,
        carrier: CarrierSpec,
        includeTimezone: Boolean = false,
    ): Map<String, String> {
        val random = Random(seed)
        val result = mutableMapOf(
            "network_operator" to carrier.opCode,
            "sim_operator" to carrier.opCode,
            "subscriber_id" to CarrierProfiles.generateImsi(carrier, random),
            "iccid" to CarrierProfiles.generateIccid(carrier, random),
            "phone_number" to CarrierProfiles.generatePhone(carrier, random),
        )
        if (includeTimezone) {
            result["timezone_id"] = carrier.timezones[random.nextInt(carrier.timezones.size)]
        }
        return result
    }

    fun generateNetworkBundle(seed: Long, manufacturer: String? = null): Map<String, String> {
        val r1 = Random(seed xor 0x11L)
        val r2 = Random(seed xor 0x22L)
        val r3 = Random(seed xor 0x33L)
        val r4 = Random(seed xor 0x44L)
        return mapOf(
            "wifi_ssid" to "WiFi-${hex(r1, 3).uppercase()}",
            "wifi_bssid" to macWithOui(r2, routerOuis),
            "wifi_mac" to randomLocalMac(r3),
            "bt_mac" to macWithOui(r4, btOuisFor(manufacturer)),
        )
    }

    fun generateIdsBundle(seed: Long): Map<String, String> = mapOf(
        "android_id" to generate("android_id", seed xor 1L),
        "advertising_id" to generate("advertising_id", seed xor 2L),
        "oaid" to generate("oaid", seed xor 3L),
        "app_set_id" to generate("app_set_id", seed xor 4L),
        "firebase_id" to generate("firebase_id", seed xor 5L),
        "gsf_id" to generate("gsf_id", seed xor 6L),
        "mediadrm_id" to generate("mediadrm_id", seed xor 7L),
    )

    fun seedFor(profileId: Long, key: String): Long = profileId * 31 + key.hashCode()

    private fun hex(random: Random, bytes: Int): String {
        val buf = ByteArray(bytes)
        random.nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it) }
    }

    private fun uuid(random: Random): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val value = bytes.joinToString("") { "%02x".format(it) }
        return "${value.substring(0, 8)}-${value.substring(8, 12)}-${value.substring(12, 16)}-${value.substring(16, 20)}-${value.substring(20, 32)}"
    }

    private fun firebaseId(random: Random): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val prefix = "cdef"[random.nextInt(4)]
        return prefix + (1..21).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    private fun randomLocalMac(random: Random): String {
        val bytes = ByteArray(6)
        random.nextBytes(bytes)
        bytes[0] = ((bytes[0].toInt() and 0xFE) or 0x02).toByte()
        return bytes.joinToString(":") { "%02X".format(it) }
    }

    private fun macWithOui(random: Random, ouis: List<String>): String {
        val oui = ouis[random.nextInt(ouis.size)]
        val suffix = (1..3).joinToString(":") { "%02X".format(random.nextInt(256)) }
        return "$oui:$suffix"
    }

    private fun btOuisFor(manufacturer: String?): List<String> = when (manufacturer?.lowercase()) {
        "samsung" -> listOf("D4:88:90", "A0:82:1F", "8C:F5:A3")
        "google" -> listOf("F4:F5:E8", "3C:5A:B4", "A4:77:33")
        "xiaomi", "poco" -> listOf("64:CC:2E", "78:11:DC", "9C:99:A0")
        "oneplus" -> listOf("94:65:2D", "AC:37:43")
        "asus" -> listOf("38:2C:4A", "04:D4:C4")
        else -> listOf("D4:88:90", "F4:F5:E8", "64:CC:2E", "94:65:2D")
    }

    private fun tacPrefixesFor(manufacturer: String?, model: String?): List<String> = when {
        model?.contains("S938", ignoreCase = true) == true -> listOf("35248312", "35678910", "35912480")
        model?.contains("S928", ignoreCase = true) == true -> listOf("35418211", "35790412")
        manufacturer.equals("samsung", ignoreCase = true) -> listOf("35248312", "35418211", "35678910")
        manufacturer.equals("google", ignoreCase = true) -> listOf("35345611", "35874120", "35190844")
        manufacturer.equals("xiaomi", ignoreCase = true) || model?.startsWith("25") == true || model?.startsWith("24") == true ->
            listOf("86123405", "86489106", "86712307")
        manufacturer.equals("oneplus", ignoreCase = true) -> listOf("86051206", "86592307")
        manufacturer.equals("nothing", ignoreCase = true) -> listOf("35761209", "35821409")
        manufacturer.equals("asus", ignoreCase = true) -> listOf("35432110", "35691011")
        else -> listOf("35248312", "35345611", "86123405")
    }

    private fun imeiForDevice(random: Random, manufacturer: String?, model: String?): String {
        val tacs = tacPrefixesFor(manufacturer, model)
        val tac = tacs[random.nextInt(tacs.size)]
        val serial = (1..6).joinToString("") { ('0' + random.nextInt(10)).toString() }
        val body = tac + serial
        return body + CarrierProfiles.luhnCheckDigit(body)
    }

    private val routerOuis = listOf("50:C7:BF", "C0:06:C3", "04:D4:C4", "28:6C:07", "70:4F:57")
}
