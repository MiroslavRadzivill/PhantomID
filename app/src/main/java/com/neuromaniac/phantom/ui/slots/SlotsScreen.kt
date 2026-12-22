package com.neuromaniac.phantom.ui.slots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.neuromaniac.phantom.ui.appspoof.AppSpoofViewModel
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SlotsScreen(
    appId: String,
    onBack: () -> Unit,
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
    val slots by viewModel.slots.collectAsState()
    val activeSlotId by viewModel.activeSlotId.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var newSlotName by remember { mutableStateOf("Аккаунт 1") }
    var renameTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var renameText by remember { mutableStateOf("") }
    var overwriteTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshSlots()
    }
    LaunchedEffect(slots.size) {
        if (newSlotName.startsWith("Аккаунт ")) {
            newSlotName = "Аккаунт ${slots.size + 1}"
        }
    }

    fun notify(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    renameTarget?.let { target ->
        OverlayDialog(
            show = true,
            onDismissRequest = { renameTarget = null },
            title = "Переименовать слот",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = "Отмена",
                        onClick = { renameTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = "Сохранить",
                        onClick = {
                            val t = target
                            val txt = renameText
                            renameTarget = null
                            viewModel.renameSlot(t, txt, ::notify)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    overwriteTarget?.let { target ->
        OverlayDialog(
            show = true,
            onDismissRequest = { overwriteTarget = null },
            title = "Обновить слот «${target.title}»?",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Текущие данные приложения и текущие ID устройства перезапишут этот слот.",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = "Отмена",
                        onClick = { overwriteTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = "Перезаписать",
                        onClick = {
                            val t = target
                            overwriteTarget = null
                            viewModel.overwriteSlot(t, ::notify)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    deleteTarget?.let { target ->
        OverlayDialog(
            show = true,
            onDismissRequest = { deleteTarget = null },
            title = "Удалить «${target.title}»?",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Сохранённая сессия и её снимок ID будут удалены с устройства без возможности восстановления.",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = "Отмена",
                        onClick = { deleteTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = "Удалить",
                        onClick = {
                            val t = target
                            deleteTarget = null
                            viewModel.deleteSlot(t, ::notify)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "Слоты • ${viewModel.appInfo.name}",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(
                state = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Новый слот сессии",
                                style = MiuixTheme.textStyles.subtitle,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (isBusy) {
                                CircularProgressIndicator(size = 18.dp)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        val modelLabel = profile?.let {
                            listOfNotNull(
                                it.customDeviceManufacturer ?: it.identifierValues["build_manufacturer"],
                                it.customDeviceName ?: it.identifierValues["build_model"],
                            ).joinToString(" ").takeIf { s -> s.isNotBlank() }
                        }
                        Text(
                            text = if (modelLabel != null) {
                                "Сохранит данные (/data/user/0 + песочницу) и текущую личность ($modelLabel)."
                            } else {
                                "Сохраняет локальные данные приложения (/data/user/0 + песочницу) вместе с текущими ID."
                            },
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextField(
                                value = newSlotName,
                                onValueChange = { newSlotName = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                text = if (isBusy) "Ждите…" else "Создать",
                                onClick = { viewModel.saveCurrentToSlot(newSlotName, ::notify) },
                                enabled = !isBusy,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }

            if (slots.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Сохранённых слотов пока нет.\nВойдите в аккаунт и нажмите «Создать» выше.",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            } else {
                items(slots, key = { it.slotId }) { slot ->
                    SlotCard(
                        slot = slot,
                        isActive = slot.slotId == activeSlotId,
                        enabled = !isBusy,
                        onLoad = { viewModel.restoreSlot(context, slot, ::notify) },
                        onOverwrite = { overwriteTarget = slot },
                        onRename = {
                            renameText = slot.title
                            renameTarget = slot
                        },
                        onDelete = { deleteTarget = slot },
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotCard(
    slot: SessionSlotInfo,
    isActive: Boolean,
    enabled: Boolean,
    onLoad: () -> Unit,
    onOverwrite: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val sizeStr = remember(slot.sizeBytes) {
        if (slot.sizeBytes >= 1024 * 1024) {
            String.format(Locale.US, "%.1f МБ", slot.sizeBytes / (1024.0 * 1024.0))
        } else {
            "${slot.sizeBytes / 1024} КБ"
        }
    }
    val dateStr = remember(slot.savedAtMs) {
        if (slot.savedAtMs > 0L) {
            SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(slot.savedAtMs))
        } else {
            "—"
        }
    }
    val shortId = remember(slot.valuesJson) {
        runCatching {
            JSONObject(slot.valuesJson).optString("android_id").take(8).ifBlank { "—" }
        }.getOrDefault("—")
    }

    Surface(
        color = MiuixTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = slot.title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isActive) {
                    Surface(
                        color = MiuixTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = "Активен",
                            color = MiuixTheme.colorScheme.primary,
                            style = MiuixTheme.textStyles.footnote2,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = "${slot.modelLabel.ifBlank { "Устройство" }} • $dateStr • $sizeStr",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Android ID: $shortId…",
                style = MiuixTheme.textStyles.footnote2,
                fontFamily = FontFamily.Monospace,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SlotActionButton(
                    icon = Icons.Filled.PlayArrow,
                    label = "Загрузить",
                    tint = MiuixTheme.colorScheme.primary,
                    enabled = enabled,
                    modifier = Modifier.weight(1.3f),
                    onClick = onLoad,
                )
                SlotActionButton(
                    icon = Icons.Filled.Refresh,
                    label = "Обновить",
                    tint = MiuixTheme.colorScheme.onSurface,
                    enabled = enabled,
                    modifier = Modifier.weight(1.2f),
                    onClick = onOverwrite,
                )
                SlotActionButton(
                    icon = Icons.Filled.Edit,
                    label = "Имя",
                    tint = MiuixTheme.colorScheme.onSurface,
                    enabled = enabled,
                    modifier = Modifier.weight(0.95f),
                    onClick = onRename,
                )
                SlotActionButton(
                    icon = Icons.Filled.Delete,
                    label = "Удалить",
                    tint = MiuixTheme.colorScheme.error,
                    enabled = enabled,
                    modifier = Modifier.weight(1.1f),
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun SlotActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
        onClick = { if (enabled) onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) tint else tint.copy(alpha = 0.4f),
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = if (enabled) tint else tint.copy(alpha = 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
