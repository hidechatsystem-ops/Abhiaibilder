package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.ai.OpenRouterEnvConfig
import com.example.data.model.AiProviderType
import com.example.data.model.CustomRouterConfig
import com.example.data.model.GeminiModelOption
import com.example.data.model.ProviderConnectionStatus
import com.example.data.model.ProviderUsageStats
import com.example.data.model.UiState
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
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl

@Composable
fun ApiRouterDialog(
    currentConfig: CustomRouterConfig,
    usageStats: ProviderUsageStats,
    testState: UiState<String>?,
    onDismiss: () -> Unit,
    onSave: (CustomRouterConfig, String?, String?) -> Unit,
    onClearKey: () -> Unit,
    onClearOpenRouterKey: () -> Unit,
    onTestGemini: (CustomRouterConfig) -> Unit,
    onTestOpenRouter: (CustomRouterConfig, String?) -> Unit,
    onTestConnection: (CustomRouterConfig, String?) -> Unit
) {
    var providerType by remember(currentConfig) { mutableStateOf(currentConfig.providerType) }
    var geminiModel by remember(currentConfig) { mutableStateOf(GeminiModelOption.fromModelId(currentConfig.geminiModelName)) }
    var openRouterModel by remember(currentConfig) {
        mutableStateOf(currentConfig.openRouterModelName.ifBlank { OpenRouterEnvConfig.envModel })
    }
    var openRouterBaseUrl by remember(currentConfig) {
        mutableStateOf(currentConfig.openRouterBaseUrl.ifBlank { OpenRouterEnvConfig.envBaseUrl })
    }
    var openRouterKeyDraft by remember { mutableStateOf("") }
    var showOrSecret by remember { mutableStateOf(false) }

    var baseUrl by remember(currentConfig) { mutableStateOf(currentConfig.baseUrl) }
    var authHeader by remember(currentConfig) { mutableStateOf(currentConfig.authHeaderName) }
    var authScheme by remember(currentConfig) { mutableStateOf(currentConfig.authScheme) }
    var modelName by remember(currentConfig) { mutableStateOf(currentConfig.modelName) }
    var timeoutSec by remember(currentConfig) { mutableStateOf(currentConfig.timeoutSeconds.toString()) }
    var maxRetries by remember(currentConfig) { mutableStateOf(currentConfig.maxRetries.toString()) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }

    val envOrKeyPresent = OpenRouterEnvConfig.envApiKey.isNotBlank()
    val effectiveOrConfigured = envOrKeyPresent || currentConfig.hasOpenRouterKey || openRouterKeyDraft.isNotBlank()

    fun draftConfig() = CustomRouterConfig(
        providerType = providerType,
        geminiModelName = geminiModel.modelId,
        openRouterModelName = openRouterModel.trim(),
        openRouterBaseUrl = openRouterBaseUrl.trim(),
        baseUrl = baseUrl.trim(),
        authHeaderName = authHeader.trim().ifBlank { "Authorization" },
        authScheme = authScheme.trim(),
        modelName = modelName.trim(),
        timeoutSeconds = timeoutSec.toIntOrNull()?.coerceIn(10, 120) ?: 45,
        maxRetries = maxRetries.toIntOrNull()?.coerceIn(0, 3) ?: 1,
        hasRouterKey = currentConfig.hasRouterKey || apiKeyDraft.isNotBlank(),
        hasOpenRouterKey = effectiveOrConfigured
    )

    val orBadgeStatus = when {
        usageStats.openRouterStatus != ProviderConnectionStatus.IDLE -> usageStats.openRouterStatus
        effectiveOrConfigured -> ProviderConnectionStatus.IDLE
        else -> ProviderConnectionStatus.NOT_CONFIGURED
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Hub, contentDescription = null, tint = BrandViolet)
                Text("AI Providers Dashboard")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live Routing Status & Telemetry Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BrandBlueSoft.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(14.dp))
                        .testTag("provider_dashboard_summary")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Live Routing Status", style = MaterialTheme.typography.titleSmall, color = BrandBlue)
                        Text(
                            text = "Active Provider: ${usageStats.activeProviderLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Selected Model: ${usageStats.selectedModelLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            color = InkMuted
                        )
                        Text(
                            text = "Fallback Count: ${usageStats.fallbackCount} • Requests: ${usageStats.requestCount} • Errors: ${usageStats.errorCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Text(
                            text = "Output: ${usageStats.totalCharsReceived} chars • Latency: ${usageStats.lastLatencyMs}ms",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                        Text(
                            text = "Gemini App Check: ${com.example.AppCheckStatus.snapshot.providerMode} (init=${com.example.AppCheckStatus.snapshot.initialized})",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                        if (!usageStats.lastError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = RoseSoft,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                Text(
                                    text = "Last Error: ${usageStats.lastError}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoseError,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        if (OpenRouterEnvConfig.hasInvalidEnvModel) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = AmberSoft,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("openrouter_model_warning_banner")
                            ) {
                                Text(
                                    text = "OPENROUTER_MODEL Secret contains a URL (${OpenRouterEnvConfig.rawEnvModel}). Using safe default '${OpenRouterEnvConfig.DEFAULT_MODEL}' until updated.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarning,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        if (providerType != AiProviderType.FIREBASE_GEMINI) {
                            TextButton(
                                onClick = { providerType = AiProviderType.FIREBASE_GEMINI },
                                modifier = Modifier.testTag("reset_to_gemini_button")
                            ) {
                                Text("Use Gemini Primary (Recommended)")
                            }
                        }
                    }
                }

                // Gemini Primary Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (providerType == AiProviderType.FIREBASE_GEMINI) BrandVioletMist else SurfacePearl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            if (providerType == AiProviderType.FIREBASE_GEMINI) 1.5.dp else 1.dp,
                            if (providerType == AiProviderType.FIREBASE_GEMINI) BrandViolet else BorderHairline,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { providerType = AiProviderType.FIREBASE_GEMINI },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = providerType == AiProviderType.FIREBASE_GEMINI,
                                onClick = { providerType = AiProviderType.FIREBASE_GEMINI }
                            )
                            Icon(Icons.Outlined.AutoAwesome, null, tint = BrandViolet, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Gemini • Primary", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text("Firebase AI Logic + App Check • Auto-switches to OpenRouter on quota/outage", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            }
                            ProviderStatusBadge(usageStats.geminiStatus)
                        }

                        GeminiModelOption.entries.forEach { option ->
                            val selected = geminiModel == option
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CanvasWhite,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) BrandViolet else BorderHairline,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { geminiModel = option }
                                    .testTag("model_option_${option.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = selected, onClick = { geminiModel = option })
                                    Column {
                                        Text(option.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        Text(option.hint, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { onTestGemini(draftConfig()) },
                            modifier = Modifier.fillMaxWidth().testTag("test_gemini_button")
                        ) {
                            Text("Test Gemini Connection")
                        }
                    }
                }

                // OpenRouter Backup Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (providerType == AiProviderType.OPENROUTER) BrandVioletMist else SurfacePearl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            if (providerType == AiProviderType.OPENROUTER) 1.5.dp else 1.dp,
                            if (providerType == AiProviderType.OPENROUTER) BrandViolet else BorderHairline,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { providerType = AiProviderType.OPENROUTER },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = providerType == AiProviderType.OPENROUTER,
                                onClick = { providerType = AiProviderType.OPENROUTER }
                            )
                            Icon(Icons.Outlined.Backup, null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("OpenRouter • Backup", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    if (envOrKeyPresent) "API key loaded from Secrets / ENV"
                                    else if (currentConfig.hasOpenRouterKey) "API key encrypted on-device"
                                    else "Set OPENROUTER_API_KEY in Secrets or below",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }
                            ProviderStatusBadge(orBadgeStatus)
                        }

                        OutlinedTextField(
                            value = openRouterBaseUrl,
                            onValueChange = { openRouterBaseUrl = it },
                            label = { Text("OpenRouter Base URL") },
                            placeholder = { Text(OpenRouterEnvConfig.DEFAULT_BASE_URL) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("openrouter_base_url_input")
                        )
                        OutlinedTextField(
                            value = openRouterModel,
                            onValueChange = { openRouterModel = it },
                            label = { Text("OpenRouter Model") },
                            placeholder = { Text(OpenRouterEnvConfig.DEFAULT_MODEL) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("openrouter_model_input")
                        )
                        OutlinedTextField(
                            value = openRouterKeyDraft,
                            onValueChange = { openRouterKeyDraft = it },
                            label = {
                                Text(
                                    when {
                                        envOrKeyPresent -> "Override OPENROUTER_API_KEY (optional)"
                                        currentConfig.hasOpenRouterKey -> "Update Key (Encrypted Locally)"
                                        else -> "OPENROUTER_API_KEY (Encrypted Locally)"
                                    }
                                )
                            },
                            placeholder = {
                                Text(if (envOrKeyPresent || currentConfig.hasOpenRouterKey) "•••••••• (configured)" else "Enter OpenRouter key")
                            },
                            singleLine = true,
                            visualTransformation = if (showOrSecret) VisualTransformation.None else PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                IconButton(onClick = { showOrSecret = !showOrSecret }) {
                                    Icon(
                                        if (showOrSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Toggle OpenRouter key visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("openrouter_key_input")
                        )
                        if (currentConfig.hasOpenRouterKey && !envOrKeyPresent) {
                            TextButton(onClick = onClearOpenRouterKey) {
                                Icon(Icons.Outlined.Delete, null, tint = RoseError, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Remove stored OpenRouter key", color = RoseError)
                            }
                        }

                        OutlinedButton(
                            onClick = { onTestOpenRouter(draftConfig(), openRouterKeyDraft.ifBlank { null }) },
                            modifier = Modifier.fillMaxWidth().testTag("test_openrouter_button")
                        ) {
                            Text("Test OpenRouter Connection")
                        }
                    }
                }

                // Custom API Router (preserved existing feature)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (providerType == AiProviderType.CUSTOM_ROUTER) BrandVioletMist else SurfacePearl,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            if (providerType == AiProviderType.CUSTOM_ROUTER) 1.5.dp else 1.dp,
                            if (providerType == AiProviderType.CUSTOM_ROUTER) BrandViolet else BorderHairline,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { providerType = AiProviderType.CUSTOM_ROUTER },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = providerType == AiProviderType.CUSTOM_ROUTER,
                                onClick = { providerType = AiProviderType.CUSTOM_ROUTER }
                            )
                            Icon(Icons.Outlined.Hub, null, tint = BrandViolet, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text("Custom API Router", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text("Bring your own HTTPS endpoint & auth scheme", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                            }
                        }

                        if (providerType == AiProviderType.CUSTOM_ROUTER) {
                            if (baseUrl.isBlank() || modelName.isBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = AmberSoft,
                                    modifier = Modifier.fillMaxWidth().testTag("custom_router_missing_warning")
                                ) {
                                    Text(
                                        text = "Optional: enter a real HTTPS endpoint URL and Model ID to use a custom router, or choose Gemini Primary / OpenRouter above.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarning,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text("HTTPS Endpoint URL") },
                                placeholder = { Text("https://your-router.example.com/v1/chat/completions") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("router_url_input")
                            )
                            OutlinedTextField(
                                value = modelName,
                                onValueChange = { modelName = it },
                                label = { Text("Model ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = authHeader,
                                    onValueChange = { authHeader = it },
                                    label = { Text("Auth Header") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = authScheme,
                                    onValueChange = { authScheme = it },
                                    label = { Text("Scheme") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.75f)
                                )
                            }
                            OutlinedTextField(
                                value = apiKeyDraft,
                                onValueChange = { apiKeyDraft = it },
                                label = { Text(if (currentConfig.hasRouterKey) "Update API Key (Encrypted)" else "API Key (Encrypted)") },
                                singleLine = true,
                                visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                                leadingIcon = { Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(18.dp)) },
                                trailingIcon = {
                                    IconButton(onClick = { showSecret = !showSecret }) {
                                        Icon(
                                            if (showSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = "Toggle key visibility"
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (currentConfig.hasRouterKey) {
                                TextButton(onClick = onClearKey) {
                                    Icon(Icons.Outlined.Delete, null, tint = RoseError, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Remove stored router key", color = RoseError)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = timeoutSec,
                                    onValueChange = { timeoutSec = it.filter(Char::isDigit).take(3) },
                                    label = { Text("Timeout (s)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = maxRetries,
                                    onValueChange = { maxRetries = it.filter(Char::isDigit).take(1) },
                                    label = { Text("Retries (0-2)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedButton(
                                onClick = { onTestConnection(draftConfig(), apiKeyDraft.ifBlank { null }) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Test Custom Router")
                            }
                        }
                    }
                }

                // Connection test result feedback
                when (testState) {
                    is UiState.Loading -> Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BrandVioletMist,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = BrandViolet, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Testing real API connectivity...", style = MaterialTheme.typography.bodySmall, color = BrandViolet)
                        }
                    }
                    is UiState.Success -> Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldSoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(testState.data, style = MaterialTheme.typography.bodySmall, color = EmeraldSuccess)
                        }
                    }
                    is UiState.Error -> Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = RoseSoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.ErrorOutline, null, tint = RoseError, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(testState.message, style = MaterialTheme.typography.bodySmall, color = RoseError)
                        }
                    }
                    null -> Unit
                }
            }
        },
        confirmButton = {
            val customRouterIncomplete = providerType == AiProviderType.CUSTOM_ROUTER &&
                (baseUrl.isBlank() || modelName.isBlank())
            Button(
                enabled = !customRouterIncomplete,
                onClick = {
                    onSave(
                        draftConfig(),
                        apiKeyDraft.ifBlank { null },
                        openRouterKeyDraft.ifBlank { null }
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("save_router_config_button")
            ) {
                Text("Save Settings")
            }
        },
        dismissButton = {
            FilledTonalButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ProviderStatusBadge(status: ProviderConnectionStatus) {
    val (bg, fg) = when (status) {
        ProviderConnectionStatus.CONNECTED -> EmeraldSoft to EmeraldSuccess
        ProviderConnectionStatus.FALLBACK_ACTIVE -> AmberSoft to AmberWarning
        ProviderConnectionStatus.ERROR -> RoseSoft to RoseError
        ProviderConnectionStatus.TESTING -> BrandVioletMist to BrandViolet
        ProviderConnectionStatus.NOT_CONFIGURED -> AmberSoft to AmberWarning
        ProviderConnectionStatus.IDLE -> CanvasWhite to InkMuted
    }
    StatusPill(
        text = status.label,
        bgColor = bg,
        fgColor = fg,
        pulsing = status == ProviderConnectionStatus.TESTING || status == ProviderConnectionStatus.FALLBACK_ACTIVE
    )
}
