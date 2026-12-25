package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CaptureQualityFilter
import com.example.data.CloudSource
import com.example.data.VaultManager
import com.example.service.AutoCaptureController
import com.example.service.AutoCaptureService
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun AutoCaptureControlCard(
    source: CloudSource,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val autoState by AutoCaptureController.state.collectAsStateWithLifecycle()
    val savedPlusCount = remember(autoState.cyclesCompleted, autoState.isRunning) {
        VaultManager.loadSavedPlaylists(context).size
    }

    LaunchedEffect(Unit) {
        AutoCaptureController.loadSavedConfig(context)
    }

    val isRunningForThisSource = autoState.isRunning && autoState.targetSourceId == source.id
    val isRunningOther = autoState.isRunning && autoState.targetSourceId != source.id

    var selectedQuality by remember(autoState.qualityFilter) {
        mutableStateOf(autoState.qualityFilter)
    }
    var selectedInterval by remember(autoState.intervalMinutes) {
        mutableIntStateOf(autoState.intervalMinutes)
    }
    var syncPlusLists by remember(autoState.syncPlusLists) {
        mutableStateOf(autoState.syncPlusLists)
    }
    var includePublicCatalog by remember(autoState.includePublicCatalog) {
        mutableStateOf(autoState.includePublicCatalog)
    }
    var autoPruneOffline by remember(autoState.autoPruneOffline) {
        mutableStateOf(autoState.autoPruneOffline)
    }

    val startServiceNow: () -> Unit = {
        AutoCaptureService.start(
            context = context,
            sourceId = source.id,
            sourceName = source.name,
            sourceCode = source.code,
            country = source.country.ifBlank { "BR" },
            category = source.category.ifBlank { "all" },
            qualityFilter = selectedQuality,
            intervalMinutes = selectedInterval,
            syncPlusLists = syncPlusLists,
            includePublicCatalog = includePublicCatalog,
            autoPruneOffline = autoPruneOffline,
        )
        onShowMessage("Sincronização 24h iniciada para ${source.code} (somente online)")
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        startServiceNow()
        if (!granted) {
            onShowMessage("Notificação negada — o monitoramento continuará visível dentro do app.")
        }
    }

    val accent = if (isRunningForThisSource) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }

    HudCard(accent = accent, modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LiveBeaconDot(color = accent, size = 8.dp, active = isRunningForThisSource)
                    Column {
                        Text(
                            text = "Sincronização Online 24h",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Listas Plus + Aberto • só online • atualiza link externo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                CyberChipBadge(
                    text = when {
                        isRunningForThisSource -> "ATIVO"
                        isRunningOther -> "OUTRA FONTE"
                        else -> "PARADO"
                    },
                    accent = accent,
                )
            }

            if (autoState.statusText.isNotBlank() && (isRunningForThisSource || autoState.cyclesCompleted > 0)) {
                Text(
                    text = autoState.statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = accent,
                )
            }

            if (autoState.lastError != null && isRunningForThisSource) {
                Text(
                    text = "Aviso: ${autoState.lastError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (isRunningForThisSource || autoState.targetSourceId == source.id) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Ciclos: ${autoState.cyclesCompleted}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Plus: +${autoState.totalPlusAdded}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Offline: -${autoState.totalPrunedOffline}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "Total: +${autoState.totalAdded}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Fontes e regras de sincronização",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = syncPlusLists,
                        onClick = { syncPlusLists = !syncPlusLists },
                        enabled = !isRunningForThisSource,
                        label = { Text("Listas Plus ($savedPlusCount)") },
                        modifier = Modifier.testTag("autocapture_toggle_plus"),
                    )
                    FilterChip(
                        selected = includePublicCatalog,
                        onClick = { includePublicCatalog = !includePublicCatalog },
                        enabled = !isRunningForThisSource,
                        label = { Text("Catálogo Aberto") },
                        modifier = Modifier.testTag("autocapture_toggle_public"),
                    )
                    FilterChip(
                        selected = autoPruneOffline,
                        onClick = { autoPruneOffline = !autoPruneOffline },
                        enabled = !isRunningForThisSource,
                        label = { Text("Remover Offline") },
                        modifier = Modifier.testTag("autocapture_toggle_prune"),
                    )
                }
                if (syncPlusLists && savedPlusCount == 0) {
                    Text(
                        text = "Salve sua lista M3U+ no Cofre para o sistema enviar os canais online automaticamente.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Filtro de qualidade (catálogo aberto)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CaptureQualityFilter.entries.forEach { q ->
                        FilterChip(
                            selected = selectedQuality == q,
                            onClick = { selectedQuality = q },
                            enabled = !isRunningForThisSource,
                            label = { Text(q.label) },
                            modifier = Modifier.testTag("autocapture_quality_${q.name}"),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Intervalo entre varreduras",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(5, 15, 30, 60).forEach { mins ->
                        FilterChip(
                            selected = selectedInterval == mins,
                            onClick = { selectedInterval = mins },
                            enabled = !isRunningForThisSource,
                            label = { Text("${mins} min") },
                            modifier = Modifier.testTag("autocapture_interval_$mins"),
                        )
                    }
                }
            }

            Text(
                text = "Dica 24h: nas configurações do Android, defina a bateria do StreamPulse como \"Sem restrições\" para evitar pausas em segundo plano.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = {
                    if (isRunningForThisSource) {
                        AutoCaptureService.stop(context)
                        onShowMessage("Sincronização 24h pausada.")
                    } else {
                        if (!syncPlusLists && !includePublicCatalog && !autoPruneOffline) {
                            onShowMessage("Ative pelo menos uma regra de sincronização.")
                            return@Button
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            startServiceNow()
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = if (isRunningForThisSource) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                } else {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("autocapture_toggle_button"),
            ) {
                Icon(
                    imageVector = if (isRunningForThisSource) Icons.Filled.StopCircle else Icons.Filled.Autorenew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = when {
                        isRunningForThisSource -> "Parar Sincronização 24h"
                        isRunningOther -> "Mover Sincronização 24h para esta fonte"
                        else -> "Ativar Sincronização 24h"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
