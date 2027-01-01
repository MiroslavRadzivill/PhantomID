package com.neuromaniac.phantom.ui.slots

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.draw.clip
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
import com.neuromaniac.phantom.data.SlotMetaCodec
import com.neuromaniac.phantom.data.model.CarrierProfiles
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.ProfileConsistencyChecker
import com.neuromaniac.phantom.data.repository.ProfileRepository
import com.neuromaniac.phantom.ui.appspoof.AppSpoofViewModel
import com.neuromaniac.phantom.ui.shortcut.ShortcutBadgeHelper
import kotlinx.coroutines.launch
import org.json.JSONObject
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
    val bgRestricted by viewModel.bgRestricted.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var newSlotName by remember { mutableStateOf("Аккаунт 1") }
    var saveBeforeNewName by remember { mutableStateOf("Аккаунт 1") }
    var showNewAccountDialog by remember { mutableStateOf(false) }
    var selectedCountryCode by remember { mutableStateOf<String?>(null) }
    var previewIdentity by remember { mutableStateOf<ProfileRepository.IdentityPreview?>(null) }
    var renameTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var renameText by remember { mutableStateOf("") }
    var overwriteTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshSlots()
        viewModel.refreshBackgroundRestricted()
    }
    LaunchedEffect(slots.size) {
        val nextName = "Аккаунт ${slots.size + 1}"
        if (newSlotName.startsWith("Аккаунт ")) newSlotName = nextName
        if (saveBeforeNewName.startsWith("Аккаунт ")) saveBeforeNewName = nextName
    }

    fun notify(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val activeSlot = slots.firstOrNull { it.slotId == activeSlotId }

    // Safe "New clean account" dialog
    if (showNewAccountDialog) {
        val currentPreview = previewIdentity ?: viewModel.rollIdentity(selectedCountryCode).also {
            previewIdentity = it
        }
        val countries = remember { CarrierProfiles.countries() }
        OverlayDialog(
            show = true,
            onDismissRequest = { showNewAccountDialog = false },
            title = "Подбор нового образа",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Выбери страну или крути рандом — модель, оператор, таймзона и ID подберутся согласованно:",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item {
                        val selected = selectedCountryCode == null
                        Surface(
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                selectedCountryCode = null
                                previewIdentity = viewModel.rollIdentity(null)
                            },
                        ) {
                            Text(
                                text = "🎲 Любая",
                                color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    items(countries, key = { it.code }) { country ->
                        val selected = selectedCountryCode == country.code
                        Surface(
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                selectedCountryCode = country.code
                                previewIdentity = viewModel.rollIdentity(country.code)
                            },
                        ) {
                            Text(
                                text = "${country.flag} ${country.code}",
                                color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentPreview.modelLabel,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${currentPreview.carrier.shortLabel} • ${currentPreview.timezone}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "ID: ${currentPreview.androidIdShort}… • IMEI: ${currentPreview.imeiShort}… • Android ${currentPreview.preset.androidVersion}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = MiuixTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                onClick = { previewIdentity = viewModel.rollIdentity(selectedCountryCode) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Shuffle,
                                        contentDescription = "Ещё раз",
                                        tint = MiuixTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Ещё",
                                        style = MiuixTheme.textStyles.footnote2,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Сохранить текущий аккаунт в слот перед сбросом:",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(6.dp))
                TextField(
                    value = saveBeforeNewName,
                    onValueChange = { saveBeforeNewName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val name = saveBeforeNewName.ifBlank { "Аккаунт ${slots.size + 1}" }
                        val chosen = currentPreview
                        showNewAccountDialog = false
                        viewModel.startNewCleanAccount(context, name, ::notify, chosenIdentity = chosen)
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Сохранить текущий → Применить")
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SlotActionButton(
                        icon = Icons.Filled.Shuffle,
                        label = "Только сменить ID",
                        tint = MiuixTheme.colorScheme.primary,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1.2f),
                        onClick = {
                            val chosen = currentPreview
                            showNewAccountDialog = false
                            viewModel.applyIdentityToCurrent(chosen, ::notify)
                        },
                    )
                    SlotActionButton(
                        icon = Icons.Filled.Delete,
                        label = "Сброс без сохр.",
                        tint = MiuixTheme.colorScheme.error,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val chosen = currentPreview
                            showNewAccountDialog = false
                            viewModel.startNewCleanAccount(context, null, ::notify, chosenIdentity = chosen)
                        },
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    text = "Отмена",
                    onClick = { showNewAccountDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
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
            // Active slot banner
            if (activeSlot != null) {
                item {
                    Surface(
                        color = MiuixTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Сейчас активен: ${activeSlot.title}",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = activeSlot.modelLabel.ifBlank { "Устройство" },
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                text = "Открыть",
                                onClick = { viewModel.launchTarget(context, ::notify) },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }

            // Save current account card
            item {
                val modelLabel = profile?.let {
                    listOfNotNull(
                        it.customDeviceManufacturer ?: it.identifierValues["build_manufacturer"],
                        it.customDeviceName ?: it.identifierValues["build_model"],
                    ).joinToString(" ").takeIf { s -> s.isNotBlank() }
                } ?: "Устройство"
                val carrierLabel = profile?.let {
                    val code = it.identifierValues["sim_operator"] ?: it.identifierValues["network_operator"]
                    CarrierProfiles.byOpCode(code)?.shortLabel ?: code
                }.orEmpty().ifBlank { "—" }
                val androidIdShort = profile?.identifierValues?.get("android_id")?.take(8) ?: "—"

                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bookmarks,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Сохранить текущий аккаунт",
                                style = MiuixTheme.textStyles.subtitle,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (isBusy) {
                                CircularProgressIndicator(size = 18.dp)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "$modelLabel • $carrierLabel • ID: $androidIdShort…",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = MiuixTheme.colorScheme.primary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = "1 активный слот • 0 МБ лишней RAM • O(1) FAST свап",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        TextField(
                            value = newSlotName,
                            onValueChange = { newSlotName = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { viewModel.saveCurrentToSlot(newSlotName, ::notify) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1.25f),
                            ) {
                                Text(if (isBusy) "Ждите…" else "Сохранить слот")
                            }
                            Surface(
                                color = MiuixTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    if (!isBusy) {
                                        previewIdentity = viewModel.rollIdentity(selectedCountryCode)
                                        showNewAccountDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Новый образ",
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Opt-in background restriction (standby-bucket=restricted)
            item {
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ограничить фон",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "standby-bucket: restricted (экономит RAM, может задержать пуши)",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = bgRestricted,
                            onCheckedChange = {
                                if (!isBusy) viewModel.toggleBackgroundRestricted(::notify)
                            },
                        )
                    }
                }
            }

            // Simple explainer card
            if (slots.isEmpty()) {
                item {
                    Surface(
                        color = MiuixTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Как пользоваться слотами",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "1. Войди в первый аккаунт внутри приложения.\n" +
                                    "2. Нажми «Сохранить слот» — сохранятся данные входа и ID устройства.\n" +
                                    "3. Нажми «Новый образ», чтобы чисто войти во второй аккаунт.\n" +
                                    "4. Переключайся между слотами в 1 тап кнопкой «Войти».",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                val duplicateIds = slots.mapNotNull { slot ->
                    runCatching { JSONObject(slot.valuesJson).optString("android_id").takeIf { it.isNotBlank() } }.getOrNull()
                }.groupingBy { it }.eachCount().count { it.value > 1 }
                if (duplicateIds > 0) {
                    item {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "У нескольких слотов совпадает Android ID. «Сохранить слот» снимает текущий образ, а для нового устройства и страны нажми «+ Новый образ».",
                                style = MiuixTheme.textStyles.footnote2,
                                color = Color(0xFFF59E0B),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                item {
                    Text(
                        text = "Сохранённые аккаунты (${slots.size})",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                items(slots, key = { it.slotId }) { slot ->
                    SlotCard(
                        slot = slot,
                        isActive = slot.slotId == activeSlotId,
                        enabled = !isBusy,
                        onLoad = { viewModel.restoreSlot(context, slot, ::notify) },
                        onPinShortcut = {
                            val ok = ShortcutBadgeHelper.pinSlotShortcut(
                                context = context,
                                appId = appId,
                                appName = viewModel.appInfo.name,
                                appIcon = viewModel.appInfo.icon,
                                slot = slot,
                            )
                            notify(if (ok) "Ярлык «${slot.title}» отправлен на рабочий стол" else "Лаунчер не поддерживает закрепление ярлыков")
                        },
                        onBackup = { viewModel.backupSlot(slot, ::notify) },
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
    onPinShortcut: () -> Unit,
    onBackup: () -> Unit,
    onOverwrite: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val badgeColor = remember(slot.slotId, slot.badgeColor) {
        Color(slot.badgeColor ?: SlotMetaCodec.pickBadgeColor(slot.slotId))
    }
    val modeLabel = when (slot.storageMode) {
        SlotMetaCodec.STORAGE_HYBRID -> "FAST+TAR"
        SlotMetaCodec.STORAGE_FAST -> "FAST"
        SlotMetaCodec.STORAGE_MISSING -> "ПУСТО"
        else -> "TAR"
    }
    val modeColor = when (slot.storageMode) {
        SlotMetaCodec.STORAGE_HYBRID, SlotMetaCodec.STORAGE_FAST -> Color(0xFF10B981)
        SlotMetaCodec.STORAGE_MISSING -> MiuixTheme.colorScheme.error
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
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
    val meta = remember(slot.valuesJson) {
        runCatching {
            val obj = JSONObject(slot.valuesJson)
            val map = obj.keys().asSequence().associateWith { obj.optString(it) }
            val shortId = map["android_id"]?.take(8).orEmpty().ifBlank { "—" }
            val opCode = map["sim_operator"].orEmpty().ifBlank { map["network_operator"].orEmpty() }
            val carrier = CarrierProfiles.byOpCode(opCode)?.shortLabel ?: opCode.ifBlank { "—" }
            val issues = ProfileConsistencyChecker.check(
                values = map,
                rules = map.keys.associateWith { IdentifierRuleType.STATIC },
            )
            Triple(shortId, carrier, issues.size)
        }.getOrDefault(Triple("—", "—", 0))
    }

    Surface(
        color = MiuixTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        border = if (isActive) BorderStroke(1.25.dp, MiuixTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(badgeColor),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = slot.title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = modeLabel,
                        color = modeColor,
                        style = MiuixTheme.textStyles.footnote2,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (isActive) {
                    Spacer(Modifier.width(6.dp))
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
                text = "${slot.modelLabel.ifBlank { "Устройство" }} • ${meta.second}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ID: ${meta.first}… • $dateStr • $sizeStr",
                    style = MiuixTheme.textStyles.footnote2,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                if (meta.third > 0) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Есть расхождения",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "SIM (${meta.third})",
                        style = MiuixTheme.textStyles.footnote2,
                        color = Color(0xFFF59E0B),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onLoad,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isActive) "Перезагрузить профиль слота" else "Войти в этот слот")
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SlotActionButton(
                    icon = Icons.Filled.Home,
                    label = "Ярлык",
                    tint = MiuixTheme.colorScheme.primary,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    onClick = onPinShortcut,
                )
                SlotActionButton(
                    icon = Icons.Filled.Save,
                    label = if (slot.storageMode == SlotMetaCodec.STORAGE_HYBRID) "Обн. бэкап" else "Бэкап .tar",
                    tint = MiuixTheme.colorScheme.onSurface,
                    enabled = enabled,
                    modifier = Modifier.weight(1.1f),
                    onClick = onBackup,
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SlotActionButton(
                    icon = Icons.Filled.Refresh,
                    label = "Обновить",
                    tint = MiuixTheme.colorScheme.onSurface,
                    enabled = enabled,
                    modifier = Modifier.weight(1.1f),
                    onClick = onOverwrite,
                )
                SlotActionButton(
                    icon = Icons.Filled.Edit,
                    label = "Имя",
                    tint = MiuixTheme.colorScheme.onSurface,
                    enabled = enabled,
                    modifier = Modifier.weight(0.9f),
                    onClick = onRename,
                )
                SlotActionButton(
                    icon = Icons.Filled.Delete,
                    label = "Удалить",
                    tint = MiuixTheme.colorScheme.error,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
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
            Spacer(Modifier.width(4.dp))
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
