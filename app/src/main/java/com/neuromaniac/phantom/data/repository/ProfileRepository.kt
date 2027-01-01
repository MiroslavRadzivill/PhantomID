package com.neuromaniac.phantom.data.repository

import com.neuromaniac.phantom.data.db.AppDatabase
import com.neuromaniac.phantom.data.db.ProfileEntity
import com.neuromaniac.phantom.data.model.DeviceTemplateCatalog
import com.neuromaniac.phantom.data.model.IdentifierCatalog
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.IdentifierValueGenerator
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.model.ProfileMode
import com.neuromaniac.phantom.data.model.ProfileTagColor
import com.neuromaniac.phantom.data.prefs.AppPreferences
import com.neuromaniac.phantom.xposed.XposedConfigExporter
import com.neuromaniac.phantom.xposed.XposedServiceConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private fun encodeRules(rules: Map<String, IdentifierRuleType>): String =
    rules.entries.joinToString(";") { "${it.key}=${it.value.name}" }

private fun decodeRules(raw: String): Map<String, IdentifierRuleType> {
    if (raw.isBlank()) return emptyMap()
    return raw.split(";").mapNotNull { pair ->
        val parts = pair.split("=")
        if (parts.size != 2 || parts[0] !in IdentifierCatalog.allowedKeys) return@mapNotNull null
        val rule = decodeRuleType(parts[1]) ?: return@mapNotNull null
        parts[0] to rule
    }.toMap()
}

private fun decodeRuleType(raw: String): IdentifierRuleType? = when (raw) {
    "RANDOM_DAILY" -> IdentifierRuleType.RANDOM_PER_LAUNCH
    else -> runCatching { IdentifierRuleType.valueOf(raw) }.getOrNull()
}

private fun encodeValues(values: Map<String, String>): String {
    val obj = JSONObject()
    values.filterKeys { it in IdentifierCatalog.allowedKeys }.forEach { (key, value) -> obj.put(key, value) }
    return obj.toString()
}

private fun decodeValues(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
    return obj.keys().asSequence()
        .filter { it in IdentifierCatalog.allowedKeys }
        .associateWith { obj.getString(it) }
}

private fun defaultRules(): Map<String, IdentifierRuleType> =
    IdentifierCatalog.allItems.associate { it.key to it.defaultRule }

private fun templateValues(deviceTemplateId: String, customDeviceName: String?, customDeviceManufacturer: String?): Map<String, String> {
    val template = DeviceTemplateCatalog.byId(deviceTemplateId)
    val model = customDeviceName ?: template.name
    val manufacturer = customDeviceManufacturer ?: template.manufacturer
    return mapOf(
        "build_model" to model,
        "build_brand" to manufacturer,
        "build_manufacturer" to manufacturer,
        "build_device" to model.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "device" },
        "build_product" to model.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "product" },
    )
}

private fun defaultValues(
    profileId: Long,
    deviceTemplateId: String,
    customDeviceName: String? = null,
    customDeviceManufacturer: String? = null,
): Map<String, String> {
    val seed = System.nanoTime() xor profileId
    val preset = com.neuromaniac.phantom.data.model.RandomDevicePresets.pick(seed)
    val carrier = com.neuromaniac.phantom.data.model.CarrierProfiles.pick(seed xor 0x5A5A5A5AL)
    val bundle = IdentifierValueGenerator.generateCoherentBundle(seed, preset, carrier)
    val generated = IdentifierCatalog.allItems
        .filter { it.defaultRule == IdentifierRuleType.STATIC }
        .associate { item -> item.key to bundle[item.key].orEmpty() }
    return if (deviceTemplateId == "custom_device" || customDeviceName != null) {
        generated + templateValues(deviceTemplateId, customDeviceName, customDeviceManufacturer)
    } else {
        generated
    }
}

private fun ProfileEntity.toDomain(): Profile = Profile(
    id = id,
    name = name,
    appId = appId,
    deviceTemplateId = deviceTemplateId,
    profileMode = runCatching { ProfileMode.valueOf(profileMode) }.getOrDefault(ProfileMode.ISOLATED),
    identifierRules = decodeRules(identifierRules).ifEmpty { defaultRules() },
    identifierValues = decodeValues(identifierValues),
    createdAt = createdAt,
    customDeviceName = customDeviceName,
    customDeviceManufacturer = customDeviceManufacturer,
    skipLaunchConfirmation = skipLaunchConfirmation,
    archived = archived,
    tagColor = tagColor?.let { runCatching { ProfileTagColor.valueOf(it) }.getOrNull() },
    notes = notes,
)

fun selectActiveOrFallback(profiles: List<Profile>, activeId: Long?): Profile? {
    val candidates = profiles.filterNot { it.archived }
    if (candidates.isEmpty()) return null
    return candidates.firstOrNull { it.id == activeId } ?: candidates.first()
}

class ProfileRepository(
    private val database: AppDatabase,
    private val serviceConnection: XposedServiceConnection,
    private val appPreferences: AppPreferences,
) {
    private val dao = database.profileDao()

    fun observeAll(): Flow<List<Profile>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeForApp(appId: String): Flow<List<Profile>> =
        dao.observeForApp(appId).map { list -> list.map { it.toDomain() } }

    fun observeById(id: Long): Flow<Profile?> = dao.observeById(id).map { it?.toDomain() }

    suspend fun activeOrFallbackProfile(appId: String): Profile? {
        val activeId = appPreferences.activeProfileId(appId).first()
        return selectActiveOrFallback(observeForApp(appId).first(), activeId)
    }

    suspend fun createProfile(
        name: String,
        appId: String,
        deviceTemplateId: String,
    ): Long {
        val id = dao.insert(
            ProfileEntity(
                name = name,
                appId = appId,
                deviceTemplateId = deviceTemplateId,
                profileMode = ProfileMode.ISOLATED.name,
                identifierRules = encodeRules(defaultRules()),
                createdAt = System.currentTimeMillis(),
            ),
        )
        dao.update(dao.observeById(id).first()!!.copy(identifierValues = encodeValues(defaultValues(id, deviceTemplateId))))
        serviceConnection.requestScope(appId)
        appPreferences.setActiveProfile(appId, id)
        syncExport()
        return id
    }

    suspend fun createCustomProfile(
        name: String,
        appId: String,
        customDeviceName: String,
        customDeviceManufacturer: String,
    ): Long {
        val id = dao.insert(
            ProfileEntity(
                name = name,
                appId = appId,
                deviceTemplateId = "custom_device",
                profileMode = ProfileMode.ISOLATED.name,
                identifierRules = encodeRules(defaultRules()),
                createdAt = System.currentTimeMillis(),
                customDeviceName = customDeviceName,
                customDeviceManufacturer = customDeviceManufacturer,
            ),
        )
        dao.update(
            dao.observeById(id).first()!!.copy(
                identifierValues = encodeValues(defaultValues(id, "custom_device", customDeviceName, customDeviceManufacturer)),
            ),
        )
        serviceConnection.requestScope(appId)
        appPreferences.setActiveProfile(appId, id)
        syncExport()
        return id
    }

    suspend fun cloneProfile(source: Profile, targetAppId: String): Long {
        val id = dao.insert(
            toEntity(source).copy(
                id = 0,
                appId = targetAppId,
                name = "${source.name} Copy",
                createdAt = System.currentTimeMillis(),
            ),
        )
        serviceConnection.requestScope(targetAppId)
        appPreferences.setActiveProfile(targetAppId, id)
        syncExport()
        return id
    }

    suspend fun rename(profile: Profile, newName: String) {
        dao.update(toEntity(profile).copy(name = newName))
        syncExport()
    }

    suspend fun updateDeviceTemplate(profile: Profile, deviceTemplateId: String) {
        val templateOverrides = templateValues(deviceTemplateId, null, null)
            .filterKeys { key -> profile.identifierRules[key] != IdentifierRuleType.CUSTOM }
        val updatedValues = profile.identifierValues.toMutableMap().apply { putAll(templateOverrides) }
        dao.update(
            toEntity(profile).copy(
                deviceTemplateId = deviceTemplateId,
                customDeviceName = null,
                customDeviceManufacturer = null,
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun updateIdentifierRule(profile: Profile, key: String, rule: IdentifierRuleType) {
        if (key !in IdentifierCatalog.allowedKeys) return
        val updatedRules = profile.identifierRules.toMutableMap().apply { put(key, rule) }
        val updatedValues = profile.identifierValues.toMutableMap()
        if (rule == IdentifierRuleType.STATIC && updatedValues[key] == null) {
            updatedValues[key] = IdentifierValueGenerator.generate(key, IdentifierValueGenerator.seedFor(profile.id, key))
        }
        dao.update(toEntity(profile).copy(identifierRules = encodeRules(updatedRules), identifierValues = encodeValues(updatedValues)))
        syncExport()
    }

    suspend fun setAllIdentifierRules(profile: Profile, rule: IdentifierRuleType) {
        val updatedRules = IdentifierCatalog.allItems.associate { it.key to rule }
        val updatedValues = profile.identifierValues.toMutableMap()
        if (rule == IdentifierRuleType.STATIC) {
            IdentifierCatalog.allItems.forEach { item ->
                if (updatedValues[item.key] == null) {
                    updatedValues[item.key] = IdentifierValueGenerator.generate(item.key, IdentifierValueGenerator.seedFor(profile.id, item.key))
                }
            }
        }
        dao.update(toEntity(profile).copy(identifierRules = encodeRules(updatedRules), identifierValues = encodeValues(updatedValues)))
        syncExport()
    }

    /**
     * Master switch for "Randomize on every launch".
     * Preserves explicitly disabled (REAL) fields and boolean protection toggles.
     */
    suspend fun setRandomPerLaunchEnabled(profile: Profile, enabled: Boolean) {
        val updatedValues = profile.identifierValues.toMutableMap()
        val seed = System.nanoTime() xor profile.id
        val preset = currentPresetFor(profile, seed)
        val carrier = currentCarrierFor(profile, seed)
        val updatedRules = IdentifierCatalog.allItems.associate { item ->
            val prev = profile.identifierRules[item.key] ?: item.defaultRule
            val next = when {
                item.key in NON_RANDOMIZABLE_MODE_KEYS -> prev
                prev == IdentifierRuleType.REAL -> IdentifierRuleType.REAL
                enabled -> IdentifierRuleType.RANDOM_PER_LAUNCH
                prev == IdentifierRuleType.RANDOM_PER_LAUNCH -> IdentifierRuleType.STATIC
                else -> prev
            }
            if (!enabled && next == IdentifierRuleType.STATIC && updatedValues[item.key].isNullOrBlank()) {
                updatedValues[item.key] = IdentifierValueGenerator.generate(
                    item.key,
                    seed xor item.key.hashCode().toLong(),
                    preset = preset,
                    carrier = carrier,
                )
            }
            item.key to next
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    data class IdentityPreview(
        val preset: com.neuromaniac.phantom.data.model.DevicePresetSpec,
        val carrier: com.neuromaniac.phantom.data.model.CarrierSpec,
        val bundle: Map<String, String>,
    ) {
        val modelLabel: String get() = "${preset.manufacturer} ${preset.model}"
        val androidIdShort: String get() = bundle["android_id"]?.take(8).orEmpty().ifBlank { "—" }
        val timezone: String get() = bundle["timezone_id"].orEmpty().ifBlank { carrier.timezones.firstOrNull().orEmpty() }
        val imeiShort: String get() = bundle["imei"]?.take(8).orEmpty().ifBlank { "—" }
    }

    fun previewIdentity(countryCode: String? = null, seed: Long = System.nanoTime()): IdentityPreview {
        val preset = com.neuromaniac.phantom.data.model.RandomDevicePresets.pick(seed)
        val carrier = com.neuromaniac.phantom.data.model.CarrierProfiles.pickForCountry(
            seed = seed xor 0x5A5A5A5AL,
            countryCode = countryCode,
        )
        val bundle = IdentifierValueGenerator.generateCoherentBundle(seed, preset, carrier)
        return IdentityPreview(preset = preset, carrier = carrier, bundle = bundle)
    }

    suspend fun regenerateAllStaticValues(
        profile: Profile,
        activate: Boolean = false,
        forcedPreset: com.neuromaniac.phantom.data.model.DevicePresetSpec? = null,
        forcedCarrier: com.neuromaniac.phantom.data.model.CarrierSpec? = null,
        forcedBundle: Map<String, String>? = null,
    ): Profile {
        val seed = System.nanoTime() xor profile.id
        val preset = forcedPreset ?: com.neuromaniac.phantom.data.model.RandomDevicePresets.pick(seed)
        val carrier = forcedCarrier ?: com.neuromaniac.phantom.data.model.CarrierProfiles.pick(seed xor 0x5A5A5A5AL)
        val bundle = forcedBundle ?: IdentifierValueGenerator.generateCoherentBundle(seed, preset, carrier)
        val preservedModeKeys = setOf(
            "storage_sandbox", "webview_shield", "proc_virtualize", "hide_root_apps", "hide_accounts", "sensor_noise", "video_codec_4k", "hide_vpn",
            "hide_wifi_scans", "spoof_locale_country", "spoof_gps_carrier",
        )
        val updatedRules = IdentifierCatalog.allItems.associate { item ->
            val prev = profile.identifierRules[item.key]
            val rule = when (prev) {
                IdentifierRuleType.REAL -> IdentifierRuleType.REAL
                IdentifierRuleType.RANDOM_PER_LAUNCH -> IdentifierRuleType.RANDOM_PER_LAUNCH
                null -> item.defaultRule
                else -> IdentifierRuleType.STATIC
            }
            item.key to rule
        }
        val updatedValues = IdentifierCatalog.allItems.associate { item ->
            val value = when {
                updatedRules[item.key] == IdentifierRuleType.REAL ->
                    profile.identifierValues[item.key].orEmpty()
                item.key in preservedModeKeys ->
                    profile.identifierValues[item.key]?.takeIf { it.isNotBlank() }
                        ?: bundle[item.key].orEmpty()
                else ->
                    bundle[item.key].orEmpty()
            }
            item.key to value
        }
        val entity = toEntity(profile).copy(
            identifierRules = encodeRules(updatedRules),
            identifierValues = encodeValues(updatedValues),
            customDeviceName = preset.model,
            customDeviceManufacturer = preset.manufacturer,
            archived = if (activate) false else profile.archived,
        )
        dao.update(entity)
        appPreferences.setActiveProfile(profile.appId, profile.id)
        if (activate) serviceConnection.requestScope(profile.appId)
        syncExport()
        return entity.toDomain()
    }

    suspend fun ensureAppProfile(appId: String): Profile {
        val existingList = observeForApp(appId).first()
        val activeId = appPreferences.activeProfileId(appId).first()
        val chosen = existingList.firstOrNull { !it.archived && it.id == activeId }
            ?: existingList.firstOrNull { !it.archived }
            ?: existingList.firstOrNull()
        if (chosen != null) {
            val missing = IdentifierCatalog.allItems.filter { chosen.identifierValues[it.key].isNullOrBlank() }
            if (missing.isEmpty()) return chosen
            val seed = System.nanoTime() xor chosen.id
            val preset = currentPresetFor(chosen, seed)
            val carrier = currentCarrierFor(chosen, seed)
            val updatedRules = chosen.identifierRules.toMutableMap()
            val updatedValues = chosen.identifierValues.toMutableMap()
            missing.forEach { item ->
                updatedRules.putIfAbsent(item.key, item.defaultRule)
                updatedValues[item.key] = IdentifierValueGenerator.generate(
                    item.key,
                    seed xor item.key.hashCode().toLong(),
                    preset = preset,
                    carrier = carrier,
                )
            }
            val entity = toEntity(chosen).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
                customDeviceName = chosen.customDeviceName ?: preset.model,
                customDeviceManufacturer = chosen.customDeviceManufacturer ?: preset.manufacturer,
            )
            dao.update(entity)
            syncExport()
            return entity.toDomain()
        }
        val template = DeviceTemplateCatalog.templates.first()
        val seed = System.nanoTime() xor appId.hashCode().toLong()
        val preset = com.neuromaniac.phantom.data.model.RandomDevicePresets.pick(seed)
        val carrier = com.neuromaniac.phantom.data.model.CarrierProfiles.pick(seed xor 0x5A5A5A5AL)
        val values = IdentifierValueGenerator.generateCoherentBundle(seed, preset, carrier)
        val id = dao.insert(
            ProfileEntity(
                name = appId,
                appId = appId,
                deviceTemplateId = template.id,
                profileMode = ProfileMode.ISOLATED.name,
                identifierRules = encodeRules(defaultRules()),
                identifierValues = encodeValues(values),
                createdAt = System.currentTimeMillis(),
                customDeviceName = preset.model,
                customDeviceManufacturer = preset.manufacturer,
                archived = true,
            ),
        )
        appPreferences.setActiveProfile(appId, id)
        syncExport()
        return dao.observeById(id).first()!!.toDomain()
    }

    suspend fun setAppSpoofEnabled(
        profile: Profile,
        enabled: Boolean,
        onScopeResult: (Boolean, String?) -> Unit = { _, _ -> },
    ) {
        dao.update(toEntity(profile).copy(archived = !enabled))
        appPreferences.setActiveProfile(profile.appId, profile.id)
        syncExport()
        if (enabled) {
            serviceConnection.requestScope(profile.appId, onScopeResult)
        }
    }

    suspend fun regenerateSingleValue(profile: Profile, key: String) {
        if (key !in IdentifierCatalog.allowedKeys) return
        val seed = System.nanoTime() xor profile.id xor key.hashCode().toLong()
        val preset = currentPresetFor(profile, seed)
        val carrier = currentCarrierFor(profile, seed)
        val newValue = IdentifierValueGenerator.generate(key, seed, preset = preset, carrier = carrier)
        val updatedRules = profile.identifierRules.toMutableMap().apply { put(key, IdentifierRuleType.STATIC) }
        val updatedValues = profile.identifierValues.toMutableMap().apply { put(key, newValue) }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun toggleFieldEnabled(profile: Profile, key: String, enabled: Boolean) {
        if (key !in IdentifierCatalog.allowedKeys) return
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        if (!enabled) {
            updatedRules[key] = IdentifierRuleType.REAL
        } else {
            val currentRule = updatedRules[key]
            updatedRules[key] = if (currentRule == IdentifierRuleType.CUSTOM || currentRule == IdentifierRuleType.RANDOM_PER_LAUNCH) {
                currentRule
            } else {
                IdentifierRuleType.STATIC
            }
            if (updatedValues[key].isNullOrBlank()) {
                val seed = System.nanoTime() xor profile.id xor key.hashCode().toLong()
                updatedValues[key] = IdentifierValueGenerator.generate(key, seed)
            }
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun toggleFieldRandomMode(profile: Profile, key: String) {
        if (key !in IdentifierCatalog.allowedKeys) return
        val currentRule = profile.identifierRules[key] ?: IdentifierRuleType.STATIC
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        if (currentRule == IdentifierRuleType.RANDOM_PER_LAUNCH) {
            updatedRules[key] = IdentifierRuleType.STATIC
            if (updatedValues[key].isNullOrBlank()) {
                val seed = System.nanoTime() xor profile.id xor key.hashCode().toLong()
                updatedValues[key] = IdentifierValueGenerator.generate(key, seed)
            }
        } else {
            updatedRules[key] = IdentifierRuleType.RANDOM_PER_LAUNCH
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun setAllFieldsEnabled(profile: Profile, enabled: Boolean) {
        if (!enabled) {
            setAllIdentifierRules(profile, IdentifierRuleType.REAL)
            return
        }
        val seed = System.nanoTime() xor profile.id
        val preset = com.neuromaniac.phantom.data.model.RandomDevicePresets.pick(seed)
        val updatedRules = IdentifierCatalog.allItems.associate { item ->
            val prev = profile.identifierRules[item.key]
            val target = if (prev != null && prev != IdentifierRuleType.REAL) prev else IdentifierRuleType.STATIC
            item.key to target
        }
        val updatedValues = profile.identifierValues.toMutableMap()
        IdentifierCatalog.allItems.forEach { item ->
            if (updatedValues[item.key].isNullOrBlank()) {
                updatedValues[item.key] = IdentifierValueGenerator.generate(item.key, seed xor item.key.hashCode().toLong(), preset)
            }
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun applyDevicePreset(profile: Profile, preset: com.neuromaniac.phantom.data.model.DevicePresetSpec) {
        val seed = System.nanoTime() xor profile.id
        val presetKeys = listOf(
            "build_model", "build_brand", "build_manufacturer", "build_device",
            "build_product", "build_fingerprint", "build_hardware", "build_board",
            "gl_vendor", "gl_renderer", "user_agent", "bt_name", "bt_mac",
            "ram_mb", "storage_gb", "imei",
        )
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        presetKeys.forEach { key ->
            val keepReal = key in setOf("imei", "bt_mac", "bt_name") &&
                profile.identifierRules[key] == IdentifierRuleType.REAL
            if (!keepReal) {
                updatedRules[key] = IdentifierRuleType.STATIC
                updatedValues[key] = IdentifierValueGenerator.generate(
                    key,
                    seed xor key.hashCode().toLong(),
                    preset = preset,
                )
            }
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
                customDeviceName = preset.model,
                customDeviceManufacturer = preset.manufacturer,
            ),
        )
        syncExport()
    }

    suspend fun applyCarrierPreset(
        profile: Profile,
        carrier: com.neuromaniac.phantom.data.model.CarrierSpec,
        syncTimezone: Boolean = true,
    ) {
        val seed = System.nanoTime() xor profile.id xor carrier.opCode.hashCode().toLong()
        val includeTz = syncTimezone && profile.identifierRules["timezone_id"] != IdentifierRuleType.REAL
        val bundle = IdentifierValueGenerator.generateCarrierBundle(seed, carrier, includeTimezone = includeTz)
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        bundle.forEach { (key, value) ->
            updatedRules[key] = IdentifierRuleType.STATIC
            updatedValues[key] = value
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun fixConsistency(profile: Profile): com.neuromaniac.phantom.data.model.CarrierSpec {
        val seed = System.nanoTime() xor profile.id
        val preset = currentPresetFor(profile, seed)
        val carrier = currentCarrierFor(profile, seed)
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        val carrierBundle = IdentifierValueGenerator.generateCarrierBundle(
            seed = seed,
            carrier = carrier,
            includeTimezone = updatedRules["timezone_id"] != IdentifierRuleType.REAL,
        )
        carrierBundle.forEach { (key, value) ->
            if (updatedRules[key] != IdentifierRuleType.REAL) {
                updatedRules[key] = IdentifierRuleType.STATIC
                updatedValues[key] = value
            }
        }
        if (updatedRules["imei"] != IdentifierRuleType.REAL) {
            val imei = updatedValues["imei"].orEmpty()
            val imeiBad = imei.length != 15 ||
                !com.neuromaniac.phantom.data.model.CarrierProfiles.isValidLuhn(imei) ||
                (!imei.startsWith("35") && !imei.startsWith("86"))
            if (imeiBad) {
                updatedValues["imei"] = IdentifierValueGenerator.generate("imei", seed xor "imei".hashCode().toLong(), preset = preset)
            }
        }
        val model = updatedValues["build_model"].orEmpty().ifBlank { preset.model }
        val btName = updatedValues["bt_name"].orEmpty()
        if (updatedRules["bt_name"] != IdentifierRuleType.REAL && !btName.contains(model, ignoreCase = true)) {
            val suffix = (0..0xFFFF).random().toString(16).uppercase().padStart(4, '0')
            updatedValues["bt_name"] = "$model ($suffix)"
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
        return carrier
    }

    suspend fun regenerateNetworkGroup(profile: Profile) {
        val seed = System.nanoTime() xor profile.id
        val manufacturer = profile.customDeviceManufacturer ?: profile.identifierValues["build_manufacturer"]
        val bundle = IdentifierValueGenerator.generateNetworkBundle(seed, manufacturer)
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        bundle.forEach { (key, value) ->
            if (updatedRules[key] != IdentifierRuleType.REAL) {
                updatedRules[key] = IdentifierRuleType.STATIC
                updatedValues[key] = value
            }
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun regenerateIdsGroup(profile: Profile) {
        val seed = System.nanoTime() xor profile.id
        val bundle = IdentifierValueGenerator.generateIdsBundle(seed)
        val updatedRules = profile.identifierRules.toMutableMap()
        val updatedValues = profile.identifierValues.toMutableMap()
        bundle.forEach { (key, value) ->
            if (updatedRules[key] != IdentifierRuleType.REAL) {
                updatedRules[key] = IdentifierRuleType.STATIC
                updatedValues[key] = value
            }
        }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    private fun currentPresetFor(
        profile: Profile,
        fallbackSeed: Long,
    ): com.neuromaniac.phantom.data.model.DevicePresetSpec {
        val model = profile.customDeviceName ?: profile.identifierValues["build_model"]
        return com.neuromaniac.phantom.data.model.RandomDevicePresets.presets
            .firstOrNull { it.model.equals(model, ignoreCase = true) }
            ?: com.neuromaniac.phantom.data.model.RandomDevicePresets.pick(fallbackSeed)
    }

    private fun currentCarrierFor(
        profile: Profile,
        fallbackSeed: Long,
    ): com.neuromaniac.phantom.data.model.CarrierSpec {
        val simOp = profile.identifierValues["sim_operator"]
        val netOp = profile.identifierValues["network_operator"]
        return com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(simOp)
            ?: com.neuromaniac.phantom.data.model.CarrierProfiles.byOpCode(netOp)
            ?: com.neuromaniac.phantom.data.model.CarrierProfiles.carriers.first()
    }

    suspend fun applySlotIdentity(profile: Profile, rulesRaw: String, valuesRaw: String, model: String?, manufacturer: String?) {
        val decodedRules = decodeRules(rulesRaw).ifEmpty { profile.identifierRules }
        val decodedValues = decodeValues(valuesRaw)
        dao.update(
            toEntity(profile).copy(
                archived = false,
                identifierRules = encodeRules(decodedRules),
                identifierValues = encodeValues(decodedValues),
                customDeviceName = model ?: profile.customDeviceName,
                customDeviceManufacturer = manufacturer ?: profile.customDeviceManufacturer,
            ),
        )
        syncExport()
    }

    fun exportSlotIdentityPair(profile: Profile): Pair<String, String> =
        encodeRules(profile.identifierRules) to encodeValues(profile.identifierValues)

    suspend fun updateIdentifierValue(profile: Profile, key: String, value: String) {
        if (key !in IdentifierCatalog.allowedKeys) return
        val updatedRules = profile.identifierRules.toMutableMap().apply { put(key, IdentifierRuleType.STATIC) }
        val updatedValues = profile.identifierValues.toMutableMap().apply { put(key, value) }
        dao.update(
            toEntity(profile).copy(
                identifierRules = encodeRules(updatedRules),
                identifierValues = encodeValues(updatedValues),
            ),
        )
        syncExport()
    }

    suspend fun setSkipLaunchConfirmation(profile: Profile, skip: Boolean) {
        dao.update(toEntity(profile).copy(skipLaunchConfirmation = skip))
        syncExport()
    }

    suspend fun setArchived(profile: Profile, archived: Boolean) {
        dao.update(toEntity(profile).copy(archived = archived))
        syncExport()
    }

    suspend fun setTagColor(profile: Profile, color: ProfileTagColor?) {
        dao.update(toEntity(profile).copy(tagColor = color?.name))
    }

    suspend fun setNotes(profile: Profile, notes: String?) {
        dao.update(toEntity(profile).copy(notes = notes?.takeIf { it.isNotBlank() }))
    }

    suspend fun delete(profile: Profile) {
        dao.delete(toEntity(profile))
        syncExport()
    }

    suspend fun setActiveProfile(profile: Profile) {
        appPreferences.setActiveProfile(profile.appId, profile.id)
        syncExport()
    }

    suspend fun resync() = syncExport()

    private fun toEntity(profile: Profile): ProfileEntity = ProfileEntity(
        id = profile.id,
        name = profile.name,
        appId = profile.appId,
        deviceTemplateId = profile.deviceTemplateId,
        profileMode = profile.profileMode.name,
        identifierRules = encodeRules(profile.identifierRules.filterKeys { it in IdentifierCatalog.allowedKeys }),
        createdAt = profile.createdAt,
        customDeviceName = profile.customDeviceName,
        customDeviceManufacturer = profile.customDeviceManufacturer,
        skipLaunchConfirmation = profile.skipLaunchConfirmation,
        identifierValues = encodeValues(profile.identifierValues),
        archived = profile.archived,
        tagColor = profile.tagColor?.name,
        notes = profile.notes,
    )

    suspend fun exportToJson(): String {
        val array = JSONArray()
        observeAll().first().forEach { profile ->
            array.put(
                JSONObject().apply {
                    put("id", profile.id)
                    put("name", profile.name)
                    put("appId", profile.appId)
                    put("deviceTemplateId", profile.deviceTemplateId)
                    put("identifierRules", encodeRules(profile.identifierRules))
                    put("identifierValues", encodeValues(profile.identifierValues))
                    put("createdAt", profile.createdAt)
                    put("customDeviceName", profile.customDeviceName)
                    put("customDeviceManufacturer", profile.customDeviceManufacturer)
                    put("skipLaunchConfirmation", profile.skipLaunchConfirmation)
                    put("archived", profile.archived)
                    put("tagColor", profile.tagColor?.name)
                    put("notes", profile.notes)
                },
            )
        }
        return JSONObject().put("profiles", array).toString()
    }

    suspend fun importFromJson(json: String): Int {
        val root = JSONObject(json)
        val array = root.optJSONArray("profiles") ?: return 0
        val parsed = ArrayList<ProfileEntity>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            parsed += ProfileEntity(
                name = obj.getString("name"),
                appId = obj.getString("appId"),
                deviceTemplateId = obj.getString("deviceTemplateId"),
                profileMode = obj.optString("profileMode", ProfileMode.ISOLATED.name),
                identifierRules = encodeRules(decodeRules(obj.optString("identifierRules", ""))),
                identifierValues = encodeValues(decodeValues(obj.optString("identifierValues", ""))),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                customDeviceName = obj.takeIf { it.has("customDeviceName") && !it.isNull("customDeviceName") }?.getString("customDeviceName"),
                customDeviceManufacturer = obj.takeIf { it.has("customDeviceManufacturer") && !it.isNull("customDeviceManufacturer") }?.getString("customDeviceManufacturer"),
                skipLaunchConfirmation = obj.optBoolean("skipLaunchConfirmation", false),
                archived = obj.optBoolean("archived", false),
                tagColor = obj.takeIf { it.has("tagColor") && !it.isNull("tagColor") }?.getString("tagColor"),
                notes = obj.takeIf { it.has("notes") && !it.isNull("notes") }?.getString("notes"),
            )
        }
        if (parsed.isEmpty()) return 0
        database.runInTransaction {
            kotlinx.coroutines.runBlocking {
                parsed.forEach { dao.insert(it) }
            }
        }
        syncExport()
        return parsed.size
    }

    suspend fun backfillMissingStaticValues() {
        val profiles = observeAll().first()
        var changed = false
        profiles.forEach { profile ->
            val missingKeys = profile.identifierRules
                .filterValues { it == IdentifierRuleType.STATIC }
                .keys
                .filter { it in IdentifierCatalog.allowedKeys && profile.identifierValues[it].isNullOrBlank() }
            if (missingKeys.isEmpty()) return@forEach
            val updatedValues = profile.identifierValues.toMutableMap()
            missingKeys.forEach { key ->
                updatedValues[key] = IdentifierValueGenerator.generate(key, IdentifierValueGenerator.seedFor(profile.id, key))
            }
            dao.update(toEntity(profile).copy(identifierValues = encodeValues(updatedValues)))
            changed = true
        }
        if (changed) syncExport()
    }

    suspend fun fixTemplateMismatchedValues() {
        val profiles = observeAll().first()
        var changed = false
        profiles.forEach { profile ->
            val expected = templateValues(profile.deviceTemplateId, profile.customDeviceName, profile.customDeviceManufacturer)
            val toFix = expected.filter { (key, _) ->
                profile.identifierRules[key] == IdentifierRuleType.STATIC && profile.identifierValues[key].isNullOrBlank()
            }
            if (toFix.isEmpty()) return@forEach
            val updatedValues = profile.identifierValues.toMutableMap().apply { putAll(toFix) }
            dao.update(toEntity(profile).copy(identifierValues = encodeValues(updatedValues)))
            changed = true
        }
        if (changed) syncExport()
    }

    suspend fun profileBelongsToApp(profileId: Long, appId: String): Boolean =
        dao.findAppId(profileId) == appId

    private suspend fun syncExport() {
        val profiles = observeAll().first()
        val activeByApp = profiles.map { it.appId }.distinct().associateWith { appPreferences.activeProfileId(it).first() }
            .mapNotNull { (appId, id) -> if (id != null) appId to id else null }.toMap()
        val customHooksJson = appPreferences.customHooksJson.first()
        XposedConfigExporter.export(serviceConnection, profiles, activeByApp, customHooksJson)
    }

    companion object {
        val NON_RANDOMIZABLE_MODE_KEYS: Set<String> = setOf(
            "storage_sandbox",
            "webview_shield",
            "proc_virtualize",
            "hide_root_apps",
            "hide_accounts",
            "sensor_noise",
            "video_codec_4k",
            "hide_vpn",
            "hide_wifi_scans",
            "spoof_locale_country",
            "spoof_gps_carrier",
        )
    }
}
