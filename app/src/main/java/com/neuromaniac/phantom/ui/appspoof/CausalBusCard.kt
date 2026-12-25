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
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.neuromaniac.phantom.data.causal.CausalBusContract
import com.neuromaniac.phantom.data.causal.CausalBusResult
import com.neuromaniac.phantom.data.causal.CausalSeverity
import com.neuromaniac.phantom.data.causal.RankedCausalClue
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CausalBusCard(
    result: CausalBusResult?,
    isChecking: Boolean,
    onCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = Color(0xFF4C6EF5)
    Surface(
        color = MiuixTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = if (result != null) 0.4f else 0.18f)),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Hub,
                    contentDescription = "Сводка улик",
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Causal Bus (по запросу)",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            isChecking -> "Опрашиваем приложения…"
                            result == null -> "Собрать улики из PhantomID, Root, Installer и ADBlocker"
                            else -> "На связи: ${result.reachableSources.size}/4 • улик: ${result.rankedClues.size}"
                        },
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (isChecking) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp))
                } else if (result != null) {
                    IconButton(onClick = onCheck) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Обновить улики")
                    }
                }
            }

            if (result == null && !isChecking) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = "Проверить связи (4 прил.)",
                    onClick = onCheck,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (result != null) {
                if (result.rankedClues.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Проблемных улик не найдено",
                        style = MiuixTheme.textStyles.footnote2,
                        color = Color(0xFF22C55E),
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        result.rankedClues.take(8).forEach { item ->
                            CausalClueRow(item)
                        }
                    }
                }
                if (result.unavailableSources.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Нет ответа: ${result.unavailableSources.joinToString(", ")}",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CausalClueRow(item: RankedCausalClue) {
    val color = when (item.clue.severity) {
        CausalSeverity.ERROR -> Color(0xFFEF4444)
        CausalSeverity.WARN -> Color(0xFFF59E0B)
        CausalSeverity.INFO -> Color(0xFF60A5FA)
    }
    val sourceLabel = CausalBusContract.endpoints
        .firstOrNull { it.source == item.source }?.label ?: item.source
    val linkSuffix = if (item.corroboratedBy.isNotEmpty()) {
        " • связь: ${item.corroboratedBy.joinToString("+")}"
    } else {
        ""
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "[$sourceLabel] ${item.clue.code}$linkSuffix",
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
        Text(
            text = item.clue.summary,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}
