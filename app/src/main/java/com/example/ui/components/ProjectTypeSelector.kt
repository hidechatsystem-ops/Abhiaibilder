package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ProjectType
import com.example.ui.theme.AmberSoft
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.InkMuted
import com.example.ui.theme.SurfacePearl

@Composable
fun ProjectTypeSelectorRow(
    selectedType: ProjectType?,
    onSelectType: (ProjectType?) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (selectedType == null) "MODE • OPTIONAL BUILD TARGET" else "BUILD TARGET",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    fontWeight = FontWeight.Bold
                )
                val (pillBg, pillFg, pillText) = when (selectedType) {
                    ProjectType.ANDROID -> Triple(EmeraldSoft, EmeraldSuccess, "Android App  ×")
                    ProjectType.WEB -> Triple(BrandBlueSoft, BrandBlue, "Web App  ×")
                    null -> Triple(BrandVioletMist, BrandViolet, "Normal Chat")
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillBg)
                        .then(
                            if (selectedType != null) {
                                Modifier.clickable { onSelectType(null) }
                            } else Modifier
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                        .testTag("active_project_type_badge")
                ) {
                    Text(
                        text = pillText,
                        style = MaterialTheme.typography.labelSmall,
                        color = pillFg,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProjectTypeCard(
                type = ProjectType.ANDROID,
                selected = selectedType == ProjectType.ANDROID,
                accentColor = EmeraldSuccess,
                softBg = EmeraldSoft,
                compact = compact,
                onClick = {
                    onSelectType(if (selectedType == ProjectType.ANDROID) null else ProjectType.ANDROID)
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("project_type_android_card")
            )
            ProjectTypeCard(
                type = ProjectType.WEB,
                selected = selectedType == ProjectType.WEB,
                accentColor = BrandBlue,
                softBg = BrandBlueSoft,
                compact = compact,
                onClick = {
                    onSelectType(if (selectedType == ProjectType.WEB) null else ProjectType.WEB)
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("project_type_web_card")
            )
        }
    }
}

@Composable
private fun ProjectTypeCard(
    type: ProjectType,
    selected: Boolean,
    accentColor: Color,
    softBg: Color,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) softBg.copy(alpha = 0.65f) else SurfacePearl,
        animationSpec = tween(220),
        label = "pt_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor else BorderHairline,
        animationSpec = tween(220),
        label = "pt_border"
    )
    val iconBg by animateColorAsState(
        targetValue = if (selected) accentColor else CanvasWhite,
        animationSpec = tween(220),
        label = "pt_icon_bg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) Color.White else accentColor,
        animationSpec = tween(220),
        label = "pt_icon_tint"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 10.dp else 11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 34.dp else 38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(iconBg)
                        .border(
                            width = 1.dp,
                            color = if (selected) accentColor else BorderHairline,
                            shape = RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (type == ProjectType.ANDROID) Icons.Outlined.Android else Icons.Outlined.Language,
                        contentDescription = type.label,
                        tint = iconTint,
                        modifier = Modifier.size(if (compact) 20.dp else 22.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (selected) 20.dp else 0.dp)
                ) {
                    Text(
                        text = type.label,
                        style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!compact) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = type.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Animated checkmark badge on selected card
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.6f),
                exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.6f),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                        .testTag("project_type_check_${type.wireValue}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ProjectTypeBadge(
    type: ProjectType,
    modifier: Modifier = Modifier
) {
    val (bg, fg, icon) = if (type == ProjectType.ANDROID) {
        Triple(EmeraldSoft, EmeraldSuccess, Icons.Outlined.Android)
    } else {
        Triple(BrandBlueSoft, BrandBlue, Icons.Outlined.Language)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            Text(
                text = type.shortLabel,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun ConfirmProjectTypeSwitchDialog(
    currentType: ProjectType,
    targetType: ProjectType,
    existingFileCount: Int,
    onCreateNewProject: () -> Unit,
    onSwitchCurrent: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(AmberSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AmberWarning)
            }
        },
        title = {
            Text("Switch to ${targetType.label}?")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "This ${currentType.label} project already contains $existingFileCount file(s). " +
                        "To keep Android and Web project structures cleanly separated, creating a new ${targetType.label} project is recommended.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BrandVioletMist
                ) {
                    Text(
                        "Existing project files will NOT be overwritten or deleted.",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandViolet,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onCreateNewProject,
                colors = ButtonDefaults.buttonColors(containerColor = BrandViolet),
                modifier = Modifier.testTag("switch_type_create_new_button")
            ) {
                Text("New ${targetType.shortLabel} Project")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("switch_type_cancel_button")
                ) {
                    Text("Keep ${currentType.shortLabel}")
                }
                OutlinedButton(
                    onClick = onSwitchCurrent,
                    modifier = Modifier.testTag("switch_type_confirm_current_button")
                ) {
                    Text("Switch Here")
                }
            }
        }
    )
}
