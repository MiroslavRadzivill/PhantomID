package com.neuromaniac.phantom.ui.profilestab

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuromaniac.phantom.data.AppResolver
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

data class TemplateGroup(
    val groupKey: String,
    val templateName: String,
    val appNames: List<String>,
    val randomCount: Int,
    val profileCount: Int,
    val representativeProfileId: Long,
)

internal fun formatGroupSummary(group: TemplateGroup): String {
    val shown = group.appNames.take(3).joinToString(", ")
    val extra = group.appNames.size - 3
    val appsPart = when {
        group.appNames.isEmpty() -> "Приложений: ${group.profileCount}"
        extra > 0 -> "$shown и ещё $extra"
        else -> shown
    }
    val modePart = when {
        group.randomCount == group.profileCount && group.profileCount > 0 -> "рандом при запуске"
        group.randomCount > 0 -> "рандом: ${group.randomCount} из ${group.profileCount}"
        else -> "фикс. профиль"
    }
    return "$appsPart • $modePart"
}

class ProfilesTabViewModel(
    profileRepository: ProfileRepository,
    private val appResolver: AppResolver,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _appLabels = MutableStateFlow<Map<String, String>>(emptyMap())

    init {
        viewModelScope.launch {
            val labels = withContext(Dispatchers.IO) {
                appResolver.loadCachedApps().associate { it.packageName to it.name }
            }
            if (labels.isNotEmpty()) _appLabels.value = labels
            val full = withContext(Dispatchers.IO) {
                appResolver.listAllApps(includeSystem = true).associate { it.packageName to it.name }
            }
            if (full.isNotEmpty()) _appLabels.value = full
        }
    }

    val groups: StateFlow<List<TemplateGroup>> = combine(
        profileRepository.observeAll(),
        _query,
        _appLabels,
    ) { profiles, query, labels ->
        profiles
            .filterNot { it.archived }
            .groupBy { profile ->
                val template = DeviceTemplateCatalog.byId(profile.deviceTemplateId)
                val rawModel = profile.deviceModel(template.name)
                val rawMfg = profile.deviceManufacturer(template.manufacturer)
                RandomDevicePresets.friendlyLabel(rawModel, rawMfg)
            }
            .map { (deviceLabel, group) ->
                val appNames = group
                    .map { p -> labels[p.appId] ?: p.appId }
                    .distinct()
                    .sortedBy { it.lowercase() }
                val randomCount = group.count { p ->
                    p.identifierRules.values.any { it == IdentifierRuleType.RANDOM_PER_LAUNCH }
                }
                TemplateGroup(
                    groupKey = deviceLabel,
                    templateName = deviceLabel,
                    appNames = appNames,
                    randomCount = randomCount,
                    profileCount = group.size,
                    representativeProfileId = group.first().id,
                )
            }
            .filter { g ->
                query.isBlank() ||
                    g.templateName.contains(query, ignoreCase = true) ||
                    g.appNames.any { it.contains(query, ignoreCase = true) }
            }
            .sortedByDescending { it.profileCount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onQueryChange(value: String) {
        _query.value = value
    }
}
