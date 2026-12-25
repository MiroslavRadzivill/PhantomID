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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.data.model.CarrierProfiles
import com.neuromaniac.phantom.data.model.CarrierSpec
import com.neuromaniac.phantom.data.model.DevicePresetSpec
import com.neuromaniac.phantom.data.model.IdentifierCatalog
import com.neuromaniac.phantom.data.model.IdentifierItem
import com.neuromaniac.phantom.data.model.IdentifierRuleType
import com.neuromaniac.phantom.data.model.ProfileConsistencyChecker
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import com.neuromaniac.phantom.data.repository.ProfileRepository
import com.neuromaniac.phantom.ui.components.AppIconBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider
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
    val activeSlotId by viewModel.activeSlotId.collectAsState()
    val processSyncState by viewModel.processSyncState.collectAsState()
    val causalBusResult by viewModel.causalBusResult.collectAsState()
    val isCheckingCausalBus by viewModel.isCheckingCausalBus.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSlots()
                viewModel.refreshProcessSync()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(
        profile?.id,
        profile?.archived,
        profile?.customDeviceName,
        profile?.customDeviceManufacturer,
        profile?.identifierRules,
        profile?.identifierValues,
    ) {
        if (profile != null) {
            delay(180L)
            viewModel.refreshProcessSync()
        }
    }

    var expertMode by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<IdentifierItem?>(null) }
    var showPresetsDialog by remember { mutableStateOf(false) }
    var showCarriersDialog by remember { mutableStateOf(false) }
    var syncTimezoneOnCarrier by remember { mutableStateOf(true) }
    var showQuickSaveDialog by remember { mutableStateOf(false) }
    var quickSaveName by remember { mutableStateOf("Аккаунт 1") }
    val expandedGroups = remember {
        mutableStateMapOf<String, Boolean>().apply {
            IdentifierCatalog.groups.forEachIndexed { idx, g -> put(g.title, idx == 0 || g.title.contains("Телефония")) }
        }
    }

    LaunchedEffect(slots.size) {
        if (quickSaveName.startsWith("Аккаунт ")) quickSaveName = "Аккаунт ${slots.size + 1}"
    }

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

    val issues = remember(currentProfile?.identifierValues, currentProfile?.identifierRules) {
        if (currentProfile == null) emptyList()
        else ProfileConsistencyChecker.check(currentProfile.identifierValues, currentProfile.identifierRules)
    }
    val issueKeys = remember(issues) { issues.flatMap { it.keys }.toSet() }
    val activeSlot = slots.firstOrNull { it.slotId == activeSlotId }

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
                if (activeEdit.hint.isNotBlank()) {
                    Text(
                        text = activeEdit.hint,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                val options = listOf(
                    IdentifierRuleType.STATIC to "Фиксированное (значение ниже)",
                    IdentifierRuleType.CUSTOM to "Своё значение (не менять)",
                    IdentifierRuleType.RANDOM_PER_LAUNCH to "Авто (новый при каждом запуске)",
                    IdentifierRuleType.REAL to "Реальное (не подменять)",
                )
                options.forEach { (rule, label) ->
                    RadioButtonPreference(
                        title = label,
                        selected = selectedRule == rule,
                        onClick = {
                            selectedRule = rule
                            if ((rule == IdentifierRuleType.STATIC || rule == IdentifierRuleType.CUSTOM) && draftValue.isBlank()) {
                                draftValue = viewModel.previewSingleValue(activeEdit.key)
                            }
                        },
                    )
                }

                if (selectedRule == IdentifierRuleType.STATIC || selectedRule == IdentifierRuleType.CUSTOM) {
                    if (activeEdit.key == "storage_sandbox") {
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = draftValue,
                            onValueChange = { draftValue = it },
                            singleLine = true,
                            textStyle = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { if (draftValue.isNotBlank()) copyToClipboard(activeEdit.label, draftValue) },
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Копировать")
                        }
                        IconButton(onClick = { draftValue = viewModel.previewSingleValue(activeEdit.key) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Случайное значение")
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    TextButton(text = "Отмена", onClick = { editingItem = null }, modifier = Modifier.weight(1f))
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
                        PresetRow(preset = preset) {
                            showPresetsDialog = false
                            viewModel.applyPreset(preset, ::notify)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(text = "Закрыть", onClick = { showPresetsDialog = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // Region & Carrier picker dialog
    if (showCarriersDialog) {
        OverlayDialog(
            show = true,
            onDismissRequest = { showCarriersDialog = false },
            title = "Регион и оператор SIM",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Автоматически согласует MCC/MNC сети и SIM, IMSI, ICCID (Luhn) и номер телефона.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { syncTimezoneOnCarrier = !syncTimezoneOnCarrier }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Синхронизировать часовой пояс",
                        style = MiuixTheme.textStyles.body2,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = syncTimezoneOnCarrier, onCheckedChange = { syncTimezoneOnCarrier = it })
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(modifier = Modifier.height(310.dp)) {
                    items(CarrierProfiles.carriers, key = { it.id }) { carrier ->
                        Surface(
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                showCarriersDialog = false
                                viewModel.applyCarrier(carrier, syncTimezoneOnCarrier, ::notify)
                            },
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(text = "${carrier.flag} ${carrier.countryName} · ${carrier.name}", style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Text(text = carrier.opCode, style = MiuixTheme.textStyles.footnote2, fontFamily = FontFamily.Monospace, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(text = "Закрыть", onClick = { showCarriersDialog = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // Quick save slot dialog
    if (showQuickSaveDialog) {
        OverlayDialog(
            show = true,
            onDismissRequest = { showQuickSaveDialog = false },
            title = "Сохранить текущий аккаунт",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Сохранит данные входа и текущие ID устройства в слот.",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    value = quickSaveName,
                    onValueChange = { quickSaveName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(text = "Отмена", onClick = { showQuickSaveDialog = false }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = "Сохранить",
                        onClick = {
                            val title = quickSaveName
                            showQuickSaveDialog = false
                            viewModel.saveCurrentToSlot(title, ::notify)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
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
                        Icon(Icons.Filled.Refresh, contentDescription = "Новый образ")
                    }
                    IconButton(
                        onClick = { viewModel.launchTarget(context, ::notify) },
                        enabled = currentProfile != null,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Открыть")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState, modifier = Modifier.navigationBarsPadding()) },
    ) { innerPadding ->
        if (currentProfile == null) {
            Box(modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            return@Scaffold
        }

        val activeRandomizable = IdentifierCatalog.allItems.filter { item ->
            item.key !in ProfileRepository.NON_RANDOMIZABLE_MODE_KEYS &&
                (currentProfile.identifierRules[item.key] ?: item.defaultRule) != IdentifierRuleType.REAL
        }
        val randomCount = activeRandomizable.count { item ->
            (currentProfile.identifierRules[item.key] ?: item.defaultRule) == IdentifierRuleType.RANDOM_PER_LAUNCH
        }
        val isAllRandom = activeRandomizable.isNotEmpty() && randomCount == activeRandomizable.size
        val isModelRandom = (currentProfile.identifierRules["build_model"] ?: IdentifierRuleType.STATIC) == IdentifierRuleType.RANDOM_PER_LAUNCH
        val isCarrierRandom = (currentProfile.identifierRules["sim_operator"] ?: IdentifierRuleType.STATIC) == IdentifierRuleType.RANDOM_PER_LAUNCH

        val modelLabel = if (isModelRandom) {
            "Случайная модель"
        } else {
            listOfNotNull(
                currentProfile.customDeviceManufacturer ?: currentProfile.identifierValues["build_manufacturer"],
                currentProfile.customDeviceName ?: currentProfile.identifierValues["build_model"],
            ).joinToString(" ").ifBlank { "Не задано" }
        }
        val opCode = currentProfile.identifierValues["sim_operator"].orEmpty()
            .ifBlank { currentProfile.identifierValues["network_operator"].orEmpty() }
        val currentCarrier = CarrierProfiles.byOpCode(opCode)
        val carrierText = if (isCarrierRandom) {
            "Случайная SIM"
        } else {
            currentCarrier?.shortLabel ?: opCode.ifBlank { "SIM не задана" }
        }
        val isAndroidIdRandom = (currentProfile.identifierRules["android_id"] ?: IdentifierRuleType.STATIC) == IdentifierRuleType.RANDOM_PER_LAUNCH
        val androidIdShort = if (isAndroidIdRandom) "авто" else (currentProfile.identifierValues["android_id"]?.take(8) ?: "—")

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()).navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            // 1. Hero Passport Card
            item {
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppIconBadge(viewModel.appInfo, size = 44)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(viewModel.appInfo.name, style = MiuixTheme.textStyles.title4, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val statusText = when {
                                    !connected -> "LSPosed не активен"
                                    !inScope && isEnabled -> "Нажмите, чтобы добавить в Scope"
                                    isEnabled -> "Подмена активна • Scope OK"
                                    else -> "Подмена выключена"
                                }
                                Text(
                                    text = statusText,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = if (connected && (inScope || !isEnabled)) MiuixTheme.colorScheme.primary else Color(0xFFF59E0B),
                                    modifier = Modifier.clickable(enabled = connected && !inScope) { viewModel.requestScope(::notify) },
                                )
                            }
                            Switch(checked = isEnabled, onCheckedChange = { viewModel.setSpoofEnabled(it, ::notify) })
                        }

                        Spacer(Modifier.height(10.dp))
                        // Mini passport strip
                        Surface(
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "$modelLabel  •  $carrierText",
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Android ID: ${if (isAndroidIdRandom) "новый при запуске" else "$androidIdShort…"}  •  Слот: ${activeSlot?.title ?: "не выбран"}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        // Prominent Master Switch: Randomize on every launch
                        Surface(
                            color = if (isAllRandom) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else MiuixTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isAllRandom) MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isBusy) {
                                    viewModel.setRandomPerLaunchEnabled(!isAllRandom, ::notify)
                                },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shuffle,
                                    contentDescription = null,
                                    tint = if (isAllRandom) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Рандом при каждом запуске",
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val randomSubtitle = when {
                                        isAllRandom -> "Вкл ($randomCount из ${activeRandomizable.size}) • новый при холодном старте"
                                        randomCount > 0 -> "Частично ($randomCount из ${activeRandomizable.size}) • нажмите, чтобы включить все"
                                        else -> "Выкл • фиксированные значения"
                                    }
                                    Text(
                                        text = randomSubtitle,
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = if (isAllRandom) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = isAllRandom,
                                    onCheckedChange = { checked ->
                                        if (!isBusy) viewModel.setRandomPerLaunchEnabled(checked, ::notify)
                                    },
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        // Live Consistency Banner
                        if (isAllRandom) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "На каждый холодный запуск: единая связка модель + SIM + ID",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = Color(0xFF10B981),
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        } else if (issues.isEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Профиль согласован (SIM, IMEI, Bluetooth)",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = Color(0xFF10B981),
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        } else {
                            Surface(
                                color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Найдены расхождения (${issues.size})",
                                            style = MiuixTheme.textStyles.footnote1,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFF59E0B),
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            text = "Починить",
                                            onClick = { viewModel.fixConsistency(::notify) },
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                        )
                                    }
                                    issues.take(3).forEach { issue ->
                                        Text(
                                            text = "• ${issue.message}",
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                    }
                                    if (issues.size > 3) {
                                        Text(
                                            text = "…и ещё ${issues.size - 3}",
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { viewModel.refreshAllAndApply(context, ::notify) },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isBusy) "Обновление…"
                                else if (autoClear) "Новый образ + Сброс данных"
                                else "Новый образ + Стоп",
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.setAutoClearOnRefresh(!autoClear) }.padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Стирать данные при новом образе",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = autoClear, onCheckedChange = viewModel::setAutoClearOnRefresh)
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickActionChip(Icons.Filled.Stop, "Стоп", !isBusy, Modifier.weight(1f)) { viewModel.forceStopTarget(::notify) }
                            QuickActionChip(Icons.Filled.DeleteSweep, "Очистить", !isBusy, Modifier.weight(1f)) { viewModel.clearTargetData(::notify) }
                            QuickActionChip(
                                Icons.Filled.Bookmarks,
                                if (slots.isEmpty()) "Слоты" else "Слоты (${slots.size})",
                                !isBusy,
                                Modifier.weight(1.1f),
                                onOpenSlots,
                            )
                            QuickActionChip(Icons.Filled.PlayArrow, "Открыть", !isBusy, Modifier.weight(1f)) { viewModel.launchTarget(context, ::notify) }
                        }
                    }
                }
            }

            // 1.5. Stale Process Radar & Incomplete Restore Banner
            if (isEnabled || processSyncState is com.neuromaniac.phantom.data.ProcessSyncState.IncompleteRestore) {
                item {
                    ProcessSyncBanner(
                        state = processSyncState,
                        isBusy = isBusy,
                        onRestart = { viewModel.forceStopTarget(::notify) },
                        onOpenSlots = onOpenSlots,
                        onRefresh = { viewModel.refreshProcessSync() },
                    )
                }
            }

            // 1.6. Read-Only Causal Bus (on-tap cross-app clues)
            item {
                CausalBusCard(
                    result = causalBusResult,
                    isChecking = isCheckingCausalBus,
                    onCheck = { viewModel.runCausalBus(context) },
                )
            }

            // 2. Simple / Expert Segmented Toggle
            item {
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ModeTab("Простой", !expertMode, Modifier.weight(1f)) { expertMode = false }
                        ModeTab("Эксперт (${IdentifierCatalog.allItems.size})", expertMode, Modifier.weight(1f)) { expertMode = true }
                    }
                }
            }

            if (!expertMode) {
                // SIMPLE MODE: 5 clean cards
                item {
                    SimpleSectionCard(
                        title = "1. Устройство",
                        subtitle = "$modelLabel • ${currentProfile.identifierValues["ram_mb"]?.toIntOrNull()?.div(1024) ?: "—"} ГБ ОЗУ • ${currentProfile.identifierValues["gl_renderer"].orEmpty().ifBlank { "—" }}",
                        detail = "IMEI: ${currentProfile.identifierValues["imei"].orEmpty().ifBlank { "—" }}",
                        actionLabel = "Выбрать",
                        onAction = { showPresetsDialog = true },
                    )
                }

                item {
                    val imsi = currentProfile.identifierValues["subscriber_id"].orEmpty()
                    val iccid = currentProfile.identifierValues["iccid"].orEmpty()
                    val phone = currentProfile.identifierValues["phone_number"].orEmpty()
                    SimpleSectionCard(
                        title = "2. Регион и SIM-карта",
                        subtitle = currentCarrier?.fullLabel ?: "Код оператора: ${opCode.ifBlank { "—" }}",
                        detail = "Тел: $phone\nIMSI: $imsi • ICCID: ${iccid.take(10)}…",
                        actionLabel = "Выбрать",
                        onAction = { showCarriersDialog = true },
                        secondaryLabel = "Обновить SIM",
                        onSecondary = { viewModel.regenerateSimGroup(::notify) },
                    )
                }

                item {
                    val wifiMac = currentProfile.identifierValues["wifi_mac"].orEmpty()
                    val btName = currentProfile.identifierValues["bt_name"].orEmpty()
                    SimpleSectionCard(
                        title = "3. Идентификаторы и сеть",
                        subtitle = "Android ID: $androidIdShort… • BT: $btName",
                        detail = "Wi-Fi MAC: $wifiMac",
                        actionLabel = "Новые ID",
                        onAction = { viewModel.regenerateIdsGroup(::notify) },
                        secondaryLabel = "Новая сеть",
                        onSecondary = { viewModel.regenerateNetworkGroup(::notify) },
                    )
                }

                item {
                    val protectionKeys = listOf(
                        "storage_sandbox", "webview_shield", "proc_virtualize",
                        "hide_root_apps", "hide_accounts", "sensor_noise", "video_codec_4k",
                    )
                    Surface(
                        color = MiuixTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "4. Защита и изоляция",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                            protectionKeys.forEachIndexed { idx, key ->
                                val item = IdentifierCatalog.itemByKey(key)
                                val checked = (currentProfile.identifierRules[key] ?: item.defaultRule) != IdentifierRuleType.REAL
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.toggleFieldEnabled(key, !checked) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.label, style = MiuixTheme.textStyles.body2)
                                        Text(
                                            text = item.hint,
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(checked = checked, onCheckedChange = { viewModel.toggleFieldEnabled(key, it) })
                                }
                                if (idx < protectionKeys.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                                }
                            }
                        }
                    }
                }

                item {
                    SimpleSectionCard(
                        title = "5. Слоты аккаунтов (${slots.size})",
                        subtitle = activeSlot?.let { "Сейчас активен: ${it.title}" } ?: "Нет активного слота — можно сохранить текущий вход",
                        detail = "Сохраняет данные приложения вместе с ID устройства для переключения в 1 тап.",
                        actionLabel = "Открыть слоты",
                        onAction = onOpenSlots,
                        secondaryLabel = "Сохранить текущий",
                        onSecondary = { showQuickSaveDialog = true },
                    )
                }
            } else {
                // EXPERT MODE: collapsible accordions + clear Фикс / Авто chips
                item {
                    val totalFields = IdentifierCatalog.allItems.size
                    val activeFields = IdentifierCatalog.allItems.count { item ->
                        (currentProfile.identifierRules[item.key] ?: item.defaultRule) != IdentifierRuleType.REAL
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Включено: $activeFields / $totalFields",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(text = "Все вкл", onClick = { viewModel.setAllFieldsEnabled(true, ::notify) })
                        Spacer(Modifier.width(4.dp))
                        TextButton(text = "Снять все", onClick = { viewModel.setAllFieldsEnabled(false, ::notify) })
                    }
                }

                IdentifierCatalog.groups.forEach { group ->
                    val isExpanded = expandedGroups[group.title] == true
                    val groupActive = group.items.count { item ->
                        (currentProfile.identifierRules[item.key] ?: item.defaultRule) != IdentifierRuleType.REAL
                    }
                    val groupHasIssue = group.items.any { it.key in issueKeys }

                    item(key = "hdr_${group.title}") {
                        Surface(
                            color = MiuixTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clickable { expandedGroups[group.title] = !isExpanded },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(group.title, style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (groupHasIssue) {
                                    Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = "$groupActive/${group.items.size}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    fontFamily = FontFamily.Monospace,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    if (isExpanded) {
                        items(group.items, key = { it.key }) { item ->
                            val rule = currentProfile.identifierRules[item.key] ?: item.defaultRule
                            val stored = currentProfile.identifierValues[item.key].orEmpty()
                            val isSpoofed = rule != IdentifierRuleType.REAL
                            val isRandomPerLaunch = rule == IdentifierRuleType.RANDOM_PER_LAUNCH
                            val hasIssue = item.key in issueKeys
                            val displayValue = when {
                                !isSpoofed -> "Выкл (реальное)"
                                isRandomPerLaunch -> "Новый при каждом запуске"
                                else -> stored.ifBlank { "Не задано — нажмите ↻" }
                            }
                            SpoofFieldRow(
                                label = item.label,
                                hint = item.hint,
                                value = displayValue,
                                isSpoofed = isSpoofed,
                                isRandomPerLaunch = isRandomPerLaunch,
                                hasIssue = hasIssue,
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
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) MiuixTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SimpleSectionCard(
    title: String,
    subtitle: String,
    detail: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Surface(
        color = MiuixTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurface)
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MiuixTheme.textStyles.footnote2,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = actionLabel,
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
                if (secondaryLabel != null && onSecondary != null) {
                    TextButton(
                        text = secondaryLabel,
                        onClick = onSecondary,
                        modifier = Modifier.weight(1f),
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
    hint: String,
    value: String,
    isSpoofed: Boolean,
    isRandomPerLaunch: Boolean,
    hasIssue: Boolean,
    onToggleActive: (Boolean) -> Unit,
    onRowClick: () -> Unit,
    onToggleRandomMode: () -> Unit,
    onRandomizeClick: () -> Unit,
) {
    Surface(
        color = if (isSpoofed) MiuixTheme.colorScheme.surfaceContainer else MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = if (hasIssue) BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .clickable(onClick = onRowClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(34.dp).clickable { onToggleActive(!isSpoofed) },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = if (isSpoofed) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(7.dp),
                    border = if (isSpoofed) null else BorderStroke(1.5.dp, MiuixTheme.colorScheme.outline),
                    modifier = Modifier.size(21.dp),
                ) {
                    if (isSpoofed) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, contentDescription = "Активно", tint = MiuixTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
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
                    color = if (isSpoofed) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (hint.isNotBlank()) {
                    Text(
                        text = hint,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                    color = when {
                        hasIssue -> Color(0xFFF59E0B)
                        isSpoofed -> MiuixTheme.colorScheme.primary
                        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isSpoofed) {
                Surface(
                    color = if (isRandomPerLaunch) MiuixTheme.colorScheme.primary.copy(alpha = 0.18f) else MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable(onClick = onToggleRandomMode).padding(end = 2.dp),
                ) {
                    Text(
                        text = if (isRandomPerLaunch) "Авто" else "Фикс",
                        style = MiuixTheme.textStyles.footnote2,
                        fontWeight = FontWeight.Medium,
                        color = if (isRandomPerLaunch) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            IconButton(onClick = onRandomizeClick) {
                Icon(Icons.Filled.Refresh, contentDescription = "Обновить значение", tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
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
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${preset.manufacturer} ${preset.model}", style = MiuixTheme.textStyles.body2, fontWeight = FontWeight.Medium)
                Text(
                    text = "${preset.device} • Android ${preset.androidVersion} • ${preset.ramMb / 1024} ГБ • ${preset.glRenderer}",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
        }
    }
}
