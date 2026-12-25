package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.TvCatalogFilters

@Composable
fun CreateCloudSourceDialog(
    initialCountry: String,
    initialCategory: String,
    hasCurrentScanResults: Boolean,
    defaultUseCurrentScan: Boolean,
    currentScanCount: Int,
    isBuilding: Boolean,
    statusText: String,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        country: String,
        category: String,
        description: String,
        includeClosedMeta: Boolean,
        useCurrentScan: Boolean,
        maxChannels: Int,
    ) -> Unit,
) {
    var name by remember {
        mutableStateOf(
            if (defaultUseCurrentScan) "Varredura ${initialCountry.ifBlank { "Global" }}"
            else "Fonte ${TvCatalogFilters.countries.find { it.code == initialCountry }?.label?.substringBefore(" (") ?: initialCountry}"
        )
    }
    var description by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(initialCountry.ifBlank { "BR" }) }
    var category by remember { mutableStateOf(initialCategory.ifBlank { "all" }) }
    var includeClosedMeta by remember { mutableStateOf(true) }
    var useCurrentScan by remember { mutableStateOf(defaultUseCurrentScan && hasCurrentScanResults) }
    var maxChannels by remember { mutableIntStateOf(300) }
    val limits = listOf(100, 300, 600, 1000)

    AlertDialog(
        onDismissRequest = { if (!isBuilding) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Criar Fonte na Nuvem",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Cada fonte é criada separadamente na nuvem com todos os canais organizados automaticamente por categoria (Notícias, Esportes, Filmes, etc.).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Nome da Fonte") },
                    placeholder = { Text("Ex.: Brasil Aberto, Notícias Global") },
                    singleLine = true,
                    enabled = !isBuilding,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_source_name_input"),
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(300) },
                    label = { Text("Descrição (opcional)") },
                    placeholder = { Text("Ex.: Canais selecionados da varredura geral") },
                    singleLine = true,
                    enabled = !isBuilding,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (hasCurrentScanResults) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Usar varredura atual ($currentScanCount itens)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Desative para buscar o catálogo completo do país/categoria",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = useCurrentScan,
                                onCheckedChange = { useCurrentScan = it },
                                enabled = !isBuilding,
                            )
                        }
                    }
                }

                if (!useCurrentScan) {
                    Text(
                        text = "País / Região",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TvCatalogFilters.countries.forEach { c ->
                            FilterChip(
                                selected = country == c.code,
                                onClick = { country = c.code },
                                enabled = !isBuilding,
                                label = { Text(c.label) },
                                modifier = Modifier.testTag("dialog_country_${c.code.lowercase()}"),
                            )
                        }
                    }

                    Text(
                        text = "Categoria",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TvCatalogFilters.categories.forEach { (id, label) ->
                            FilterChip(
                                selected = category == id,
                                onClick = { category = id },
                                enabled = !isBuilding,
                                label = { Text(label) },
                            )
                        }
                    }
                }

                Text(
                    text = "Limite de canais nesta fonte",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    limits.forEach { lim ->
                        FilterChip(
                            selected = maxChannels == lim,
                            onClick = { maxChannels = lim },
                            enabled = !isBuilding,
                            label = { Text("$lim") },
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Incluir canais fechados (metadados)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Salva logo, rede, ID e site oficial sem links falsos.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = includeClosedMeta,
                            onCheckedChange = { includeClosedMeta = it },
                            enabled = !isBuilding,
                            modifier = Modifier.testTag("dialog_include_closed_switch"),
                        )
                    }
                }

                if (isBuilding || statusText.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isBuilding) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = statusText.ifEmpty { "Enviando para a nuvem..." },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        name.trim().ifEmpty { "Fonte Nuvem" },
                        country,
                        category,
                        description.trim(),
                        includeClosedMeta,
                        useCurrentScan,
                        maxChannels,
                    )
                },
                enabled = !isBuilding && name.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("confirm_create_cloud_source_button"),
            ) {
                if (isBuilding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Criando...")
                } else {
                    Text("Criar e Ativar")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBuilding,
            ) {
                Text("Cancelar")
            }
        },
    )
}
