package com.neuromaniac.phantom.xposed

import com.neuromaniac.phantom.data.model.CustomHookValidator
import com.neuromaniac.phantom.data.model.DeviceTemplateCatalog
import com.neuromaniac.phantom.data.model.IdentifierCatalog
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.repository.selectActiveOrFallback
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

object XposedConfigExporter {
    const val PREFS_GROUP = "xposed_config"
    const val KEY_CONFIG = "config_json"
    const val KEY_GLOBAL_SETTINGS = "__privacy_kit_settings__"
    const val KEY_CUSTOM_HOOKS = "customHooks"
    const val KEY_EXPORTED_AT_MS = "exportedAtMs"
    const val KEY_CONFIG_VERSION = "configVersion"
    const val KEY_PAYLOAD_HASH = "payloadHash"

    data class Snapshot(
        val serviceConnected: Boolean,
        val exportedAppIds: Set<String>?,
        val scopedAppIds: Set<String>?,
        val error: String? = null,
    )

    data class AppExportMeta(
        val exportedAtMs: Long,
        val configVersion: Long,
    )

    fun export(
        serviceConnection: XposedServiceConnection,
        profiles: List<Profile>,
        activeProfileByApp: Map<String, Long>,
        customHooksJson: String = "[]",
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val service = serviceConnection.service ?: return
        val prefs = service.getRemotePreferences(PREFS_GROUP)
        val previousRoot = runCatching {
            prefs.getString(KEY_CONFIG, null)?.let { JSONObject(it) }
        }.getOrNull()

        val root = JSONObject()
        profiles.groupBy { it.appId }.forEach { (appId, appProfiles) ->
            val profile = selectActiveOrFallback(appProfiles, activeProfileByApp[appId]) ?: return@forEach
            val json = mergeExportMeta(
                appId = appId,
                profileJson = profileToJson(profile),
                previousRoot = previousRoot,
                nowMs = nowMs,
            )
            root.put(appId, json)
        }
        val customHooks = CustomHookValidator.parseValidatedArray(customHooksJson)
        root.put(KEY_GLOBAL_SETTINGS, JSONObject().put(KEY_CUSTOM_HOOKS, customHooks))
        prefs.edit().putString(KEY_CONFIG, root.toString()).apply()
    }

    fun snapshot(serviceConnection: XposedServiceConnection): Snapshot {
        val service = serviceConnection.service ?: return Snapshot(false, null, null)
        val scopedAppIds = runCatching { service.scope.toSet() }.getOrNull()
        val rawConfig = runCatching {
            service.getRemotePreferences(PREFS_GROUP).getString(KEY_CONFIG, null)
        }.getOrElse { error ->
            return Snapshot(true, null, scopedAppIds, error.message)
        }
        val exportedAppIds = rawConfig?.let { raw ->
            runCatching {
                val root = JSONObject(raw)
                root.keys().asSequence().filterNot { it == KEY_GLOBAL_SETTINGS }.toSet()
            }.getOrElse { error ->
                return Snapshot(true, null, scopedAppIds, error.message)
            }
        } ?: emptySet()
        return Snapshot(true, exportedAppIds, scopedAppIds)
    }

    fun appExportMeta(serviceConnection: XposedServiceConnection, appId: String): AppExportMeta? {
        val service = serviceConnection.service ?: return null
        val rawConfig = runCatching {
            service.getRemotePreferences(PREFS_GROUP).getString(KEY_CONFIG, null)
        }.getOrNull()
        return readAppExportMeta(rawConfig, appId)
    }

    internal fun readAppExportMeta(rawConfig: String?, appId: String): AppExportMeta? {
        if (rawConfig.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(rawConfig).optJSONObject(appId) ?: return@runCatching null
            val ts = obj.optLong(KEY_EXPORTED_AT_MS, 0L)
            val ver = obj.optLong(KEY_CONFIG_VERSION, 0L)
            if (ts <= 0L) null else AppExportMeta(exportedAtMs = ts, configVersion = ver.coerceAtLeast(1L))
        }.getOrNull()
    }

    internal fun mergeExportMeta(
        appId: String,
        profileJson: JSONObject,
        previousRoot: JSONObject?,
        nowMs: Long,
    ): JSONObject {
        val payloadHash = computePayloadHash(profileJson)
        val prev = previousRoot?.optJSONObject(appId)
        val prevHash = prev?.optString(KEY_PAYLOAD_HASH, "").orEmpty()
        val prevTs = prev?.optLong(KEY_EXPORTED_AT_MS, 0L) ?: 0L
        val prevVer = prev?.optLong(KEY_CONFIG_VERSION, 0L) ?: 0L

        if (prev != null && prevHash == payloadHash && prevTs > 0L) {
            profileJson.put(KEY_EXPORTED_AT_MS, prevTs)
            profileJson.put(KEY_CONFIG_VERSION, prevVer.coerceAtLeast(1L))
            profileJson.put(KEY_PAYLOAD_HASH, payloadHash)
        } else {
            profileJson.put(KEY_EXPORTED_AT_MS, nowMs)
            profileJson.put(KEY_CONFIG_VERSION, prevVer.coerceAtLeast(0L) + 1L)
            profileJson.put(KEY_PAYLOAD_HASH, payloadHash)
        }
        return profileJson
    }

    internal fun computePayloadHash(profileJson: JSONObject): String {
        val canonical = canonicalize(profileJson)
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun canonicalize(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> {
            val keys = value.keys().asSequence()
                .filterNot { it == KEY_EXPORTED_AT_MS || it == KEY_CONFIG_VERSION || it == KEY_PAYLOAD_HASH }
                .toList()
                .sorted()
            keys.joinToString(",", "{", "}") { k ->
                JSONObject.quote(k) + ":" + canonicalize(value.opt(k))
            }
        }
        is JSONArray -> {
            (0 until value.length()).joinToString(",", "[", "]") { i ->
                canonicalize(value.opt(i))
            }
        }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    internal fun profileToJson(profile: Profile): JSONObject {
        val template = DeviceTemplateCatalog.byId(profile.deviceTemplateId)
        val identifiers = JSONObject()
        profile.identifierRules
            .filterKeys { it in IdentifierCatalog.allowedKeys }
            .forEach { (key, rule) ->
                identifiers.put(
                    key,
                    JSONObject().apply {
                        put("rule", rule.name)
                        profile.identifierValues[key]?.let { put("value", it) }
                    },
                )
            }
        return JSONObject().apply {
            put("profileId", profile.id)
            put("deviceModel", profile.deviceModel(template.name))
            put("deviceManufacturer", profile.deviceManufacturer(template.manufacturer))
            put("identifiers", identifiers)
        }
    }
}
