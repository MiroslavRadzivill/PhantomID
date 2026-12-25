package com.neuromaniac.phantom.data.causal

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CausalBusResult(
    val rankedClues: List<RankedCausalClue>,
    val reachableSources: List<String>,
    val unavailableSources: List<String>,
    val checkedAtMs: Long,
)

/**
 * On-tap reader for Read-Only Causal Bus v1. Performs zero background work and
 * gracefully degrades when partner apps are uninstalled or deny access.
 */
object CausalBusClient {
    suspend fun queryAll(
        context: Context,
        packageName: String,
        localExtras: List<CausalClue> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): CausalBusResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val reports = mutableListOf<CausalReport>()
        val reachable = mutableListOf<String>()
        val unavailable = mutableListOf<String>()

        for (endpoint in CausalBusContract.endpoints) {
            val uri = Uri.parse("content://${endpoint.authority}")
            val bundle = runCatching {
                resolver.call(uri, CausalBusContract.METHOD_QUERY_V1, packageName, null)
            }.getOrNull()
            val raw = bundle?.getString(CausalBusContract.EXTRA_JSON)
            val report = CausalBusContract.decode(raw, expectedSource = endpoint.source)
            if (report != null) {
                reachable += endpoint.label
                reports += if (endpoint.source == CausalBusContract.SOURCE_PHANTOM_ID && localExtras.isNotEmpty()) {
                    report.copy(clues = (localExtras + report.clues).distinctBy { it.code })
                } else {
                    report
                }
            } else {
                unavailable += endpoint.label
                if (endpoint.source == CausalBusContract.SOURCE_PHANTOM_ID && localExtras.isNotEmpty()) {
                    reports += CausalReport(
                        source = CausalBusContract.SOURCE_PHANTOM_ID,
                        packageName = packageName,
                        generatedAtMs = nowMs,
                        clues = localExtras,
                    )
                }
            }
        }

        CausalBusResult(
            rankedClues = CausalCorrelator.rank(reports, nowMs),
            reachableSources = reachable,
            unavailableSources = unavailable,
            checkedAtMs = nowMs,
        )
    }
}
