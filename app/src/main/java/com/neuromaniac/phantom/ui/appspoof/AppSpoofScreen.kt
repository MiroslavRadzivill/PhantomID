package com.neuromaniac.phantom.ui.appspoof

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.data.SessionSlotInfo
import com.neuromaniac.phantom.data.model.DevicePresetSpec
import com.neuromaniac.phantom.data.model.IdentifierCatalog
import com.neuromaniac.phantom.data.model.IdentifierItem
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.IdentifierValueGenerator
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import com.neuromaniac.phantom.ui.components.AppIconBadge
import com.neuromaniac.phantom.ui.components.SectionHeader
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppSpoofScreen(
    appId: String,
    onBack: () -> Unit,
    onOpenSlots: () -> Unit,
) {
    val context = LocalContext.current
    val application = context.applicationContext as PrivacyKitApplication
    val viewModel: AppSpoofViewModel = viewModel(
        key = "app_spoof_$appId",
        factory = viewModelFactory {
            initializer {
                AppSpoofViewModel(
                    appId = appId,
                    appResolver = application.container.appResolver,
                    profileRepository = application.container.profileRepository,
                    serviceConnection = application.container.xposedServiceConnection,
                    appPreferences = application.container.appPreferences,
                    profileLauncher = application.container.profileLauncher,
                )
            }
        },
    )

    val profile by viewModel.profile.collectAsState()
    val autoClear by viewModel.autoClearOnRefresh.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val slots by viewModel.slots.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.refreshSlots()
    }

    var editingItem by remember { mutableStateOf<IdentifierItem?>(null) }
    var showPresetsDialog by remember { mutableStateOf(false) }

    fun notify(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun copyToClipboard(label: String, value: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        notify("Скопировано: $label")
    }

    val currentProfile = profile
    val isEnabled = currentProfile != null && !currentProfile.archived
    val connected = viewModel.isServiceConnected()
    val inScope = viewModel.isInLSPosedScope()

    // Inline editor dialog for any identifier
    val activeEdit = editingItem
    if (activeEdit != null && currentProfile != null) {
        val currentRule = currentProfile.identifierRules[activeEdit.key] ?: activeEdit.defaultRule
        val currentVal = currentProfile.identifierValues[activeEdit.key].orEmpty()
        var selectedRule by remember(activeEdit.key, currentProfile.id) { mutableStateOf(currentRule) }
        var draftValue by remember(activeEdit.key, currentProfile.id) { mutableStateOf(currentVal) }

        OverlayDialog(
            show = true,
            onDismissRequest = { editingItem = null },
            title = activeEdit.label,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(
                    IdentifierRuleType.STATIC to "Подменять (значение ниже)",
                    IdentifierRuleType.CUSTOM to "Своё значение (фиксированное)",
                    IdentifierRuleType.RANDOM_PER_LAUNCH to "Новый рандом при каждом запуске",
                    IdentifierRuleType.REAL to "Реальное (не подменять)",
                )
                options.forEach { (rule, label) ->
                    RadioButtonPreference(
                        title = label,
                        selected = selectedRule == rule,
                        onClick = {
                            selectedRule = rule
                            if ((rule == IdentifierRuleType.STATIC || rule == IdentifierRuleType.CUSTOM) && draftValue.isBlank()) {
                                draftValue = IdentifierValueGenerator.generate(
                                    activeEdit.key,
                                    System.nanoTime() xor activeEdit.key.hashCode().toLong(),
                                )
                            }
                        },
                    )
                }

                if (selectedRule == IdentifierRuleType.STATIC || selectedRule == IdentifierRuleType.CUSTOM) {
                    if (activeEdit.key == "storage_sandbox") {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = "markers",
                                onClick = { draftValue = "markers" },
                                modifier = Modifier.weight(1f),
                                colors = if (draftValue == "markers") ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                            )
                            TextButton(
                                text = "strict",
                                onClick = { draftValue = "strict" },
                                modifier = Modifier.weight(1f),
                                colors = if (draftValue == "strict") ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            value = draftValue,
                            onValueChange = { draftValue = it },
                            singleLine = true,
                            textStyle = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                if (draftValue.isNotBlank()) {
                                    copyToClipboard(activeEdit.label, draftValue)
                                }
                            },
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Копировать")
                        }
                        IconButton(
                            onClick = {
                                draftValue = IdentifierValueGenerator.generate(
                                    activeEdit.key,
                                    System.nanoTime() xor activeEdit.key.hashCode().toLong(),
                                )
                            },
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Случайное значение")
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    TextButton(
                        text = "Отмена",
                        onClick = { editingItem = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = "Сохранить",
                        onClick = {
                            viewModel.updateFieldRuleAndValue(activeEdit.key, selectedRule, draftValue)
                            editingItem = null
                            notify("Сохранено: ${activeEdit.label}")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    // Device preset picker dialog
    if (showPresetsDialog) {
        OverlayDialog(
            show = true,
            onDismissRequest = { showPresetsDialog = false },
            title = "Выбрать модель устройства",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(modifier = Modifier.height(340.dp)) {
                    items(RandomDevicePresets.presets) { preset ->
                        PresetRow(
                            preset = preset,
                            onClick = {
                                showPresetsDialog = false
                                viewModel.applyPreset(preset, ::notify)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = "Закрыть",
                    onClick = { showPresetsDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = viewModel.appInfo.name,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.refreshAllAndApply(context, ::notify) },
                        enabled = !isBusy && currentProfile != null,
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Реинкарнация")
                    }
                    IconButton(
                        onClick = { viewModel.launchTarget(context, ::notify) },
                        enabled = currentProfile != null,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Запустить")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
    ) { innerPadding ->
        if (currentProfile == null) {
            Box(modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            // Top Faker Control Card
            item {
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIconBadge(viewModel.appInfo, size = 46)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = viewModel.appInfo.name,
                                    style = MiuixTheme.textStyles.title4,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = viewModel.appInfo.packageName,
                                    style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = isEnabled,
                                onCheckedChange = { checked -> viewModel.setSpoofEnabled(checked, ::notify) },
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        val statusText = when {
                            !connected -> "LSPosed не активен — включите модуль в LSPosed Manager"
                            !inScope && isEnabled -> "Приложение ещё не в Scope LSPosed (нажмите, чтобы добавить)"
                            isEnabled -> "Подмена активна • LSPosed Scope OK"
                            else -> "Подмена выключена (данные готовы, включите тумблер или «Обновить»)"
                        }
                        Text(
                            text = statusText,
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (connected && (inScope || !isEnabled)) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = connected && !inScope) { viewModel.requestScope(::notify) }
                                .padding(vertical = 2.dp),
                        )

                        Spacer(Modifier.height(12.dp))

                        // Main Faker "Реинкарнация" button
                        Button(
                            onClick = { viewModel.refreshAllAndApply(context, ::notify) },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isBusy) {
                                    "Реинкарнация..."
                                } else if (autoClear) {
                                    "Реинкарнация (Новый образ + Сброс)"
                                } else {
                                    "Обновить образ + Стоп"
                                },
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        // Auto-clear + stop switch right under main button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setAutoClearOnRefresh(!autoClear) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Полная очистка при реинкарнации",
                                    style = MiuixTheme.textStyles.body2,
                                )
                                Text(
                                    text = "Стирает data, внешние метки и виртуальную песочницу",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Switch(
                                checked = autoClear,
                                onCheckedChange = viewModel::setAutoClearOnRefresh,
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        // Secondary quick action row: Стоп | Сброс | Модель | Слоты | Старт
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            QuickActionChip(
                                icon = Icons.Filled.Stop,
                                label = "Стоп",
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.forceStopTarget(::notify) },
                            )
                            QuickActionChip(
                                icon = Icons.Filled.DeleteSweep,
                                label = "Сброс",
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.clearTargetData(::notify) },
                            )
                            QuickActionChip(
                                icon = Icons.Filled.Smartphone,
                                label = "Модель",
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                                onClick = { showPresetsDialog = true },
                            )
                            QuickActionChip(
                                icon = Icons.Filled.Bookmarks,
                                label = if (slots.isEmpty()) "Слоты" else "Слоты (${slots.size})",
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenSlots,
                            )
                            QuickActionChip(
                                icon = Icons.Filled.PlayArrow,
                                label = "Старт",
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.launchTarget(context, ::notify) },
                            )
                        }
                    }
                }
            }

            // Active fields summary + Select All / Deselect All bar
            item {
                val totalFields = IdentifierCatalog.allItems.size
                val activeFields = IdentifierCatalog.allItems.count { item ->
                    val rule = currentProfile.identifierRules[item.key] ?: item.defaultRule
                    rule != IdentifierRuleType.REAL
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Параметры: $activeFields / $totalFields",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "Все вкл",
                        onClick = { viewModel.setAllFieldsEnabled(true, ::notify) },
                    )
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        text = "Снять все",
                        onClick = { viewModel.setAllFieldsEnabled(false, ::notify) },
                    )
                }
            }

            // All spoofed identifiers directly on the same screen!
            IdentifierCatalog.groups.forEach { group ->
                item { SectionHeader(group.title) }
                items(group.items, key = { it.key }) { item ->
                    val rule = currentProfile.identifierRules[item.key] ?: item.defaultRule
                    val stored = currentProfile.identifierValues[item.key].orEmpty()
                    val isSpoofed = rule != IdentifierRuleType.REAL
                    val isRandomPerLaunch = rule == IdentifierRuleType.RANDOM_PER_LAUNCH
                    val displayValue = when {
                        !isSpoofed && stored.isNotBlank() -> "Выкл (реальное) • $stored"
                        !isSpoofed -> "Выкл (реальное)"
                        isRandomPerLaunch -> "Рандом при каждом запуске"
                        else -> stored.ifBlank { "Не задано — нажмите ↻" }
                    }
                    SpoofFieldRow(
                        label = item.label,
                        value = displayValue,
                        isSpoofed = isSpoofed,
                        isRandomPerLaunch = isRandomPerLaunch,
                        onToggleActive = { checked -> viewModel.toggleFieldEnabled(item.key, checked) },
                        onRowClick = { editingItem = item },
                        onToggleRandomMode = { viewModel.toggleFieldRandomMode(item.key, ::notify) },
                        onRandomizeClick = { viewModel.regenerateSingle(item.key, ::notify) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MiuixTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SpoofFieldRow(
    label: String,
    value: String,
    isSpoofed: Boolean,
    isRandomPerLaunch: Boolean,
    onToggleActive: (Boolean) -> Unit,
    onRowClick: () -> Unit,
    onToggleRandomMode: () -> Unit,
    onRandomizeClick: () -> Unit,
) {
    Surface(
        color = if (isSpoofed) {
            MiuixTheme.colorScheme.surfaceContainer
        } else {
            MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onRowClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Active checkmark (галка)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable { onToggleActive(!isSpoofed) },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = if (isSpoofed) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(7.dp),
                    border = if (isSpoofed) null else BorderStroke(1.5.dp, MiuixTheme.colorScheme.outline),
                    modifier = Modifier.size(22.dp),
                ) {
                    if (isSpoofed) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Активно",
                                tint = MiuixTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = if (isSpoofed) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                    color = if (isSpoofed) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(onClick = onToggleRandomMode) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = "Рандом при каждом запуске",
                    tint = if (isRandomPerLaunch) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantActions
                    },
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = onRandomizeClick) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Сгенерировать случайное значение",
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PresetRow(
    preset: DevicePresetSpec,
    onClick: () -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "${preset.manufacturer} ${preset.model}",
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "${preset.device} • Android ${preset.androidVersion} • ${preset.ramMb / 1024} ГБ • ${preset.glRenderer}",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
