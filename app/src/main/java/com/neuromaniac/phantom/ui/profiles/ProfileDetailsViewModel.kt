package com.neuromaniac.phantom.ui.profiles

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuromaniac.phantom.data.ProfileLauncher
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.repository.ProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileDetailsViewModel(
    profileId: Long,
    private val profileRepository: ProfileRepository,
    private val profileLauncher: ProfileLauncher,
) : ViewModel() {
    val profile: StateFlow<Profile?> = profileRepository.observeById(profileId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun launch(profile: Profile, context: Context, onError: (String) -> Unit = {}) {
        viewModelScope.launch { profileLauncher.launch(profile, context)?.let(onError) }
    }

    fun rename(profile: Profile, newName: String) {
        viewModelScope.launch { profileRepository.rename(profile, newName) }
    }

    fun setAllRule(profile: Profile, rule: com.neuromaniac.phantom.data.model.IdentifierRuleType) {
        viewModelScope.launch { profileRepository.setAllIdentifierRules(profile, rule) }
    }

    fun setRandomPerLaunchEnabled(profile: Profile, enabled: Boolean) {
        viewModelScope.launch { profileRepository.setRandomPerLaunchEnabled(profile, enabled) }
    }

    fun regenerateStatic(profile: Profile) {
        viewModelScope.launch { profileRepository.regenerateAllStaticValues(profile) }
    }

    fun fixConsistency(profile: Profile, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val carrier = profileRepository.fixConsistency(profile)
            onDone("Профиль выровнен под ${carrier.name} (${carrier.countryCode})")
        }
    }

    fun clearAppDataAndRandomize(profile: Profile, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            profileRepository.setRandomPerLaunchEnabled(profile, true)
            val (ok, msg) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", "pm clear ${profile.appId}"))
                    val exit = proc.waitFor()
                    if (exit == 0) {
                        true to "Данные приложения очищены, включён рандом при запуске!"
                    } else {
                        val err = proc.errorStream.bufferedReader().readText().trim()
                        false to (err.ifBlank { "Ошибка pm clear (код $exit)" })
                    }
                }.getOrElse { e ->
                    false to (e.localizedMessage ?: "Нет Root-доступа (su)")
                }
            }
            onDone(ok, msg)
        }
    }
}
