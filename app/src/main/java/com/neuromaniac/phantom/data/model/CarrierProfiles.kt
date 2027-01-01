package com.neuromaniac.phantom.data.model

import java.util.Random

data class CarrierSpec(
    val id: String,
    val countryCode: String,
    val countryName: String,
    val flag: String,
    val name: String,
    val mcc: String,
    val mnc: String,
    val iccidPrefix: String,
    val phoneDialCode: String,
    val phonePrefixes: List<String>,
    val phoneTotalRestDigits: Int,
    val timezones: List<String>,
) {
    val opCode: String get() = "$mcc$mnc"
    val shortLabel: String get() = "$flag $countryName · $name"
    val fullLabel: String get() = "$flag $countryName · $name ($opCode)"
}

object CarrierProfiles {
    val carriers: List<CarrierSpec> = listOf(
        CarrierSpec(
            id = "ru_megafon",
            countryCode = "RU",
            countryName = "Россия",
            flag = "🇷🇺",
            name = "MegaFon",
            mcc = "250",
            mnc = "02",
            iccidPrefix = "8970102",
            phoneDialCode = "+7",
            phonePrefixes = listOf("+792", "+793"),
            phoneTotalRestDigits = 8,
            timezones = listOf("Europe/Moscow", "Europe/Samara", "Asia/Yekaterinburg"),
        ),
        CarrierSpec(
            id = "ru_mts",
            countryCode = "RU",
            countryName = "Россия",
            flag = "🇷🇺",
            name = "MTS",
            mcc = "250",
            mnc = "01",
            iccidPrefix = "8970101",
            phoneDialCode = "+7",
            phonePrefixes = listOf("+791", "+798"),
            phoneTotalRestDigits = 8,
            timezones = listOf("Europe/Moscow", "Asia/Yekaterinburg"),
        ),
        CarrierSpec(
            id = "ru_beeline",
            countryCode = "RU",
            countryName = "Россия",
            flag = "🇷🇺",
            name = "Beeline",
            mcc = "250",
            mnc = "99",
            iccidPrefix = "8970199",
            phoneDialCode = "+7",
            phonePrefixes = listOf("+7903", "+7905", "+7906", "+7909", "+796"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Europe/Moscow", "Europe/Samara"),
        ),
        CarrierSpec(
            id = "ru_tele2",
            countryCode = "RU",
            countryName = "Россия",
            flag = "🇷🇺",
            name = "Tele2",
            mcc = "250",
            mnc = "20",
            iccidPrefix = "8970120",
            phoneDialCode = "+7",
            phonePrefixes = listOf("+7950", "+7951", "+7952", "+7953", "+7900"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Europe/Moscow", "Asia/Novosibirsk"),
        ),
        CarrierSpec(
            id = "by_a1",
            countryCode = "BY",
            countryName = "Беларусь",
            flag = "🇧🇾",
            name = "A1",
            mcc = "257",
            mnc = "01",
            iccidPrefix = "8937501",
            phoneDialCode = "+375",
            phonePrefixes = listOf("+37529", "+37544"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Europe/Minsk"),
        ),
        CarrierSpec(
            id = "by_mts",
            countryCode = "BY",
            countryName = "Беларусь",
            flag = "🇧🇾",
            name = "MTS BY",
            mcc = "257",
            mnc = "02",
            iccidPrefix = "8937502",
            phoneDialCode = "+375",
            phonePrefixes = listOf("+37529", "+37533"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Europe/Minsk"),
        ),
        CarrierSpec(
            id = "by_life",
            countryCode = "BY",
            countryName = "Беларусь",
            flag = "🇧🇾",
            name = "life:)",
            mcc = "257",
            mnc = "04",
            iccidPrefix = "8937504",
            phoneDialCode = "+375",
            phonePrefixes = listOf("+37525"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Europe/Minsk"),
        ),
        CarrierSpec(
            id = "kz_beeline",
            countryCode = "KZ",
            countryName = "Казахстан",
            flag = "🇰🇿",
            name = "Beeline KZ",
            mcc = "401",
            mnc = "01",
            iccidPrefix = "8970701",
            phoneDialCode = "+7",
            phonePrefixes = listOf("+777", "+7705"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Asia/Almaty"),
        ),
        CarrierSpec(
            id = "kz_kcell",
            countryCode = "KZ",
            countryName = "Казахстан",
            flag = "🇰🇿",
            name = "Kcell",
            mcc = "401",
            mnc = "02",
            iccidPrefix = "8970702",
            phoneDialCode = "+7",
            phonePrefixes = listOf("+7701", "+7702", "+7778"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Asia/Almaty"),
        ),
        CarrierSpec(
            id = "us_tmobile",
            countryCode = "US",
            countryName = "США",
            flag = "🇺🇸",
            name = "T-Mobile",
            mcc = "310",
            mnc = "260",
            iccidPrefix = "8901260",
            phoneDialCode = "+1",
            phonePrefixes = listOf("+1212", "+1310", "+1415", "+1646", "+1305"),
            phoneTotalRestDigits = 7,
            timezones = listOf("America/New_York", "America/Chicago", "America/Los_Angeles"),
        ),
        CarrierSpec(
            id = "us_att",
            countryCode = "US",
            countryName = "США",
            flag = "🇺🇸",
            name = "AT&T",
            mcc = "310",
            mnc = "410",
            iccidPrefix = "8901410",
            phoneDialCode = "+1",
            phonePrefixes = listOf("+1214", "+1404", "+1312", "+1617", "+1206"),
            phoneTotalRestDigits = 7,
            timezones = listOf("America/Chicago", "America/New_York", "America/Los_Angeles"),
        ),
        CarrierSpec(
            id = "de_telekom",
            countryCode = "DE",
            countryName = "Германия",
            flag = "🇩🇪",
            name = "Telekom DE",
            mcc = "262",
            mnc = "01",
            iccidPrefix = "894901",
            phoneDialCode = "+49",
            phonePrefixes = listOf("+49151", "+49170", "+49171", "+49175"),
            phoneTotalRestDigits = 7,
            timezones = listOf("Europe/Berlin"),
        ),
        CarrierSpec(
            id = "gb_vodafone",
            countryCode = "GB",
            countryName = "Великобритания",
            flag = "🇬🇧",
            name = "Vodafone UK",
            mcc = "234",
            mnc = "15",
            iccidPrefix = "894415",
            phoneDialCode = "+44",
            phonePrefixes = listOf("+4477", "+4478", "+4479"),
            phoneTotalRestDigits = 8,
            timezones = listOf("Europe/London"),
        ),
    )

    fun byOpCode(code: String?): CarrierSpec? {
        if (code.isNullOrBlank()) return null
        return carriers.firstOrNull { it.opCode == code.trim() }
    }

    data class CountryOption(
        val code: String,
        val name: String,
        val flag: String,
    )

    fun countries(): List<CountryOption> = carriers
        .distinctBy { it.countryCode }
        .map { CountryOption(code = it.countryCode, name = it.countryName, flag = it.flag) }

    fun pick(seed: Long): CarrierSpec {
        val idx = Random(seed).nextInt(carriers.size)
        return carriers[idx]
    }

    fun pickForCountry(seed: Long, countryCode: String?): CarrierSpec {
        val code = countryCode?.trim()?.uppercase()
        val pool = if (code.isNullOrEmpty()) {
            carriers
        } else {
            carriers.filter { it.countryCode.equals(code, ignoreCase = true) }.ifEmpty { carriers }
        }
        return pool[Random(seed).nextInt(pool.size)]
    }

    fun generateImsi(carrier: CarrierSpec, random: Random): String {
        val prefix = carrier.opCode
        val needed = (15 - prefix.length).coerceAtLeast(1)
        return prefix + randomDigits(random, needed)
    }

    fun generateIccid(carrier: CarrierSpec, random: Random): String {
        val prefix = carrier.iccidPrefix
        val bodyLen = (18 - prefix.length).coerceAtLeast(1)
        val body = prefix + randomDigits(random, bodyLen)
        return body + luhnCheckDigit(body)
    }

    fun generatePhone(carrier: CarrierSpec, random: Random): String {
        val prefix = carrier.phonePrefixes[random.nextInt(carrier.phonePrefixes.size)]
        val expectedRest = when {
            carrier.phoneDialCode == "+7" -> (12 - prefix.length).coerceAtLeast(1) // +7 + 10 digits = 12 chars
            carrier.phoneDialCode == "+375" -> (13 - prefix.length).coerceAtLeast(1) // +375 + 9 digits = 13 chars
            carrier.phoneDialCode == "+1" -> (12 - prefix.length).coerceAtLeast(1) // +1 + 10 digits = 12 chars
            carrier.phoneDialCode == "+49" -> carrier.phoneTotalRestDigits
            carrier.phoneDialCode == "+44" -> (13 - prefix.length).coerceAtLeast(1) // +44 + 10 digits = 13 chars
            else -> carrier.phoneTotalRestDigits
        }
        return prefix + randomDigits(random, expectedRest)
    }

    fun isValidLuhn(digits: String): Boolean {
        if (digits.isEmpty() || !digits.all { it.isDigit() }) return false
        var sum = 0
        var doubleDigit = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (doubleDigit) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            doubleDigit = !doubleDigit
        }
        return sum % 10 == 0
    }

    fun luhnCheckDigit(digitsWithoutCheck: String): Int {
        var sum = 0
        digitsWithoutCheck.reversed().forEachIndexed { index, ch ->
            var d = ch - '0'
            if (index % 2 == 0) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return (10 - sum % 10) % 10
    }

    private fun randomDigits(random: Random, count: Int): String =
        buildString(count) {
            repeat(count) { append('0' + random.nextInt(10)) }
        }
}

data class ConsistencyIssue(
    val message: String,
    val keys: Set<String>,
)

object ProfileConsistencyChecker {
    fun check(
        values: Map<String, String>,
        rules: Map<String, IdentifierRuleType>,
    ): List<ConsistencyIssue> {
        fun isSpoofedStatic(key: String): Boolean {
            val r = rules[key] ?: IdentifierCatalog.itemByKey(key).defaultRule
            return r == IdentifierRuleType.STATIC || r == IdentifierRuleType.CUSTOM
        }

        val issues = mutableListOf<ConsistencyIssue>()
        val netOp = values["network_operator"].orEmpty().trim()
        val simOp = values["sim_operator"].orEmpty().trim()
        val imsi = values["subscriber_id"].orEmpty().trim()
        val iccid = values["iccid"].orEmpty().trim()
        val phone = values["phone_number"].orEmpty().trim()
        val imei = values["imei"].orEmpty().trim()
        val tz = values["timezone_id"].orEmpty().trim()
        val model = values["build_model"].orEmpty().trim()
        val btName = values["bt_name"].orEmpty().trim()

        if (isSpoofedStatic("network_operator") && isSpoofedStatic("sim_operator") &&
            netOp.isNotBlank() && simOp.isNotBlank() && netOp != simOp
        ) {
            val netLabel = CarrierProfiles.byOpCode(netOp)?.let { "${it.name} ($netOp)" } ?: netOp
            val simLabel = CarrierProfiles.byOpCode(simOp)?.let { "${it.name} ($simOp)" } ?: simOp
            issues += ConsistencyIssue(
                message = "Оператор сети $netLabel ≠ SIM $simLabel",
                keys = setOf("network_operator", "sim_operator"),
            )
        }

        val refOp = when {
            isSpoofedStatic("sim_operator") && simOp.isNotBlank() -> simOp
            isSpoofedStatic("network_operator") && netOp.isNotBlank() -> netOp
            else -> ""
        }
        val carrier = CarrierProfiles.byOpCode(refOp)

        if (isSpoofedStatic("subscriber_id") && imsi.isNotBlank() && refOp.isNotBlank() && !imsi.startsWith(refOp)) {
            val mcc = imsi.take(3)
            issues += ConsistencyIssue(
                message = "IMSI (MCC $mcc) не совпадает с оператором $refOp",
                keys = setOf("subscriber_id", "sim_operator", "network_operator"),
            )
        }

        if (isSpoofedStatic("iccid") && iccid.isNotBlank()) {
            if (!CarrierProfiles.isValidLuhn(iccid)) {
                issues += ConsistencyIssue(
                    message = "ICCID не проходит проверку Luhn",
                    keys = setOf("iccid"),
                )
            } else if (carrier != null && !iccid.startsWith(carrier.iccidPrefix.take(5))) {
                issues += ConsistencyIssue(
                    message = "ICCID не от страны оператора (${carrier.countryName})",
                    keys = setOf("iccid"),
                )
            }
        }

        if (isSpoofedStatic("phone_number") && phone.isNotBlank() && carrier != null) {
            val dialOk = phone.startsWith(carrier.phoneDialCode)
            val prefixOk = carrier.phonePrefixes.any { phone.startsWith(it) } ||
                (carrier.countryCode == "RU" && phone.startsWith("+79")) ||
                (carrier.countryCode == "KZ" && phone.startsWith("+77")) ||
                (carrier.countryCode != "RU" && carrier.countryCode != "KZ" && dialOk)
            if (!prefixOk) {
                issues += ConsistencyIssue(
                    message = "Номер не совпадает со страной (${carrier.countryName})",
                    keys = setOf("phone_number"),
                )
            }
        }

        if (isSpoofedStatic("imei") && imei.isNotBlank()) {
            if (imei.length != 15 || !CarrierProfiles.isValidLuhn(imei)) {
                issues += ConsistencyIssue(
                    message = "IMEI некорректный (нужно 15 цифр + Luhn)",
                    keys = setOf("imei"),
                )
            } else if (!imei.startsWith("35") && !imei.startsWith("86")) {
                issues += ConsistencyIssue(
                    message = "IMEI имеет нетипичный TAC (${imei.take(2)}… вместо 35/86)",
                    keys = setOf("imei"),
                )
            }
        }

        if (isSpoofedStatic("timezone_id") && tz.isNotBlank() && carrier != null && tz !in carrier.timezones) {
            issues += ConsistencyIssue(
                message = "Часовой пояс ($tz) не совпадает со страной (${carrier.countryName})",
                keys = setOf("timezone_id"),
            )
        }

        if (isSpoofedStatic("bt_name") && isSpoofedStatic("build_model") &&
            model.isNotBlank() && btName.isNotBlank() && !btName.contains(model, ignoreCase = true)
        ) {
            issues += ConsistencyIssue(
                message = "Bluetooth имя не совпадает с моделью ($model)",
                keys = setOf("bt_name", "build_model"),
            )
        }

        return issues
    }
}
