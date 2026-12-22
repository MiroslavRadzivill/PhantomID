package com.neuromaniac.phantom.data.model

import java.util.Random

object IdentifierValueGenerator {
    fun generate(key: String, seed: Long, preset: DevicePresetSpec? = null): String {
        val random = Random(seed)
        val device = preset ?: RandomDevicePresets.pick(seed)
        return when (key) {
            "storage_sandbox" -> "markers"
            "webview_shield", "proc_virtualize", "hide_root_apps", "hide_accounts", "sensor_noise" -> "on"
            "install_time_spoof" -> {
                val now = System.currentTimeMillis()
                val offsetMs = (random.nextInt(45) + 1) * 60_000L
                (now - offsetMs).toString()
            }
            "ram_mb" -> device.ramMb.toString()
            "storage_gb" -> device.storageGb.toString()
            "timezone_id" -> timezones[random.nextInt(timezones.size)]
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
            "wifi_mac", "wifi_bssid", "bt_mac" -> randomMac(random)
            "wifi_ssid" -> "WiFi-${hex(random, 3).uppercase()}"
            "bt_name" -> "${device.model} (${hex(random, 2).uppercase()})"
            "imei" -> randomImei(random)
            "subscriber_id" -> randomDigits(random, 15)
            "iccid" -> "89701${randomDigits(random, 14)}"
            "phone_number" -> "+79${randomDigits(random, 9)}"
            "network_operator", "sim_operator" -> randomOperator(random)
            else -> hex(random, 8)
        }
    }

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

    private fun randomMac(random: Random): String {
        val bytes = ByteArray(6)
        random.nextBytes(bytes)
        bytes[0] = (bytes[0].toInt() and 0xFE or 0x02).toByte()
        return bytes.joinToString(":") { "%02X".format(it) }
    }

    private fun randomDigits(random: Random, count: Int): String =
        (1..count).map { ('0' + random.nextInt(10)) }.joinToString("")

    private fun randomImei(random: Random): String {
        val digits = randomDigits(random, 14).map { it - '0' }
        var sum = 0
        digits.reversed().forEachIndexed { index, digit ->
            var d = digit
            if (index % 2 == 0) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        val checkDigit = (10 - sum % 10) % 10
        return digits.joinToString("") + checkDigit
    }

    private fun randomOperator(random: Random): String = operators[random.nextInt(operators.size)]

    private val operators = listOf("25001", "25002", "25099", "25020", "310260", "310410")
    private val timezones = listOf("Europe/Moscow", "Europe/Minsk", "Europe/Berlin", "Europe/London", "America/New_York", "Asia/Tokyo")
}
