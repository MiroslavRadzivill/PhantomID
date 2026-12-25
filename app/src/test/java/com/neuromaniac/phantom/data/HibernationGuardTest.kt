package com.neuromaniac.phantom.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HibernationGuardTest {

    @Test
    fun summarize_separatesArchivedFromAutoResetAndDeduplicates() {
        val summary = HibernationGuard.summarize(
            listOf(
                AppHibernationFact("com.example.b", autoResetEnabled = true, archived = false),
                AppHibernationFact("com.example.a", autoResetEnabled = true, archived = false),
                AppHibernationFact("com.example.a", autoResetEnabled = true, archived = false),
                AppHibernationFact("com.example.arch", autoResetEnabled = true, archived = true),
                AppHibernationFact("com.example.ok", autoResetEnabled = false, archived = false),
            ),
        )
        assertTrue(summary.hasIssues)
        assertEquals(listOf("com.example.a", "com.example.b"), summary.autoResetPackages)
        assertEquals(listOf("com.example.arch"), summary.archivedPackages)
        assertEquals(
            "У 2 прил. включён auto-reset, 1 архивировано",
            HibernationGuard.formatBannerTitle(summary),
        )
    }

    @Test
    fun summarize_cleanWhenAllExemptAndActive() {
        val summary = HibernationGuard.summarize(
            listOf(AppHibernationFact("com.example.ok", autoResetEnabled = false, archived = false)),
        )
        assertFalse(summary.hasIssues)
        assertEquals("", HibernationGuard.formatBannerTitle(summary))
    }

    @Test
    fun isSafePackageName_rejectsShellCharacters() {
        assertTrue(HibernationGuard.isSafePackageName("com.example.app_1"))
        assertFalse(HibernationGuard.isSafePackageName("com.example;id"))
        assertFalse(HibernationGuard.isSafePackageName("com.example $(id)"))
        assertFalse(HibernationGuard.isSafePackageName(""))
    }
}
