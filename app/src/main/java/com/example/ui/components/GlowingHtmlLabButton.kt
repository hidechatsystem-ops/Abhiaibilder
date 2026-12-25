package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Html
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.AppTab
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.SurfacePearl

@Composable
fun GlowingHtmlLabIcon(
    size: Dp = 36.dp,
    selected: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "html_lab_glow")
    val glowAlpha by transition.animateFloat(
        initialValue = if (selected) 0.48f else 0.24f,
        targetValue = if (selected) 0.80f else 0.50f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Soft glowing violet-blue halo
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            BrandViolet.copy(alpha = glowAlpha),
                            BrandBlue.copy(alpha = glowAlpha * 0.45f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(size * 0.78f)
                .shadow(
                    elevation = if (selected) 6.dp else 3.dp,
                    shape = RoundedCornerShape(10.dp),
                    ambientColor = BrandViolet,
                    spotColor = BrandBlue
                )
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(BrandViolet, BrandBlue))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Html,
                contentDescription = "HTML Code Lab",
                tint = Color.White,
                modifier = Modifier.size(size * 0.48f)
            )
        }
    }
}

@Composable
fun SideNavDrawerContent(
    activeTab: AppTab,
    isHtmlLabOpen: Boolean,
    isEnvOpen: Boolean,
    missingEnvCount: Int,
    onSelectTab: (AppTab) -> Unit,
    onOpenHtmlLab: () -> Unit,
    onOpenEnv: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = CanvasWhite,
        modifier = Modifier.width(290.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AbhiBrandLogo(size = 38.dp)
                Column {
                    Text(
                        "ABHI AI BUILDER",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BrandViolet
                    )
                    Text(
                        "Studio & Live Browser",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Dedicated Glowing HTML Code Lab button in Side Navigation
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isHtmlLabOpen) BrandVioletMist else SurfacePearl,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isHtmlLabOpen) 1.5.dp else 1.dp,
                        color = if (isHtmlLabOpen) BrandViolet else BorderHairline,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable {
                        onOpenHtmlLab()
                        onCloseDrawer()
                    }
                    .testTag("sidenav_html_code_lab_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlowingHtmlLabIcon(size = 38.dp, selected = isHtmlLabOpen)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "HTML Code Lab",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = BrandViolet
                        )
                        Text(
                            "index.html editor & sandbox",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = BorderHairline)
            Spacer(Modifier.height(10.dp))

            Text(
                "WORKSPACES",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )

            val entries = listOf(
                Triple(AppTab.CHAT, "AI Chat", Icons.Outlined.ChatBubbleOutline),
                Triple(AppTab.CODING, "Live Coding", Icons.Outlined.AutoAwesome),
                Triple(AppTab.CODE, "Code Editor", Icons.Outlined.Code),
                Triple(AppTab.PREVIEW, "ABHI Live Browser", Icons.Outlined.Language),
                Triple(AppTab.PUBLISH, "Publish & Export", Icons.Outlined.RocketLaunch)
            )
            entries.forEach { (tab, label, icon) ->
                val selected = !isHtmlLabOpen && !isEnvOpen && activeTab == tab
                NavigationDrawerItem(
                    selected = selected,
                    onClick = {
                        onSelectTab(tab)
                        onCloseDrawer()
                    },
                    icon = { Icon(icon, contentDescription = label) },
                    label = { Text(label) },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = BrandVioletMist,
                        selectedIconColor = BrandViolet,
                        selectedTextColor = BrandViolet
                    ),
                    modifier = Modifier.testTag("sidenav_tab_${tab.name.lowercase()}")
                )
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = BorderHairline)
            Spacer(Modifier.height(8.dp))

            NavigationDrawerItem(
                selected = isEnvOpen && !isHtmlLabOpen,
                onClick = {
                    onOpenEnv()
                    onCloseDrawer()
                },
                icon = { Icon(Icons.Outlined.Key, contentDescription = "ENV & API Keys") },
                label = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ENV & API Keys")
                        if (missingEnvCount > 0) {
                            Text(
                                "$missingEnvCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandViolet,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = BrandVioletMist,
                    selectedIconColor = BrandViolet,
                    selectedTextColor = BrandViolet
                ),
                modifier = Modifier.testTag("sidenav_env_keys_button")
            )
        }
    }
}
