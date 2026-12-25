package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Project
import com.example.data.model.ProjectType
import com.example.data.model.ProjectVersion
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlueSoft
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.BrandVioletSoft
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.InkMuted
import com.example.ui.theme.RoseError
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectHistorySheet(
    projects: List<Project>,
    activeProjectId: String?,
    versions: List<ProjectVersion>,
    onDismiss: () -> Unit,
    onCreateNew: (String) -> Unit,
    onCreateNewWithType: ((ProjectType, String) -> Unit)? = null,
    onSelectProject: (Project) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (Project) -> Unit,
    onDeleteProject: (String) -> Unit,
    onRestoreVersion: (ProjectVersion) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var newProjectDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }
    var newProjectType by remember { mutableStateOf(ProjectType.WEB) }
    var deleteTarget by remember { mutableStateOf<Project?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showRecentOnly by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf<ProjectType?>(null) }
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val filteredProjects = remember(projects, searchQuery, showRecentOnly, typeFilter) {
        val byType = if (typeFilter == null) projects else projects.filter { it.projectTypeEnum == typeFilter }
        val base = if (searchQuery.isBlank()) byType
        else byType.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                it.description.contains(searchQuery, ignoreCase = true) ||
                it.frameworkEnum.label.contains(searchQuery, ignoreCase = true) ||
                it.projectTypeEnum.label.contains(searchQuery, ignoreCase = true)
        }
        val sorted = base.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
        if (showRecentOnly) sorted.take(5) else sorted
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CanvasWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Projects & Versions", style = MaterialTheme.typography.headlineSmall)
                FilledTonalButton(
                    onClick = {
                        newProjectName = ""
                        newProjectDialog = true
                    },
                    modifier = Modifier.testTag("history_new_project_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }
            Spacer(Modifier.height(12.dp))

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Projects (${projects.size})") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Versions (${versions.size})") }
                )
            }
            Spacer(Modifier.height(12.dp))

            if (selectedTab == 0) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search projects by name or stack...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_search_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showRecentOnly && typeFilter == null,
                        onClick = {
                            showRecentOnly = false
                            typeFilter = null
                        },
                        label = { Text("All (${projects.size})") },
                        modifier = Modifier.testTag("project_filter_all")
                    )
                    FilterChip(
                        selected = typeFilter == ProjectType.ANDROID,
                        onClick = {
                            typeFilter = if (typeFilter == ProjectType.ANDROID) null else ProjectType.ANDROID
                            showRecentOnly = false
                        },
                        label = { Text("Android") },
                        modifier = Modifier.testTag("project_filter_android")
                    )
                    FilterChip(
                        selected = typeFilter == ProjectType.WEB,
                        onClick = {
                            typeFilter = if (typeFilter == ProjectType.WEB) null else ProjectType.WEB
                            showRecentOnly = false
                        },
                        label = { Text("Web") },
                        modifier = Modifier.testTag("project_filter_web")
                    )
                    FilterChip(
                        selected = showRecentOnly,
                        onClick = { showRecentOnly = !showRecentOnly },
                        label = { Text("Recent") },
                        modifier = Modifier.testTag("project_filter_recent")
                    )
                }
                Spacer(Modifier.height(10.dp))

                if (filteredProjects.isEmpty()) {
                    EmptyWorkspaceCard(
                        icon = Icons.Outlined.History,
                        title = if (projects.isEmpty()) "No saved projects yet" else "No matching projects",
                        subtitle = if (projects.isEmpty()) {
                            "Create a project or send a prompt from Chat to start building."
                        } else {
                            "Try another search query or switch back to All projects."
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredProjects, key = { it.id }) { project ->
                            val isActive = project.id == activeProjectId
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isActive) BrandVioletMist else CanvasWhite,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) BrandViolet else BorderHairline,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        onSelectProject(project)
                                        onDismiss()
                                    }
                                    .testTag("project_item_${project.id}")
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = project.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                ProjectTypeBadge(type = project.projectTypeEnum)
                                            }
                                            Spacer(Modifier.height(2.dp))
                                            val updated = project.updatedAt?.toDate()?.let { timeFmt.format(it) } ?: "Just now"
                                            Text(
                                                text = "${project.frameworkEnum.label} • v${project.versionNumber} • ${project.fileCount} files • $updated",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = InkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        ProjectStatusBadge(project.statusEnum)
                                    }
                                    if (project.description.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = project.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        IconButton(onClick = {
                                            renameTarget = project
                                            renameDraft = project.name
                                        }) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "Rename project", modifier = Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = { onDuplicateProject(project) }) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate project", modifier = Modifier.size(19.dp))
                                        }
                                        IconButton(onClick = { deleteTarget = project }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete project", tint = RoseError, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (versions.isEmpty()) {
                    EmptyWorkspaceCard(
                        icon = Icons.Outlined.Restore,
                        title = "No version snapshots yet",
                        subtitle = "Each completed AI build automatically archives a restorable version."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(versions, key = { it.id }) { ver ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = CanvasWhite,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, BorderHairline, RoundedCornerShape(16.dp))
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .background(BrandBlueSoft, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "v${ver.versionNumber}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = BrandViolet
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ver.summary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val stamp = ver.createdAt?.toDate()?.let { timeFmt.format(it) } ?: timeFmt.format(Date())
                                        Text(
                                            text = "${ver.filePaths.size} files • $stamp",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkMuted
                                        )
                                    }
                                    TextButton(onClick = {
                                        onRestoreVersion(ver)
                                        onDismiss()
                                    }) {
                                        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Restore")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (newProjectDialog) {
        AlertDialog(
            onDismissRequest = { newProjectDialog = false },
            title = { Text("Create New Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProjectTypeSelectorRow(
                        selectedType = newProjectType,
                        onSelectType = { if (it != null) newProjectType = it },
                        compact = true
                    )
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it },
                        label = { Text("Project name") },
                        singleLine = true,
                        placeholder = {
                            Text(
                                if (newProjectType == ProjectType.ANDROID) "e.g. Pulse Android App"
                                else "e.g. Pulse Web App"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val chosenName = newProjectName.trim().ifBlank {
                        if (newProjectType == ProjectType.ANDROID) "New Android App" else "New Website"
                    }
                    if (onCreateNewWithType != null) {
                        onCreateNewWithType(newProjectType, chosenName)
                    } else {
                        onCreateNew(chosenName)
                    }
                    newProjectDialog = false
                    onDismiss()
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { newProjectDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameProject(proj.id, renameDraft)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete '${proj.name}'?") },
            text = { Text("This deletes the project files, chat history, versions, and local encrypted keys.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                    onClick = {
                        onDeleteProject(proj.id)
                        deleteTarget = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}
