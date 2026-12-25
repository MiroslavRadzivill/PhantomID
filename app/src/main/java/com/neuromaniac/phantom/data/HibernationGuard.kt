package com.neuromaniac.phantom.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

data class AppHibernationFact(
    val packageName: String,
    val autoResetEnabled: Boolean,
    val archived: Boolean,
    val stopped: Boolean = false,
)

data class HibernationSummary(
    val autoResetPackages: List<String>,
    val archivedPackages: List<String>,
    val checkedCount: Int,
) {
    val hasIssues: Boolean get() = autoResetPackages.isNotEmpty() || archivedPackages.isNotEmpty()
}

/**
 * Pure-JVM classifier and on-open inspector for Android 11+ permission auto-reset
 * and Android 15+ app archiving. Performs zero background polling and never mutates
 * state automatically.
 */
object HibernationGuard {

    private val SAFE_PACKAGE_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._]{0,127}$")

    fun isSafePackageName(packageName: String): Boolean = SAFE_PACKAGE_REGEX.matches(packageName)

    fun summarize(facts: List<AppHibernationFact>): HibernationSummary {
        val autoReset = facts
            .filter { it.autoResetEnabled && !it.archived }
            .map { it.packageName }
            .distinct()
            .sorted()
        val archived = facts
            .filter { it.archived }
            .map { it.packageName }
            .distinct()
            .sorted()
        return HibernationSummary(
            autoResetPackages = autoReset,
            archivedPackages = archived,
            checkedCount = facts.size,
        )
    }

    fun formatBannerTitle(summary: HibernationSummary): String = when {
        summary.autoResetPackages.isNotEmpty() && summary.archivedPackages.isNotEmpty() ->
            "У ${summary.autoResetPackages.size} прил. включён auto-reset, ${summary.archivedPackages.size} архивировано"

        summary.autoResetPackages.isNotEmpty() ->
            "У ${summary.autoResetPackages.size} прил. с профилями включён auto-reset разрешений"

        summary.archivedPackages.isNotEmpty() ->
            "Архивировано приложений с профилями: ${summary.archivedPackages.size}"

        else -> ""
    }

    fun inspect(context: Context, packageNames: Collection<String>): HibernationSummary {
        if (packageNames.isEmpty()) return HibernationSummary(emptyList(), emptyList(), 0)
        val pm = context.packageManager
        val facts = packageNames
            .asSequence()
            .map { it.trim() }
            .filter { isSafePackageName(it) }
            .distinct()
            .mapNotNull { pkg -> readFact(pm, pkg) }
            .toList()
        return summarize(facts)
    }

    private fun readFact(pm: PackageManager, packageName: String): AppHibernationFact? {
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= 35) {
                pm.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_ARCHIVED_PACKAGES.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull() ?: return null

        val archived = if (Build.VERSION.SDK_INT >= 35) {
            runCatching { appInfo.isArchived }.getOrDefault(false)
        } else {
            false
        }

        val autoResetEnabled = if (Build.VERSION.SDK_INT >= 30 && !archived) {
            // isAutoRevokeWhitelisted returns true when exempt; false means system can auto-reset permissions.
            runCatching { !pm.isAutoRevokeWhitelisted(packageName) }.getOrDefault(false)
        } else {
            false
        }

        return AppHibernationFact(
            packageName = packageName,
            autoResetEnabled = autoResetEnabled,
            archived = archived,
            stopped = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_STOPPED) != 0,
        )
    }
}
