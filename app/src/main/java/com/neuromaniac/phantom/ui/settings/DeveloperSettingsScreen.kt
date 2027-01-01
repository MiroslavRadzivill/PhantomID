package com.neuromaniac.phantom.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaDrm
import android.os.Build
import android.telephony.euicc.EuiccManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

@Composable
fun DeveloperSettingsScreen(onBack: () -> Unit, onCustomHooksClick: () -> Unit) {
    val context = LocalContext.current
    val application = context.applicationContext as PrivacyKitApplication
    val container = application.container
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val profileOrganizationEnabled by container.appPreferences.profileOrganizationEnabled.collectAsState(initial = true)
    var refreshTick by remember { mutableStateOf(0) }
    val diagnostics = remember(refreshTick) { collectChannelDiagnostics(context) }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "Developer Settings",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding(), bottom = 24.dp),
        ) {
            item {
                SwitchPreference(
                    checked = profileOrganizationEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { container.appPreferences.setProfileOrganizationEnabled(enabled) }
                    },
                    title = "Profile tags & notes",
                    summary = "Shows archive, color tags, and notes controls on each app's profile list.",
                )
            }
            item {
                ArrowPreference(
                    title = "Custom Hooks",
                    summary = "Advanced JSON method and field hooks",
                    onClick = onCustomHooksClick,
                )
            }
            item { SmallTitle(text = stringResource(R.string.dev_diag_title)) }
            item {
                ArrowPreference(
                    title = stringResource(R.string.dev_diag_refresh),
                    summary = stringResource(R.string.dev_diag_refresh_sub),
                    onClick = { refreshTick++ },
                )
            }
            item {
                ArrowPreference(
                    title = stringResource(R.string.dev_diag_copy),
                    summary = stringResource(R.string.dev_diag_copy_sub),
                    onClick = {
                        val text = diagnostics.joinToString("\n") { "${it.first}: ${it.second}" }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("PhantomID Diagnostics", text))
                        scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.dev_diag_copied)) }
                    },
                )
            }
            items(diagnostics) { (label, value) ->
                BasicComponent(
                    title = label,
                    summary = value,
                )
            }
        }
    }
}

private fun collectChannelDiagnostics(context: Context): List<Pair<String, String>> {
    fun sysProp(key: String): String = runCatching {
        val sp = Class.forName("android.os.SystemProperties")
        sp.getMethod("get", String::class.java).invoke(null, key) as? String ?: ""
    }.getOrDefault("(err)").ifBlank { "(empty)" }

    val procVersion = runCatching {
        File("/proc/version").bufferedReader().use { it.readLine()?.trim() }.orEmpty()
    }.getOrDefault("(unreadable)").ifBlank { "(empty)" }

    val hasEuicc = runCatching {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)
    }.getOrDefault(false)

    val eid = runCatching {
        val mgr = context.getSystemService(EuiccManager::class.java)
        if (mgr == null) "(no manager)" else "enabled=${mgr.isEnabled}, eid=${mgr.eid ?: "null"}"
    }.getOrDefault("(err)")

    val drmInfo = runCatching {
        val drm = MediaDrm(WIDEVINE_UUID)
        val ver = runCatching { drm.getPropertyString("version") }.getOrDefault("?")
        val lvl = runCatching { drm.getPropertyString("securityLevel") }.getOrDefault("?")
        runCatching { drm.close() }
        "version=$ver, level=$lvl"
    }.getOrDefault("(unavailable)")

    val radio = runCatching { Build.getRadioVersion() ?: "(null)" }.getOrDefault("(err)")
    val osVer = runCatching { System.getProperty("os.version") ?: "(null)" }.getOrDefault("(err)")

    return listOf(
        "Build.MODEL / BRAND" to "${Build.MODEL} / ${Build.BRAND} (${Build.MANUFACTURER})",
        "Build.DEVICE / PRODUCT" to "${Build.DEVICE} / ${Build.PRODUCT}",
        "Build.HARDWARE / BOARD" to "${Build.HARDWARE} / ${Build.BOARD}",
        "Build.BOOTLOADER" to Build.BOOTLOADER,
        "Build.FINGERPRINT" to Build.FINGERPRINT,
        "Build.VERSION" to "release=${Build.VERSION.RELEASE}, sdk=${Build.VERSION.SDK_INT}, patch=${Build.VERSION.SECURITY_PATCH}",
        "Build.getRadioVersion()" to radio,
        "prop gsm.version.baseband" to sysProp("gsm.version.baseband"),
        "prop ro.product.first_api_level" to sysProp("ro.product.first_api_level"),
        "prop ro.build.version.security_patch" to sysProp("ro.build.version.security_patch"),
        "prop ro.build.kernel.id" to sysProp("ro.build.kernel.id"),
        "prop ro.miui.ui.version.name" to sysProp("ro.miui.ui.version.name"),
        "System os.version" to osVer,
        "/proc/version" to procVersion,
        "FEATURE_TELEPHONY_EUICC" to hasEuicc.toString(),
        "EuiccManager" to eid,
        "Widevine MediaDrm" to drmInfo,
    )
}

