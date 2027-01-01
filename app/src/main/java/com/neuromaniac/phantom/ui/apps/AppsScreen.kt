package com.neuromaniac.phantom.ui.apps

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.R
import com.neuromaniac.phantom.ui.components.AppIconBadge
import com.neuromaniac.phantom.ui.components.SearchField
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppsScreen(
    onAppClick: (String) -> Unit,
) {
    val context = LocalContext.current
    val application = context.applicationContext as PrivacyKitApplication
    val viewModel: AppsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                AppsViewModel(
                    application.container.appResolver,
                    application.container.profileRepository,
                    application.container.xposedServiceConnection,
                    application.container.profileLauncher,
                )
            }
        },
    )
    val apps by viewModel.apps.collectAsState()
    val query by viewModel.query.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val enabledCount by viewModel.enabledCount.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val hibernationSummary by viewModel.hibernationSummary.collectAsState()
    val isHibernationBusy by viewModel.isHibernationBusy.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.refreshHibernation(context)
    }

    val connected = viewModel.isServiceConnected()

    fun handleToggle(entry: AppToggleEntry, checked: Boolean) {
        viewModel.toggleApp(entry, checked) { approved, message ->
            if (checked && !approved) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message ?: context.getString(R.string.apps_scope_manual, entry.app.name),
                    )
                }
            } else if (checked && approved) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.apps_spoof_enabled, entry.app.name),
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "Phantom ID ($enabledCount)",
            )
        },
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                return@Box
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                item {
                    Text(
                        text = if (connected) {
                            stringResource(R.string.apps_lsp_active)
                        } else {
                            stringResource(R.string.apps_lsp_inactive)
                        },
                        color = if (connected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (hibernationSummary.hasIssues) {
                    item {
                        HibernationBanner(
                            summary = hibernationSummary,
                            isBusy = isHibernationBusy,
                            onOpenSettings = { pkg ->
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", pkg, null)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            },
                            onDisableAutoReset = {
                                viewModel.disableAutoReset(context) { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                        )
                    }
                }
                item {
                    SearchField(
                        value = query,
                        onValueChange = viewModel::onQueryChange,
                        placeholder = stringResource(R.string.apps_search_hint),
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppFilterMode.entries.forEach { mode ->
                            val selected = filter == mode
                            val modeLabel = when (mode) {
                                AppFilterMode.USER -> stringResource(R.string.filter_user)
                                AppFilterMode.SPOOFED -> stringResource(R.string.filter_active)
                                AppFilterMode.SYSTEM -> stringResource(R.string.filter_system)
                            }
                            Surface(
                                color = if (selected) {
                                    MiuixTheme.colorScheme.primaryContainer
                                } else {
                                    MiuixTheme.colorScheme.surfaceContainerHigh
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { viewModel.onFilterChange(mode) },
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val pillLabel = if (mode == AppFilterMode.SPOOFED) {
                                        "$modeLabel ($enabledCount)"
                                    } else {
                                        modeLabel
                                    }
                                    Text(
                                        text = pillLabel,
                                        style = MiuixTheme.textStyles.footnote2,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) {
                                            MiuixTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                items(apps, key = { it.app.packageName }) { entry ->
                    val summaryText = if (entry.isEnabled) {
                        val modePart = if (entry.isRandomPerLaunch) {
                            stringResource(R.string.apps_mode_random)
                        } else {
                            stringResource(R.string.apps_mode_static)
                        }
                        val modelPart = entry.spoofModelLabel
                        if (modelPart != null) {
                            "$modelPart • $modePart"
                        } else {
                            stringResource(R.string.apps_spoof_mode_fmt, modePart)
                        }
                    } else {
                        entry.app.packageName
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent(
                            title = entry.app.name,
                            summary = summaryText,
                            startAction = { AppIconBadge(entry.app) },
                            endActions = {
                                Switch(
                                    checked = entry.isEnabled,
                                    onCheckedChange = { checked -> handleToggle(entry, checked) },
                                )
                            },
                            onClick = { onAppClick(entry.app.packageName) },
                        )
                        if (filter == AppFilterMode.SPOOFED && entry.isEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 68.dp, end = 16.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CompactActionChip(
                                    icon = Icons.Filled.Refresh,
                                    label = stringResource(R.string.apps_change_id),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        viewModel.regenerateAppDevice(entry) { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    },
                                )
                                CompactActionChip(
                                    icon = Icons.Filled.RestartAlt,
                                    label = stringResource(R.string.btn_restart),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        viewModel.restartApp(entry) { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    },
                                )
                                CompactActionChip(
                                    icon = Icons.Filled.PlayArrow,
                                    label = stringResource(R.string.btn_open),
                                    modifier = Modifier.weight(0.9f),
                                    onClick = {
                                        viewModel.launchApp(entry, context) { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                if (apps.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.apps_empty),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActionChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = MiuixTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
