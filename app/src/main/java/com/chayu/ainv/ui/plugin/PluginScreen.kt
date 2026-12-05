package com.chayu.ainv.ui.plugin

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VoiceChat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.core.plugin.InstalledPlugin
import com.chayu.ainv.core.plugin.PluginStatusStore
import com.chayu.plugin.api.PluginStatus
import com.chayu.ainv.data.model.BUILT_IN_PLUGINS
import com.chayu.ainv.data.model.PluginInfo
import com.chayu.ainv.ui.settings.Pill
import com.chayu.ainv.ui.settings.SettingsDimen
import com.chayu.ainv.ui.settings.SettingsGroup
import com.chayu.ainv.ui.settings.SettingsGroupHeader
import com.chayu.ainv.ui.settings.settingsPageBackground
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsBackground
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginScreen(
    plugins: List<PluginInfo> = BUILT_IN_PLUGINS,
    onBack: () -> Unit,
    onOpenPlugin: (String) -> Unit,
    vm: PluginViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingUninstall by remember { mutableStateOf<InstalledPlugin?>(null) }
    var clearOnUninstall by remember { mutableStateOf(false) }
    var pendingClearData by remember { mutableStateOf<InstalledPlugin?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = vm.exportJson(selected)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                        ?: throw IllegalStateException("无法写入文件")
                }
            }.onSuccess {
                message = "已导出 ${selected.size} 个插件配置"
                selecting = false
                selected = emptySet()
            }.onFailure { message = "导出失败：${it.message}" }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.orEmpty()
                vm.importJson(raw).getOrThrow()
            }.onSuccess { count ->
                vm.refresh()
                message = "已导入 $count 个插件配置"
            }.onFailure { message = "导入失败：${it.message}" }
        }
    }

    val pluginLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            vm.install(uri)
                .onSuccess { installed ->
                    message = "已安装「${installed.manifest.displayName}」${installed.manifest.version}"
                }
                .onFailure { message = "安装失败：${it.message}" }
        }
    }

    Scaffold(
        containerColor = settingsPageBackground(),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { pluginLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Default.Add, contentDescription = "导入插件")
                    }
                    IconButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) {
                        Icon(Icons.Default.FileOpen, contentDescription = "导入插件配置")
                    }
                    IconButton(onClick = {
                        selecting = !selecting
                        selected = emptySet()
                    }) {
                        Icon(
                            if (selecting) Icons.Default.Check else Icons.Default.Edit,
                            contentDescription = if (selecting) "完成" else "多选"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageBackground(),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            if (selecting) {
                Surface(color = SettingsCard) {
                    Column {
                        HorizontalDivider(
                            thickness = SettingsDimen.Hairline,
                            color = SettingsCardBorder
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = SettingsDimen.PagePadding, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = {
                                selected = if (selected.size == plugins.size) emptySet()
                                else plugins.map { it.id }.toSet()
                            }) {
                                Text(
                                    if (selected.size == plugins.size) "取消全选" else "全选",
                                    color = SettingsTextSecondary
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = { exportLauncher.launch("chayu-plugins.json") },
                                enabled = selected.isNotEmpty()
                            ) {
                                Text(
                                    "导出选中（${selected.size}）",
                                    color = if (selected.isEmpty()) SettingsTextTertiary else SettingsAccent,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = SettingsDimen.PagePadding,
                end = SettingsDimen.PagePadding,
                bottom = 40.dp
            )
        ) {
            item {
                Column(Modifier.padding(start = 4.dp, top = 2.dp, bottom = 6.dp)) {
                    Text(
                        text = "插件",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        ),
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "插件包按需导入，卸载后功能随之关闭",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            item { SettingsGroupHeader("已安装插件") }

            if (state.installed.isEmpty()) {
                item {
                    SettingsGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = SettingsDimen.RowHorizontal,
                                    vertical = SettingsDimen.RowVertical + 6.dp
                                )
                        ) {
                            Text(
                                text = "还没有安装插件",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SettingsTextSecondary
                            )
                            Text(
                                text = "点右上角 + 选择插件包（zip）导入，例如 qqbot.zip",
                                style = MaterialTheme.typography.bodySmall,
                                color = SettingsTextTertiary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            } else {
                items(state.installed, key = { "ext-" + it.manifest.id }) { plugin ->
                    Box(Modifier.padding(bottom = SettingsDimen.GroupBottom)) {
                        InstalledPluginCard(
                            plugin = plugin,
                            onToggle = { vm.setInstalledEnabled(plugin.manifest.id, it) },
                            onClick = { onOpenPlugin(plugin.manifest.id) },
                            menuExpanded = menuFor == plugin.manifest.id,
                            onMenuExpand = { menuFor = plugin.manifest.id },
                            onMenuDismiss = { menuFor = null },
                            onUninstall = {
                                menuFor = null
                                clearOnUninstall = false
                                pendingUninstall = plugin
                            },
                            onClearData = {
                                menuFor = null
                                pendingClearData = plugin
                            }
                        )
                    }
                }
            }

            if (plugins.isNotEmpty()) {
                item { SettingsGroupHeader("内置插件") }
                items(plugins, key = { "builtin-" + it.id }) { plugin ->
                    val enabled = when (plugin.id) {
                        "livingmemory" -> state.settings.memoryEnabled
                        "modlens" -> state.settings.visionEnabled
                        else -> true
                    }
                    Box(Modifier.padding(bottom = SettingsDimen.GroupBottom)) {
                        BuiltinPluginCard(
                            plugin = plugin,
                            subtitle = when (plugin.id) {
                                "livingmemory" -> "${plugin.version} · ${state.memoryCount} 条记忆"
                                else -> plugin.version
                            },
                            selecting = selecting,
                            checked = plugin.id in selected,
                            enabled = enabled,
                            onToggle = { vm.setPluginEnabled(plugin.id, it) },
                            onClick = {
                                if (selecting) {
                                    selected = if (plugin.id in selected) selected - plugin.id else selected + plugin.id
                                } else {
                                    onOpenPlugin(plugin.id)
                                }
                            }
                        )
                    }
                }
            }

            message?.let { text ->
                item {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { message = null }) {
                            Text("知道了", color = SettingsAccent)
                        }
                    }
                }
            }

            item {
                Text(
                    "插件代码在插件包里，由 App 动态加载运行；卸载后代码不再执行，配置默认保留。导入的插件包会随备份一起迁移。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp)
                )
            }
        }
    }

    pendingUninstall?.let { plugin ->
        AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    text = "卸载「${plugin.manifest.displayName}」",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Column {
                    Text(
                        text = "将删除插件包并关闭它的功能，恢复需要重新导入同一个插件包。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SettingsTextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clickable { clearOnUninstall = !clearOnUninstall },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = clearOnUninstall,
                            onCheckedChange = { clearOnUninstall = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = SettingsDanger,
                                checkmarkColor = Color.White,
                                uncheckedColor = SettingsCardBorder
                            )
                        )
                        Text(
                            text = "同时清除配置与数据（不可恢复）",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextSecondary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = plugin
                    pendingUninstall = null
                    scope.launch {
                        vm.uninstall(target.manifest.id, clearOnUninstall)
                            .onSuccess { message = "已卸载「${target.manifest.displayName}」" }
                            .onFailure { message = "卸载失败：${it.message}" }
                    }
                }) {
                    Text("卸载", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingUninstall = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }

    pendingClearData?.let { plugin ->
        AlertDialog(
            onDismissRequest = { pendingClearData = null },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    text = "清除数据",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Text(
                    text = "清除「${plugin.manifest.displayName}」的配置与数据，插件包保留。此操作不可恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = plugin
                    pendingClearData = null
                    scope.launch {
                        vm.clearData(target.manifest.id)
                            .onSuccess { message = "已清除「${target.manifest.displayName}」的数据" }
                            .onFailure { message = "清除失败：${it.message}" }
                    }
                }) {
                    Text("清除", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearData = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun InstalledPluginCard(
    plugin: InstalledPlugin,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    menuExpanded: Boolean,
    onMenuExpand: () -> Unit,
    onMenuDismiss: () -> Unit,
    onUninstall: () -> Unit,
    onClearData: () -> Unit
) {
    val statuses by PluginStatusStore.statuses.collectAsStateWithLifecycle()
    val status = statuses[plugin.manifest.id]
    PluginCard(
        title = plugin.manifest.displayName,
        subtitle = buildString {
            append(plugin.manifest.version)
            append(" · 插件包")
            status?.let { append(" · " + statusLabel(it)) }
        },
        description = plugin.manifest.description,
        enabled = plugin.enabled,
        icon = { PluginIcon(type = plugin.manifest.id, iconFile = plugin.dir.resolve("icon.png"), enabled = plugin.enabled) },
        onClick = onClick,
        trailing = {
            if (status != null) {
                Pill(
                    text = statusLabel(status),
                    textColor = statusColor(status),
                    backgroundColor = if (status.state == PluginStatus.STATE_ERROR) {
                        Color(0xFFFDECEA)
                    } else {
                        SettingsAccentSoft
                    }
                )
                Spacer(Modifier.size(8.dp))
            }
            Switch(
                checked = plugin.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = SettingsAccent,
                    checkedThumbColor = Color.White
                )
            )
            Box {
                IconButton(onClick = onMenuExpand) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "更多",
                        tint = SettingsTextTertiary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = onMenuDismiss) {
                    DropdownMenuItem(
                        text = { Text("卸载插件") },
                        leadingIcon = {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = SettingsDanger)
                        },
                        onClick = onUninstall
                    )
                    DropdownMenuItem(
                        text = { Text("清除数据") },
                        onClick = onClearData
                    )
                }
            }
        }
    )
}

@Composable
private fun BuiltinPluginCard(
    plugin: PluginInfo,
    subtitle: String,
    selecting: Boolean,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    PluginCard(
        title = plugin.name,
        subtitle = subtitle,
        description = plugin.description,
        enabled = enabled,
        icon = { PluginIcon(type = plugin.id, iconFile = null, enabled = enabled) },
        onClick = onClick,
        leading = {
            if (selecting) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onClick() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = SettingsAccent,
                        checkmarkColor = Color.White,
                        uncheckedColor = SettingsCardBorder
                    )
                )
                Spacer(Modifier.size(8.dp))
            }
        },
        trailing = {
            if (!selecting) {
                if (!enabled) {
                    Pill(
                        text = "已关闭",
                        textColor = SettingsTextTertiary,
                        backgroundColor = SettingsBackground
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = SettingsAccent,
                        checkedThumbColor = Color.White
                    )
                )
            }
        }
    )
}

@Composable
private fun PluginCard(
    title: String,
    subtitle: String,
    description: String,
    enabled: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit
) {
    val titleColor = if (enabled) SettingsTextPrimary else SettingsTextTertiary
    SettingsGroup(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SettingsDimen.RowHorizontal,
                    vertical = SettingsDimen.RowVertical
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.invoke()
            icon()
            Spacer(Modifier.size(SettingsDimen.IconTextGap))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = titleColor
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(top = 2.dp)
                )
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                trailing()
            }
        }
    }
}

/** 插件图标：包内有 icon.png 就用它，否则按类型取内置图标 */
@Composable
private fun PluginIcon(type: String, iconFile: File?, enabled: Boolean) {
    val boxColor = if (enabled) SettingsAccentSoft else SettingsBackground
    val tint = if (enabled) SettingsAccent else SettingsTextTertiary
    val bitmap = remember(iconFile?.path, iconFile?.lastModified()) {
        iconFile?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
    }
    Box(
        modifier = Modifier
            .size(SettingsDimen.AvatarSize)
            .background(boxColor, RoundedCornerShape(SettingsDimen.IconBoxRadius)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(24.dp)
            )
        } else {
            Icon(
                imageVector = when (type) {
                    "modlens" -> Icons.Default.Visibility
                    "qqbot" -> Icons.Default.Forum
                    else -> Icons.Default.Psychology
                },
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun statusLabel(status: PluginStatus): String = when (status.state) {
    PluginStatus.STATE_CONNECTED -> "在线"
    PluginStatus.STATE_CONNECTING -> "连接中"
    PluginStatus.STATE_ERROR -> "异常"
    else -> "已停止"
}

private fun statusColor(status: PluginStatus): Color = when (status.state) {
    PluginStatus.STATE_CONNECTED -> SettingsAccent
    PluginStatus.STATE_ERROR -> SettingsDanger
    else -> SettingsTextSecondary
}
