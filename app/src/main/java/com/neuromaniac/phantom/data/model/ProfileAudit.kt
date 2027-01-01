package com.neuromaniac.phantom.data.model

/**
 * Pure-JVM profile consistency & leak auditor.
 * Scores a [Profile] from 0..100 and reports actionable mismatches without Android dependencies.
 */
data class ProfileAuditResult(
    val score: Int,
    val warnings: List<String>,
)

object ProfileAudit {
    fun evaluate(profile: Profile): ProfileAuditResult {
        var score = 100
        val warnings = mutableListOf<String>()

        fun active(key: String): Boolean =
            (profile.identifierRules[key] ?: IdentifierRuleType.REAL) != IdentifierRuleType.REAL

        val hasBuildModel = active("build_model")
        val hasBuildBrand = active("build_brand")
        val hasBuildFp = active("build_fingerprint")
        val hasCarrier = active("sim_operator") || active("network_operator")
        val hasTimezone = active("timezone_id")
        val hasLocale = active("spoof_locale_country")
        val hasGpsCarrier = active("spoof_gps_carrier")
        val hasHideVpn = active("hide_vpn")
        val hasAndroidId = active("android_id")
        val hasProcVirt = active("proc_virtualize")
        val hasWebView = active("webview_shield")

        if (hasBuildModel && !hasBuildFp) {
            score -= 15
            warnings.add("Модель подменена без build_fingerprint — отпечаток может не совпадать")
        }
        if (hasBuildModel && !hasBuildBrand) {
            score -= 10
            warnings.add("build_model активен без build_brand")
        }
        if (hasBuildModel && !hasProcVirt) {
            score -= 10
            warnings.add("Нет proc_virtualize (/proc/cpuinfo и uname могут выдать железо)")
        }
        if (hasCarrier && !hasTimezone) {
            score -= 15
            warnings.add("Оператор подменён без timezone_id — часовой пояс может противоречить SIM")
        }
        if (hasCarrier && !hasLocale) {
            score -= 10
            warnings.add("Оператор подменён без spoof_locale_country")
        }
        if ((hasCarrier || hasGpsCarrier) && !hasHideVpn) {
            score -= 10
            warnings.add("Гео/SIM подменены, но hide_vpn выключен")
        }
        if (!hasAndroidId && (hasBuildModel || hasCarrier)) {
            score -= 10
            warnings.add("android_id реальный — приложение может связать старый и новый профиль")
        }
        if (hasBuildModel && !hasWebView) {
            score -= 10
            warnings.add("WebView Shield выключен — JS/User-Agent может выдать реальный девайс")
        }
        if (active("user_agent") && !hasBuildModel) {
            score -= 5
            warnings.add("user_agent подменён без build_model")
        }

        val clamped = score.coerceIn(0, 100)
        return ProfileAuditResult(clamped, warnings)
    }
}
