package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.ProviderUsageStats
import com.example.data.model.UserProfile
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CodeFontFamily
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseError
import com.example.ui.theme.RoseSoft
import com.example.ui.theme.SurfacePearl
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun AccountSettingsDialog(
    uid: String,
    displayName: String,
    email: String,
    photoUrl: String,
    profile: UserProfile?,
    projectCount: Int,
    totalFilesCount: Int,
    totalVersionsCount: Int,
    usageStats: ProviderUsageStats,
    isDeletingAccount: Boolean,
    deleteAccountError: String?,
    onDismiss: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccountConfirmed: () -> Unit,
    onCopiedUid: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (photoUrl.isNotBlank()) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = "Google profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, BrandViolet, CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(BrandVioletMist),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.AccountCircle, null, tint = BrandViolet, modifier = Modifier.size(28.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile?.displayName?.ifBlank { displayName } ?: displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = profile?.email?.ifBlank { email } ?: email,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    text = profile?.accountStatus ?: "ACTIVE",
                    bgColor = EmeraldSoft,
                    fgColor = EmeraldSuccess
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Firebase UID Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfacePearl,
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderHairline, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Firebase UID", style = MaterialTheme.typography.labelMedium, color = InkMuted)
                            Text(
                                text = uid,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = CodeFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(uid))
                            onCopiedUid()
                        }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy UID", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Account Metadata
                val createdLabel = profile?.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "Syncing..."
                val loginLabel = profile?.lastLoginAt?.toDate()?.let { dateFmt.format(it) } ?: "Active now"
                Text(
                    text = "Joined: $createdLabel\nLast login: $loginLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )

                // User Usage Dashboard
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = BrandBlueSoft.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("User Usage Dashboard", style = MaterialTheme.typography.titleSmall, color = BrandBlue)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            UsageStatTile("Projects", projectCount.toString(), Modifier.weight(1f))
                            UsageStatTile("Files", totalFilesCount.toString(), Modifier.weight(1f))
                            UsageStatTile("Versions", totalVersionsCount.toString(), Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            UsageStatTile("AI Runs", usageStats.requestCount.toString(), Modifier.weight(1f))
                            UsageStatTile("Errors", usageStats.errorCount.toString(), Modifier.weight(1f))
                            UsageStatTile("Output", "${usageStats.totalCharsReceived / 1000}k", Modifier.weight(1f))
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(12.dp), color = SurfacePearl, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Shield, null, tint = BrandViolet, modifier = Modifier.size(18.dp))
                        Text(
                            "Your projects stay preserved across logouts and sync only to your Google account. Local API keys remain encrypted on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }

                if (!deleteAccountError.isNullOrBlank()) {
                    Surface(shape = RoundedCornerShape(10.dp), color = RoseSoft, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = deleteAccountError,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseError,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !isDeletingAccount,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("delete_account_button")
                ) {
                    if (isDeletingAccount) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = RoseError)
                        Spacer(Modifier.width(8.dp))
                        Text("Deleting account...", color = RoseError)
                    } else {
                        Icon(Icons.Outlined.DeleteForever, null, tint = RoseError, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Account & Cloud Data", color = RoseError)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onSignOut, modifier = Modifier.testTag("logout_button")) {
                Icon(Icons.Outlined.Logout, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Log Out")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Account Permanently?") },
            text = {
                Text(
                    "This permanently removes your ABHI AI BUILDER profile, all cloud projects, source files, version snapshots, and encrypted device keys. This cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccountConfirmed()
                    }
                ) { Text("Confirm Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun UsageStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = BrandViolet)
            Text(label, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        }
    }
}
