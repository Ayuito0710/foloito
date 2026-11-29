package com.mccal.folio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * High-contrast solid iOS management sheet for creating, renaming, deleting, and assigning
 * apps inside App Library Custom Categories (#Step 8 Pillar 6).
 */
@Composable
internal fun CategoryManagerSheet(
    apps: List<AppEntry>,
    config: AppCategoryConfig,
    onConfigChange: (AppCategoryConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val autoCategoryOf: (AppEntry) -> LibraryCategory = remember(context) {
        val pm = context.packageManager
        { app -> LibraryCategory.of(pm, (app.iconFrom ?: app).component.packageName) }
    }
    val defaultTitleOf: (LibraryCategory) -> String = { cat -> context.getString(cat.title) }

    var editingCategoryKey by remember { mutableStateOf<String?>(null) }
    var showNewDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var appFilter by remember { mutableStateOf("") }

    val groups = remember(apps, config) {
        val resolved = CustomCategoryLogic.resolveGroups(apps, config, autoCategoryOf, defaultTitleOf)
        val presentKeys = resolved.map { it.key }.toSet()
        // Include empty custom categories so newly created folders are immediately editable!
        val emptyCustom = config.customCategories
            .filter { it.id !in presentKeys }
            .map { ResolvedCategoryGroup(it.id, it.name, isCustom = true, apps = emptyList()) }
        emptyCustom + resolved
    }

    Surface(
        color = FolioColors.SecondaryBackground,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = FolioRadius.SHEET_TOP.dp, topEnd = FolioRadius.SHEET_TOP.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 420.dp, max = 660.dp)
            .navigationBarsPadding()
            .testTag("category-manager-sheet"),
    ) {
        val activeEditKey = editingCategoryKey
        if (activeEditKey != null) {
            val activeGroup = groups.firstOrNull { it.key == activeEditKey }
            val title = activeGroup?.title ?: activeEditKey
            val assignedIds = remember(activeGroup) { activeGroup?.apps?.mapTo(mutableSetOf()) { it.id } ?: emptySet() }
            val filteredApps = remember(apps, appFilter) {
                val q = appFilter.trim()
                val sorted = apps.sortedBy { it.label.lowercase() }
                if (q.isEmpty()) sorted else sorted.filter { appMatches(it, q) }
            }

            Column(Modifier.fillMaxSize().padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { editingCategoryKey = null; appFilter = "" }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = Color.White)
                    }
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = FolioType.TITLE3.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { editingCategoryKey = null; appFilter = "" }) {
                        Text(stringResource(R.string.done), color = LocalAccent.current.ink, fontWeight = FontWeight.SemiBold)
                    }
                }
                IosSearchField(
                    query = appFilter,
                    onQuery = { appFilter = it },
                    placeholder = stringResource(R.string.search_apps),
                    modifier = Modifier.padding(vertical = FolioSpace.SMALL.dp),
                )
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
                    items(filteredApps, key = { it.id }) { app ->
                        val checked = app.id in assignedIds
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(FolioRadius.ROW.dp))
                                .background(FolioColors.SurfaceCard)
                                .clickable {
                                    val next = if (checked) {
                                        CustomCategoryLogic.unassignApp(config, app.id)
                                    } else {
                                        CustomCategoryLogic.assignApp(config, app.id, activeEditKey)
                                    }
                                    onConfigChange(next)
                                }
                                .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp)
                                .testTag("category-app-toggle-${app.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(app, null, Modifier.size(34.dp), shape = RoundedCornerShape(8.dp))
                            Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                            Text(app.label, color = Color.White, fontSize = FolioType.BODY.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(
                                imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (checked) LocalAccent.current.ink else FolioColors.SecondaryLabelOnDark,
                            )
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.manage_categories),
                        color = Color.White,
                        fontSize = FolioType.TITLE3.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { newCategoryName = ""; showNewDialog = true },
                        modifier = Modifier.testTag("category-add-button"),
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = LocalAccent.current.ink, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.new_category), color = LocalAccent.current.ink, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.done), color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(FolioSpace.SMALL.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
                    items(groups, key = { it.key }) { group ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(FolioRadius.ROW.dp))
                                .background(FolioColors.SurfaceCard)
                                .clickable(role = Role.Button) { editingCategoryKey = group.key }
                                .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.COMPACT.dp)
                                .testTag("category-row-${group.key}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                null,
                                tint = if (group.isCustom) LocalAccent.current.ink else FolioColors.SecondaryLabelOnDark,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                            Column(Modifier.weight(1f)) {
                                Text(group.title, color = Color.White, fontSize = FolioType.BODY.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    text = pluralStringResource(R.plurals.folder_apps, group.apps.size, group.title, group.apps.size),
                                    color = FolioColors.SecondaryLabelOnDark,
                                    fontSize = FolioType.CAPTION.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    renameTarget = group.key to group.title
                                    renameText = group.title
                                },
                            ) {
                                Icon(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.rename_category), tint = Color.White.copy(alpha = 0.78f))
                            }
                            if (group.key != LibraryCategory.OTHER.name) {
                                IconButton(
                                    onClick = { deleteTarget = group.key to group.title },
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete_category), tint = FolioColors.RedOnDark)
                                }
                            }
                        }
                    }
                    item("reset-categories") {
                        HorizontalDivider(color = FolioColors.OutlineVariant, modifier = Modifier.padding(vertical = FolioSpace.SMALL.dp))
                        TextButton(
                            onClick = { onConfigChange(AppCategoryConfig()) },
                            modifier = Modifier.fillMaxWidth().testTag("category-reset-button"),
                        ) {
                            Text(stringResource(R.string.reset_categories), color = FolioColors.RedOnDark, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showNewDialog) {
        AlertDialog(
            onDismissRequest = { showNewDialog = false },
            title = { Text(stringResource(R.string.new_category)) },
            text = {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    placeholder = { Text(stringResource(R.string.category_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new-category-input"),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newCategoryName.trim().isNotEmpty(),
                    onClick = {
                        val id = "custom_${System.currentTimeMillis()}"
                        val updated = CustomCategoryLogic.createCategory(config, newCategoryName, id)
                        onConfigChange(updated)
                        showNewDialog = false
                        editingCategoryKey = id
                    },
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    renameTarget?.let { (key, _) ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.rename_category)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    placeholder = { Text(stringResource(R.string.category_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.trim().isNotEmpty(),
                    onClick = {
                        onConfigChange(CustomCategoryLogic.renameCategory(config, key, renameText))
                        renameTarget = null
                    },
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    deleteTarget?.let { (key, label) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_category)) },
            text = { Text(stringResource(R.string.delete_category_note, label)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfigChange(CustomCategoryLogic.deleteCategory(config, key))
                        deleteTarget = null
                    },
                ) {
                    Text(stringResource(R.string.delete_category), color = FolioColors.RedOnDark)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
