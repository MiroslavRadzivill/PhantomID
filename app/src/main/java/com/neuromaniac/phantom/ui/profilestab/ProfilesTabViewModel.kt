package com.neuromaniac.phantom.ui.profilestab

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuromaniac.phantom.data.AppResolver
import com.neuromaniac.phantom.data.model.AppInfo
import com.neuromaniac.phantom.data.model.DeviceTemplateCatalog
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import com.neuromaniac.phantom.data.repository.ProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProfileRowItem(
    val profileId: Long,
    val appId: String,
    val appInfo: AppInfo,
    val appName: String,
    val isInstalled: Boolean,
    val deviceLabel: String,
    val deviceCode: String,
    val isRandomPerLaunch: Boolean,
)

internal fun formatProfileRowSummary(item: ProfileRowItem): String {
    val mode = if (item.isRandomPerLaunch) "рандом" else "фикс."
    val suffix = if (item.isInstalled) "" else " • удалено"
    return "${item.deviceLabel} • $mode$suffix"
}

/** Strips trailing `(SM-S938B)` for compact single-line summaries in lists. */
internal fun stripModelCodeSuffix(friendlyLabel: String): String =
    friendlyLabel.replace(Regex("""\s*\([^)]+\)$"""), "").trim().ifEmpty { friendlyLabel }

class ProfilesTabViewModel(
    profileRepository: ProfileRepository,
    private val appResolver: AppResolver,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _appsByPkg = MutableStateFlow<Map<String, AppInfo>>(emptyMap())

    init {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                appResolver.loadCachedApps().associateBy { it.packageName }
            }
            if (cached.isNotEmpty()) _appsByPkg.value = cached
            val full = withContext(Dispatchers.IO) {
                appResolver.listAllApps(includeSystem = true).associateBy { it.packageName }
            }
            if (full.isNotEmpty()) _appsByPkg.value = full
        }
    }

    val items: StateFlow<List<ProfileRowItem>> = combine(
        profileRepository.observeAll(),
        _query,
        _appsByPkg,
    ) { profiles, query, appsByPkg ->
        profiles
            .filterNot { it.archived }
            .map { profile ->
                val template = DeviceTemplateCatalog.byId(profile.deviceTemplateId)
                val rawModel = profile.deviceModel(template.name)
                val rawMfg = profile.deviceManufacturer(template.manufacturer)
                val fullDevice = RandomDevicePresets.friendlyLabel(rawModel, rawMfg)
                val installed = appsByPkg[profile.appId]
                val resolved = installed ?: appResolver.resolve(profile.appId)
                val isInstalled = installed != null || resolved.name != profile.appId
                val isRandom = profile.identifierRules.values.any {
                    it == IdentifierRuleType.RANDOM_PER_LAUNCH
                }
                ProfileRowItem(
                    profileId = profile.id,
                    appId = profile.appId,
                    appInfo = resolved,
                    appName = resolved.name,
                    isInstalled = isInstalled,
                    deviceLabel = stripModelCodeSuffix(fullDevice),
                    deviceCode = rawModel,
                    isRandomPerLaunch = isRandom,
                )
            }
            .filter { item ->
                query.isBlank() ||
                    item.appName.contains(query, ignoreCase = true) ||
                    item.appId.contains(query, ignoreCase = true) ||
                    item.deviceLabel.contains(query, ignoreCase = true) ||
                    item.deviceCode.contains(query, ignoreCase = true)
            }
            .sortedWith(compareByDescending<ProfileRowItem> { it.isInstalled }.thenBy { it.appName.lowercase() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onQueryChange(value: String) {
        _query.value = value
    }
}
