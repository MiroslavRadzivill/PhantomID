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
import androidx.compose.ui.res.stringResource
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
import com.neuromaniac.phantom.R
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
        notify(context.getString(R.string.spoof_copied_fmt, label))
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
                    IdentifierRuleType.STATIC to stringResource(R.string.spoof_mode_static_desc),
                    IdentifierRuleType.CUSTOM to stringResource(R.string.spoof_mode_custom_desc),
                    IdentifierRuleType.RANDOM_PER_LAUNCH to stringResource(R.string.spoof_mode_auto_desc),
                    IdentifierRuleType.REAL to stringResource(R.string.spoof_mode_real_desc),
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
                            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.btn_copy))
                        }
                        IconButton(onClick = { draftValue = viewModel.previewSingleValue(activeEdit.key) }) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.btn_random_value))
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    TextButton(text = stringResource(R.string.btn_cancel), onClick = { editingItem = null }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = stringResource(R.string.btn_save),
                        onClick = {
                            viewModel.updateFieldRuleAndValue(activeEdit.key, selectedRule, draftValue)
                            editingItem = null
                            notify(context.getString(R.string.spoof_saved_fmt, activeEdit.label))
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
            title = stringResource(R.string.spoof_pick_device_title),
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
                TextButton(text = stringResource(R.string.btn_close), onClick = { showPresetsDialog = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // Region & Carrier picker dialog
    if (showCarriersDialog) {
        OverlayDialog(
            show = true,
            onDismissRequest = { showCarriersDialog = false },
            title = stringResource(R.string.spoof_sim_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.spoof_sim_desc),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { syncTimezoneOnCarrier = !syncTimezoneOnCarrier }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.spoof_sync_tz),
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
                TextButton(text = stringResource(R.string.btn_close), onClick = { showCarriersDialog = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // Quick save slot dialog
    if (showQuickSaveDialog) {
        OverlayDialog(
            show = true,
            onDismissRequest = { showQuickSaveDialog = false },
            title = stringResource(R.string.spoof_save_slot_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.spoof_save_slot_desc),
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
                    TextButton(text = stringResource(R.string.btn_cancel), onClick = { showQuickSaveDialog = false }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = stringResource(R.string.btn_save),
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.refreshAllAndApply(context, ::notify) },
                        enabled = !isBusy && currentProfile != null,
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.spoof_new_identity))
                    }
                    IconButton(
                        onClick = { viewModel.launchTarget(context, ::notify) },
                        enabled = currentProfile != null,
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.btn_open))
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
            stringResource(R.string.spoof_random_model)
        } else {
            listOfNotNull(
                currentProfile.customDeviceManufacturer ?: currentProfile.identifierValues["build_manufacturer"],
                currentProfile.customDeviceName ?: currentProfile.identifierValues["build_model"],
            ).joinToString(" ").ifBlank { stringResource(R.string.spoof_not_set) }
        }
        val opCode = currentProfile.identifierValues["sim_operator"].orEmpty()
            .ifBlank { currentProfile.identifierValues["network_operator"].orEmpty() }
        val currentCarrier = CarrierProfiles.byOpCode(opCode)
        val carrierText = if (isCarrierRandom) {
            stringResource(R.string.spoof_random_sim)
        } else {
            currentCarrier?.shortLabel ?: opCode.ifBlank { stringResource(R.string.spoof_sim_not_set) }
        }
        val isAndroidIdRandom = (currentProfile.identifierRules["android_id"] ?: IdentifierRuleType.STATIC) == IdentifierRuleType.RANDOM_PER_LAUNCH
        val androidIdShort = if (isAndroidIdRandom) stringResource(R.string.spoof_auto_short).lowercase() else (currentProfile.identifierValues["android_id"]?.take(8) ?: "—")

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
                                    !connected -> stringResource(R.string.spoof_scope_inactive)
                                    !inScope && isEnabled -> stringResource(R.string.spoof_scope_tap)
                                    isEnabled -> stringResource(R.string.spoof_scope_ok)
                                    else -> stringResource(R.string.spoof_scope_off)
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
                                    text = "Android ID: ${if (isAndroidIdRandom) stringResource(R.string.spoof_val_auto) else "$androidIdShort…"}  •  ${stringResource(R.string.spoof_slot_fmt, activeSlot?.title ?: stringResource(R.string.spoof_not_set))}",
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
                                        text = stringResource(R.string.spoof_rand_title),
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val randomSubtitle = when {
                                        isAllRandom -> stringResource(R.string.spoof_rand_all_fmt, randomCount, activeRandomizable.size)
                                        randomCount > 0 -> stringResource(R.string.spoof_rand_part_fmt, randomCount, activeRandomizable.size)
                                        else -> stringResource(R.string.spoof_rand_off)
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
                                    text = stringResource(R.string.spoof_rand_cold_hint),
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
                                    text = stringResource(R.string.spoof_audit_ok),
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
                                            text = stringResource(R.string.spoof_audit_issues_fmt, issues.size),
                                            style = MiuixTheme.textStyles.footnote1,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFF59E0B),
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            text = stringResource(R.string.btn_fix),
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
                                            text = stringResource(R.string.spoof_and_more_fmt, issues.size - 3),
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
                                if (isBusy) stringResource(R.string.spoof_updating)
                                else if (autoClear) stringResource(R.string.spoof_reincarnate_wipe)
                                else stringResource(R.string.spoof_reincarnate_stop),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { viewModel.setAutoClearOnRefresh(!autoClear) }.padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.spoof_wipe_toggle),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = autoClear, onCheckedChange = viewModel::setAutoClearOnRefresh)
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickActionChip(Icons.Filled.Stop, stringResource(R.string.btn_stop), !isBusy, Modifier.weight(1f)) { viewModel.forceStopTarget(::notify) }
                            QuickActionChip(Icons.Filled.DeleteSweep, stringResource(R.string.btn_clear), !isBusy, Modifier.weight(1f)) { viewModel.clearTargetData(::notify) }
                            QuickActionChip(
                                Icons.Filled.Bookmarks,
                                if (slots.isEmpty()) stringResource(R.string.spoof_slots_label) else stringResource(R.string.spoof_slots_fmt, slots.size),
                                !isBusy,
                                Modifier.weight(1.1f),
                                onOpenSlots,
                            )
                            QuickActionChip(Icons.Filled.PlayArrow, stringResource(R.string.btn_open), !isBusy, Modifier.weight(1f)) { viewModel.launchTarget(context, ::notify) }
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

            // 2. Simple / Expert Segmented Toggle
            item {
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ModeTab(stringResource(R.string.spoof_tab_simple), !expertMode, Modifier.weight(1f)) { expertMode = false }
                        ModeTab(stringResource(R.string.spoof_tab_expert_fmt, IdentifierCatalog.allItems.size), expertMode, Modifier.weight(1f)) { expertMode = true }
                    }
                }
            }

            if (!expertMode) {
                // SIMPLE MODE: 5 clean cards
                item {
                    SimpleSectionCard(
                        title = stringResource(R.string.spoof_sec_device),
                        subtitle = "$modelLabel • ${currentProfile.identifierValues["ram_mb"]?.toIntOrNull()?.div(1024)?.toString() ?: "—"} GB RAM • ${currentProfile.identifierValues["gl_renderer"].orEmpty().ifBlank { "—" }}",
                        detail = "IMEI: ${currentProfile.identifierValues["imei"].orEmpty().ifBlank { "—" }}",
                        actionLabel = stringResource(R.string.btn_select),
                        onAction = { showPresetsDialog = true },
                    )
                }

                item {
                    val imsi = currentProfile.identifierValues["subscriber_id"].orEmpty()
                    val iccid = currentProfile.identifierValues["iccid"].orEmpty()
                    val phone = currentProfile.identifierValues["phone_number"].orEmpty()
                    SimpleSectionCard(
                        title = stringResource(R.string.spoof_sec_sim),
                        subtitle = currentCarrier?.fullLabel ?: stringResource(R.string.spoof_op_code_fmt, opCode.ifBlank { "—" }),
                        detail = "Tel: $phone\nIMSI: $imsi • ICCID: ${iccid.take(10)}…",
                        actionLabel = stringResource(R.string.btn_select),
                        onAction = { showCarriersDialog = true },
                        secondaryLabel = stringResource(R.string.spoof_refresh_sim),
                        onSecondary = { viewModel.regenerateSimGroup(::notify) },
                    )
                }

                item {
                    val wifiMac = currentProfile.identifierValues["wifi_mac"].orEmpty()
                    val btName = currentProfile.identifierValues["bt_name"].orEmpty()
                    SimpleSectionCard(
                        title = stringResource(R.string.spoof_sec_ids),
                        subtitle = "Android ID: $androidIdShort… • BT: $btName",
                        detail = "Wi-Fi MAC: $wifiMac",
                        actionLabel = stringResource(R.string.spoof_new_ids),
                        onAction = { viewModel.regenerateIdsGroup(::notify) },
                        secondaryLabel = stringResource(R.string.spoof_new_net),
                        onSecondary = { viewModel.regenerateNetworkGroup(::notify) },
                    )
                }

                item {
                    val protectionKeys = listOf(
                        "storage_sandbox", "webview_shield", "proc_virtualize",
                        "hide_root_apps", "hide_accounts", "sensor_noise", "video_codec_4k", "hide_vpn",
                        "hide_wifi_scans", "spoof_locale_country", "spoof_gps_carrier",
                    )
                    Surface(
                        color = MiuixTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = stringResource(R.string.spoof_sec_guard),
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
                        title = stringResource(R.string.spoof_sec_slots_fmt, slots.size),
                        subtitle = if (activeSlot != null) stringResource(R.string.spoof_slot_active_fmt, activeSlot.title) else stringResource(R.string.spoof_slot_none),
                        detail = stringResource(R.string.spoof_slot_hint),
                        actionLabel = stringResource(R.string.spoof_open_slots),
                        onAction = onOpenSlots,
                        secondaryLabel = stringResource(R.string.spoof_save_current),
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
                            text = stringResource(R.string.spoof_enabled_fmt, activeFields, totalFields),
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(text = stringResource(R.string.btn_all_on), onClick = { viewModel.setAllFieldsEnabled(true, ::notify) })
                        Spacer(Modifier.width(4.dp))
                        TextButton(text = stringResource(R.string.btn_clear_all), onClick = { viewModel.setAllFieldsEnabled(false, ::notify) })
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
                                !isSpoofed -> stringResource(R.string.spoof_val_real)
                                isRandomPerLaunch -> stringResource(R.string.spoof_val_auto)
                                else -> stored.ifBlank { stringResource(R.string.spoof_val_empty) }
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
                            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.spoof_active_badge), tint = MiuixTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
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
                        text = if (isRandomPerLaunch) stringResource(R.string.spoof_auto_short) else stringResource(R.string.spoof_static_short),
                        style = MiuixTheme.textStyles.footnote2,
                        fontWeight = FontWeight.Medium,
                        color = if (isRandomPerLaunch) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            IconButton(onClick = onRandomizeClick) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.spoof_refresh_val), tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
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
                    text = "${preset.device} • Android ${preset.androidVersion} • ${preset.ramMb / 1024} GB • ${preset.glRenderer}",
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
