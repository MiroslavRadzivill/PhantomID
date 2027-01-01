package com.neuromaniac.phantom.ui.appspoof

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.neuromaniac.phantom.R
import com.neuromaniac.phantom.data.ProcessSyncState
import com.neuromaniac.phantom.data.StaleProcessDetector
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProcessSyncBanner(
    state: ProcessSyncState,
    isBusy: Boolean,
    onRestart: () -> Unit,
    onOpenSlots: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        is ProcessSyncState.Stale -> {
            val age = StaleProcessDetector.formatAgeShort(state.ageBehindMs)
            val procLabel = if (state.totalCount > 1) {
                stringResource(R.string.sync_stale_count_fmt, state.staleCount, state.totalCount)
            } else {
                stringResource(R.string.sync_stale_single)
            }
            val verSuffix = state.configVersion?.let { stringResource(R.string.sync_cfg_ver_fmt, it) }.orEmpty()
            Surface(
                color = Color(0xFFEF4444).copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = stringResource(R.string.sync_stale_title),
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$procLabel ($age)",
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFEF4444),
                            )
                            Text(
                                text = stringResource(R.string.sync_stale_body_fmt, verSuffix),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        IconButton(onClick = onRefresh, enabled = !isBusy) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.sync_check_again))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        text = stringResource(R.string.sync_restart_proc),
                        onClick = onRestart,
                        enabled = !isBusy,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        is ProcessSyncState.IncompleteRestore -> {
            Surface(
                color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = stringResource(R.string.sync_incomplete_title),
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sync_incomplete_sub),
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF59E0B),
                            )
                            Text(
                                text = stringResource(R.string.sync_incomplete_body),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = stringResource(R.string.spoof_open_slots),
                            onClick = onOpenSlots,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.btn_stop),
                            onClick = onRestart,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is ProcessSyncState.Fresh -> {
            val verText = state.configVersion?.let { " • v$it" }.orEmpty()
            val procText = if (state.processCount > 1) {
                stringResource(R.string.sync_procs_many_fmt, state.processCount)
            } else {
                stringResource(R.string.sync_procs_one)
            }
            CompactStatusRow(
                icon = Icons.Filled.CheckCircle,
                tint = Color(0xFF10B981),
                text = stringResource(R.string.sync_synced_fmt, procText, verText),
                isBusy = isBusy,
                onRefresh = onRefresh,
                modifier = modifier,
            )
        }

        is ProcessSyncState.NotRunning -> {
            val verText = state.configVersion?.let { " • v$it" }.orEmpty()
            CompactStatusRow(
                icon = Icons.Filled.CheckCircle,
                tint = Color(0xFF10B981),
                text = stringResource(R.string.sync_stopped_fmt, verText),
                isBusy = isBusy,
                onRefresh = onRefresh,
                modifier = modifier,
            )
        }

        is ProcessSyncState.Unavailable -> {
            CompactStatusRow(
                icon = Icons.Filled.Info,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                text = stringResource(R.string.sync_unavail_fmt, state.reason),
                isBusy = isBusy,
                onRefresh = onRefresh,
                modifier = modifier,
            )
        }

        ProcessSyncState.Checking -> {
            Surface(
                color = MiuixTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.sync_checking),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    text: String,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = tint.copy(alpha = 0.08f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.sync_refresh),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
