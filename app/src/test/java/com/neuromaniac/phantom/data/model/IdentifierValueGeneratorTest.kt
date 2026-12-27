package com.neuromaniac.phantom.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentifierValueGeneratorTest {

    private val uuidRegex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    private val macRegex = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")
    private val hex16Regex = Regex("^[0-9a-f]{16}$")

    @Test
    fun coherentBundleCoversCatalogAndMatchesFormats() {
        val preset = RandomDevicePresets.pick(42L)
        val carrier = CarrierProfiles.pick(99L)
        val bundle = IdentifierValueGenerator.generateCoherentBundle(seed = 12345L, preset = preset, carrier = carrier)

        assertEquals(IdentifierCatalog.allItems.size, bundle.size)
        assertEquals(preset.model, bundle["build_model"])
        assertEquals(preset.manufacturer, bundle["build_manufacturer"])
        assertEquals(preset.glRenderer, bundle["gl_renderer"])
        assertEquals(carrier.opCode, bundle["network_operator"])
        assertEquals(carrier.opCode, bundle["sim_operator"])

        assertTrue(hex16Regex.matches(bundle["android_id"].orEmpty()))
        assertTrue(uuidRegex.matches(bundle["advertising_id"].orEmpty()))
        assertTrue(uuidRegex.matches(bundle["oaid"].orEmpty()))
        assertTrue(macRegex.matches(bundle["wifi_mac"].orEmpty()))
        assertTrue(macRegex.matches(bundle["wifi_bssid"].orEmpty()))
        assertTrue(macRegex.matches(bundle["bt_mac"].orEmpty()))
        assertTrue(bundle["imei"].orEmpty().all { it.isDigit() } && bundle["imei"].orEmpty().length == 15)
        assertEquals("on", bundle["video_codec_4k"])
        assertEquals("on", bundle["hide_vpn"])
        assertEquals("on", bundle["hide_wifi_scans"])
        assertEquals("on", bundle["spoof_locale_country"])
        assertEquals("on", bundle["spoof_gps_carrier"])
    }

    @Test
    fun carrierBundleRespectsTimezoneFlag() {
        val carrier = CarrierProfiles.pick(7L)
        val withoutTz = IdentifierValueGenerator.generateCarrierBundle(100L, carrier, includeTimezone = false)
        val withTz = IdentifierValueGenerator.generateCarrierBundle(100L, carrier, includeTimezone = true)

        assertTrue("timezone_id" !in withoutTz)
        assertTrue(withTz["timezone_id"] in carrier.timezones)
        assertEquals(carrier.opCode, withTz["sim_operator"])
    }

    @Test
    fun videoCodec4kDefaultsToRealInCatalog() {
        val item = IdentifierCatalog.allItems.firstOrNull { it.key == "video_codec_4k" }
        assertEquals(IdentifierRuleType.REAL, item?.defaultRule)
    }

    @Test
    fun hideVpnDefaultsToRealInCatalog() {
        val item = IdentifierCatalog.allItems.firstOrNull { it.key == "hide_vpn" }
        assertEquals(IdentifierRuleType.REAL, item?.defaultRule)
    }

    @Test
    fun newPrivacyTogglesDefaultToRealInCatalog() {
        for (key in listOf("hide_wifi_scans", "spoof_locale_country", "spoof_gps_carrier")) {
            val item = IdentifierCatalog.allItems.firstOrNull { it.key == key }
            assertEquals(key, IdentifierRuleType.REAL, item?.defaultRule)
        }
    }
}
