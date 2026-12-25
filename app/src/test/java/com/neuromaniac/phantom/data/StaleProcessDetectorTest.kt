package com.neuromaniac.phantom.data

import com.neuromaniac.phantom.xposed.XposedConfigExporter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StaleProcessDetectorTest {

    @Test
    fun parsesStartTimeEvenWhenCommContainsSpacesAndParens() {
        val btime = 1_700_000_000L
        // Fields after ") ": 3=S, 4..21 (18 zeros), 22=starttime(50000 ticks -> +500s at 100 Hz)
        val after = "S " + (4..21).joinToString(" ") { "0" } + " 50000 100"
        val statLine = "12345 (my (weird) app) $after"
        val startMs = StaleProcessDetector.parseProcessStartTimeMs(statLine, btime, clockTicksPerSec = 100L)
        assertEquals((btime + 500L) * 1_000L, startMs)
    }

    @Test
    fun honorsCustomClockTicksPerSecond() {
        val btime = 1_700_000_000L
        val after = "R " + (4..21).joinToString(" ") { "0" } + " 1000 0"
        val statLine = "99 (app) $after"
        assertEquals((btime + 4L) * 1_000L, StaleProcessDetector.parseProcessStartTimeMs(statLine, btime, 250L))
    }

    @Test
    fun detectsStaleAndCountsMultipleSubprocesses() {
        val btime = 1_700_000_000L
        val lineOldMain = "100 (com.example) S " + (4..21).joinToString(" ") { "0" } + " 10000 0" // +100s
        val lineOldPush = "101 (com.example:push) S " + (4..21).joinToString(" ") { "0" } + " 20000 0" // +200s
        val lineFresh = "102 (com.example:web) S " + (4..21).joinToString(" ") { "0" } + " 50000 0" // +500s
        val stdout = """
            ${StaleProcessDetector.MARKER_OK}
            ${StaleProcessDetector.MARKER_BTIME} $btime
            ${StaleProcessDetector.MARKER_CLK} 100
            ${StaleProcessDetector.MARKER_STAT} $lineOldMain
            ${StaleProcessDetector.MARKER_STAT} $lineOldPush
            ${StaleProcessDetector.MARKER_STAT} $lineFresh
        """.trimIndent()

        val snap = StaleProcessDetector.parseShellOutput(stdout)
        val exportedAtMs = (btime + 300L) * 1_000L
        val nowMs = (btime + 1_140L) * 1_000L // oldest is 1040s old (~17 min)
        val state = StaleProcessDetector.evaluate(snap, exportedAtMs, configVersion = 7L, nowMs = nowMs)

        assertTrue(state is ProcessSyncState.Stale)
        state as ProcessSyncState.Stale
        assertEquals(2, state.staleCount)
        assertEquals(3, state.totalCount)
        assertEquals((btime + 100L) * 1_000L, state.oldestStartMs)
        assertEquals(1_040_000L, state.ageBehindMs)
        assertEquals(7L, state.configVersion)
    }

    @Test
    fun reportsIncompleteRestoreBeforeStaleCheck() {
        val stdout = """
            ${StaleProcessDetector.MARKER_OK}
            ${StaleProcessDetector.MARKER_INCOMPLETE}
            ${StaleProcessDetector.MARKER_BTIME} 1700000000
            ${StaleProcessDetector.MARKER_CLK} 100
        """.trimIndent()
        val state = StaleProcessDetector.evaluate(
            snapshot = StaleProcessDetector.parseShellOutput(stdout),
            exportedAtMs = 1_700_000_500_000L,
            configVersion = 2L,
        )
        assertTrue(state is ProcessSyncState.IncompleteRestore)
    }

    @Test
    fun handlesNotRunningFreshLegacyAndUnavailable() {
        val btime = 1_700_000_000L
        val noRoot = StaleProcessDetector.parseShellOutput("")
        assertTrue(StaleProcessDetector.evaluate(noRoot, 1_000L, 1L) is ProcessSyncState.Unavailable)

        val notRunning = StaleProcessDetector.parseShellOutput(
            "${StaleProcessDetector.MARKER_OK}\n${StaleProcessDetector.MARKER_BTIME} $btime\n${StaleProcessDetector.MARKER_CLK} 100",
        )
        assertTrue(StaleProcessDetector.evaluate(notRunning, 1_000L, 3L) is ProcessSyncState.NotRunning)

        val freshLine = "200 (com.example) S " + (4..21).joinToString(" ") { "0" } + " 60000 0"
        val running = StaleProcessDetector.parseShellOutput(
            "${StaleProcessDetector.MARKER_OK}\n${StaleProcessDetector.MARKER_BTIME} $btime\n${StaleProcessDetector.MARKER_CLK} 100\n${StaleProcessDetector.MARKER_STAT} $freshLine",
        )
        assertTrue(StaleProcessDetector.evaluate(running, (btime + 500L) * 1_000L, 4L) is ProcessSyncState.Fresh)
        // Legacy config without exportedAtMs must not produce false stale alarm
        assertTrue(StaleProcessDetector.evaluate(running, null, null) is ProcessSyncState.Fresh)
    }

    @Test
    fun formatsAgesConciselyInRussian() {
        assertEquals("<1 мин", StaleProcessDetector.formatAgeShort(30_000L))
        assertEquals("14 мин", StaleProcessDetector.formatAgeShort(14 * 60_000L))
        assertEquals("2 ч", StaleProcessDetector.formatAgeShort(120 * 60_000L))
        assertEquals("2 ч 5 мин", StaleProcessDetector.formatAgeShort(125 * 60_000L))
        assertEquals("1 д 3 ч", StaleProcessDetector.formatAgeShort(27 * 3_600_000L))
    }

    @Test
    fun exporterPreservesTimestampForUnchangedAppAndBumpsForChangedApp() {
        val base1 = JSONObject()
            .put("profileId", 1L)
            .put("deviceModel", "Pixel 9")
            .put("deviceManufacturer", "Google")
            .put("identifiers", JSONObject().put("android_id", JSONObject().put("rule", "STATIC").put("value", "abc")))

        val first = XposedConfigExporter.mergeExportMeta("com.a", JSONObject(base1.toString()), null, nowMs = 10_000L)
        assertEquals(10_000L, first.getLong(XposedConfigExporter.KEY_EXPORTED_AT_MS))
        assertEquals(1L, first.getLong(XposedConfigExporter.KEY_CONFIG_VERSION))

        val prevRoot = JSONObject().put("com.a", first)

        // Same content with different key order -> preserve exportedAtMs & configVersion
        val sameReordered = JSONObject()
            .put("identifiers", JSONObject().put("android_id", JSONObject().put("value", "abc").put("rule", "STATIC")))
            .put("deviceManufacturer", "Google")
            .put("deviceModel", "Pixel 9")
            .put("profileId", 1L)
        val unchanged = XposedConfigExporter.mergeExportMeta("com.a", sameReordered, prevRoot, nowMs = 99_999L)
        assertEquals(10_000L, unchanged.getLong(XposedConfigExporter.KEY_EXPORTED_AT_MS))
        assertEquals(1L, unchanged.getLong(XposedConfigExporter.KEY_CONFIG_VERSION))

        // Changed value -> bump configVersion and exportedAtMs
        val changedPayload = JSONObject(base1.toString())
            .put("deviceModel", "Galaxy S25")
        val bumped = XposedConfigExporter.mergeExportMeta("com.a", changedPayload, prevRoot, nowMs = 55_555L)
        assertEquals(55_555L, bumped.getLong(XposedConfigExporter.KEY_EXPORTED_AT_MS))
        assertEquals(2L, bumped.getLong(XposedConfigExporter.KEY_CONFIG_VERSION))
        assertNotEquals(first.getString(XposedConfigExporter.KEY_PAYLOAD_HASH), bumped.getString(XposedConfigExporter.KEY_PAYLOAD_HASH))

        val meta = XposedConfigExporter.readAppExportMeta(JSONObject().put("com.a", bumped).toString(), "com.a")
        assertNotNull(meta)
        assertEquals(55_555L, meta!!.exportedAtMs)
        assertEquals(2L, meta.configVersion)
        assertNull(XposedConfigExporter.readAppExportMeta(JSONObject().put("com.a", bumped).toString(), "com.missing"))
    }
}
