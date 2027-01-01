package com.neuromaniac.phantom.ui.appspoof

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neuromaniac.phantom.data.AppResolver
import com.neuromaniac.phantom.data.PhantomNotifier
import com.neuromaniac.phantom.data.ProcessSyncState
import com.neuromaniac.phantom.data.ProfileLauncher
import com.neuromaniac.phantom.data.RootAppController
import com.neuromaniac.phantom.data.SessionSlotInfo
import com.neuromaniac.phantom.data.model.AppInfo
import com.neuromaniac.phantom.data.model.DevicePresetSpec
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.prefs.AppPreferences
import com.neuromaniac.phantom.data.repository.ProfileRepository
import com.neuromaniac.phantom.xposed.XposedConfigExporter
import com.neuromaniac.phantom.xposed.XposedServiceConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppSpoofViewModel(
    private val appId: String,
    appResolver: AppResolver,
    private val profileRepository: ProfileRepository,
    private val serviceConnection: XposedServiceConnection,
    private val appPreferences: AppPreferences,
    private val profileLauncher: ProfileLauncher,
) : ViewModel() {

    val appInfo: AppInfo = appResolver.resolve(appId)

    val profile: StateFlow<Profile?> = profileRepository.observeForApp(appId)
        .map { list -> list.firstOrNull { !it.archived } ?: list.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val autoClearOnRefresh: StateFlow<Boolean> = appPreferences.autoClearOnRefresh
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy

    private val _slots = MutableStateFlow<List<SessionSlotInfo>>(emptyList())
    val slots: StateFlow<List<SessionSlotInfo>> = _slots

    private val _processSyncState = MutableStateFlow<ProcessSyncState>(ProcessSyncState.Checking)
    val processSyncState: StateFlow<ProcessSyncState> = _processSyncState

    private val _bgRestricted = MutableStateFlow(false)
    val bgRestricted: StateFlow<Boolean> = _bgRestricted

    private val _currentAppHasData = MutableStateFlow(false)
    val currentAppHasData: StateFlow<Boolean> = _currentAppHasData

    private val _currentAppSizeBytes = MutableStateFlow(0L)
    val currentAppSizeBytes: StateFlow<Long> = _currentAppSizeBytes

    val activeSlotId: StateFlow<String?> = appPreferences.activeSlotId(appId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            profileRepository.ensureAppProfile(appId)
            refreshSlots()
            refreshProcessSync()
            refreshBackgroundRestricted()
        }
    }

    fun refreshProcessSync() {
        viewModelScope.launch {
            val meta = XposedConfigExporter.appExportMeta(serviceConnection, appId)
            _processSyncState.value = RootAppController.inspectProcessSync(
                packageName = appId,
                exportedAtMs = meta?.exportedAtMs,
                configVersion = meta?.configVersion,
            )
        }
    }

    fun isServiceConnected(): Boolean = serviceConnection.service != null

    fun isInLSPosedScope(): Boolean {
        val svc = serviceConnection.service ?: return false
        return runCatching { appId in svc.scope }.getOrDefault(false)
    }

    fun requestScope(onResult: (String) -> Unit) {
        serviceConnection.requestScope(appId) { approved, message ->
            if (approved) {
                onResult("${appInfo.name} добавлено в Scope LSPosed")
            } else {
                onResult(message ?: "Добавьте ${appInfo.name} в Scope в LSPosed Manager")
            }
        }
    }

    fun setSpoofEnabled(enabled: Boolean, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.setAppSpoofEnabled(current, enabled) { approved, msg ->
                if (enabled) {
                    if (approved) {
                        onMessage("Подмена включена. Перезапустите ${appInfo.name}")
                    } else {
                        onMessage(msg ?: "Добавьте ${appInfo.name} в Scope в LSPosed Manager")
                    }
                }
            }
            if (!enabled) {
                onMessage("Подмена для ${appInfo.name} отключена")
            }
        }
    }

    fun setAutoClearOnRefresh(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.setAutoClearOnRefresh(enabled)
        }
    }

    fun refreshAllAndApply(context: Context, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                profileRepository.regenerateAllStaticValues(current, activate = true)
                val clearData = autoClearOnRefresh.value
                val rootResult = if (clearData) {
                    appPreferences.setActiveSlotId(appId, null)
                    RootAppController.reincarnateClean(appId)
                } else {
                    RootAppController.forceStop(appId)
                }
                val updated = profileRepository.observeForApp(appId).first().firstOrNull()
                val modelLabel = listOfNotNull(
                    updated?.customDeviceManufacturer ?: updated?.identifierValues?.get("build_manufacturer"),
                    updated?.customDeviceName ?: updated?.identifierValues?.get("build_model"),
                ).joinToString(" ").ifBlank { "Новый профиль" }
                val androidId = updated?.identifierValues?.get("android_id")?.take(8) ?: "—"

                if (rootResult.success) {
                    PhantomNotifier.postActionNotification(
                        context = context,
                        packageName = appId,
                        appLabel = appInfo.name,
                        title = "Реинкарнация: ${appInfo.name}",
                        shortText = "$modelLabel • ID: $androidId…",
                        detailText = if (clearData) {
                            "Новый образ: $modelLabel\nAndroid ID: $androidId…\nОчищены данные приложения, внешние маркеры и песочница."
                        } else {
                            "Новый образ: $modelLabel\nAndroid ID: $androidId…\nПроцесс остановлен и готов к запуску."
                        },
                    )
                }

                val message = if (rootResult.success) {
                    if (clearData) {
                        "Реинкарнация готова: $modelLabel (данные и песочница очищены)"
                    } else {
                        "Новые ID применены ($modelLabel), процесс остановлен"
                    }
                } else {
                    "Данные обновлены (${rootResult.message})"
                }
                refreshProcessSync()
                onMessage(message)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshSlots() {
        viewModelScope.launch {
            val activeId = appPreferences.activeSlotId(appId).first()
            val snap = RootAppController.listSlotsSnapshot(appId, activeId)
            _slots.value = snap.slots
            _currentAppHasData.value = snap.currentAppHasData
            _currentAppSizeBytes.value = snap.currentAppSizeBytes
        }
    }

    fun saveCurrentToSlot(title: String, onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                val (rulesEncoded, valuesJson) = profileRepository.exportSlotIdentityPair(current)
                val curAndroidId = current.identifierValues["android_id"].orEmpty().trim()
                val activeId = appPreferences.activeSlotId(appId).first()
                val existing = _slots.value.firstOrNull { it.slotId == activeId }
                    ?: curAndroidId.takeIf { it.isNotBlank() }?.let { aid ->
                        _slots.value.firstOrNull { slot ->
                            runCatching { org.json.JSONObject(slot.valuesJson).optString("android_id").trim() == aid }
                                .getOrDefault(false)
                        }
                    }
                val slotId = existing?.slotId ?: "slot_${System.currentTimeMillis()}"
                val cleanTitle = title.trim().ifBlank { existing?.title ?: "Аккаунт ${_slots.value.size + 1}" }
                val modelLabel = listOfNotNull(
                    current.customDeviceManufacturer ?: current.identifierValues["build_manufacturer"],
                    current.customDeviceName ?: current.identifierValues["build_model"],
                ).joinToString(" ").ifBlank { "Устройство" }
                val badgeColor = existing?.badgeColor ?: com.neuromaniac.phantom.data.SlotMetaCodec.pickDistinctBadgeColor(
                    existingColors = _slots.value.mapNotNull { it.badgeColor },
                    slotId = slotId,
                )
                val res = RootAppController.saveSlot(
                    packageName = appId,
                    slotId = slotId,
                    title = cleanTitle,
                    modelLabel = modelLabel,
                    rulesEncoded = rulesEncoded,
                    valuesJson = valuesJson,
                    deviceModel = current.customDeviceName,
                    deviceManufacturer = current.customDeviceManufacturer,
                    badgeColor = badgeColor,
                )
                if (res.success) {
                    appPreferences.setActiveSlotId(appId, slotId)
                }
                refreshSlots()
                onMessage(
                    if (res.success && existing != null) "Обновлён существующий «$cleanTitle» (без дубля)" else res.message,
                )
            } catch (t: Throwable) {
                onMessage("Ошибка: ${t.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun overwriteSlot(slot: SessionSlotInfo, onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                val (rulesEncoded, valuesJson) = profileRepository.exportSlotIdentityPair(current)
                val modelLabel = listOfNotNull(
                    current.customDeviceManufacturer ?: current.identifierValues["build_manufacturer"],
                    current.customDeviceName ?: current.identifierValues["build_model"],
                ).joinToString(" ").ifBlank { "Устройство" }
                val res = RootAppController.saveSlot(
                    packageName = appId,
                    slotId = slot.slotId,
                    title = slot.title,
                    modelLabel = modelLabel,
                    rulesEncoded = rulesEncoded,
                    valuesJson = valuesJson,
                    deviceModel = current.customDeviceName,
                    deviceManufacturer = current.customDeviceManufacturer,
                )
                if (res.success) {
                    appPreferences.setActiveSlotId(appId, slot.slotId)
                }
                refreshSlots()
                onMessage(if (res.success) "Слот «${slot.title}» обновлён" else res.message)
            } catch (t: Throwable) {
                onMessage("Ошибка: ${t.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun renameSlot(slot: SessionSlotInfo, newTitle: String, onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = RootAppController.renameSlot(appId, slot, newTitle)
                refreshSlots()
                onMessage(res.message)
            } catch (t: Throwable) {
                onMessage("Ошибка: ${t.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun restoreSlot(context: Context, slot: SessionSlotInfo, onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = RootAppController.restoreSlot(
                    packageName = appId,
                    slotId = slot.slotId,
                    currentActiveSlotId = activeSlotId.value,
                )
                if (res.success) {
                    val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                    profileRepository.applySlotIdentity(
                        profile = current,
                        rulesRaw = slot.rulesEncoded,
                        valuesRaw = slot.valuesJson,
                        model = slot.deviceModel,
                        manufacturer = slot.deviceManufacturer,
                    )
                    appPreferences.setActiveSlotId(appId, slot.slotId)
                    PhantomNotifier.postActionNotification(
                        context = context,
                        packageName = appId,
                        appLabel = appInfo.name,
                        title = "Слот «${slot.title}»: ${appInfo.name}",
                        shortText = slot.modelLabel,
                        detailText = "Переключено на «${slot.title}» (${slot.modelLabel}).",
                        accentColor = (slot.badgeColor ?: com.neuromaniac.phantom.data.SlotMetaCodec.pickBadgeColor(slot.slotId)),
                    )
                }
                refreshSlots()
                refreshProcessSync()
                onMessage(res.message)
            } catch (t: Throwable) {
                onMessage("Ошибка: ${t.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun backupSlot(slot: SessionSlotInfo, onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = RootAppController.backupSlotToTar(
                    packageName = appId,
                    slot = slot,
                    isActiveSlot = activeSlotId.value == slot.slotId,
                )
                refreshSlots()
                onMessage(res.message)
            } catch (t: Throwable) {
                onMessage("Ошибка: ${t.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshBackgroundRestricted() {
        viewModelScope.launch {
            _bgRestricted.value = RootAppController.isBackgroundRestricted(appId)
        }
    }

    fun toggleBackgroundRestricted(onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        val target = !_bgRestricted.value
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = RootAppController.setBackgroundRestricted(appId, target)
                if (res.success) {
                    _bgRestricted.value = target
                }
                onMessage(res.message)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteSlot(slot: SessionSlotInfo, onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = RootAppController.deleteSlot(appId, slot.slotId)
                if (res.success && activeSlotId.value == slot.slotId) {
                    appPreferences.setActiveSlotId(appId, null)
                }
                refreshSlots()
                onMessage(res.message)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun forceStopTarget(onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = RootAppController.forceStop(appId)
                refreshProcessSync()
                onMessage(res.message)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun clearTargetData(onMessage: (String) -> Unit) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                appPreferences.setActiveSlotId(appId, null)
                val res = RootAppController.reincarnateClean(appId)
                refreshProcessSync()
                onMessage(res.message)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun launchTarget(context: Context, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                val err = profileLauncher.launch(current, context)
                if (err != null) {
                    onError(err)
                } else if (!current.archived) {
                    val modelLabel = listOfNotNull(
                        current.customDeviceManufacturer ?: current.identifierValues["build_manufacturer"],
                        current.customDeviceName ?: current.identifierValues["build_model"],
                    ).joinToString(" ").ifBlank { "Активный профиль" }
                    val androidId = current.identifierValues["android_id"]?.take(8) ?: "—"
                    PhantomNotifier.postActionNotification(
                        context = context,
                        packageName = appId,
                        appLabel = appInfo.name,
                        title = "Подмена: ${appInfo.name}",
                        shortText = "$modelLabel • ID: $androidId…",
                        detailText = "Устройство: $modelLabel\nAndroid ID: $androidId…",
                    )
                }
            } catch (t: Throwable) {
                onError("Не удалось открыть ${appInfo.name}: ${t.localizedMessage ?: "ошибка запуска"}")
            }
        }
    }

    fun regenerateSingle(key: String, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.regenerateSingleValue(current, key)
            onMessage("Поле обновлено")
        }
    }

    fun toggleFieldEnabled(key: String, enabled: Boolean) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.toggleFieldEnabled(current, key, enabled)
        }
    }

    fun toggleFieldRandomMode(key: String, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        val wasRandom = current.identifierRules[key] == IdentifierRuleType.RANDOM_PER_LAUNCH
        viewModelScope.launch {
            profileRepository.toggleFieldRandomMode(current, key)
            onMessage(if (wasRandom) "Фиксированное значение" else "Включён рандом при каждом запуске")
        }
    }

    fun setRandomPerLaunchEnabled(enabled: Boolean, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.setRandomPerLaunchEnabled(current, enabled)
            onMessage(
                if (enabled) "Рандом при каждом холодном запуске включён"
                else "Значения зафиксированы (STATIC)",
            )
        }
    }

    fun setAllFieldsEnabled(enabled: Boolean, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.setAllFieldsEnabled(current, enabled)
            onMessage(if (enabled) "Все параметры отмечены" else "Галки сняты со всех параметров")
        }
    }

    fun updateFieldRuleAndValue(
        key: String,
        rule: IdentifierRuleType,
        value: String?,
    ) {
        val current = profile.value ?: return
        viewModelScope.launch {
            if (rule == IdentifierRuleType.STATIC || rule == IdentifierRuleType.CUSTOM) {
                if (value != null && value.isNotBlank()) {
                    profileRepository.updateIdentifierValue(current, key, value.trim())
                }
                if (rule == IdentifierRuleType.CUSTOM) {
                    val refreshed = profileRepository.ensureAppProfile(appId)
                    profileRepository.updateIdentifierRule(refreshed, key, IdentifierRuleType.CUSTOM)
                }
            } else {
                profileRepository.updateIdentifierRule(current, key, rule)
            }
        }
    }

    fun applyPreset(preset: DevicePresetSpec, onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.applyDevicePreset(current, preset)
            onMessage("Установлена модель: ${preset.manufacturer} ${preset.model}")
        }
    }

    fun applyCarrier(
        carrier: com.neuromaniac.phantom.data.model.CarrierSpec,
        syncTimezone: Boolean = true,
        onMessage: (String) -> Unit,
    ) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.applyCarrierPreset(current, carrier, syncTimezone = syncTimezone)
            onMessage("Установлен оператор: ${carrier.fullLabel}")
        }
    }

    fun regenerateSimGroup(onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        val opCode = current.identifierValues["sim_operator"]
            ?: current.identifierValues["network_operator"]
        val carrier = com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(opCode)
            ?: com.neuromaniac.phantom.data.model.CarrierProfiles.carriers.first()
        viewModelScope.launch {
            profileRepository.applyCarrierPreset(current, carrier, syncTimezone = false)
            onMessage("Обновлены данные SIM (${carrier.name})")
        }
    }

    fun fixConsistency(onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            val carrier = profileRepository.fixConsistency(current)
            onMessage("Профиль согласован (${carrier.shortLabel})")
        }
    }

    fun regenerateNetworkGroup(onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.regenerateNetworkGroup(current)
            onMessage("Обновлены Wi-Fi и Bluetooth")
        }
    }

    fun regenerateIdsGroup(onMessage: (String) -> Unit) {
        val current = profile.value ?: return
        viewModelScope.launch {
            profileRepository.regenerateIdsGroup(current)
            onMessage("Обновлены системные и рекламные ID")
        }
    }

    fun previewSingleValue(key: String): String {
        val current = profile.value
        val seed = System.nanoTime() xor key.hashCode().toLong()
        val model = current?.customDeviceName ?: current?.identifierValues?.get("build_model")
        val preset = com.neuromaniac.phantom.data.model.RandomDevicePresets.presets
            .firstOrNull { it.model.equals(model, ignoreCase = true) }
        val opCode = current?.identifierValues?.get("sim_operator")
            ?: current?.identifierValues?.get("network_operator")
        val carrier = com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(opCode)
        return com.neuromaniac.phantom.data.model.IdentifierValueGenerator.generate(
            key = key,
            seed = seed,
            preset = preset,
            carrier = carrier,
        )
    }

    fun rollIdentity(countryCode: String?): ProfileRepository.IdentityPreview =
        profileRepository.previewIdentity(countryCode = countryCode)

    fun applyIdentityToCurrent(
        identity: ProfileRepository.IdentityPreview,
        onMessage: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                profileRepository.regenerateAllStaticValues(
                    profile = current,
                    activate = true,
                    forcedPreset = identity.preset,
                    forcedCarrier = identity.carrier,
                    forcedBundle = identity.bundle,
                )
                val activeId = appPreferences.activeSlotId(appId).first()
                val activeSlot = _slots.value.firstOrNull { it.slotId == activeId }
                if (activeSlot != null) {
                    val updated = profileRepository.observeForApp(appId).first().firstOrNull() ?: current
                    val (rulesEncoded, valuesJson) = profileRepository.exportSlotIdentityPair(updated)
                    RootAppController.updateSlotIdentity(
                        packageName = appId,
                        slot = activeSlot,
                        modelLabel = identity.modelLabel,
                        rulesEncoded = rulesEncoded,
                        valuesJson = valuesJson,
                        deviceModel = identity.preset.model,
                        deviceManufacturer = identity.preset.manufacturer,
                    )
                }
                RootAppController.forceStop(appId)
                refreshSlots()
                refreshProcessSync()
                onMessage("Образ обновлён: ${identity.modelLabel} · ${identity.carrier.shortLabel}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun rerollSlotIdentity(
        slot: SessionSlotInfo,
        identity: ProfileRepository.IdentityPreview,
        onMessage: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                val rulesEncoded = profileRepository.exportSlotIdentityPair(current).first
                val valuesJson = org.json.JSONObject(identity.bundle as Map<*, *>).toString()
                val res = RootAppController.updateSlotIdentity(
                    packageName = appId,
                    slot = slot,
                    modelLabel = identity.modelLabel,
                    rulesEncoded = rulesEncoded,
                    valuesJson = valuesJson,
                    deviceModel = identity.preset.model,
                    deviceManufacturer = identity.preset.manufacturer,
                )
                if (res.success && appPreferences.activeSlotId(appId).first() == slot.slotId) {
                    profileRepository.applySlotIdentity(
                        profile = current,
                        rulesRaw = rulesEncoded,
                        valuesRaw = valuesJson,
                        model = identity.preset.model,
                        manufacturer = identity.preset.manufacturer,
                    )
                    RootAppController.forceStop(appId)
                }
                refreshSlots()
                refreshProcessSync()
                onMessage(res.message)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun createNewAccountSlot(
        context: Context,
        title: String,
        identity: ProfileRepository.IdentityPreview,
        saveUnsavedCurrent: Boolean,
        onMessage: (String) -> Unit,
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                var outgoingActiveId = appPreferences.activeSlotId(appId).first()
                val existingColors = _slots.value.mapNotNull { it.badgeColor }.toMutableList()

                if (outgoingActiveId == null && saveUnsavedCurrent && _currentAppHasData.value) {
                    val savedId = "slot_${System.currentTimeMillis()}"
                    val savedColor = com.neuromaniac.phantom.data.SlotMetaCodec.pickDistinctBadgeColor(existingColors, savedId)
                    existingColors += savedColor
                    val (curRules, curValues) = profileRepository.exportSlotIdentityPair(current)
                    val curModel = listOfNotNull(
                        current.customDeviceManufacturer ?: current.identifierValues["build_manufacturer"],
                        current.customDeviceName ?: current.identifierValues["build_model"],
                    ).joinToString(" ").ifBlank { "Устройство" }
                    val saveRes = RootAppController.createCleanFastSlot(
                        packageName = appId,
                        slotId = savedId,
                        title = "Старый аккаунт",
                        modelLabel = curModel,
                        rulesEncoded = curRules,
                        valuesJson = curValues,
                        deviceModel = current.customDeviceName,
                        deviceManufacturer = current.customDeviceManufacturer,
                        badgeColor = savedColor,
                    )
                    if (!saveRes.success) {
                        onMessage("Не удалось сохранить текущий аккаунт: ${saveRes.message}")
                        return@launch
                    }
                    outgoingActiveId = savedId
                }

                val newSlotId = "slot_${System.currentTimeMillis() + 1}"
                val newColor = com.neuromaniac.phantom.data.SlotMetaCodec.pickDistinctBadgeColor(existingColors, newSlotId)
                val cleanTitle = title.trim().ifBlank { "${identity.carrier.countryName} · ${identity.preset.model}" }
                val rulesEncoded = profileRepository.exportSlotIdentityPair(current).first
                val valuesJson = org.json.JSONObject(identity.bundle as Map<*, *>).toString()

                val createRes = RootAppController.createCleanFastSlot(
                    packageName = appId,
                    slotId = newSlotId,
                    title = cleanTitle,
                    modelLabel = identity.modelLabel,
                    rulesEncoded = rulesEncoded,
                    valuesJson = valuesJson,
                    deviceModel = identity.preset.model,
                    deviceManufacturer = identity.preset.manufacturer,
                    badgeColor = newColor,
                )
                if (!createRes.success) {
                    onMessage(createRes.message)
                    return@launch
                }

                val swapRes = RootAppController.restoreSlot(
                    packageName = appId,
                    slotId = newSlotId,
                    currentActiveSlotId = outgoingActiveId,
                )
                if (!swapRes.success) {
                    RootAppController.deleteSlot(appId, newSlotId)
                    onMessage("Ошибка активации нового аккаунта: ${swapRes.message}")
                    return@launch
                }
                RootAppController.clearExternalMarkers(appId)
                profileRepository.regenerateAllStaticValues(
                    profile = current,
                    activate = true,
                    forcedPreset = identity.preset,
                    forcedCarrier = identity.carrier,
                    forcedBundle = identity.bundle,
                )
                appPreferences.setActiveSlotId(appId, newSlotId)
                refreshSlots()
                refreshProcessSync()
                PhantomNotifier.postActionNotification(
                    context = context,
                    packageName = appId,
                    appLabel = appInfo.name,
                    title = "Активен новый аккаунт: $cleanTitle",
                    shortText = "${identity.modelLabel} • ${identity.carrier.shortLabel}",
                    detailText = "Создан чистый аккаунт «$cleanTitle» (${identity.modelLabel}, ${identity.carrier.shortLabel}). Открой ${appInfo.name}.",
                    accentColor = newColor,
                )
                onMessage("«$cleanTitle» создан и активен — нажми «Открыть»")
            } catch (t: Throwable) {
                onMessage("Ошибка: ${t.localizedMessage ?: "неизвестная ошибка"}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun startNewCleanAccount(
        context: Context,
        saveCurrentTitle: String?,
        onMessage: (String) -> Unit,
        chosenIdentity: ProfileRepository.IdentityPreview? = null,
    ) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val current = profile.value ?: profileRepository.ensureAppProfile(appId)
                if (!saveCurrentTitle.isNullOrBlank()) {
                    val slotId = "slot_${System.currentTimeMillis()}"
                    val badgeColor = com.neuromaniac.phantom.data.SlotMetaCodec.pickDistinctBadgeColor(
                        existingColors = _slots.value.mapNotNull { it.badgeColor },
                        slotId = slotId,
                    )
                    val (rulesEncoded, valuesJson) = profileRepository.exportSlotIdentityPair(current)
                    val modelLabel = listOfNotNull(
                        current.customDeviceManufacturer ?: current.identifierValues["build_manufacturer"],
                        current.customDeviceName ?: current.identifierValues["build_model"],
                    ).joinToString(" ").ifBlank { "Устройство" }
                    val saveRes = RootAppController.saveSlot(
                        packageName = appId,
                        slotId = slotId,
                        title = saveCurrentTitle.trim(),
                        modelLabel = modelLabel,
                        rulesEncoded = rulesEncoded,
                        valuesJson = valuesJson,
                        deviceModel = current.customDeviceName,
                        deviceManufacturer = current.customDeviceManufacturer,
                        moveOut = true,
                        badgeColor = badgeColor,
                    )
                    if (!saveRes.success) {
                        onMessage("Не удалось сохранить текущий слот: ${saveRes.message}")
                        return@launch
                    }
                }
                profileRepository.regenerateAllStaticValues(
                    profile = current,
                    activate = true,
                    forcedPreset = chosenIdentity?.preset,
                    forcedCarrier = chosenIdentity?.carrier,
                    forcedBundle = chosenIdentity?.bundle,
                )
                appPreferences.setActiveSlotId(appId, null)
                val cleanRes = if (!saveCurrentTitle.isNullOrBlank()) {
                    RootAppController.clearExternalMarkers(appId)
                } else {
                    RootAppController.reincarnateClean(appId)
                }
                refreshSlots()
                if (cleanRes.success) {
                    val updated = profileRepository.observeForApp(appId).first().firstOrNull()
                    val modelLabel = listOfNotNull(
                        updated?.customDeviceManufacturer ?: updated?.identifierValues?.get("build_manufacturer"),
                        updated?.customDeviceName ?: updated?.identifierValues?.get("build_model"),
                    ).joinToString(" ").ifBlank { "Новый образ" }
                    PhantomNotifier.postActionNotification(
                        context = context,
                        packageName = appId,
                        appLabel = appInfo.name,
                        title = "Новый аккаунт: ${appInfo.name}",
                        shortText = "$modelLabel • данные очищены",
                        detailText = "Создан новый согласованный профиль ($modelLabel), данные приложения очищены.",
                    )
                    onMessage(
                        if (!saveCurrentTitle.isNullOrBlank()) {
                            "Слот «${saveCurrentTitle.trim()}» сохранён. Готов новый чистый образ ($modelLabel)"
                        } else {
                            "Готов новый чистый образ ($modelLabel)"
                        },
                    )
                } else {
                    onMessage(cleanRes.message)
                }
            } finally {
                _isBusy.value = false
            }
        }
    }
}
