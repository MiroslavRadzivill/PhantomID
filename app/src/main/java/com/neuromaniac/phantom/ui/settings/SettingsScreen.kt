package com.neuromaniac.phantom.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.ui.components.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class SettingsEntry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit,
)

@Composable
fun SettingsScreen(
    onAppearanceClick: () -> Unit,
    onDeveloperSettingsClick: () -> Unit,
) {
    val application = LocalContext.current.applicationContext as PrivacyKitApplication
    val context = LocalContext.current
    val container = application.container
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAbout by remember { mutableStateOf(false) }

    fun showMessage(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    val exportProfilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = container.profileRepository.exportToJson()
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri) ?: error("Could not open export destination")
                    out.use { it.write(json.toByteArray()) }
                }
                showMessage("Профили экспортированы")
            }.onFailure { showMessage("Ошибка экспорта: ${it.userMessage()}") }
        }
    }

    val importProfilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: error("Не удалось прочитать файл")
                    input.use { it.readBytes().decodeToString() }
                }
                val count = container.profileRepository.importFromJson(json)
                showMessage("Импортировано профилей: $count")
            }.onFailure { showMessage("Ошибка импорта: ${it.userMessage()}") }
        }
    }

    val versionName = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "1.0.0"

    OverlayDialog(
        show = showAbout,
        onDismissRequest = { showAbout = false },
        title = "Phantom ID",
        summary = "Версия $versionName\nАвтор: Neuromaniac\nПакет: ${context.packageName}\n\n" +
            "Продвинутый антидетект и подмена личности устройства через LSPosed API 102 + нативный ELF PLT/GOT движок, изоляцию хранилища, WebView Shield и мульти-слоты сессий.",
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            TextButton(
                text = "Закрыть",
                onClick = { showAbout = false },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }

    val preLaunchGuardEnabled by container.appPreferences.preLaunchGuardEnabled.collectAsState(initial = false)

    Scaffold(
        topBar = { SmallTopAppBar(title = "Настройки") },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding(), bottom = 16.dp),
        ) {
            item { SectionHeader("Основные") }
            item {
                SettingsRow(SettingsEntry(Icons.Filled.Palette, "Оформление", "Тема и цвета", onAppearanceClick))
            }
            item {
                top.yukonga.miuix.kmp.preference.SwitchPreference(
                    checked = preLaunchGuardEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { container.appPreferences.setPreLaunchGuardEnabled(enabled) }
                    },
                    title = "Pre-Launch Guard (VPN)",
                    summary = "Выкл. по умолчанию. При включении блокирует запуск профиля (с гео/локалью/скрытием VPN), если VPN не активен.",
                )
            }
            item {
                SettingsRow(
                    SettingsEntry(Icons.Filled.FileDownload, "Импорт профилей", "Загрузить профили из JSON") {
                        importProfilesLauncher.launch(arrayOf("application/json"))
                    },
                )
            }
            item {
                SettingsRow(
                    SettingsEntry(Icons.Filled.FileUpload, "Экспорт профилей", "Сохранить профили в JSON") {
                        exportProfilesLauncher.launch("phantom_id_profiles.json")
                    },
                )
            }
            item { SectionHeader("Дополнительно") }
            item {
                SettingsRow(
                    SettingsEntry(Icons.Filled.Code, "Для разработчиков", "Пользовательские хуки и отладка", onDeveloperSettingsClick),
                )
            }
            item { SectionHeader("О программе") }
            item {
                SettingsRow(
                    SettingsEntry(Icons.Filled.Info, "Phantom ID v$versionName", "Создатель: Neuromaniac") {
                        showAbout = true
                    },
                )
            }
        }
    }
}

@Composable
private fun SettingsRow(entry: SettingsEntry) {
    ArrowPreference(
        title = entry.title,
        summary = entry.subtitle,
        startAction = {
            Icon(entry.icon, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
        },
        onClick = entry.onClick,
    )
}

private fun Throwable.userMessage(): String =
    localizedMessage?.takeIf { it.isNotBlank() } ?: "Unexpected error"
