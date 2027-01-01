package com.neuromaniac.phantom.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.prefs.AppPreferences
import com.neuromaniac.phantom.data.repository.ProfileRepository
import kotlinx.coroutines.flow.first

class ProfileLauncher(
    private val profileRepository: ProfileRepository,
    private val appPreferences: AppPreferences? = null,
) {
    suspend fun checkPreLaunchGuard(profile: Profile, context: Context): String? {
        val guardOn = appPreferences?.preLaunchGuardEnabled?.first() ?: false
        if (guardOn && requiresVpn(profile) && !isVpnActive(context)) {
            return "Pre-Launch Guard: VPN не активен — запуск «${profile.name}» остановлен"
        }
        return null
    }

    suspend fun launch(profile: Profile, context: Context): String? {
        checkPreLaunchGuard(profile, context)?.let { return it }
        profileRepository.setActiveProfile(profile)
        val intent = context.packageManager.getLaunchIntentForPackage(profile.appId)
        val componentShort = intent?.component?.flattenToShortString()
        val rootRes = RootAppController.launchApp(profile.appId, componentShort)
        if (rootRes.success) return null
        if (intent == null) {
            return "Не удалось найти экран запуска для ${profile.appId}"
        }
        return runCatching {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            null
        }.getOrElse { err ->
            "Ошибка запуска ${profile.appId}: ${err.localizedMessage ?: rootRes.message}"
        }
    }

    private fun requiresVpn(profile: Profile): Boolean =
        isEnabled(profile, "hide_vpn") ||
            isEnabled(profile, "spoof_gps_carrier") ||
            isEnabled(profile, "spoof_locale_country")

    private fun isEnabled(profile: Profile, key: String): Boolean {
        val rule = profile.identifierRules[key] ?: IdentifierRuleType.REAL
        if (rule == IdentifierRuleType.REAL) return false
        val value = profile.identifierValues[key]?.trim()?.lowercase()
        return value == null || (value != "off" && value != "false" && value != "0")
    }

    private fun isVpnActive(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }.getOrDefault(false)
}
