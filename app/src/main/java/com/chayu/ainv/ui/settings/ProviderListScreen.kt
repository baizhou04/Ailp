package com.chayu.ainv.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.PRESET_PROVIDERS
import com.chayu.ainv.data.model.PresetProvider
import com.chayu.ainv.data.model.label
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsBackground
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsIconTint
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary

/**
 * 供应商管理二级页：卡片列表 + 新建弹层 + 批量编辑。
 * 点击卡片进入编辑页；顶栏编辑图标切换多选，多选下支持批量启用 / 停用 / 删除。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderListScreen(
    onBack: () -> Unit,
    onEdit: (providerId: String, presetId: String) -> Unit,
    vm: ProvidersViewModel = viewModel()
) {
    val providers by vm.providers.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var pendingDelete by remember { mutableStateOf<Set<String>?>(null) }

    fun exitSelection() {
        selectionMode = false
        selected.clear()
    }

    Scaffold(
        containerColor = settingsPageBackground(),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = { if (selectionMode) exitSelection() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (providers.isNotEmpty()) {
                        IconButton(onClick = { if (selectionMode) exitSelection() else selectionMode = true }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = "批量编辑",
                                tint = if (selectionMode) SettingsAccent else SettingsIconTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = { showAdd = true }) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "添加供应商",
                            tint = SettingsIconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageBackground(),
                    titleContentColor = SettingsTextPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (selectionMode) {
                SelectionBar(
                    count = selected.size,
                    allSelected = providers.isNotEmpty() && selected.size == providers.size,
                    onToggleAll = {
                        if (selected.size == providers.size) {
                            selected.clear()
                        } else {
                            selected.clear()
                            selected.addAll(providers.map { it.id })
                        }
                    },
                    onEnable = {
                        vm.setEnabledMany(selected.toSet(), true)
                        exitSelection()
                    },
                    onDisable = {
                        vm.setEnabledMany(selected.toSet(), false)
                        exitSelection()
                    },
                    onDelete = { pendingDelete = selected.toSet() }
                )
            }

            if (providers.isEmpty()) {
                ProviderPageHeader(
                    providerCount = 0,
                    modifier = Modifier.padding(horizontal = SettingsDimen.PagePadding)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(SettingsDimen.PagePadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "还没有供应商",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SettingsTextSecondary
                        )
                        Spacer(Modifier.height(SettingsDimen.GroupBottom))
                        Text(
                            text = "点右上角 + 添加第一个供应商",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(
                        start = SettingsDimen.PagePadding,
                        end = SettingsDimen.PagePadding,
                        bottom = SettingsDimen.GroupTop
                    ),
                    verticalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom)
                ) {
                    item(key = "__header__") {
                        ProviderPageHeader(providerCount = providers.size)
                    }
                    items(providers, key = { it.id }) { provider ->
                        ProviderCard(
                            provider = provider,
                            selectionMode = selectionMode,
                            selected = provider.id in selected,
                            onClick = {
                                if (selectionMode) {
                                    if (provider.id in selected) selected.remove(provider.id)
                                    else selected.add(provider.id)
                                } else {
                                    onEdit(provider.id, "")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddProviderSheet(
            onDismiss = { showAdd = false },
            onPickPreset = { preset ->
                showAdd = false
                onEdit(System.currentTimeMillis().toString(), preset?.id ?: "custom")
            }
        )
    }

    pendingDelete?.let { ids ->
        val single = providers.firstOrNull { it.id in ids && ids.size == 1 }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    text = if (single != null) "删除供应商" else "批量删除供应商",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Text(
                    text = if (single != null) {
                        "将删除「${single.name}」及其全部模型配置，不可恢复。聊天记录不会受影响。"
                    } else {
                        "将删除选中的 ${ids.size} 个供应商及其全部模型配置，不可恢复。聊天记录不会受影响。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteMany(ids)
                    pendingDelete = null
                    exitSelection()
                }) {
                    Text("删除", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

/** 列表首项：放大标题 + 一行说明，承担原来顶栏标题的角色 */
@Composable
private fun ProviderPageHeader(
    providerCount: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp, bottom = 6.dp)
    ) {
        Text(
            text = "AI 供应商",
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 28.sp,
                letterSpacing = (-0.4).sp
            ),
            color = SettingsTextPrimary
        )
        Text(
            text = if (providerCount == 0) "管理模型接口与密钥" else "$providerCount 个供应商",
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextTertiary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onToggleAll: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onDelete: () -> Unit
) {
    val enabled = count > 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsDimen.PagePadding, vertical = SettingsDimen.GroupBottom),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Pill(
            text = "已选 $count",
            textColor = SettingsAccent,
            backgroundColor = SettingsAccentSoft
        )
        Spacer(Modifier.width(SettingsDimen.GroupBottom))
        TextButton(onClick = onToggleAll) {
            Text(if (allSelected) "取消全选" else "全选", color = SettingsTextSecondary)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onEnable, enabled = enabled) {
            Text("启用", color = if (enabled) SettingsAccent else SettingsTextTertiary)
        }
        TextButton(onClick = onDisable, enabled = enabled) {
            Text("停用", color = if (enabled) SettingsAccent else SettingsTextTertiary)
        }
        IconButton(onClick = onDelete, enabled = enabled) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = "批量删除",
                tint = if (enabled) SettingsDanger else SettingsTextTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ProviderCard(
    provider: AIProvider,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    SettingsGroup(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SettingsDimen.RowMinHeight)
                .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = SettingsAccent,
                        uncheckedColor = SettingsTextTertiary
                    )
                )
                Spacer(Modifier.width(SettingsDimen.GroupBottom))
            }
            ProviderAvatar(provider.name)
            Spacer(Modifier.width(SettingsDimen.IconTextGap))
            Column(Modifier.weight(1f)) {
                Text(
                    text = provider.name.ifBlank { "未命名供应商" },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = SettingsTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Pill(
                        text = provider.type.label(),
                        textColor = SettingsTextSecondary,
                        backgroundColor = SettingsBackground
                    )
                    Pill(
                        text = "${provider.models.size} 个模型",
                        textColor = SettingsTextSecondary,
                        backgroundColor = SettingsBackground
                    )
                }
            }
            Spacer(Modifier.width(SettingsDimen.GroupBottom))
            ProviderStateBadge(provider.isEnabled)
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = SettingsTextTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** 新建弹层：自定义供应商置顶，其余预置按名称排序；有官网才显示官网入口 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddProviderSheet(
    onDismiss: () -> Unit,
    onPickPreset: (PresetProvider?) -> Unit
) {
    val context = LocalContext.current
    val presets = remember { PRESET_PROVIDERS.sortedBy { it.name.lowercase() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = SettingsDimen.GroupTop)
        ) {
            Text(
                text = "添加供应商",
                style = MaterialTheme.typography.titleLarge,
                color = SettingsTextPrimary,
                modifier = Modifier.padding(
                    start = SettingsDimen.PagePadding,
                    end = SettingsDimen.PagePadding,
                    top = 4.dp
                )
            )
            Text(
                text = "选一个预置模板，或从自定义开始",
                style = MaterialTheme.typography.bodySmall,
                color = SettingsTextTertiary,
                modifier = Modifier.padding(
                    start = SettingsDimen.PagePadding,
                    end = SettingsDimen.PagePadding,
                    top = 4.dp,
                    bottom = SettingsDimen.GroupBottom
                )
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = SettingsDimen.PagePadding,
                    end = SettingsDimen.PagePadding,
                    top = SettingsDimen.GroupBottom,
                    bottom = SettingsDimen.GroupBottom
                ),
                verticalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom)
            ) {
                item(key = "__custom__") {
                    PresetEntry(
                        name = "自定义供应商",
                        typeLabel = "OpenAI",
                        tags = emptyList(),
                        websiteUrl = null,
                        onClick = { onPickPreset(null) },
                        onOpenWebsite = {}
                    )
                }
                items(presets, key = { it.id }) { preset ->
                    PresetEntry(
                        name = preset.name,
                        typeLabel = preset.type.label(),
                        tags = preset.tags,
                        websiteUrl = preset.websiteUrl,
                        onClick = { onPickPreset(preset) },
                        onOpenWebsite = {
                            val url = preset.websiteUrl ?: return@PresetEntry
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    )
                }
                item { Spacer(Modifier.height(SettingsDimen.GroupBottom)) }
            }
        }
    }
}

@Composable
private fun PresetEntry(
    name: String,
    typeLabel: String,
    tags: List<String>,
    websiteUrl: String?,
    onClick: () -> Unit,
    onOpenWebsite: () -> Unit
) {
    SettingsGroup(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SettingsDimen.RowMinHeight)
                .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProviderAvatar(name)
            Spacer(Modifier.width(SettingsDimen.IconTextGap))
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = SettingsTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Pill(
                        text = typeLabel,
                        textColor = SettingsTextSecondary,
                        backgroundColor = SettingsBackground
                    )
                    tags.forEach { tag ->
                        Pill(
                            text = tag,
                            textColor = SettingsAccent,
                            backgroundColor = SettingsAccentSoft
                        )
                    }
                }
            }
            if (websiteUrl != null) {
                Spacer(Modifier.width(SettingsDimen.GroupBottom))
                IconButton(onClick = onOpenWebsite) {
                    Icon(
                        Icons.Filled.NorthEast,
                        contentDescription = "打开官网",
                        tint = SettingsAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
