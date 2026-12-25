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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.ui.components.AppIconBadge
import com.neuromaniac.phantom.ui.components.SearchField
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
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
                        message ?: "Добавьте ${entry.app.name} в Scope в LSPosed вручную и перезапустите приложение",
                    )
                }
            } else if (checked && approved) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        "${entry.app.name}: подмена включена, перезапустите приложение",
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
                            "● LSPosed активен • Нажмите на приложение для просмотра и подмены всех данных"
                        } else {
                            "● Модуль не активен в LSPosed! Включите модуль в LSPosed Manager"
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
                        placeholder = "Поиск по названию или пакету...",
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
                                    Text(
                                        text = mode.label,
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
                        val modelPart = entry.spoofModelLabel ?: if (entry.isRandomPerLaunch) "Рандом при запуске" else "Подмена активна"
                        "Подмена: $modelPart • ${entry.app.packageName}"
                    } else {
                        entry.app.packageName
                    }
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
                }
                if (apps.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Приложения не найдены",
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}
