package com.neuromaniac.phantom.data

import org.json.JSONObject

/**
 * Pure-JVM codec and validation helpers for session slot metadata and SHA-256 manifests.
 */
object SlotMetaCodec {
    const val STORAGE_FAST = "fast"
    const val STORAGE_TAR = "tar"
    const val STORAGE_HYBRID = "hybrid"
    const val STORAGE_CLEAN = "clean"
    const val STORAGE_MISSING = "missing"

    private val validPackageRegex = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)*$")
    private val validSlotRegex = Regex("^[a-zA-Z0-9_-]{1,32}$")
    private val sha256HexRegex = Regex("^[a-f0-9]{64}$")
    private val badgePalette = intArrayOf(
        0xFF3B82F6.toInt(),
        0xFF10B981.toInt(),
        0xFFEF4444.toInt(),
        0xFFF59E0B.toInt(),
        0xFF8B5CF6.toInt(),
        0xFF06B6D4.toInt(),
        0xFFEC4899.toInt(),
    )

    fun isValidPackageName(packageName: String): Boolean = validPackageRegex.matches(packageName)

    fun isValidSlotId(slotId: String): Boolean = validSlotRegex.matches(slotId)

    fun normalizeStorageMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
        STORAGE_FAST -> STORAGE_FAST
        STORAGE_HYBRID -> STORAGE_HYBRID
        STORAGE_CLEAN -> STORAGE_CLEAN
        STORAGE_MISSING -> STORAGE_MISSING
        else -> STORAGE_TAR
    }

    fun pickBadgeColor(slotId: String): Int {
        val idx = (slotId.hashCode() and 0x7FFFFFFF) % badgePalette.size
        return badgePalette[idx]
    }

    fun pickDistinctBadgeColor(existingColors: Collection<Int>, slotId: String): Int {
        val counts = badgePalette.associateWith { color -> existingColors.count { it == color } }
        val minCount = counts.values.minOrNull() ?: 0
        val candidates = badgePalette.filter { (counts[it] ?: 0) == minCount }
        val idx = (slotId.hashCode() and 0x7FFFFFFF) % candidates.size
        return candidates[idx]
    }

    fun encode(
        slotId: String,
        title: String,
        modelLabel: String,
        savedAtMs: Long,
        rulesEncoded: String,
        valuesJson: String,
        deviceModel: String?,
        deviceManufacturer: String?,
        storageMode: String = STORAGE_TAR,
        badgeColor: Int? = null,
    ): String = JSONObject().apply {
        put("slotId", slotId)
        put("title", title)
        put("modelLabel", modelLabel)
        put("savedAtMs", savedAtMs)
        put("rules", rulesEncoded)
        put("values", valuesJson)
        put("deviceModel", deviceModel ?: "")
        put("deviceManufacturer", deviceManufacturer ?: "")
        put("storageMode", normalizeStorageMode(storageMode))
        if (badgeColor != null) {
            put("badgeColor", badgeColor)
        }
    }.toString()

    fun parse(jsonStr: String, sizeBytes: Long): SessionSlotInfo? = runCatching {
        val obj = JSONObject(jsonStr.trim())
        val slotId = obj.getString("slotId")
        if (!isValidSlotId(slotId)) return null
        val rawTitle = obj.optString("title", "").trim()
        val badgeColor = if (obj.has("badgeColor") && !obj.isNull("badgeColor")) {
            obj.optInt("badgeColor")
        } else {
            null
        }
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
            storageMode = normalizeStorageMode(obj.optString("storageMode", STORAGE_TAR)),
            badgeColor = badgeColor,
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
