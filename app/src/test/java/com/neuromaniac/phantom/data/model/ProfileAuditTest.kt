package com.neuromaniac.phantom.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileAuditTest {

    private fun baseProfile(rules: Map<String, IdentifierRuleType>) = Profile(
        id = 1L,
        name = "Test",
        appId = "com.example.app",
        deviceTemplateId = "pixel_8",
        profileMode = ProfileMode.ISOLATED,
        identifierRules = rules,
        createdAt = 0L,
    )

    @Test
    fun `consistent full profile scores 100`() {
        val p = baseProfile(
            mapOf(
                "build_model" to IdentifierRuleType.STATIC,
                "build_brand" to IdentifierRuleType.STATIC,
                "build_fingerprint" to IdentifierRuleType.STATIC,
                "proc_virtualize" to IdentifierRuleType.STATIC,
                "webview_shield" to IdentifierRuleType.STATIC,
                "android_id" to IdentifierRuleType.STATIC,
                "sim_operator" to IdentifierRuleType.STATIC,
                "timezone_id" to IdentifierRuleType.STATIC,
                "spoof_locale_country" to IdentifierRuleType.STATIC,
                "hide_vpn" to IdentifierRuleType.STATIC,
            ),
        )
        val res = ProfileAudit.evaluate(p)
        assertEquals(100, res.score)
        assertTrue(res.warnings.isEmpty())
    }

    @Test
    fun `mismatched model and carrier lower score with warnings`() {
        val p = baseProfile(
            mapOf(
                "build_model" to IdentifierRuleType.STATIC,
                "sim_operator" to IdentifierRuleType.STATIC,
            ),
        )
        val res = ProfileAudit.evaluate(p)
        assertTrue(res.score < 50)
        assertTrue(res.warnings.any { it.contains("build_fingerprint") })
        assertTrue(res.warnings.any { it.contains("timezone_id") })
        assertTrue(res.warnings.any { it.contains("hide_vpn") })
    }

    @Test
    fun `empty profile stays at 100 with no warnings`() {
        val res = ProfileAudit.evaluate(baseProfile(emptyMap()))
        assertEquals(100, res.score)
        assertTrue(res.warnings.isEmpty())
    }
}
