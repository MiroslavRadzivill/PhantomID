package com.neuromaniac.phantom.ui.profiles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.data.model.DeviceTemplateCatalog
import com.neuromaniac.phantom.data.model.Profile
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import com.neuromaniac.phantom.ui.components.AppIconBadge
import com.neuromaniac.phantom.ui.shortcut.ShortcutLaunchActivity
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ProfileDetailsScreen(
    profileId: Long,
    onBack: () -> Unit,
    onDeviceTemplateClick: (Long) -> Unit,
    onIdentifiersClick: (Long) -> Unit,
    onAppsUsingProfileClick: (String) -> Unit,
    onLaunchOptionsClick: (Long) -> Unit,
) {
    val application = LocalContext.current.applicationContext as PrivacyKitApplication
    val viewModel: ProfileDetailsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                ProfileDetailsViewModel(
                    profileId,
                    application.container.profileRepository,
                    application.container.profileLauncher,
                )
            }
        },
    )
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsState()
    val current = profile ?: return
    val template = DeviceTemplateCatalog.byId(current.deviceTemplateId)
    val app = application.container.appResolver.resolve(current.appId)
    var showRenameDialog by remember { mutableStateOf(false) }
    var showLaunchConfirm by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun launchWithErrorHandling(p: Profile) {
        viewModel.launch(p, context, onError = { message -> scope.launch { snackbarHostState.showSnackbar(message) } })
    }

    fun pinShortcut(p: Profile) {
        val baseBmp = app.icon?.toBitmap()
        val icon = if (baseBmp != null) {
            val badged = baseBmp.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
            val canvas = android.graphics.Canvas(badged)
            val dotColor = when (p.tagColor) {
                com.neuromaniac.phantom.data.model.ProfileTagColor.RED -> 0xFFEF4444.toInt()
                com.neuromaniac.phantom.data.model.ProfileTagColor.BLUE -> 0xFF3B82F6.toInt()
                com.neuromaniac.phantom.data.model.ProfileTagColor.GREEN -> 0xFF10B981.toInt()
                null -> 0xFF6C5CE7.toInt()
            }
            val r = (minOf(badged.width, badged.height) * 0.16f).coerceAtLeast(8f)
            val cx = badged.width - r - (r * 0.35f)
            val cy = badged.height - r - (r * 0.35f)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(cx, cy, r * 1.25f, paint)
            paint.color = dotColor
            canvas.drawCircle(cx, cy, r, paint)
            IconCompat.createWithBitmap(badged)
        } else {
            IconCompat.createWithResource(context, com.neuromaniac.phantom.R.mipmap.ic_launcher)
        }
        val shortcut = ShortcutInfoCompat.Builder(context, "profile_${p.id}")
            .setShortLabel(p.name)
            .setLongLabel("${app.name} (${p.name})")
            .setIcon(icon)
            .setIntent(ShortcutLaunchActivity.intentFor(context, p.id))
            .build()
        val pinned = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        if (!pinned) {
            scope.launch { snackbarHostState.showSnackbar("Лаунчер не поддерживает закрепление ярлыков") }
        }
    }

    OverlayDialog(
        show = showClearDataConfirm,
        onDismissRequest = { showClearDataConfirm = false },
        title = "Очистить данные и сменить на рандом?",
        summary = "Все данные и кэш приложения ${app.name} будут удалены (через Root), а устройство сменится на рандомное при следующем запуске.",
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(text = "Отмена", onClick = { showClearDataConfirm = false }, modifier = Modifier.weight(1f))
            androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 8.dp))
            TextButton(
                text = "Очистить",
                onClick = {
                    showClearDataConfirm = false
                    viewModel.clearAppDataAndRandomize(current) { _, msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }

    OverlayDialog(
        show = showLaunchConfirm,
        onDismissRequest = { showLaunchConfirm = false },
        title = "Запустить с этим профилем?",
        summary = "${app.name} откроется с профилем «${current.name}».",
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(text = "Отмена", onClick = { showLaunchConfirm = false }, modifier = Modifier.weight(1f))
            androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 8.dp))
            TextButton(
                text = "Запуск",
                onClick = {
                    launchWithErrorHandling(current)
                    showLaunchConfirm = false
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }

    var newName by remember(current.id, showRenameDialog) { mutableStateOf(current.name) }
    OverlayDialog(
        show = showRenameDialog,
        onDismissRequest = { showRenameDialog = false },
        title = "Переименовать профиль",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(value = newName, onValueChange = { newName = it }, singleLine = true)
            Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                TextButton(text = "Отмена", onClick = { showRenameDialog = false }, modifier = Modifier.weight(1f))
                androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 8.dp))
                TextButton(
                    text = "Сохранить",
                    onClick = {
                        if (newName.isNotBlank()) viewModel.rename(current, newName.trim())
                        showRenameDialog = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = { pinShortcut(current) }) {
                        Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = "На рабочий стол")
                    }
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Переименовать")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
        bottomBar = {
            Surface {
                Button(
                    onClick = {
                        if (current.skipLaunchConfirmation) launchWithErrorHandling(current) else showLaunchConfirm = true
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Запустить с этим профилем")
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding(),
            ),
        ) {
            val friendlyDevice = RandomDevicePresets.friendlyLabel(
                current.deviceModel(template.name),
                current.deviceManufacturer(template.manufacturer),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppIconBadge(app, size = 64)
                Text(
                    text = app.name,
                    style = MiuixTheme.textStyles.title3,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    text = current.appId,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item {
                    val randomizable = com.neuromaniac.phantom.data.model.IdentifierCatalog.allItems.filter { item ->
                        item.key !in com.neuromaniac.phantom.data.repository.ProfileRepository.NON_RANDOMIZABLE_MODE_KEYS &&
                            (current.identifierRules[item.key] ?: item.defaultRule) != com.neuromaniac.phantom.data.model.IdentifierRuleType.REAL
                    }
                    val randomCount = randomizable.count { item ->
                        (current.identifierRules[item.key] ?: item.defaultRule) == com.neuromaniac.phantom.data.model.IdentifierRuleType.RANDOM_PER_LAUNCH
                    }
                    val allRandom = randomizable.isNotEmpty() && randomCount == randomizable.size
                    SettingsRow(
                        icon = Icons.Filled.Shuffle,
                        title = "Рандом при каждом запуске",
                        value = when {
                            allRandom -> "Вкл ($randomCount из ${randomizable.size}) • после перезапуска приложения"
                            randomCount > 0 -> "Частично ($randomCount из ${randomizable.size}) • нажми для всех"
                            else -> "Выкл • действует после полного перезапуска"
                        },
                        onClick = {
                            val enable = !allRandom
                            viewModel.setRandomPerLaunchEnabled(current, enable)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (enable) "Рандом при каждом холодном запуске включён!"
                                    else "Значения зафиксированы (STATIC)",
                                )
                            }
                        },
                    )
                }
                item {
                    val staticCount = current.identifierRules.values.count {
                        it == com.neuromaniac.phantom.data.model.IdentifierRuleType.STATIC
                    }
                    SettingsRow(
                        icon = Icons.Filled.Refresh,
                        title = "Новое устройство (без очистки данных)",
                        value = if (staticCount == com.neuromaniac.phantom.data.model.IdentifierCatalog.allItems.size) {
                            "Сейчас: $friendlyDevice • нажми для смены"
                        } else {
                            "Сгенерировать новые ID и сохранить без сброса аккаунта"
                        },
                        onClick = {
                            viewModel.regenerateStatic(current)
                            scope.launch {
                                snackbarHostState.showSnackbar("Сгенерировано и сохранено новое устройство!")
                            }
                        },
                    )
                }
                item {
                    SettingsRow(
                        icon = Icons.Filled.DeleteSweep,
                        title = "Очистить данные и включить рандом",
                        value = "Сброс кэша/данных (Root) + новые ID при запуске",
                        iconTint = Color(0xFFEF4444),
                        onClick = { showClearDataConfirm = true },
                    )
                }
                item {
                    val audit = com.neuromaniac.phantom.data.model.ProfileAudit.evaluate(current)
                    val tint = when {
                        audit.score >= 85 -> Color(0xFF10B981)
                        audit.score >= 60 -> Color(0xFFF59E0B)
                        else -> Color(0xFFEF4444)
                    }
                    SettingsRow(
                        icon = Icons.Filled.Fingerprint,
                        title = "Аудит профиля: ${audit.score}/100",
                        value = if (audit.warnings.isEmpty()) {
                            "Противоречий не найдено"
                        } else {
                            audit.warnings.first() + " (нажми, чтобы выровнять)"
                        },
                        iconTint = tint,
                        onClick = {
                            if (audit.warnings.isEmpty()) {
                                scope.launch { snackbarHostState.showSnackbar("Профиль согласован (${audit.score}/100)") }
                            } else {
                                viewModel.fixConsistency(current) { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            }
                        },
                    )
                }
                item {
                    SettingsRow(
                        icon = Icons.Filled.Smartphone,
                        title = "Шаблон устройства",
                        value = friendlyDevice,
                        onClick = { onDeviceTemplateClick(profileId) },
                    )
                }
                item {
                    SettingsRow(
                        icon = Icons.Filled.Fingerprint,
                        title = "Идентификаторы",
                        value = "Настроено: ${current.configuredIdentifierCount}",
                        onClick = { onIdentifiersClick(profileId) },
                    )
                }
                item {
                    SettingsRow(
                        icon = Icons.Filled.PhoneAndroid,
                        title = "Приложения профиля",
                        value = app.name,
                        onClick = { onAppsUsingProfileClick(current.appId) },
                    )
                }
                item {
                    SettingsRow(
                        icon = Icons.Filled.RocketLaunch,
                        title = "Параметры запуска",
                        value = if (current.skipLaunchConfirmation) "Мгновенный запуск" else "Подтверждение перед запуском",
                        onClick = { onLaunchOptionsClick(profileId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    iconTint: Color? = null,
) {
    ArrowPreference(
        title = title,
        summary = value,
        startAction = {
            Icon(
                icon,
                contentDescription = null,
                tint = iconTint ?: MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
        onClick = onClick,
    )
}
