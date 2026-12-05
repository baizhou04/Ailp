package com.chayu.ainv.ui.plugin

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.core.plugin.PluginAction
import com.chayu.ainv.core.plugin.PluginStatusStore
import com.chayu.ainv.core.plugin.PluginSettingField
import com.chayu.ainv.core.plugin.PluginSettingOption
import com.chayu.ainv.ui.settings.Pill
import com.chayu.ainv.ui.settings.SettingsDimen
import com.chayu.ainv.ui.settings.SettingsGroup
import com.chayu.ainv.ui.settings.SettingsGroupHeader
import com.chayu.ainv.ui.settings.settingsPageBackground
import com.chayu.ainv.core.voice.AudioFileDecoder
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import com.chayu.plugin.api.PluginStatus
import com.chayu.plugin.api.PluginRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 外部插件详情页：按插件清单里的 settings 声明渲染配置表单，
 * 插件代码在它自己的 dex 里运行，这里只负责读写配置与启停。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginDetailScreen(
    id: String,
    onBack: () -> Unit,
    onOpenPanel: () -> Unit = {},
    vm: PluginViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val plugin = state.installed.firstOrNull { it.manifest.id == id }
    val statuses by PluginStatusStore.statuses.collectAsStateWithLifecycle()
    val logs by PluginStatusStore.logs.collectAsStateWithLifecycle()
    val status = statuses[id]
    val pluginLogs = logs[id].orEmpty()
    var confirmUninstall by remember { mutableStateOf(false) }
    var clearOnUninstall by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var configVersion by remember(id) { mutableStateOf(0) }
    var runningAction by remember(id) { mutableStateOf<String?>(null) }
    var actionResult by remember(id) { mutableStateOf<String?>(null) }
    var pendingFileAction by remember(id) { mutableStateOf<PluginAction?>(null) }

    fun runActionWithFile(action: PluginAction, uri: Uri) {
        if (runningAction != null) return
        val provider = PluginRegistry.actionProvider(id)
        if (provider == null) {
            actionResult = "插件没有注册这个动作的处理逻辑"
            return
        }
        scope.launch {
            runningAction = action.id
            actionResult = null
            try {
                val wav = withContext(Dispatchers.IO) { AudioFileDecoder.toWav(context, uri) }
                actionResult = withContext(Dispatchers.IO) { provider.run(action.id, wav) }
            } catch (e: Exception) {
                actionResult = "失败：${e.message}"
            } finally {
                runningAction = null
            }
        }
    }

    val audioFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val action = pendingFileAction
        pendingFileAction = null
        if (uri != null && action != null) runActionWithFile(action, uri)
    }
    val prefs = remember(id) {
        context.getSharedPreferences("plugin_config_$id", Context.MODE_PRIVATE)
    }
    // 设置项可能按另一项的取值决定显隐，改动后要重算可见字段
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            configVersion++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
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
                    TextButton(onClick = { confirmUninstall = true }) {
                        Text("卸载", color = SettingsDanger)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageBackground()
                )
            )
        }
    ) { padding ->
        if (plugin == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("插件没有安装或已被卸载", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SettingsDimen.PagePadding, vertical = 8.dp)
        ) {
            Text(
                text = plugin.manifest.displayName,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                color = SettingsTextPrimary
            )
            Text(
                text = "${plugin.manifest.version} · 插件包",
                style = MaterialTheme.typography.bodySmall,
                color = SettingsTextTertiary,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (plugin.manifest.description.isNotBlank()) {
                Text(
                    text = plugin.manifest.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextSecondary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            SettingsGroupHeader("运行")
            SettingsGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("已启用", style = MaterialTheme.typography.bodyMedium, color = SettingsTextPrimary)
                        Text(
                            if (plugin.enabled) "插件在后台运行中" else "已停止，不再执行插件代码",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Switch(
                        checked = plugin.enabled,
                        onCheckedChange = { vm.setInstalledEnabled(id, it) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = SettingsAccent,
                            checkedThumbColor = Color.White
                        )
                    )
                }
            }

            SettingsGroupHeader("运行状态")
            SettingsGroup {
                Column(
                    Modifier.padding(
                        horizontal = SettingsDimen.RowHorizontal,
                        vertical = SettingsDimen.RowVertical
                    )
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = statusTitle(status),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SettingsTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Pill(
                            text = statusLabel(status),
                            textColor = statusColor(status),
                            backgroundColor = if (status?.state == PluginStatus.STATE_ERROR) {
                                Color(0xFFFDECEA)
                            } else {
                                com.chayu.ainv.ui.theme.SettingsAccentSoft
                            }
                        )
                    }
                    status?.account?.takeIf { it.isNotBlank() }?.let { account ->
                        Text(
                            text = account,
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextSecondary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    status?.error?.takeIf { it.isNotBlank() }?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsDanger,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    status?.updatedAt?.takeIf { it > 0 }?.let { at ->
                        Text(
                            text = "更新于 " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                                .format(java.util.Date(at)),
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            SettingsGroupHeader("面板")
            SettingsGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = SettingsDimen.RowHorizontal,
                            vertical = SettingsDimen.RowVertical
                        )
                        .clickable { onOpenPanel() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("心境面板", style = MaterialTheme.typography.bodyMedium, color = SettingsTextPrimary)
                        Text(
                            "查看她此刻的情绪、念头与最近对话",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary
                        )
                    }
                    Text("打开", style = MaterialTheme.typography.bodySmall, color = SettingsAccent)
                }
            }

            SettingsGroupHeader("运行日志")
            SettingsGroup {
                Column(
                    Modifier.padding(
                        horizontal = SettingsDimen.RowHorizontal,
                        vertical = SettingsDimen.RowVertical
                    )
                ) {
                    if (pluginLogs.isEmpty()) {
                        Text(
                            text = "暂无日志",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary
                        )
                    } else {
                        pluginLogs.takeLast(40).reversed().forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = SettingsTextSecondary,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        TextButton(onClick = { PluginStatusStore.clearLogs(id) }) {
                            Text("清空日志", color = SettingsTextTertiary)
                        }
                    }
                }
            }

            val allSettings = plugin.manifest.settings.filterNot { it.hidden }
            val visibleSettings = remember(allSettings, prefs, configVersion) {
                allSettings.filter { it.isVisible(allSettings, prefs) }
            }
            if (visibleSettings.isNotEmpty()) {
                var lastGroup: String? = null
                visibleSettings.forEach { field ->
                    if (field.group != lastGroup) {
                        lastGroup = field.group
                        SettingsGroupHeader(field.group.ifBlank { "插件设置" })
                        SettingsGroup {
                            Column(
                                Modifier.padding(
                                    horizontal = SettingsDimen.RowHorizontal,
                                    vertical = SettingsDimen.RowVertical
                                )
                            ) {
                                SettingsGroupContent(id, visibleSettings.filter { it.group == field.group }, prefs)
                            }
                        }
                    }
                }
            }

            val actions = plugin.manifest.actions
            if (actions.isNotEmpty()) {
                SettingsGroupHeader("操作")
                SettingsGroup {
                    Column(
                        Modifier.padding(
                            horizontal = SettingsDimen.RowHorizontal,
                            vertical = SettingsDimen.RowVertical
                        )
                    ) {
                        actions.forEachIndexed { index, action ->
                            PluginActionRow(
                                action = action,
                                running = runningAction == action.id,
                                onPick = {
                                    pendingFileAction = action
                                    audioFileLauncher.launch(arrayOf("audio/*"))
                                }
                            )
                            if (index != actions.lastIndex) {
                                Spacer(Modifier.height(SettingsDimen.GroupBottom))
                            }
                        }
                        actionResult?.let { text ->
                            Text(
                                text,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (text.startsWith("失败")) SettingsDanger else SettingsTextSecondary,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
            }

            message?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextSecondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Text(
                text = "插件代码运行在它自己的安装包里，卸载后不会执行；配置默认保留，重新安装可恢复。",
                style = MaterialTheme.typography.bodySmall,
                color = SettingsTextTertiary,
                modifier = Modifier.padding(top = 16.dp, bottom = 40.dp)
            )
        }
    }

    if (confirmUninstall && plugin != null) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = { Text("卸载「${plugin.manifest.displayName}」", color = SettingsTextPrimary) },
            text = {
                Column {
                    Text(
                        "将删除插件包并停止其中的代码，功能随之消失。",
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
                                checkmarkColor = Color.White
                            )
                        )
                        Text("同时清除插件配置（不可恢复）", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    scope.launch {
                        vm.uninstall(id, clearOnUninstall)
                            .onSuccess {
                                message = "已卸载"
                                onBack()
                            }
                            .onFailure { message = "卸载失败：${it.message}" }
                    }
                }) {
                    Text("卸载", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = false }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

private fun statusTitle(status: PluginStatus?): String = when (status?.state) {
    PluginStatus.STATE_CONNECTED -> "已连接"
    PluginStatus.STATE_CONNECTING -> "连接中"
    PluginStatus.STATE_ERROR -> "连接出错"
    else -> "未运行"
}

private fun statusLabel(status: PluginStatus?): String = when (status?.state) {
    PluginStatus.STATE_CONNECTED -> "在线"
    PluginStatus.STATE_CONNECTING -> "等待"
    PluginStatus.STATE_ERROR -> "异常"
    else -> "未运行"
}

private fun statusColor(status: PluginStatus?): Color = when (status?.state) {
    PluginStatus.STATE_CONNECTED -> SettingsAccent
    PluginStatus.STATE_ERROR -> SettingsDanger
    else -> SettingsTextSecondary
}

/** 该设置项当前是否应展示：没声明 showWhen 就总是展示 */
private fun PluginSettingField.isVisible(    fields: List<PluginSettingField>,
    prefs: android.content.SharedPreferences
): Boolean {
    if (showWhenKey.isBlank()) return true
    val fallback = fields.firstOrNull { it.key == showWhenKey }?.defaultValue.orEmpty()
    return (prefs.getString(showWhenKey, null) ?: fallback) == showWhenValue
}

@Composable
private fun PluginActionRow(
    action: PluginAction,
    running: Boolean,
    onPick: () -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(action.label, style = MaterialTheme.typography.bodyMedium, color = SettingsTextPrimary)
            if (action.hint.isNotBlank()) FieldHint(action.hint)
            if (running) {
                Text(
                    "上传并生成中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsAccent,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        TextButton(onClick = onPick, enabled = !running) {
            Text(
                "选择文件",
                color = if (running) SettingsTextTertiary else SettingsAccent
            )
        }
    }
}

@Composable
private fun SettingsGroupContent(
    id: String,
    fields: List<PluginSettingField>,
    prefs: android.content.SharedPreferences
) {
    fields.forEachIndexed { index, field ->
        when (field.type) {
            "switch" -> SwitchSettingField(id, field, prefs)
            "number" -> NumberSettingField(id, field, prefs)
            "select" -> SelectSettingField(id, field, prefs)
            "multiselect" -> MultiSelectSettingField(id, field, prefs)
            "textarea", "list" -> TextAreaSettingField(id, field, prefs)
            else -> TextSettingField(id, field, prefs)
        }
        if (index != fields.lastIndex) {
            Spacer(Modifier.height(SettingsDimen.GroupBottom))
        }
    }
}

@Composable
private fun FieldHint(hint: String) {
    if (hint.isNotBlank()) {
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextTertiary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun SwitchSettingField(id: String, field: PluginSettingField, prefs: android.content.SharedPreferences) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(field.label, style = MaterialTheme.typography.bodyMedium, color = SettingsTextPrimary)
            FieldHint(field.hint)
        }
        Switch(
            checked = prefs.getBoolean(field.key, field.defaultValue == "true"),
            onCheckedChange = { prefs.edit().putBoolean(field.key, it).apply() },
            colors = SwitchDefaults.colors(
                checkedTrackColor = SettingsAccent,
                checkedThumbColor = Color.White
            )
        )
    }
}

@Composable
private fun TextSettingField(id: String, field: PluginSettingField, prefs: android.content.SharedPreferences) {
    var value by remember(id, field.key) {
        mutableStateOf(prefs.getString(field.key, null) ?: field.defaultValue)
    }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            prefs.edit().putString(field.key, it.trim()).apply()
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(field.label) },
        placeholder = field.placeholder.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        singleLine = true,
        shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
        visualTransformation = if (field.type == "secret") {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
    )
    FieldHint(field.hint)
}

@Composable
private fun TextAreaSettingField(id: String, field: PluginSettingField, prefs: android.content.SharedPreferences) {
    var value by remember(id, field.key) {
        mutableStateOf(decodeListValue(prefs.getString(field.key, null) ?: field.defaultValue))
    }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            prefs.edit().putString(field.key, it.trim()).apply()
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(field.label) },
        placeholder = field.placeholder.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        minLines = 2,
        maxLines = 6,
        shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
    )
    FieldHint(field.hint)
}

@Composable
private fun NumberSettingField(id: String, field: PluginSettingField, prefs: android.content.SharedPreferences) {
    var value by remember(id, field.key) {
        mutableStateOf(prefs.getString(field.key, null) ?: field.defaultValue)
    }
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            val cleaned = raw.filter { it.isDigit() || it == '.' || it == '-' }
            value = cleaned
            if (field.min != null || field.max != null) {
                val number = cleaned.toDoubleOrNull()
                if (number == null) return@OutlinedTextField
                if (field.min != null && number < field.min) return@OutlinedTextField
                if (field.max != null && number > field.max) return@OutlinedTextField
            }
            prefs.edit().putString(field.key, cleaned).apply()
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(field.label) },
        placeholder = field.placeholder.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        singleLine = true,
        shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
    FieldHint(field.hint)
}

@Composable
private fun SelectSettingField(id: String, field: PluginSettingField, prefs: android.content.SharedPreferences) {
    var value by remember(id, field.key) {
        mutableStateOf(prefs.getString(field.key, null) ?: field.defaultValue)
    }
    var expanded by remember { mutableStateOf(false) }
    var loading by remember(id, field.key) { mutableStateOf(false) }
    var options by remember(id, field.key) { mutableStateOf(field.options) }
    var error by remember(id, field.key) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val current = options.firstOrNull { it.value == value }?.label ?: value.ifBlank { "未选择" }

    fun loadRemote() {
        val provider = PluginRegistry.choiceProvider(id)
        if (provider == null) {
            error = "插件没有提供可选项"
            expanded = true
            return
        }
        scope.launch {
            loading = true
            error = null
            val fetched = runCatching {
                withContext(Dispatchers.IO) { provider.choices(field.key) }
            }.getOrNull()
            loading = false
            if (fetched.isNullOrEmpty()) {
                error = "拉取失败，先用手填"
                expanded = true
            } else {
                options = fetched.map { PluginSettingOption(it.value, it.label) }
                expanded = true
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (field.remote) loadRemote() else expanded = true },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(field.label, style = MaterialTheme.typography.bodyMedium, color = SettingsTextPrimary)
            Text(current, style = MaterialTheme.typography.bodySmall, color = SettingsTextSecondary)
            FieldHint(field.hint)
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SettingsDanger) }
        }
        Text(
            when {
                loading -> "拉取中…"
                field.remote -> "拉取"
                else -> "选择"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (loading) SettingsTextTertiary else SettingsAccent
        )
    }
    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = { Text(field.label, color = SettingsTextPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (options.isEmpty()) {
                        Text("没有拉到可选项，先手填一个值", color = SettingsTextTertiary)
                    }
                    options.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    value = option.value
                                    prefs.edit().putString(field.key, option.value).apply()
                                    expanded = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                option.label.ifBlank { option.value },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (option.value == value) SettingsAccent else SettingsTextPrimary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expanded = false }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MultiSelectSettingField(id: String, field: PluginSettingField, prefs: android.content.SharedPreferences) {
    var selected by remember(id, field.key) {
        mutableStateOf(
            (prefs.getString(field.key, null) ?: field.defaultValue)
                .split(',', '\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        )
    }
    Text(field.label, style = MaterialTheme.typography.bodyMedium, color = SettingsTextPrimary)
    FieldHint(field.hint)
    field.options.forEach { option ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    selected = if (option.value in selected) selected - option.value else selected + option.value
                    prefs.edit().putString(field.key, selected.joinToString(",")).apply()
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = option.value in selected,
                onCheckedChange = { checked ->
                    selected = if (checked) selected + option.value else selected - option.value
                    prefs.edit().putString(field.key, selected.joinToString(",")).apply()
                },
                colors = CheckboxDefaults.colors(checkedColor = SettingsAccent, checkmarkColor = Color.White)
            )
            Text(option.label, style = MaterialTheme.typography.bodySmall, color = SettingsTextSecondary)
        }
    }
}

private fun decodeListValue(raw: String): String {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("[")) return trimmed
    return runCatching {
        val array = org.json.JSONArray(trimmed)
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { value -> value.isNotBlank() } }
            .joinToString("\n")
    }.getOrDefault(trimmed)
}