package com.neuromaniac.phantom.data.causal

import org.json.JSONArray
import org.json.JSONObject

enum class CausalSeverity(val wire: String, val baseWeight: Int) {
    ERROR("error", 300),
    WARN("warn", 100),
    INFO("info", 20),
    ;

    companion object {
        fun fromWire(value: String?): CausalSeverity = when (value?.lowercase()) {
            "error" -> ERROR
            "warn", "warning" -> WARN
            else -> INFO
        }
    }
}

data class CausalClue(
    val code: String,
    val severity: CausalSeverity,
    val summary: String,
    val tsMs: Long,
)

data class CausalReport(
    val source: String,
    val packageName: String,
    val generatedAtMs: Long,
    val clues: List<CausalClue>,
    val schema: Int = CausalBusContract.SCHEMA_V1,
)

data class CausalProviderEndpoint(
    val source: String,
    val label: String,
    val authority: String,
)

data class RankedCausalClue(
    val source: String,
    val clue: CausalClue,
    val score: Int,
    val corroboratedBy: List<String>,
)

object CausalBusContract {
    const val SCHEMA_V1 = 1
    const val PERMISSION = "com.neuromaniac.permission.READ_CAUSAL_BUS"
    const val METHOD_QUERY_V1 = "causal.v1.query"
    const val EXTRA_JSON = "json"
    const val MAX_JSON_CHARS = 16_384
    const val MAX_CLUES_PER_SOURCE = 24
    const val MAX_SUMMARY_CHARS = 200
    const val MAX_CODE_CHARS = 64

    const val SOURCE_PHANTOM_ID = "phantom_id"
    const val SOURCE_PHANTOM_ROOT = "phantom_root"
    const val SOURCE_FAST_INSTALLER = "fast_installer"
    const val SOURCE_ADBLOCKER = "adblocker"

    val endpoints: List<CausalProviderEndpoint> = listOf(
        CausalProviderEndpoint(SOURCE_PHANTOM_ID, "PhantomID", "com.neuromaniac.phantom.causal"),
        CausalProviderEndpoint(SOURCE_PHANTOM_ROOT, "PhantomRoot", "df.root.causal"),
        CausalProviderEndpoint(SOURCE_FAST_INSTALLER, "FastInstaller", "com.custom.fastinstaller.causal"),
        CausalProviderEndpoint(SOURCE_ADBLOCKER, "ADBlocker", "li.mercury.adblocker.causal"),
    )

    fun encode(report: CausalReport): String {
        val cluesArray = JSONArray()
        report.clues.take(MAX_CLUES_PER_SOURCE).forEach { clue ->
            cluesArray.put(
                JSONObject()
                    .put("code", clue.code.trim().take(MAX_CODE_CHARS))
                    .put("severity", clue.severity.wire)
                    .put("summary", clue.summary.trim().take(MAX_SUMMARY_CHARS))
                    .put("tsMs", clue.tsMs.coerceAtLeast(0L)),
            )
        }
        return JSONObject()
            .put("schema", report.schema)
            .put("source", report.source.trim().take(32))
            .put("package", report.packageName.trim().take(128))
            .put("generatedAtMs", report.generatedAtMs.coerceAtLeast(0L))
            .put("clues", cluesArray)
            .toString()
    }

    fun decode(raw: String?, expectedSource: String? = null): CausalReport? {
        if (raw.isNullOrBlank() || raw.length > MAX_JSON_CHARS) return null
        return runCatching {
            val obj = JSONObject(raw)
            val schema = obj.optInt("schema", 0)
            if (schema != SCHEMA_V1) return@runCatching null
            val source = obj.optString("source", "").trim()
            if (source.isEmpty()) return@runCatching null
            if (expectedSource != null && source != expectedSource) return@runCatching null
            val pkg = obj.optString("package", "").trim()
            val generatedAtMs = obj.optLong("generatedAtMs", 0L).coerceAtLeast(0L)
            val arr = obj.optJSONArray("clues") ?: JSONArray()
            val clues = buildList {
                val limit = arr.length().coerceAtMost(MAX_CLUES_PER_SOURCE)
                for (i in 0 until limit) {
                    val item = arr.optJSONObject(i) ?: continue
                    val code = item.optString("code", "").trim().take(MAX_CODE_CHARS)
                    val summary = item.optString("summary", "").trim().take(MAX_SUMMARY_CHARS)
                    if (code.isEmpty() || summary.isEmpty()) continue
                    val severity = CausalSeverity.fromWire(item.optString("severity", "info"))
                    val tsMs = item.optLong("tsMs", 0L).coerceAtLeast(0L)
                    add(CausalClue(code = code, severity = severity, summary = summary, tsMs = tsMs))
                }
            }
            CausalReport(
                source = source,
                packageName = pkg,
                generatedAtMs = generatedAtMs,
                clues = clues,
                schema = schema,
            )
        }.getOrNull()
    }
}
