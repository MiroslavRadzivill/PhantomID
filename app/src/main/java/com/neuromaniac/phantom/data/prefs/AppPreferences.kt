package com.neuromaniac.phantom.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

private val Context.dataStore by preferencesDataStore(name = "phantom_prefs")

class AppPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        fun activeProfileForApp(appId: String) = stringPreferencesKey("active_profile_$appId")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val PROFILE_ORGANIZATION_ENABLED = booleanPreferencesKey("profile_organization_enabled")
        val CUSTOM_HOOKS_JSON = stringPreferencesKey("custom_hooks_json")
        val AUTO_CLEAR_ON_REFRESH = booleanPreferencesKey("auto_clear_on_refresh")
        val PRE_LAUNCH_GUARD_ENABLED = booleanPreferencesKey("pre_launch_guard_enabled")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    fun activeProfileId(appId: String): Flow<Long?> = context.dataStore.data.map { prefs ->
        prefs[Keys.activeProfileForApp(appId)]?.toLongOrNull()
    }

    suspend fun setActiveProfile(appId: String, profileId: Long) {
        context.dataStore.edit { it[Keys.activeProfileForApp(appId)] = profileId.toString() }
    }

    val hasSeenOnboarding: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.HAS_SEEN_ONBOARDING] ?: false
    }

    suspend fun setHasSeenOnboarding(seen: Boolean) {
        context.dataStore.edit { it[Keys.HAS_SEEN_ONBOARDING] = seen }
    }

    val profileOrganizationEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.PROFILE_ORGANIZATION_ENABLED] ?: true
    }

    suspend fun setProfileOrganizationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROFILE_ORGANIZATION_ENABLED] = enabled }
    }

    val customHooksJson: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.CUSTOM_HOOKS_JSON] ?: "[]"
    }

    suspend fun setCustomHooksJson(json: String) {
        context.dataStore.edit { it[Keys.CUSTOM_HOOKS_JSON] = json }
    }

    val autoClearOnRefresh: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.AUTO_CLEAR_ON_REFRESH] ?: true
    }

    suspend fun setAutoClearOnRefresh(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CLEAR_ON_REFRESH] = enabled }
    }

    val preLaunchGuardEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.PRE_LAUNCH_GUARD_ENABLED] ?: false
    }

    suspend fun setPreLaunchGuardEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRE_LAUNCH_GUARD_ENABLED] = enabled }
    }

    fun activeSlotId(appId: String): Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[stringPreferencesKey("active_slot_$appId")]?.takeIf { it.isNotBlank() }
    }

    suspend fun setActiveSlotId(appId: String, slotId: String?) {
        val key = stringPreferencesKey("active_slot_$appId")
        context.dataStore.edit {
            if (slotId.isNullOrBlank()) {
                it.remove(key)
            } else {
                it[key] = slotId
            }
        }
    }
}
