package com.neuromaniac.phantom.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlotMetaCodecTest {

    @Test
    fun encodeAndParseRoundTrip() {
        val json = SlotMetaCodec.encode(
            slotId = "slot_01-main",
            title = "Main Account",
            modelLabel = "Pixel 10 Pro",
            savedAtMs = 1_700_000_000_000L,
            rulesEncoded = "android_id=STATIC;video_codec_4k=REAL",
            valuesJson = """{"android_id":"deadbeef01020304"}""",
            deviceModel = "Pixel 10 Pro",
            deviceManufacturer = "Google",
        )
        val parsed = SlotMetaCodec.parse(json, sizeBytes = 4096L)
        assertNotNull(parsed)
        parsed!!
        assertEquals("slot_01-main", parsed.slotId)
        assertEquals("Main Account", parsed.title)
        assertEquals("Pixel 10 Pro", parsed.modelLabel)
        assertEquals(1_700_000_000_000L, parsed.savedAtMs)
        assertEquals(4096L, parsed.sizeBytes)
        assertEquals("android_id=STATIC;video_codec_4k=REAL", parsed.rulesEncoded)
        assertEquals("""{"android_id":"deadbeef01020304"}""", parsed.valuesJson)
        assertEquals("Pixel 10 Pro", parsed.deviceModel)
        assertEquals("Google", parsed.deviceManufacturer)
    }

    @Test
    fun blankTitleFallsBackToSlotIdAndBlankDeviceFieldsBecomeNull() {
        val json = SlotMetaCodec.encode(
            slotId = "backup_2",
            title = "   ",
            modelLabel = "",
            savedAtMs = 0L,
            rulesEncoded = "",
            valuesJson = "{}",
            deviceModel = "",
            deviceManufacturer = null,
        )
        val parsed = SlotMetaCodec.parse(json, sizeBytes = -10L)
        assertNotNull(parsed)
        parsed!!
        assertEquals("backup_2", parsed.title)
        assertEquals(0L, parsed.sizeBytes)
        assertNull(parsed.deviceModel)
        assertNull(parsed.deviceManufacturer)
    }

    @Test
    fun parseRejectsMalformedJsonAndInvalidSlotId() {
        assertNull(SlotMetaCodec.parse("{not valid json", 10L))
        assertNull(SlotMetaCodec.parse("""{"slotId":"../escape","title":"Bad"}""", 10L))
        assertNull(SlotMetaCodec.parse("""{"title":"Missing slotId"}""", 10L))
    }

    @Test
    fun validatesPackageAndSlotIdentifiers() {
        assertTrue(SlotMetaCodec.isValidPackageName("com.example.app_1"))
        assertTrue(SlotMetaCodec.isValidPackageName("videoeditor.videomaker.aieffect"))
        assertFalse(SlotMetaCodec.isValidPackageName("com.example; rm -rf /"))
        assertFalse(SlotMetaCodec.isValidPackageName(""))
        assertFalse(SlotMetaCodec.isValidPackageName("../data"))

        assertTrue(SlotMetaCodec.isValidSlotId("slot_1-a"))
        assertFalse(SlotMetaCodec.isValidSlotId(".hidden"))
        assertFalse(SlotMetaCodec.isValidSlotId("../slot"))
        assertFalse(SlotMetaCodec.isValidSlotId("a".repeat(33)))
    }

    @Test
    fun verifiesSha256ManifestFormattingAndMismatch() {
        val hash = "a".repeat(64)
        val upperHash = "A".repeat(64)
        val otherHash = "b".repeat(64)

        assertEquals(hash, SlotMetaCodec.extractSha256("$upperHash  data.tar\n"))
        assertNull(SlotMetaCodec.extractSha256("not-a-hash data.tar"))
        assertTrue(SlotMetaCodec.sha256Matches("$hash  data.tar", upperHash))
        assertFalse(SlotMetaCodec.sha256Matches("$hash  data.tar", "$otherHash  data.tar"))
        assertFalse(SlotMetaCodec.sha256Matches("", hash))
    }

    @Test
    fun roundTripsStorageModeAndBadgeColorWithLegacyDefaults() {
        val color = 0xFF10B981.toInt()
        val fastJson = SlotMetaCodec.encode(
            slotId = "slot_fast_1",
            title = "Work",
            modelLabel = "Pixel 9",
            savedAtMs = 1_750_000_000_000L,
            rulesEncoded = "android_id=STATIC",
            valuesJson = "{}",
            deviceModel = "Pixel 9",
            deviceManufacturer = "Google",
            storageMode = SlotMetaCodec.STORAGE_HYBRID,
            badgeColor = color,
        )
        val parsed = SlotMetaCodec.parse(fastJson, 2048L)!!
        assertEquals(SlotMetaCodec.STORAGE_HYBRID, parsed.storageMode)
        assertEquals(color, parsed.badgeColor)

        val legacy = SlotMetaCodec.parse("""{"slotId":"slot_old","title":"Legacy"}""", 1024L)!!
        assertEquals(SlotMetaCodec.STORAGE_TAR, legacy.storageMode)
        assertNull(legacy.badgeColor)

        assertEquals(SlotMetaCodec.STORAGE_TAR, SlotMetaCodec.normalizeStorageMode("unknown"))
        assertEquals(SlotMetaCodec.STORAGE_FAST, SlotMetaCodec.normalizeStorageMode("FAST"))
        assertEquals(SlotMetaCodec.STORAGE_CLEAN, SlotMetaCodec.normalizeStorageMode("clean"))
        assertEquals(SlotMetaCodec.STORAGE_MISSING, SlotMetaCodec.normalizeStorageMode("missing"))
        assertEquals(
            SlotMetaCodec.pickBadgeColor("slot_abc"),
            SlotMetaCodec.pickBadgeColor("slot_abc"),
        )

        val first = SlotMetaCodec.pickDistinctBadgeColor(emptyList(), "slot_1")
        val second = SlotMetaCodec.pickDistinctBadgeColor(listOf(first), "slot_1")
        assertTrue(first != second)

        val countries = com.neuromaniac.phantom.data.model.CarrierProfiles.countries()
        assertTrue(countries.any { it.code == "US" })
        assertTrue(countries.any { it.code == "DE" })
        val pickedDe = com.neuromaniac.phantom.data.model.CarrierProfiles.pickForCountry(42L, "DE")
        assertEquals("DE", pickedDe.countryCode)
        val pickedUs = com.neuromaniac.phantom.data.model.CarrierProfiles.pickForCountry(99L, "US")
        assertEquals("US", pickedUs.countryCode)
    }
}
