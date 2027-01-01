package com.neuromaniac.phantom.ui.profilestab

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.R
import com.neuromaniac.phantom.ui.components.AppIconBadge
import com.neuromaniac.phantom.ui.components.SearchField
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ProfilesTabScreen(
    onAppClick: (String) -> Unit,
    onCreateProfile: () -> Unit,
) {
    val application = LocalContext.current.applicationContext as PrivacyKitApplication
    val viewModel: ProfilesTabViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                ProfilesTabViewModel(
                    profileRepository = application.container.profileRepository,
                    appResolver = application.container.appResolver,
                )
            }
        },
    )
    val items by viewModel.items.collectAsState()
    val query by viewModel.query.collectAsState()

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = stringResource(R.string.profs_title_fmt, items.size),
                actions = {
                    IconButton(onClick = onCreateProfile) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.profs_create))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding(), bottom = 16.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.profs_sub),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            item {
                SearchField(
                    value = query,
                    onValueChange = viewModel::onQueryChange,
                    placeholder = stringResource(R.string.profs_search_hint),
                )
            }
            items(items, key = { it.profileId }) { item ->
                BasicComponent(
                    title = item.appName,
                    summary = formatProfileRowSummary(item),
                    startAction = { AppIconBadge(item.appInfo) },
                    endActions = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        )
                    },
                    onClick = { onAppClick(item.appId) },
                )
            }
        }
    }
}
