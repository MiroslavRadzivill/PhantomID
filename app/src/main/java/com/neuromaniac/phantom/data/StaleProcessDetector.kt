package com.neuromaniac.phantom.data

sealed class ProcessSyncState {
    data object Checking : ProcessSyncState()

    data class Unavailable(val reason: String) : ProcessSyncState()

    data class IncompleteRestore(val runningProcessCount: Int) : ProcessSyncState()

    data class NotRunning(
        val exportedAtMs: Long?,
        val configVersion: Long?,
    ) : ProcessSyncState()

    data class Fresh(
        val processCount: Int,
        val newestStartMs: Long,
        val exportedAtMs: Long?,
        val configVersion: Long?,
    ) : ProcessSyncState()

    data class Stale(
        val staleCount: Int,
        val totalCount: Int,
        val oldestStartMs: Long,
        val ageBehindMs: Long,
        val exportedAtMs: Long?,
        val configVersion: Long?,
    ) : ProcessSyncState()
}

data class ProcSnapshot(
    val rootAvailable: Boolean,
    val incompleteRestore: Boolean,
    val btimeSec: Long?,
    val clockTicksPerSec: Long,
    val statLines: List<String>,
)

/**
 * Pure-JVM parser and evaluator for comparing target process start times
 * (`/proc/<pid>/stat` field 22 + `/proc/stat` `btime`) against exported config timestamps.
 */
object StaleProcessDetector {
    const val MARKER_OK = "__PHANTOM_OK__"
    const val MARKER_INCOMPLETE = "__PHANTOM_INCOMPLETE__"
    const val MARKER_BTIME = "__PHANTOM_BTIME__"
    const val MARKER_CLK = "__PHANTOM_CLK__"
    const val MARKER_STAT = "__PHANTOM_STAT__"

    private const val DEFAULT_CLK_TCK = 100L
    // Linux proc(5): after ") " (field 2), field 3 (state) is index 0, so field 22 (starttime) is index 19.
    private const val STARTTIME_INDEX_AFTER_COMM = 19

    fun parseBtimeSec(text: String): Long? {
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("btime ")) {
                return trimmed.removePrefix("btime ").trim().toLongOrNull()?.takeIf { it > 0L }
            }
        }
        return null
    }

    fun parseClockTicks(text: String): Long =
        text.trim().toLongOrNull()?.takeIf { it in 1L..10_000L } ?: DEFAULT_CLK_TCK

    /**
     * Parses a single `/proc/<pid>/stat` line into wall-clock start time in epoch milliseconds.
     * Uses `lastIndexOf(')')` so process comm names containing spaces or parentheses parse accurately.
     */
    fun parseProcessStartTimeMs(
        procPidStatLine: String,
        btimeSec: Long,
        clockTicksPerSec: Long = DEFAULT_CLK_TCK,
    ): Long? {
        if (btimeSec <= 0L || clockTicksPerSec <= 0L) return null
        val closeParen = procPidStatLine.lastIndexOf(')')
        if (closeParen < 0 || closeParen + 2 >= procPidStatLine.length) return null
        val rest = procPidStatLine.substring(closeParen + 1).trim()
        val fields = rest.split(Regex("\\s+"))
        if (fields.size <= STARTTIME_INDEX_AFTER_COMM) return null
        val startTicks = fields[STARTTIME_INDEX_AFTER_COMM].toLongOrNull() ?: return null
        if (startTicks < 0L) return null
        return btimeSec * 1_000L + (startTicks * 1_000L) / clockTicksPerSec
    }

    fun parseShellOutput(stdout: String): ProcSnapshot {
        var rootOk = false
        var incomplete = false
        var btimeSec: Long? = null
        var clk = DEFAULT_CLK_TCK
        val stats = mutableListOf<String>()

        for (rawLine in stdout.lineSequence()) {
            val line = rawLine.trim()
            when {
                line == MARKER_OK -> rootOk = true
                line == MARKER_INCOMPLETE -> incomplete = true
                line.startsWith("$MARKER_BTIME ") -> {
                    btimeSec = line.removePrefix("$MARKER_BTIME ").trim().toLongOrNull()?.takeIf { it > 0L }
                }
                line.startsWith("$MARKER_CLK ") -> {
                    clk = parseClockTicks(line.removePrefix("$MARKER_CLK "))
                }
                line.startsWith("$MARKER_STAT ") -> {
                    val stat = line.removePrefix("$MARKER_STAT ").trim()
                    if (stat.isNotEmpty()) stats.add(stat)
                }
            }
        }
        return ProcSnapshot(
            rootAvailable = rootOk,
            incompleteRestore = incomplete,
            btimeSec = btimeSec,
            clockTicksPerSec = clk,
            statLines = stats,
        )
    }

    fun evaluate(
        snapshot: ProcSnapshot,
        exportedAtMs: Long?,
        configVersion: Long?,
        nowMs: Long = System.currentTimeMillis(),
    ): ProcessSyncState {
        if (!snapshot.rootAvailable) {
            return ProcessSyncState.Unavailable("Root недоступен")
        }
        val btime = snapshot.btimeSec
        val startTimes = if (btime != null) {
            snapshot.statLines.mapNotNull { parseProcessStartTimeMs(it, btime, snapshot.clockTicksPerSec) }
        } else {
            emptyList()
        }

        if (snapshot.incompleteRestore) {
            return ProcessSyncState.IncompleteRestore(runningProcessCount = startTimes.size)
        }

        if (snapshot.statLines.isEmpty()) {
            return ProcessSyncState.NotRunning(exportedAtMs = exportedAtMs, configVersion = configVersion)
        }

        if (startTimes.isEmpty()) {
            return ProcessSyncState.Unavailable("Не удалось прочитать /proc/<pid>/stat")
        }

        if (exportedAtMs == null || exportedAtMs <= 0L) {
            return ProcessSyncState.Fresh(
                processCount = startTimes.size,
                newestStartMs = startTimes.max(),
                exportedAtMs = exportedAtMs,
                configVersion = configVersion,
            )
        }

        val staleStarts = startTimes.filter { it < exportedAtMs }
        return if (staleStarts.isNotEmpty()) {
            val oldest = staleStarts.min()
            ProcessSyncState.Stale(
                staleCount = staleStarts.size,
                totalCount = startTimes.size,
                oldestStartMs = oldest,
                ageBehindMs = (nowMs - oldest).coerceAtLeast(0L),
                exportedAtMs = exportedAtMs,
                configVersion = configVersion,
            )
        } else {
            ProcessSyncState.Fresh(
                processCount = startTimes.size,
                newestStartMs = startTimes.max(),
                exportedAtMs = exportedAtMs,
                configVersion = configVersion,
            )
        }
    }

    fun formatAgeShort(ageMs: Long): String {
        val totalMin = (ageMs / 60_000L).coerceAtLeast(0L)
        if (totalMin < 1L) return "<1 мин"
        if (totalMin < 60L) return "$totalMin мин"
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        if (hours < 24L) {
            return if (mins == 0L) "$hours ч" else "$hours ч $mins мин"
        }
        val days = hours / 24L
        val remHours = hours % 24L
        return if (remHours == 0L) "$days д" else "$days д $remHours ч"
    }
}
