package com.chayu.ainv.ui.plugin

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.core.llm.groupModelsByBrand
import com.chayu.ainv.ui.settings.SettingsDimen
import com.chayu.ainv.ui.settings.SettingsDivider
import com.chayu.ainv.ui.settings.SettingsGroup
import com.chayu.ainv.ui.settings.SettingsGroupHeader
import com.chayu.ainv.ui.settings.SettingsRow
import com.chayu.ainv.ui.settings.SettingsViewModel
import com.chayu.ainv.ui.settings.VisionProviderSheet
import com.chayu.ainv.ui.settings.settingsPageBackground
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsBackground
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary

/** ModLens 插件的配置页：识别模型与参数都在这里，不再放设置页 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisionPluginScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()

    var showProviderSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    // 没选供应商也没填 Base URL 时两者都是空串，无法从设置里区分「自定义端点」，所以选完先记在界面状态里
    var visionCustom by rememberSaveable { mutableStateOf(false) }
    var textTarget by remember { mutableStateOf<VisionTextTarget?>(null) }
    var intTarget by remember { mutableStateOf<VisionIntTarget?>(null) }

    val customEndpoint = visionCustom || settings.visionBaseUrl.isNotBlank()
    val providerLabel = when {
        customEndpoint -> "自定义端点"
        settings.visionProviderId.isBlank() -> "默认供应商"
        else -> providers.firstOrNull { it.id == settings.visionProviderId }?.name ?: "默认供应商"
    }
    val visionProvider = if (customEndpoint) null else vm.visionProvider(settings)
    val modelLabel = when {
        customEndpoint -> settings.visionModel.ifBlank { "未填写" }
        settings.visionModel.isNotBlank() -> settings.visionModel
        else -> when {
            visionProvider == null -> "未选择"
            visionProvider.models.isNotEmpty() -> "自动挑选可识图的模型"
            visionProvider.effectiveModel.isNotBlank() -> "跟随供应商：${visionProvider.effectiveModel}"
            else -> "未选择"
        }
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageBackground(),
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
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
                        text = "视觉识别 · ModLens",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        ),
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "先把图片转成证据，再交给聊天模型",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            item { SettingsGroupHeader("视觉桥接") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Visibility,
                        title = "图片交给视觉模型识别",
                        subtitle = "先把图片转成 JSON 证据，再把证据交给聊天模型",
                        trailing = {
                            Switch(
                                checked = settings.visionEnabled,
                                onCheckedChange = { on -> vm.update { it.copy(visionEnabled = on) } },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = SettingsAccent,
                                    checkedThumbColor = Color.White
                                )
                            )
                        }
                    )
                    if (settings.visionEnabled) {
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Filled.SmartToy,
                            title = "视觉供应商",
                            value = providerLabel,
                            onClick = { showProviderSheet = true }
                        )
                        if (customEndpoint) {
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Link,
                                title = "Base URL",
                                value = settings.visionBaseUrl.ifBlank { "未填写" },
                                onClick = {
                                    textTarget = VisionTextTarget(
                                        title = "视觉 Base URL",
                                        value = settings.visionBaseUrl
                                    ) { text -> vm.update { it.copy(visionBaseUrl = text.trim()) } }
                                }
                            )
                            SettingsDivider()
                            SettingsRow(
                                icon = Icons.Filled.Key,
                                title = "API Key",
                                value = if (settings.visionApiKey.isBlank()) "未配置" else "已配置",
                                onClick = {
                                    textTarget = VisionTextTarget(
                                        title = "视觉 API Key",
                                        value = settings.visionApiKey,
                                        masked = true
                                    ) { text -> vm.update { it.copy(visionApiKey = text.trim()) } }
                                }
                            )
                        }
                        SettingsDivider()
                        SettingsRow(
                            icon = Icons.Filled.Memory,
                            title = "模型名",
                            subtitle = if (customEndpoint) "填这个端点下支持图片输入的模型名"
                            else "不选就自动从已拉取的模型里挑能识图的，也可以手动指定",
                            value = modelLabel,
                            onClick = {
                                if (customEndpoint) {
                                    textTarget = VisionTextTarget(
                                        title = "视觉模型名",
                                        value = settings.visionModel
                                    ) { text -> vm.update { it.copy(visionModel = text.trim()) } }
                                } else {
                                    showModelSheet = true
                                }
                            }
                        )
                    }
                }
            }

            item { SettingsGroupHeader("识别参数") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Timer,
                        title = "识图超时",
                        subtitle = "10–180 秒",
                        value = "${settings.visionTimeoutSec} 秒",
                        onClick = {
                            intTarget = VisionIntTarget(
                                title = "识图超时（10-180 秒）",
                                current = settings.visionTimeoutSec,
                                min = 10,
                                max = 180
                            ) { n -> vm.update { it.copy(visionTimeoutSec = n) } }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.PhotoSizeSelectLarge,
                        title = "图片长边",
                        subtitle = "720–2048 像素，超过会先缩小再识别",
                        value = "${settings.visionMaxEdge} px",
                        onClick = {
                            intTarget = VisionIntTarget(
                                title = "图片长边（720-2048）",
                                current = settings.visionMaxEdge,
                                min = 720,
                                max = 2048
                            ) { n -> vm.update { it.copy(visionMaxEdge = n) } }
                        }
                    )
                }
            }

            item {
                Text(
                    "没选视觉供应商、没填模型也没填 Base URL 时不会发起识别，也不会弹错——图片照常以「[图片]」发出去。\n" +
                        "识别结果只存在本机：随消息落盘，并作为聊天上下文的一部分；换设备需要重新配。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp)
                )
            }
        }
    }

    if (showProviderSheet) {
        VisionProviderSheet(
            providers = providers,
            selectedProviderId = settings.visionProviderId,
            customSelected = customEndpoint,
            onSelectDefault = {
                visionCustom = false
                vm.update { it.copy(visionProviderId = "", visionBaseUrl = "", visionModel = "") }
                showProviderSheet = false
            },
            onSelectProvider = { id ->
                visionCustom = false
                vm.update { it.copy(visionProviderId = id, visionBaseUrl = "", visionModel = "") }
                showProviderSheet = false
            },
            onSelectCustom = {
                visionCustom = true
                showProviderSheet = false
            },
            onDismiss = { showProviderSheet = false }
        )
    }

    if (showModelSheet) {
        val provider = visionProvider
        VisionModelSheet(
            providerName = provider?.name?.ifBlank { "未命名供应商" } ?: "默认供应商",
            models = provider?.models.orEmpty(),
            fallbackModel = provider?.effectiveModel.orEmpty(),
            selected = settings.visionModel,
            onSelect = { model ->
                vm.update { it.copy(visionModel = model) }
                showModelSheet = false
            },
            onFollowProvider = {
                vm.update { it.copy(visionModel = "") }
                showModelSheet = false
            },
            onManualInput = {
                showModelSheet = false
                textTarget = VisionTextTarget(
                    title = "视觉模型名",
                    value = settings.visionModel
                ) { text -> vm.update { it.copy(visionModel = text.trim()) } }
            },
            onDismiss = { showModelSheet = false }
        )
    }

    textTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target.value) }
        AlertDialog(
            onDismissRequest = { textTarget = null },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    target.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = SettingsDimen.RowMinHeight),
                    singleLine = true,
                    shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SettingsAccent,
                        unfocusedBorderColor = SettingsCardBorder,
                        focusedContainerColor = SettingsBackground,
                        unfocusedContainerColor = SettingsBackground
                    ),
                    visualTransformation = if (target.masked) PasswordVisualTransformation()
                    else VisualTransformation.None
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    target.onValue(text)
                    textTarget = null
                }) {
                    Text("确定", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { textTarget = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }

    intTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target.current.toString()) }
        AlertDialog(
            onDismissRequest = { intTarget = null },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    target.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { ch -> ch.isDigit() } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = SettingsDimen.RowMinHeight),
                    singleLine = true,
                    shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SettingsAccent,
                        unfocusedBorderColor = SettingsCardBorder,
                        focusedContainerColor = SettingsBackground,
                        unfocusedContainerColor = SettingsBackground
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.let { n -> target.onValue(n.coerceIn(target.min, target.max)) }
                    intTarget = null
                }) {
                    Text("确定", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { intTarget = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

/** 视觉模型选择：只列该供应商已拉取的模型，列表里没有的走手动输入 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisionModelSheet(
    providerName: String,
    models: List<String>,
    fallbackModel: String,
    selected: String,
    onSelect: (String) -> Unit,
    onFollowProvider: () -> Unit,
    onManualInput: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsCard
    ) {
        Text(
            "选择视觉模型",
            style = MaterialTheme.typography.titleLarge,
            color = SettingsTextPrimary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)
        )
        Text(
            "$providerName 已拉取的模型",
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextTertiary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)
        )
        if (models.isEmpty()) {
            Text(
                "这个供应商还没有模型，先到「设置 → AI 供应商」里拉取，或直接手动输入模型名",
                style = MaterialTheme.typography.bodySmall,
                color = SettingsTextTertiary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
        } else {
            val groups = remember(models) { groupModelsByBrand(models) }
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                groups.forEach { group ->
                    item(key = "g-" + group.title) {
                        Text(
                            text = "${group.title}（${group.models.size}）",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
                            color = SettingsTextTertiary,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 4.dp)
                        )
                    }
                    items(group.models, key = { it }) { model ->
                        val isSelected = model == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 1.dp)
                                .background(
                                    if (isSelected) SettingsAccentSoft else Color.Transparent,
                                    RoundedCornerShape(SettingsDimen.TextFieldRadius)
                                )
                                .clickable { onSelect(model) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                model,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isSelected) SettingsAccent else SettingsTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = SettingsAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            thickness = SettingsDimen.Hairline,
            color = SettingsCardBorder
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onFollowProvider)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "跟随供应商的当前模型",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (selected.isBlank()) SettingsAccent else SettingsTextPrimary
                )
                Text(
                    fallbackModel.ifBlank { "供应商还没有选模型" },
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (selected.isBlank()) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = SettingsAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onManualInput)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                "手动输入模型名",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = SettingsAccent
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

private data class VisionTextTarget(
    val title: String,
    val value: String,
    val masked: Boolean = false,
    val onValue: (String) -> Unit
)

private data class VisionIntTarget(
    val title: String,
    val current: Int,
    val min: Int,
    val max: Int,
    val onValue: (Int) -> Unit
)
