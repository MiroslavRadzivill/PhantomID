package com.neuromaniac.phantom.data.causal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CausalCorrelatorTest {

    @Test
    fun roundTripEncodeDecode_preservesFieldsAndRejectsBadInputs() {
        val original = CausalReport(
            source = CausalBusContract.SOURCE_PHANTOM_ID,
            packageName = "com.example.app",
            generatedAtMs = 1_700_000_000_000L,
            clues = listOf(
                CausalClue("PHANTOM_STALE_PID", CausalSeverity.WARN, "Old config running", 1_699_999_900_000L),
                CausalClue("PHANTOM_LSPOSED_UNSCOPED", CausalSeverity.ERROR, "Not in scope", 1_700_000_000_000L),
            ),
        )
        val encoded = CausalBusContract.encode(original)
        val decoded = CausalBusContract.decode(encoded, expectedSource = CausalBusContract.SOURCE_PHANTOM_ID)
        assertNotNull(decoded)
        assertEquals(original, decoded)

        assertNull(CausalBusContract.decode(encoded, expectedSource = CausalBusContract.SOURCE_ADBLOCKER))
        assertNull(CausalBusContract.decode("{not-json"))
        assertNull(CausalBusContract.decode("""{"schema":2,"source":"phantom_id","clues":[]}"""))
        assertNull(CausalBusContract.decode("x".repeat(CausalBusContract.MAX_JSON_CHARS + 1)))
    }

    @Test
    fun encode_capsClueCountAndSummaryLength() {
        val many = (1..40).map {
            CausalClue("CODE_$it", CausalSeverity.INFO, "s".repeat(300), it.toLong())
        }
        val encoded = CausalBusContract.encode(
            CausalReport(CausalBusContract.SOURCE_FAST_INSTALLER, "pkg", 10L, many),
        )
        val decoded = CausalBusContract.decode(encoded)!!
        assertEquals(CausalBusContract.MAX_CLUES_PER_SOURCE, decoded.clues.size)
        assertEquals(CausalBusContract.MAX_SUMMARY_CHARS, decoded.clues.first().summary.length)
    }

    @Test
    fun rank_prioritizesSeverityRecencyAndCrossAppCorroboration() {
        val now = 10_000_000L
        val r1 = CausalReport(
            source = CausalBusContract.SOURCE_PHANTOM_ID,
            packageName = "com.example.app",
            generatedAtMs = now,
            clues = listOf(
                CausalClue("PHANTOM_INFO", CausalSeverity.INFO, "Active", now),
                CausalClue("PHANTOM_STALE", CausalSeverity.WARN, "Stale", now - 60_000L),
            ),
        )
        val r2 = CausalReport(
            source = CausalBusContract.SOURCE_ADBLOCKER,
            packageName = "com.example.app",
            generatedAtMs = now,
            clues = listOf(
                CausalClue("ADB_PINNED_HOST", CausalSeverity.WARN, "Cert rejected", now - 120_000L),
            ),
        )
        val r3 = CausalReport(
            source = CausalBusContract.SOURCE_PHANTOM_ROOT,
            packageName = "com.example.app",
            generatedAtMs = now,
            clues = listOf(
                CausalClue("ROOT_BOOT_PAUSED", CausalSeverity.ERROR, "Paused after crash", now - 30 * 3600_000L),
            ),
        )
        val ranked = CausalCorrelator.rank(listOf(r1, r2, r3), nowMs = now)
        assertEquals("ROOT_BOOT_PAUSED", ranked[0].clue.code)
        assertTrue(ranked[0].corroboratedBy.isEmpty())

        assertEquals("PHANTOM_STALE", ranked[1].clue.code)
        assertEquals(listOf(CausalBusContract.SOURCE_ADBLOCKER), ranked[1].corroboratedBy)
        assertEquals(100 + 40 + 30, ranked[1].score)

        assertEquals("ADB_PINNED_HOST", ranked[2].clue.code)
        assertEquals(listOf(CausalBusContract.SOURCE_PHANTOM_ID), ranked[2].corroboratedBy)
        assertEquals("PHANTOM_INFO", ranked[3].clue.code)
    }
}
