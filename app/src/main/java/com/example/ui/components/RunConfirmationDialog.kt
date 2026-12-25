package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.InkMuted
import com.example.ui.viewmodel.PendingRunConfirmation

@Composable
fun RunConfirmationDialog(
    pending: PendingRunConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cls = pending.classification
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AmberWarning) },
        title = { Text("Confirm Multi-Agent Run") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(BrandVioletMist)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(cls.complexity.badge, style = MaterialTheme.typography.labelSmall, color = BrandViolet, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Est. ${cls.estimatedAiCalls} AI call(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Text(
                    "Agents: ${cls.recommendedAgents.joinToString(" → ") { it.badge }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AmberSoft,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        cls.confirmationReasons.forEach { reason ->
                            Text(
                                "• $reason",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Text(
                    "Proceeding will run the planned specialist calls. You can pause or cancel at any time in the Trace tab.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_multi_agent_run_button")
            ) {
                Text("Proceed")
            }
        },
        dismissButton = {
            FilledTonalButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
