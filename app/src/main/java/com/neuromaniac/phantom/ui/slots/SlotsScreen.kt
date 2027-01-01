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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.R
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

private fun suggestTitle(identity: ProfileRepository.IdentityPreview): String =
    "${identity.carrier.countryName} · ${identity.preset.model}"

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

    val slots by viewModel.slots.collectAsState()
    val activeSlotId by viewModel.activeSlotId.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val bgRestricted by viewModel.bgRestricted.collectAsState()
    val currentAppHasData by viewModel.currentAppHasData.collectAsState()
    val currentAppSizeBytes by viewModel.currentAppSizeBytes.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var rerollTargetSlot by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var selectedCountryCode by remember { mutableStateOf<String?>(null) }
    var previewIdentity by remember { mutableStateOf<ProfileRepository.IdentityPreview?>(null) }
    var newAccountTitle by remember { mutableStateOf("") }
    var saveUnsavedCurrent by remember { mutableStateOf(true) }

    var showSaveCurrentDialog by remember { mutableStateOf(false) }
    val defaultMainTitle = stringResource(R.string.slot_default_main)
    val savedBadgeTitle = stringResource(R.string.slot_saved_badge)
    var saveCurrentTitle by remember { mutableStateOf(defaultMainTitle) }
    var moreTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var renameTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var renameText by remember { mutableStateOf("") }
    var overwriteTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<SessionSlotInfo?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshSlots()
        viewModel.refreshBackgroundRestricted()
    }

    val activeSlot = slots.firstOrNull { it.slotId == activeSlotId }

    fun notify(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun openRollerForNew() {
        val rolled = viewModel.rollIdentity(selectedCountryCode)
        previewIdentity = rolled
        newAccountTitle = suggestTitle(rolled)
        saveUnsavedCurrent = true
        rerollTargetSlot = null
        showCreateDialog = true
    }

    fun openRollerForSlot(slot: SessionSlotInfo) {
        val rolled = viewModel.rollIdentity(selectedCountryCode)
        previewIdentity = rolled
        rerollTargetSlot = slot
        showCreateDialog = true
    }

    // Unified Identity Roller dialog (for "+ Новый аккаунт" AND per-card "Сменить образ")
    if (showCreateDialog) {
        val targetSlot = rerollTargetSlot
        val currentPreview = previewIdentity ?: viewModel.rollIdentity(selectedCountryCode).also {
            previewIdentity = it
            if (targetSlot == null && newAccountTitle.isBlank()) {
                newAccountTitle = suggestTitle(it)
            }
        }
        val countries = remember { CarrierProfiles.countries() }
        val needsUnsavedChoice = targetSlot == null && activeSlot == null && currentAppHasData

        OverlayDialog(
            show = true,
            onDismissRequest = {
                showCreateDialog = false
                rerollTargetSlot = null
            },
            title = if (targetSlot == null) stringResource(R.string.slot_new_account) else stringResource(R.string.slot_new_identity_fmt, targetSlot.title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.slot_roller_hint),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item {
                        CountryChip(
                            label = stringResource(R.string.slot_country_any),
                            selected = selectedCountryCode == null,
                            onClick = {
                                selectedCountryCode = null
                                val rolled = viewModel.rollIdentity(null)
                                previewIdentity = rolled
                                if (targetSlot == null) newAccountTitle = suggestTitle(rolled)
                            },
                        )
                    }
                    items(countries, key = { it.code }) { country ->
                        CountryChip(
                            label = "${country.flag} ${country.code}",
                            selected = selectedCountryCode == country.code,
                            onClick = {
                                selectedCountryCode = country.code
                                val rolled = viewModel.rollIdentity(country.code)
                                previewIdentity = rolled
                                if (targetSlot == null) newAccountTitle = suggestTitle(rolled)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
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
                                text = "ID: ${currentPreview.androidIdShort}… • Android ${currentPreview.preset.androidVersion}",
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
                            onClick = {
                                val rolled = viewModel.rollIdentity(selectedCountryCode)
                                previewIdentity = rolled
                                if (targetSlot == null) newAccountTitle = suggestTitle(rolled)
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shuffle,
                                    contentDescription = stringResource(R.string.btn_more),
                                    tint = MiuixTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.btn_more),
                                    style = MiuixTheme.textStyles.footnote2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }

                if (targetSlot == null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.slot_name_label),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(4.dp))
                    TextField(
                        value = newAccountTitle,
                        onValueChange = { newAccountTitle = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (needsUnsavedChoice) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.slot_save_before_fmt, formatBytes(currentAppSizeBytes)),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = saveUnsavedCurrent,
                                onCheckedChange = { saveUnsavedCurrent = it },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val chosen = currentPreview
                        showCreateDialog = false
                        rerollTargetSlot = null
                        if (targetSlot == null) {
                            viewModel.createNewAccountSlot(
                                context = context,
                                title = newAccountTitle,
                                identity = chosen,
                                saveUnsavedCurrent = saveUnsavedCurrent,
                                onMessage = ::notify,
                            )
                        } else {
                            viewModel.rerollSlotIdentity(targetSlot, chosen, ::notify)
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (targetSlot == null) stringResource(R.string.slot_create_activate) else stringResource(R.string.slot_apply_identity))
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    text = stringResource(R.string.btn_cancel),
                    onClick = {
                        showCreateDialog = false
                        rerollTargetSlot = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showSaveCurrentDialog) {
        OverlayDialog(
            show = true,
            onDismissRequest = { showSaveCurrentDialog = false },
            title = stringResource(R.string.spoof_save_slot_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.slot_save_first_desc_fmt, viewModel.appInfo.name, formatBytes(currentAppSizeBytes)),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                TextField(
                    value = saveCurrentTitle,
                    onValueChange = { saveCurrentTitle = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.btn_cancel),
                        onClick = { showSaveCurrentDialog = false },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = stringResource(R.string.btn_save),
                        onClick = {
                            val t = saveCurrentTitle
                            showSaveCurrentDialog = false
                            viewModel.saveCurrentToSlot(t, ::notify)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    moreTarget?.let { target ->
        OverlayDialog(
            show = true,
            onDismissRequest = { moreTarget = null },
            title = target.title,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MenuActionRow(
                    icon = Icons.Filled.Shuffle,
                    label = stringResource(R.string.slot_change_identity),
                    tint = MiuixTheme.colorScheme.primary,
                    onClick = {
                        val t = target
                        moreTarget = null
                        openRollerForSlot(t)
                    },
                )
                MenuActionRow(
                    icon = Icons.Filled.Save,
                    label = if (target.storageMode == SlotMetaCodec.STORAGE_HYBRID) stringResource(R.string.slot_update_backup) else stringResource(R.string.slot_make_backup),
                    tint = MiuixTheme.colorScheme.onSurface,
                    onClick = {
                        val t = target
                        moreTarget = null
                        viewModel.backupSlot(t, ::notify)
                    },
                )
                MenuActionRow(
                    icon = Icons.Filled.Refresh,
                    label = stringResource(R.string.slot_overwrite_cur),
                    tint = MiuixTheme.colorScheme.onSurface,
                    onClick = {
                        val t = target
                        moreTarget = null
                        overwriteTarget = t
                    },
                )
                MenuActionRow(
                    icon = Icons.Filled.Delete,
                    label = stringResource(R.string.slot_delete_account),
                    tint = MiuixTheme.colorScheme.error,
                    onClick = {
                        val t = target
                        moreTarget = null
                        deleteTarget = t
                    },
                )
                TextButton(
                    text = stringResource(R.string.btn_close),
                    onClick = { moreTarget = null },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    renameTarget?.let { target ->
        OverlayDialog(
            show = true,
            onDismissRequest = { renameTarget = null },
            title = stringResource(R.string.btn_rename),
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
                        text = stringResource(R.string.btn_cancel),
                        onClick = { renameTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = stringResource(R.string.btn_save),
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
            title = stringResource(R.string.slot_overwrite_title_fmt, target.title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.slot_overwrite_body),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.btn_cancel),
                        onClick = { overwriteTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = stringResource(R.string.btn_overwrite),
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
            title = stringResource(R.string.slot_delete_title_fmt, target.title),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.slot_delete_body),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.btn_cancel),
                        onClick = { deleteTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    TextButton(
                        text = stringResource(R.string.btn_delete),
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
                title = stringResource(R.string.slot_screen_title_fmt, viewModel.appInfo.name),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.btn_back),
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
            // Active account banner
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
                                    text = stringResource(R.string.slot_active_fmt, activeSlot.title),
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${activeSlot.modelLabel.ifBlank { "Device" }}${stringResource(R.string.slot_autosave_on)}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                text = stringResource(R.string.btn_open),
                                onClick = { viewModel.launchTarget(context, ::notify) },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }

            // Primary creation card: ONE obvious button "+ Новый аккаунт"
            item {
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.slot_mgmt_title),
                                    style = MiuixTheme.textStyles.subtitle,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = stringResource(R.string.slot_mgmt_sub),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            if (isBusy) {
                                CircularProgressIndicator(size = 18.dp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { if (!isBusy) openRollerForNew() },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.slot_new_btn))
                        }
                        if (activeSlot == null && currentAppHasData) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = MiuixTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    if (!isBusy) {
                                        saveCurrentTitle = if (slots.isEmpty()) defaultMainTitle else savedBadgeTitle
                                        showSaveCurrentDialog = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Save,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.slot_save_login_fmt, formatBytes(currentAppSizeBytes)),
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

            if (slots.isEmpty()) {
                item {
                    Surface(
                        color = MiuixTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = stringResource(R.string.slot_how_title),
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.slot_how_body),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = stringResource(R.string.slot_list_title_fmt, slots.size),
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
                        onOpen = { viewModel.launchTarget(context, ::notify) },
                        onSwitch = { viewModel.restoreSlot(context, slot, ::notify) },
                        onPinShortcut = {
                            scope.launch {
                                com.neuromaniac.phantom.data.RootAppController.allowHomeShortcuts(context.packageName)
                                val ok = ShortcutBadgeHelper.pinSlotShortcut(
                                    context = context,
                                    appId = appId,
                                    appName = viewModel.appInfo.name,
                                    appIcon = viewModel.appInfo.icon,
                                    slot = slot,
                                )
                                notify(
                                    if (ok) context.getString(R.string.prof_shortcut_ok_fmt, slot.title)
                                    else context.getString(R.string.prof_shortcut_err),
                                )
                            }
                        },
                        onRename = {
                            renameText = slot.title
                            renameTarget = slot
                        },
                        onMore = { moreTarget = slot },
                        onDeleteMissing = { deleteTarget = slot },
                    )
                }
            }

            // Quiet footer setting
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
                                text = stringResource(R.string.slot_restrict_bg),
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.slot_restrict_bg_sub),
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
        }
    }
}

@Composable
private fun CountryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
        onClick = onClick,
    ) {
        Text(
            text = label,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = tint,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes > 0L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    else -> "0 KB"
}

@Composable
private fun SlotCard(
    slot: SessionSlotInfo,
    isActive: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onSwitch: () -> Unit,
    onPinShortcut: () -> Unit,
    onRename: () -> Unit,
    onMore: () -> Unit,
    onDeleteMissing: () -> Unit,
) {
    val badgeColor = remember(slot.slotId, slot.badgeColor) {
        Color(slot.badgeColor ?: SlotMetaCodec.pickBadgeColor(slot.slotId))
    }
    val isMissing = slot.storageMode == SlotMetaCodec.STORAGE_MISSING
    val isClean = slot.storageMode == SlotMetaCodec.STORAGE_CLEAN
    val modeLabel = when (slot.storageMode) {
        SlotMetaCodec.STORAGE_HYBRID -> "FAST+TAR"
        SlotMetaCodec.STORAGE_FAST -> "FAST"
        SlotMetaCodec.STORAGE_CLEAN -> stringResource(R.string.slot_badge_clean)
        SlotMetaCodec.STORAGE_MISSING -> stringResource(R.string.slot_badge_missing)
        else -> "TAR"
    }
    val modeColor = when (slot.storageMode) {
        SlotMetaCodec.STORAGE_HYBRID, SlotMetaCodec.STORAGE_FAST -> Color(0xFF10B981)
        SlotMetaCodec.STORAGE_CLEAN -> Color(0xFF0EA5E9)
        SlotMetaCodec.STORAGE_MISSING -> MiuixTheme.colorScheme.error
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val sizeText = when {
        isMissing -> stringResource(R.string.btn_delete).lowercase()
        isClean -> stringResource(R.string.slot_badge_clean).lowercase()
        else -> formatBytes(slot.sizeBytes)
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
                            text = stringResource(R.string.spoof_active_badge),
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
                text = "${slot.modelLabel.ifBlank { "Device" }} • ${meta.second}",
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
                    text = "ID: ${meta.first}… • $dateStr • $sizeText",
                    style = MiuixTheme.textStyles.footnote2,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                if (meta.third > 0) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = stringResource(R.string.slot_has_issues),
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
            when {
                isMissing -> {
                    Surface(
                        color = MiuixTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        onClick = { if (enabled) onDeleteMissing() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = MiuixTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.slot_delete_empty),
                                color = MiuixTheme.colorScheme.error,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
                isActive -> {
                    Button(
                        onClick = onOpen,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_open))
                    }
                }
                else -> {
                    Button(
                        onClick = onSwitch,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.btn_switch))
                    }
                }
            }

            if (!isMissing) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SlotActionButton(
                        icon = Icons.Filled.Home,
                        label = stringResource(R.string.btn_shortcut),
                        tint = MiuixTheme.colorScheme.primary,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        onClick = onPinShortcut,
                    )
                    SlotActionButton(
                        icon = Icons.Filled.Edit,
                        label = stringResource(R.string.btn_rename),
                        tint = MiuixTheme.colorScheme.onSurface,
                        enabled = enabled,
                        modifier = Modifier.weight(0.9f),
                        onClick = onRename,
                    )
                    SlotActionButton(
                        icon = Icons.Filled.MoreHoriz,
                        label = stringResource(R.string.btn_more),
                        tint = MiuixTheme.colorScheme.onSurface,
                        enabled = enabled,
                        modifier = Modifier.weight(0.9f),
                        onClick = onMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotActionButton(
    icon: ImageVector,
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
