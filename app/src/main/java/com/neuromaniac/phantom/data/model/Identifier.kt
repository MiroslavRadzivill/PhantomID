package com.neuromaniac.phantom.data.model

enum class IdentifierRuleType(val label: String) {
    REAL("Реальное"),
    STATIC("Фиксированное"),
    CUSTOM("Своё значение"),
    RANDOM_PER_LAUNCH("Авто (новый при запуске)"),
}

data class IdentifierItem(
    val key: String,
    val label: String,
    val defaultRule: IdentifierRuleType,
    val hint: String = "",
)

data class IdentifierGroup(
    val title: String,
    val items: List<IdentifierItem>,
)

object IdentifierCatalog {
    val groups = listOf(
        IdentifierGroup(
            title = "Защита и изоляция",
            items = listOf(
                IdentifierItem("storage_sandbox", "Песочница хранилища", IdentifierRuleType.STATIC, "Прячет общие файлы-метки и старый кэш (markers / strict)"),
                IdentifierItem("webview_shield", "Защита WebView", IdentifierRuleType.STATIC, "Сглаживает Canvas, WebGL и Client Hints в браузерном окне"),
                IdentifierItem("proc_virtualize", "Скрытие /proc и /sys", IdentifierRuleType.STATIC, "Подменяет CPU, RAM, версию ядра и /proc/version"),
                IdentifierItem("hide_root_apps", "Скрыть Root и LSPosed", IdentifierRuleType.STATIC, "Прячет менеджеры root и модули от проверок"),
                IdentifierItem("hide_accounts", "Скрыть Google-аккаунты", IdentifierRuleType.STATIC, "Не даёт приложению видеть почту в AccountManager"),
                IdentifierItem("sensor_noise", "Шум датчиков", IdentifierRuleType.STATIC, "Добавляет микро-шум к акселерометру и гироскопу"),
                IdentifierItem("video_codec_4k", "Лимит видеокодеков 4K", IdentifierRuleType.REAL, "Сообщает VideoCapabilities до 4096×4096 (для облачного 4K в редакторах; железо не меняет)"),
                IdentifierItem("hide_vpn", "Скрыть VPN", IdentifierRuleType.REAL, "Прячет TRANSPORT_VPN, TYPE_VPN и интерфейсы tun/ppp (IP-адрес не меняет)"),
                IdentifierItem("hide_wifi_scans", "Скрыть соседние Wi-Fi", IdentifierRuleType.REAL, "Возвращает пустой список getScanResults(), чтобы не вычислять локацию по чужим роутерам"),
                IdentifierItem("spoof_locale_country", "Страна в Locale", IdentifierRuleType.REAL, "Подменяет только регион под оператора (язык интерфейса остаётся русским)"),
                IdentifierItem("spoof_gps_carrier", "GPS под оператора", IdentifierRuleType.REAL, "Подставляет координаты города выбранного оператора (с небольшим смещением на профиль)"),
                IdentifierItem("install_time_spoof", "Сдвиг даты установки", IdentifierRuleType.STATIC, "Смещает firstInstallTime назад, как давняя установка"),
                IdentifierItem("ram_mb", "Объём ОЗУ (МБ)", IdentifierRuleType.STATIC, "Подбирается автоматически под модель устройства"),
                IdentifierItem("storage_gb", "Объём памяти (ГБ)", IdentifierRuleType.STATIC, "Подбирается автоматически под модель устройства"),
                IdentifierItem("timezone_id", "Часовой пояс", IdentifierRuleType.REAL, "При выборе региона можно синхронизировать со страной SIM"),
            ),
        ),
        IdentifierGroup(
            title = "Системные и рекламные ID",
            items = listOf(
                IdentifierItem("android_id", "Android ID (SSAID)", IdentifierRuleType.STATIC, "Главный идентификатор установки для большинства приложений"),
                IdentifierItem("advertising_id", "Advertising ID (GAID)", IdentifierRuleType.STATIC, "Рекламный ID Google"),
                IdentifierItem("oaid", "Xiaomi / MSA OAID", IdentifierRuleType.STATIC, "Рекламный ID для китайских оболочек"),
                IdentifierItem("app_set_id", "App Set ID", IdentifierRuleType.STATIC, "Общий ID Google для приложений одного разработчика"),
                IdentifierItem("firebase_id", "Firebase ID (FID)", IdentifierRuleType.STATIC, "Идентификатор аналитики и пушей Firebase"),
                IdentifierItem("gsf_id", "GSF ID", IdentifierRuleType.STATIC, "Идентификатор сервисов Google"),
                IdentifierItem("mediadrm_id", "MediaDRM / Widevine ID", IdentifierRuleType.STATIC, "Аппаратный ID DRM (Java + NDK)"),
            ),
        ),
        IdentifierGroup(
            title = "Устройство и прошивка (Build)",
            items = listOf(
                IdentifierItem("build_model", "Модель (MODEL)", IdentifierRuleType.STATIC, "Коммерческий индекс смартфона"),
                IdentifierItem("build_brand", "Бренд (BRAND)", IdentifierRuleType.STATIC, "Бренд прошивки"),
                IdentifierItem("build_manufacturer", "Производитель", IdentifierRuleType.STATIC, "Значение Build.MANUFACTURER"),
                IdentifierItem("build_device", "Кодовое имя (DEVICE)", IdentifierRuleType.STATIC, "Внутреннее имя модели"),
                IdentifierItem("build_product", "Продукт (PRODUCT)", IdentifierRuleType.STATIC, "Имя сборки прошивки"),
                IdentifierItem("build_fingerprint", "Отпечаток (FINGERPRINT)", IdentifierRuleType.STATIC, "Полная строка сборки Android"),
                IdentifierItem("build_hardware", "Платформа (HARDWARE)", IdentifierRuleType.STATIC, "Имя чипсета (qcom / caiman / mt6886)"),
                IdentifierItem("build_board", "Плата (BOARD)", IdentifierRuleType.STATIC, "Кодовое имя материнской платы"),
                IdentifierItem("build_serial", "Серийный номер", IdentifierRuleType.STATIC, "Build.SERIAL / ro.serialno"),
                IdentifierItem("gl_vendor", "GPU производитель", IdentifierRuleType.STATIC, "Qualcomm / ARM / Imagination"),
                IdentifierItem("gl_renderer", "GPU модель", IdentifierRuleType.STATIC, "Adreno / Mali / PowerVR"),
                IdentifierItem("user_agent", "User-Agent", IdentifierRuleType.STATIC, "Строка браузера под модель и версию Android"),
            ),
        ),
        IdentifierGroup(
            title = "Wi-Fi и Bluetooth",
            items = listOf(
                IdentifierItem("wifi_ssid", "Имя сети Wi-Fi (SSID)", IdentifierRuleType.STATIC, "Название точки доступа"),
                IdentifierItem("wifi_bssid", "BSSID роутера", IdentifierRuleType.STATIC, "MAC-адрес Wi-Fi роутера (с реальным OUI)"),
                IdentifierItem("wifi_mac", "Wi-Fi MAC", IdentifierRuleType.STATIC, "MAC телефона (Java + Native + ioctl)"),
                IdentifierItem("bt_mac", "Bluetooth MAC", IdentifierRuleType.STATIC, "MAC адаптера Bluetooth (OUI производителя)"),
                IdentifierItem("bt_name", "Bluetooth имя", IdentifierRuleType.STATIC, "Синхронизировано с моделью устройства"),
            ),
        ),
        IdentifierGroup(
            title = "Телефония и SIM",
            items = listOf(
                IdentifierItem("imei", "IMEI / Device ID", IdentifierRuleType.STATIC, "TAC под бренд + проверка Luhn (15 цифр)"),
                IdentifierItem("subscriber_id", "IMSI (Subscriber ID)", IdentifierRuleType.STATIC, "Начинается с MCC+MNC выбранного оператора"),
                IdentifierItem("iccid", "ICCID (серийник SIM)", IdentifierRuleType.STATIC, "Префикс страны/оператора + проверка Luhn"),
                IdentifierItem("phone_number", "Номер телефона", IdentifierRuleType.STATIC, "Код страны и префикс выбранного оператора"),
                IdentifierItem("network_operator", "Код оператора сети", IdentifierRuleType.STATIC, "MCC+MNC текущей сотовой сети"),
                IdentifierItem("sim_operator", "Код оператора SIM", IdentifierRuleType.STATIC, "MCC+MNC домашней SIM-карты"),
            ),
        ),
    )

    val allItems = groups.flatMap { it.items }
    val allowedKeys = allItems.map { it.key }.toSet()

    fun itemByKey(key: String): IdentifierItem = allItems.firstOrNull { it.key == key } ?: allItems.first()
}
