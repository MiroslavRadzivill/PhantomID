package com.neuromaniac.phantom.data

import org.json.JSONObject

/**
 * Pure-JVM codec and validation helpers for session slot metadata and SHA-256 manifests.
 */
object SlotMetaCodec {
    private val validPackageRegex = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)*$")
    private val validSlotRegex = Regex("^[a-zA-Z0-9_-]{1,32}$")
    private val sha256HexRegex = Regex("^[a-f0-9]{64}$")

    fun isValidPackageName(packageName: String): Boolean = validPackageRegex.matches(packageName)

    fun isValidSlotId(slotId: String): Boolean = validSlotRegex.matches(slotId)

    fun encode(
        slotId: String,
        title: String,
        modelLabel: String,
        savedAtMs: Long,
        rulesEncoded: String,
        valuesJson: String,
        deviceModel: String?,
        deviceManufacturer: String?,
    ): String = JSONObject().apply {
        put("slotId", slotId)
        put("title", title)
        put("modelLabel", modelLabel)
        put("savedAtMs", savedAtMs)
        put("rules", rulesEncoded)
        put("values", valuesJson)
        put("deviceModel", deviceModel ?: "")
        put("deviceManufacturer", deviceManufacturer ?: "")
    }.toString()

    fun parse(jsonStr: String, sizeBytes: Long): SessionSlotInfo? = runCatching {
        val obj = JSONObject(jsonStr.trim())
        val slotId = obj.getString("slotId")
        if (!isValidSlotId(slotId)) return null
        val rawTitle = obj.optString("title", "").trim()
        SessionSlotInfo(
            slotId = slotId,
            title = rawTitle.ifBlank { slotId },
            modelLabel = obj.optString("modelLabel", ""),
            savedAtMs = obj.optLong("savedAtMs", 0L),
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            rulesEncoded = obj.optString("rules", ""),
            valuesJson = obj.optString("values", "{}"),
            deviceModel = obj.optString("deviceModel").takeIf { it.isNotBlank() },
            deviceManufacturer = obj.optString("deviceManufacturer").takeIf { it.isNotBlank() },
        )
    }.getOrNull()

    /**
     * Extracts a normalized lowercase 64-char SHA-256 digest from either raw hex or `sha256sum` output.
     */
    fun extractSha256(raw: String): String? {
        val token = raw.trim().split(Regex("\\s+")).firstOrNull()?.lowercase().orEmpty()
        return token.takeIf { sha256HexRegex.matches(it) }
    }

    fun sha256Matches(expectedRaw: String, actualRaw: String): Boolean {
        val expected = extractSha256(expectedRaw) ?: return false
        val actual = extractSha256(actualRaw) ?: return false
        return expected == actual
    }
}
