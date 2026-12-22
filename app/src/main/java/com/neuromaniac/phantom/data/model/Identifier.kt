package com.neuromaniac.phantom.data.model

enum class IdentifierRuleType(val label: String) {
    REAL("Реальное"),
    STATIC("Статическое"),
    CUSTOM("Своё значение"),
    RANDOM_PER_LAUNCH("Рандом при каждом запуске"),
}

data class IdentifierItem(
    val key: String,
    val label: String,
    val defaultRule: IdentifierRuleType,
)

data class IdentifierGroup(
    val title: String,
    val items: List<IdentifierItem>,
)

object IdentifierCatalog {
    val groups = listOf(
        IdentifierGroup(
            title = "Антидетект и изоляция (Phantom Engine)",
            items = listOf(
                IdentifierItem("storage_sandbox", "Песочница хранилища (markers / strict)", IdentifierRuleType.STATIC),
                IdentifierItem("webview_shield", "WebView Shield (Canvas / WebGL / Hints)", IdentifierRuleType.STATIC),
                IdentifierItem("proc_virtualize", "Виртуализация /proc & /sys (CPU / RAM / maps)", IdentifierRuleType.STATIC),
                IdentifierItem("hide_root_apps", "Скрытие Root и LSPosed (Mini-HMA)", IdentifierRuleType.STATIC),
                IdentifierItem("hide_accounts", "Изоляция Google-аккаунтов (AccountManager)", IdentifierRuleType.STATIC),
                IdentifierItem("sensor_noise", "Шум датчиков (Акселерометр / Гироскоп)", IdentifierRuleType.STATIC),
                IdentifierItem("install_time_spoof", "Сдвиг даты установки (firstInstallTime)", IdentifierRuleType.STATIC),
                IdentifierItem("ram_mb", "Объём ОЗУ (RAM, МБ)", IdentifierRuleType.STATIC),
                IdentifierItem("storage_gb", "Объём накопителя (StatFs, ГБ)", IdentifierRuleType.STATIC),
                IdentifierItem("timezone_id", "Часовой пояс (TimeZone)", IdentifierRuleType.REAL),
            ),
        ),
        IdentifierGroup(
            title = "Системные и рекламные ID",
            items = listOf(
                IdentifierItem("android_id", "Android ID (SSAID)", IdentifierRuleType.STATIC),
                IdentifierItem("advertising_id", "Advertising ID (Рекламный)", IdentifierRuleType.STATIC),
                IdentifierItem("oaid", "Xiaomi / MSA OAID", IdentifierRuleType.STATIC),
                IdentifierItem("app_set_id", "App Set ID (Google)", IdentifierRuleType.STATIC),
                IdentifierItem("firebase_id", "Firebase Installation ID (FID)", IdentifierRuleType.STATIC),
                IdentifierItem("gsf_id", "GSF ID (Google Services)", IdentifierRuleType.STATIC),
                IdentifierItem("mediadrm_id", "MediaDRM / Widevine ID (Java + NDK)", IdentifierRuleType.STATIC),
            ),
        ),
        IdentifierGroup(
            title = "Устройство и прошивка (Build)",
            items = listOf(
                IdentifierItem("build_model", "Модель (Build.MODEL)", IdentifierRuleType.STATIC),
                IdentifierItem("build_brand", "Бренд (Build.BRAND)", IdentifierRuleType.STATIC),
                IdentifierItem("build_manufacturer", "Производитель (MANUFACTURER)", IdentifierRuleType.STATIC),
                IdentifierItem("build_device", "Кодовое имя (DEVICE)", IdentifierRuleType.STATIC),
                IdentifierItem("build_product", "Продукт (PRODUCT)", IdentifierRuleType.STATIC),
                IdentifierItem("build_fingerprint", "Отпечаток (FINGERPRINT)", IdentifierRuleType.STATIC),
                IdentifierItem("build_hardware", "Платформа (HARDWARE)", IdentifierRuleType.STATIC),
                IdentifierItem("build_board", "Плата (BOARD)", IdentifierRuleType.STATIC),
                IdentifierItem("build_serial", "Серийный номер (SERIAL)", IdentifierRuleType.STATIC),
                IdentifierItem("gl_vendor", "GPU Производитель (GL_VENDOR)", IdentifierRuleType.STATIC),
                IdentifierItem("gl_renderer", "GPU Модель (GL_RENDERER)", IdentifierRuleType.STATIC),
                IdentifierItem("user_agent", "WebView / HTTP User-Agent", IdentifierRuleType.STATIC),
            ),
        ),
        IdentifierGroup(
            title = "Wi-Fi и Bluetooth",
            items = listOf(
                IdentifierItem("wifi_ssid", "Wi-Fi SSID", IdentifierRuleType.STATIC),
                IdentifierItem("wifi_bssid", "Wi-Fi BSSID", IdentifierRuleType.STATIC),
                IdentifierItem("wifi_mac", "Wi-Fi MAC (Java + Native + ioctl)", IdentifierRuleType.STATIC),
                IdentifierItem("bt_mac", "Bluetooth MAC", IdentifierRuleType.STATIC),
                IdentifierItem("bt_name", "Bluetooth Имя", IdentifierRuleType.STATIC),
            ),
        ),
        IdentifierGroup(
            title = "Телефония и SIM",
            items = listOf(
                IdentifierItem("imei", "IMEI / Device ID", IdentifierRuleType.STATIC),
                IdentifierItem("subscriber_id", "IMSI (Subscriber ID)", IdentifierRuleType.STATIC),
                IdentifierItem("iccid", "ICCID (Серийный номер SIM)", IdentifierRuleType.STATIC),
                IdentifierItem("phone_number", "Номер телефона", IdentifierRuleType.STATIC),
                IdentifierItem("network_operator", "Код оператора сети", IdentifierRuleType.STATIC),
                IdentifierItem("sim_operator", "Код оператора SIM", IdentifierRuleType.STATIC),
            ),
        ),
    )

    val allItems = groups.flatMap { it.items }
    val allowedKeys = allItems.map { it.key }.toSet()

    fun itemByKey(key: String): IdentifierItem = allItems.firstOrNull { it.key == key } ?: allItems.first()
}
