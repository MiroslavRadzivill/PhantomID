package com.neuromaniac.phantom.ui.apps

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuromaniac.phantom.data.AppResolver
import com.neuromaniac.phantom.data.HibernationGuard
import com.neuromaniac.phantom.data.HibernationSummary
import com.neuromaniac.phantom.data.ProfileLauncher
import com.neuromaniac.phantom.data.RootAppController
import com.neuromaniac.phantom.data.model.AppInfo
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import com.neuromaniac.phantom.data.repository.ProfileRepository
import com.neuromaniac.phantom.ui.profilestab.stripModelCodeSuffix
import com.neuromaniac.phantom.xposed.XposedServiceConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

enum class AppFilterMode(val label: String) {
    USER("Пользовательские"),
    SPOOFED("Активные"),
    SYSTEM("Системные"),
}

data class AppToggleEntry(
    val app: AppInfo,
    val activeProfile: Profile?,
    val anyProfile: Profile?,
    val isEnabled: Boolean,
    val isRandomPerLaunch: Boolean,
    val spoofModelLabel: String?,
)

class AppsViewModel(
    private val appResolver: AppResolver,
    private val profileRepository: ProfileRepository,
    private val serviceConnection: XposedServiceConnection,
    private val profileLauncher: ProfileLauncher,
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _filter = MutableStateFlow(AppFilterMode.USER)
    val filter: StateFlow<AppFilterMode> = _filter

    private val _installedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val isLoading = MutableStateFlow(true)

    private val _hibernationSummary = MutableStateFlow(HibernationSummary(emptyList(), emptyList(), 0))
    val hibernationSummary: StateFlow<HibernationSummary> = _hibernationSummary

    private val _isHibernationBusy = MutableStateFlow(false)
    val isHibernationBusy: StateFlow<Boolean> = _isHibernationBusy

    val enabledCount: StateFlow<Int> = profileRepository.observeAll()
        .combine(_installedApps) { profiles, _ ->
            profiles.filter { !it.archived }.map { it.appId }.distinct().size
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val apps: StateFlow<List<AppToggleEntry>> = combine(
        _installedApps,
        profileRepository.observeAll(),
        _query,
        _filter,
    ) { installed, profiles, query, filter ->
        val byApp = profiles.groupBy { it.appId }
        val collator = Collator.getInstance(Locale.getDefault())
        val entries = installed.map { app ->
            val appProfiles = byApp[app.packageName].orEmpty()
            val active = appProfiles.firstOrNull { !it.archived }
            val any = active ?: appProfiles.firstOrNull()
            val isRandom = active?.identifierRules?.values?.any { it == IdentifierRuleType.RANDOM_PER_LAUNCH } == true
            val isModelRandom = active?.identifierRules?.get("build_model") == IdentifierRuleType.RANDOM_PER_LAUNCH
            val modelLabel = if (isModelRandom) {
                null
            } else {
                active?.let { p ->
                    val mfg = p.identifierValues["build_manufacturer"] ?: p.customDeviceManufacturer
                    val mdl = p.identifierValues["build_model"] ?: p.customDeviceName
                    if (mdl.isNullOrBlank() && mfg.isNullOrBlank()) null
                    else stripModelCodeSuffix(RandomDevicePresets.friendlyLabel(mdl.orEmpty(), mfg))
                }
            }
            AppToggleEntry(
                app = app,
                activeProfile = active,
                anyProfile = any,
                isEnabled = active != null,
                isRandomPerLaunch = isRandom,
                spoofModelLabel = modelLabel,
            )
        }.filter { entry ->
            when (filter) {
                AppFilterMode.USER -> !entry.app.isSystem || entry.isEnabled
                AppFilterMode.SPOOFED -> entry.isEnabled
                AppFilterMode.SYSTEM -> entry.app.isSystem
            }
        }.sortedWith { a, b ->
            if (a.isEnabled != b.isEnabled) {
                if (a.isEnabled) -1 else 1
            } else {
                collator.compare(a.app.name, b.app.name)
            }
        }
        if (query.isBlank()) {
            entries
        } else {
            entries.filter {
                it.app.name.contains(query, ignoreCase = true) ||
                    it.app.packageName.contains(query, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { appResolver.loadCachedApps() }
            if (cached.isNotEmpty()) {
                _installedApps.value = cached
                isLoading.value = false
            } else {
                val enabledPkgs = runCatching {
                    profileRepository.observeAll().firstOrNull().orEmpty()
                        .filter { !it.archived }
                        .map { it.appId }
                        .toSet()
                }.getOrDefault(emptySet())
                val fast = withContext(Dispatchers.IO) { appResolver.listUserAppsFast(enabledPkgs) }
                if (fast.isNotEmpty()) {
                    _installedApps.value = fast
                    isLoading.value = false
                }
            }
            val full = withContext(Dispatchers.IO) {
                appResolver.listAllApps(includeSystem = true).also { list ->
                    if (list.isNotEmpty()) appResolver.saveCachedApps(list)
                }
            }
            _installedApps.value = full
            isLoading.value = false
        }
    }

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onFilterChange(mode: AppFilterMode) {
        _filter.value = mode
    }

    fun isServiceConnected(): Boolean = serviceConnection.service != null

    fun refreshHibernation(context: Context) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            val profiledPkgs = runCatching {
                profileRepository.observeAll().firstOrNull().orEmpty()
                    .filter { !it.archived }
                    .map { it.appId }
                    .distinct()
            }.getOrDefault(emptyList())
            _hibernationSummary.value = withContext(Dispatchers.IO) {
                HibernationGuard.inspect(appCtx, profiledPkgs)
            }
        }
    }

    fun disableAutoReset(context: Context, onMessage: (String) -> Unit) {
        val targets = _hibernationSummary.value.autoResetPackages
        if (targets.isEmpty() || _isHibernationBusy.value) return
        viewModelScope.launch {
            _isHibernationBusy.value = true
            try {
                val res = RootAppController.disableAutoReset(targets)
                onMessage(res.message)
                refreshHibernation(context)
            } finally {
                _isHibernationBusy.value = false
            }
        }
    }

    fun regenerateAppDevice(entry: AppToggleEntry, onMessage: (String) -> Unit) {
        val profile = entry.activeProfile ?: return
        viewModelScope.launch {
            profileRepository.regenerateAllStaticValues(profile)
            onMessage("${entry.app.name}: устройство обновлено (перезапустите приложение)")
        }
    }

    fun restartApp(entry: AppToggleEntry, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            val res = RootAppController.forceStop(entry.app.packageName)
            onMessage(if (res.success) "${entry.app.name}: остановлено для перезапуска" else res.message)
        }
    }

    fun launchApp(entry: AppToggleEntry, context: Context, onMessage: (String) -> Unit) {
        val profile = entry.activeProfile ?: return
        viewModelScope.launch {
            profileLauncher.launch(profile, context)?.let(onMessage)
        }
    }

    fun toggleApp(entry: AppToggleEntry, enabled: Boolean, onScopeResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val profile = entry.activeProfile ?: entry.anyProfile ?: profileRepository.ensureAppProfile(entry.app.packageName)
            profileRepository.setAppSpoofEnabled(profile, enabled, onScopeResult)
        }
    }
}
