package com.neuromaniac.phantom.data.causal

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.ProfileConsistencyChecker
import com.neuromaniac.phantom.xposed.XposedConfigExporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Strictly read-only, signature-protected ContentProvider exposing safe diagnostic clues
 * for Read-Only Causal Bus v1. Performs no root shell calls and leaks no raw identifiers.
 */
class CausalBusProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != CausalBusContract.METHOD_QUERY_V1) return null
        val app = context?.applicationContext as? PrivacyKitApplication ?: return null
        val container = runCatching { app.container }.getOrNull() ?: return null
        val targetPkg = arg?.trim().orEmpty()
        val nowMs = System.currentTimeMillis()
        val clues = mutableListOf<CausalClue>()

        if (targetPkg.isNotEmpty()) {
            val profile = runCatching {
                runBlocking {
                    withTimeoutOrNull(1_500L) {
                        val list = container.profileRepository.observeForApp(targetPkg).first()
                        list.firstOrNull { !it.archived }
                    }
                }
            }.getOrNull()

            if (profile != null) {
                val exportMeta = runCatching {
                    XposedConfigExporter.appExportMeta(container.xposedServiceConnection, targetPkg)
                }.getOrNull()
                val versionPart = exportMeta?.configVersion?.let { " (v$it)" }.orEmpty()
                clues += CausalClue(
                    code = "PHANTOM_PROFILE_ACTIVE",
                    severity = CausalSeverity.INFO,
                    summary = "Активный профиль подмены$versionPart",
                    tsMs = exportMeta?.exportedAtMs ?: profile.createdAt,
                )

                val randomCount = profile.identifierRules.values.count {
                    it == IdentifierRuleType.RANDOM_PER_LAUNCH
                }
                if (randomCount > 0) {
                    clues += CausalClue(
                        code = "PHANTOM_RANDOM_PER_LAUNCH",
                        severity = CausalSeverity.INFO,
                        summary = "Случайных полей при запуске: $randomCount",
                        tsMs = profile.createdAt,
                    )
                }

                val issues = ProfileConsistencyChecker.check(
                    values = profile.identifierValues,
                    rules = profile.identifierRules,
                )
                if (issues.isNotEmpty()) {
                    val keys = issues.flatMap { it.keys }.distinct().sorted().take(4).joinToString(", ")
                    val keySuffix = if (keys.isNotEmpty()) " ($keys)" else ""
                    clues += CausalClue(
                        code = "PHANTOM_PROFILE_MISMATCH",
                        severity = CausalSeverity.WARN,
                        summary = "Рассинхрон профиля: ${issues.size}$keySuffix",
                        tsMs = nowMs,
                    )
                }

                val svc = container.xposedServiceConnection.service
                if (svc == null) {
                    clues += CausalClue(
                        code = "PHANTOM_LSPOSED_DISCONNECTED",
                        severity = CausalSeverity.WARN,
                        summary = "Сервис LSPosed не подключён",
                        tsMs = nowMs,
                    )
                } else {
                    val inScope = runCatching { targetPkg in svc.scope }.getOrDefault(false)
                    if (!inScope) {
                        clues += CausalClue(
                            code = "PHANTOM_LSPOSED_UNSCOPED",
                            severity = CausalSeverity.ERROR,
                            summary = "Приложение не добавлено в Scope LSPosed",
                            tsMs = nowMs,
                        )
                    }
                }
            }
        }

        val report = CausalReport(
            source = CausalBusContract.SOURCE_PHANTOM_ID,
            packageName = targetPkg,
            generatedAtMs = nowMs,
            clues = clues,
        )
        return Bundle().apply {
            putString(CausalBusContract.EXTRA_JSON, CausalBusContract.encode(report))
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only provider")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only provider")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("Read-only provider")
}
