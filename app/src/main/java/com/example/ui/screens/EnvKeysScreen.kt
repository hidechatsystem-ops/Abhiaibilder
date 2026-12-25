package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.EnvKeyMetadata
import com.example.data.model.Project
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.CodeBackground
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseError
import com.example.ui.theme.SurfacePearl
import com.example.util.ZipExporter
import java.io.OutputStream

@Composable
fun EnvKeysScreen(
    project: Project?,
    envKeys: List<EnvKeyMetadata>,
    onSaveSecret: (EnvKeyMetadata, String) -> Unit,
    onRemoveSecret: (EnvKeyMetadata) -> Unit,
    onDeleteKey: (EnvKeyMetadata) -> Unit,
    onAddCustomKey: (String, String, String, String) -> Unit,
    onExportEnvExample: (OutputStream) -> Unit,
    onCopiedMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var entryTarget by remember { mutableStateOf<EnvKeyMetadata?>(null) }
    var secretInput by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }

    var showAddDialog by remember { mutableStateOf(false) }
    var newKeyName by remember { mutableStateOf("") }
    var newKeyDesc by remember { mutableStateOf("") }
    var newKeyPlaceholder by remember { mutableStateOf("") }
    var newKeyValue by remember { mutableStateOf("") }

    val exportEnvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                onExportEnvExample(os)
            }
        }
    }

    val envTemplate = remember(envKeys) { ZipExporter.buildEnvExample(envKeys) }
    val missingCount = envKeys.count { it.required && !it.configured }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfacePearl),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CanvasWhite,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ENV & API KEYS", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Encrypted on-device via Android Keystore",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                newKeyName = ""
                                newKeyDesc = ""
                                newKeyPlaceholder = ""
                                newKeyValue = ""
                                showAddDialog = true
                            },
                            modifier = Modifier.testTag("add_env_key_button")
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Key")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = RoundedCornerShape(12.dp), color = BrandBlueSoft) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Shield, null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                            Text(
                                "Secrets never leave your device, never appear in chat logs, and are strictly excluded from exported ZIP archives.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        if (missingCount > 0) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AmberSoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, null, tint = AmberWarning)
                        Text(
                            "$missingCount required credential(s) need configuration before running external integrations.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = AmberWarning
                        )
                    }
                }
            }
        }

        if (envKeys.isEmpty()) {
            item {
                EmptyWorkspaceCard(
                    icon = Icons.Outlined.Key,
                    title = "No external API keys required",
                    subtitle = "When an AI-generated project needs GEMINI_API_KEY, OPENROUTER_API_KEY, SUPABASE_URL, or custom endpoints, they appear here automatically."
                )
            }
        } else {
            items(envKeys, key = { it.id }) { keyMeta ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = keyMeta.keyName,
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = CodeFontFamily,
                                color = BrandViolet,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                text = if (keyMeta.configured) "Configured" else if (keyMeta.required) "Required" else "Optional",
                                bgColor = if (keyMeta.configured) EmeraldSoft else if (keyMeta.required) AmberSoft else SurfacePearl,
                                fgColor = if (keyMeta.configured) EmeraldSuccess else if (keyMeta.required) AmberWarning else InkMuted
                            )
                        }
                        if (keyMeta.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(keyMeta.description, style = MaterialTheme.typography.bodySmall, color = InkMuted)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    entryTarget = keyMeta
                                    secretInput = ""
                                    showSecret = false
                                }
                            ) {
                                Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (keyMeta.configured) "Update Key" else "Set Key")
                            }
                            if (keyMeta.configured) {
                                OutlinedButton(onClick = { onRemoveSecret(keyMeta) }) {
                                    Text("Clear", color = RoseError)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onDeleteKey(keyMeta) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete variable", tint = InkMuted)
                            }
                        }
                    }
                }
            }
        }

        // .env.example Preview Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = CanvasWhite,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderHairline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(".env.example Template", style = MaterialTheme.typography.titleSmall)
                        Row {
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(envTemplate))
                                onCopiedMessage("Copied .env.example template")
                            }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy .env.example", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { exportEnvLauncher.launch(".env.example") }) {
                                Icon(Icons.Outlined.Download, contentDescription = "Download .env.example", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CodeBackground,
                        modifier = Modifier.fillMaxWidth().border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = envTemplate.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = CodeFontFamily,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Per-Project Setup Guide
        if (!project?.setupGuide.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CanvasWhite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderHairline, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.CheckCircle, null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                            Text("Project Setup Guide", style = MaterialTheme.typography.titleSmall)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = project?.setupGuide.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // Secure Masked Secret Entry Dialog
    entryTarget?.let { meta ->
        AlertDialog(
            onDismissRequest = { entryTarget = null },
            title = { Text("Configure ${meta.keyName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        meta.description.ifBlank { "Value is encrypted locally using Android Keystore AES-256-GCM." },
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    OutlinedTextField(
                        value = secretInput,
                        onValueChange = { secretInput = it },
                        label = { Text("Secret value") },
                        placeholder = { Text(meta.placeholder.ifBlank { "Paste credential securely" }) },
                        singleLine = true,
                        visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showSecret = !showSecret }) {
                                Icon(
                                    if (showSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle secret visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = secretInput.isNotBlank(),
                    onClick = {
                        onSaveSecret(meta, secretInput)
                        entryTarget = null
                    }
                ) { Text("Save & Continue") }
            },
            dismissButton = {
                TextButton(onClick = { entryTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Environment Variable") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newKeyName,
                        onValueChange = { newKeyName = it.uppercase().replace(" ", "_") },
                        label = { Text("Variable Name") },
                        placeholder = { Text("e.g. SUPABASE_URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newKeyDesc,
                        onValueChange = { newKeyDesc = it },
                        label = { Text("Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newKeyPlaceholder,
                        onValueChange = { newKeyPlaceholder = it },
                        label = { Text("Placeholder for .env.example") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newKeyValue,
                        onValueChange = { newKeyValue = it },
                        label = { Text("Secret Value (Optional)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newKeyName.isNotBlank(),
                    onClick = {
                        onAddCustomKey(newKeyName, newKeyDesc, newKeyPlaceholder, newKeyValue)
                        showAddDialog = false
                    }
                ) { Text("Save Variable") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
}
