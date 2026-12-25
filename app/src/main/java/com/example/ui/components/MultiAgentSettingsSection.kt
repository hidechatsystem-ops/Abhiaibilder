package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.ModelCostTier
import com.example.data.ai.MultiAgentSettings
import com.example.data.ai.RegisteredModel
import com.example.data.ai.SpecialistRole
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.SurfacePearl

@Composable
fun MultiAgentSettingsSection(
    settings: MultiAgentSettings,
    availableModels: List<RegisteredModel>,
    isRefreshingModels: Boolean,
    discoveryMessage: String?,
    onSettingsChange: (MultiAgentSettings) -> Unit,
    onRefreshModels: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Research & Grounding + Privacy Controls
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfacePearl,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.TravelExplore, null, tint = BrandViolet, modifier = Modifier.size(18.dp))
                    Text("Research & Safety Controls", style = MaterialTheme.typography.titleSmall)
                }

                ToggleRow(
                    title = "Google Search Grounding",
                    subtitle = "Verify current docs & return real source URLs for MEDIUM/ADVANCED builds",
                    checked = settings.enableGoogleSearchGrounding,
                    testTag = "toggle_google_search_grounding",
                    onCheckedChange = { onSettingsChange(settings.copy(enableGoogleSearchGrounding = it)) }
                )

                ToggleRow(
                    title = "Multi-Model Comparison",
                    subtitle = "Query 2–3 models in parallel on scoped design prompts (asks confirmation)",
                    checked = settings.enableMultiModelCompare,
                    testTag = "toggle_multi_model_compare",
                    onCheckedChange = { onSettingsChange(settings.copy(enableMultiModelCompare = it)) }
                )

                ToggleRow(
                    title = "Share Attachments With Backup",
                    subtitle = "OFF by default: keep uploaded files on Primary Gemini only",
                    checked = settings.allowSendingFilesToBackupProviders,
                    testTag = "toggle_share_attachments_backup",
                    onCheckedChange = { onSettingsChange(settings.copy(allowSendingFilesToBackupProviders = it)) }
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Max AI Requests / Run", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "${settings.maxRequestsPerRun} calls",
                            style = MaterialTheme.typography.labelMedium,
                            color = BrandViolet,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = settings.maxRequestsPerRun.toFloat(),
                        onValueChange = { onSettingsChange(settings.copy(maxRequestsPerRun = it.toInt().coerceIn(4, 30))) },
                        valueRange = 4f..30f,
                        steps = 12
                    )
                }
            }
        }

        // Parallel Comparison Selector
        if (settings.enableMultiModelCompare) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BrandVioletMist.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BrandViolet.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.CompareArrows, null, tint = BrandViolet, modifier = Modifier.size(18.dp))
                        Text("Comparison Models (pick 2–3)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    availableModels.take(8).forEach { model ->
                        val checked = model.id in settings.compareModelIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    val next = if (checked) {
                                        settings.compareModelIds - model.id
                                    } else if (settings.compareModelIds.size < 3) {
                                        settings.compareModelIds + model.id
                                    } else settings.compareModelIds
                                    onSettingsChange(settings.copy(compareModelIds = next))
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(model.displayName, style = MaterialTheme.typography.labelMedium)
                                Text(
                                    "${model.providerKind.label} • ${model.costTier.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Specialist Agent Model Assignment
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CanvasWhite,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.AutoAwesome, null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                    Text("Specialist Agent Assignments", style = MaterialTheme.typography.titleSmall)
                }
                SpecialistRole.entries.forEach { role ->
                    RoleModelPickerRow(
                        role = role,
                        assignedModelId = settings.roleModelOverrides[role],
                        models = availableModels,
                        onSelect = { modelId ->
                            val nextOverrides = settings.roleModelOverrides.toMutableMap()
                            if (modelId == null) nextOverrides.remove(role) else nextOverrides[role] = modelId
                            onSettingsChange(settings.copy(roleModelOverrides = nextOverrides))
                        }
                    )
                }
            }
        }

        // Authorized Model Registry & Discovery
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfacePearl,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Authorized Model Registry (${availableModels.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Icon(Icons.Outlined.Security, null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                }
                Text(
                    "Official APIs only (Gemini via App Check; OpenAI, Meta & Anthropic via OpenRouter). Consumer chat apps are never accessed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )

                OutlinedButton(
                    onClick = onRefreshModels,
                    enabled = !isRefreshingModels,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("refresh_openrouter_models_button")
                ) {
                    if (isRefreshingModels) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandViolet)
                        Spacer(Modifier.width(8.dp))
                        Text("Discovering OpenRouter Models...")
                    } else {
                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Discover OpenRouter Models (/models)")
                    }
                }
                if (!discoveryMessage.isNullOrBlank()) {
                    Text(
                        text = discoveryMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandBlue
                    )
                }

                availableModels.take(12).forEach { model ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CanvasWhite,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderHairline, RoundedCornerShape(10.dp))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    model.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                val (bg, fg) = when {
                                    !model.available -> AmberSoft to AmberWarning
                                    model.costTier == ModelCostTier.INCLUDED -> EmeraldSoft to EmeraldSuccess
                                    else -> BrandBlueSoft to BrandBlue
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(bg)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (model.available) model.costTier.label else "Needs Key",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fg
                                    )
                                }
                            }
                            Text(
                                model.id,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                color = InkMuted
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                model.capabilities.forEach { cap ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(BrandVioletMist)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(cap.label, style = MaterialTheme.typography.labelSmall, color = BrandViolet)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun RoleModelPickerRow(
    role: SpecialistRole,
    assignedModelId: String?,
    models: List<RegisteredModel>,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val displayValue = assignedModelId?.substringAfterLast('/') ?: "Auto (Primary)"

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SurfacePearl)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(role.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text(role.shortHint, style = MaterialTheme.typography.bodySmall, color = InkMuted)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(BrandBlueSoft)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(displayValue, style = MaterialTheme.typography.labelSmall, color = BrandBlue)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Auto (Primary Gemini)") },
                onClick = {
                    onSelect(null)
                    expanded = false
                }
            )
            models.take(12).forEach { model ->
                DropdownMenuItem(
                    text = {
                        Text("${model.displayName} (${model.costTier.label})")
                    },
                    onClick = {
                        onSelect(model.id)
                        expanded = false
                    }
                )
            }
        }
    }
}
