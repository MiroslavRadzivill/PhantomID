package com.neuromaniac.phantom.data.causal

import kotlin.math.abs

object CausalCorrelator {
    private const val FIFTEEN_MIN_MS = 15L * 60L * 1000L
    private const val ONE_HOUR_MS = 60L * 60L * 1000L
    private const val TWO_HOURS_MS = 2L * ONE_HOUR_MS
    private const val ONE_DAY_MS = 24L * ONE_HOUR_MS
    private const val CORROBORATION_BONUS = 30

    /**
     * Ranks clues collected across all participating apps by severity, recency,
     * and cross-app temporal corroboration (two+ distinct sources emitting warn/error
     * within one hour).
     */
    fun rank(
        reports: List<CausalReport>,
        nowMs: Long,
    ): List<RankedCausalClue> {
        val entries = reports.flatMap { report ->
            report.clues.map { clue -> report.source to clue }
        }
        val actionable = entries.filter { (_, clue) ->
            clue.severity != CausalSeverity.INFO && clue.tsMs > 0L
        }

        return entries.map { (source, clue) ->
            val corroboratedBy = if (clue.severity != CausalSeverity.INFO && clue.tsMs > 0L) {
                actionable
                    .asSequence()
                    .filter { (otherSource, otherClue) ->
                        otherSource != source && abs(otherClue.tsMs - clue.tsMs) <= ONE_HOUR_MS
                    }
                    .map { (otherSource, _) -> otherSource }
                    .distinct()
                    .sorted()
                    .toList()
            } else {
                emptyList()
            }
            val recencyBonus = recencyBonus(clue.tsMs, nowMs)
            val linkBonus = if (corroboratedBy.isNotEmpty()) CORROBORATION_BONUS else 0
            RankedCausalClue(
                source = source,
                clue = clue,
                score = clue.severity.baseWeight + recencyBonus + linkBonus,
                corroboratedBy = corroboratedBy,
            )
        }.sortedWith(
            compareByDescending<RankedCausalClue> { it.score }
                .thenByDescending { it.clue.tsMs }
                .thenBy { it.clue.code }
                .thenBy { it.source },
        )
    }

    private fun recencyBonus(tsMs: Long, nowMs: Long): Int {
        if (tsMs <= 0L || nowMs <= 0L) return 0
        val ageMs = (nowMs - tsMs).coerceAtLeast(0L)
        return when {
            ageMs <= FIFTEEN_MIN_MS -> 40
            ageMs <= TWO_HOURS_MS -> 20
            ageMs <= ONE_DAY_MS -> 10
            else -> 0
        }
    }
}
