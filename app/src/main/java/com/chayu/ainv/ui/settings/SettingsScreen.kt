package com.chayu.ainv.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VoiceChat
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.core.llm.groupModelsByBrand
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.ui.theme.AccentBlue
import com.chayu.ainv.ui.theme.AccentBlueLight
import com.chayu.ainv.ui.theme.DividerColor
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsBackground
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsIconTint
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import com.chayu.ainv.ui.theme.TeaGreen
import com.chayu.ainv.ui.theme.TextSecondary
import com.chayu.ainv.ui.theme.TextTertiary
import com.chayu.ainv.ui.theme.WarmSurface
import com.chayu.ainv.ui.theme.WarmSurfaceAlt

/** 设置页与供应商页共用的尺寸，避免各页各写一套数字 */
internal object SettingsDimen {
    val PagePadding = 20.dp
    val CardRadius = 18.dp
    val RowMinHeight = 56.dp
    val RowHorizontal = 18.dp
    val RowVertical = 14.dp
    val Hairline = 0.8.dp
    val AvatarSize = 40.dp
    val TextFieldRadius = 12.dp
    val IconBoxSize = 34.dp
    val IconBoxRadius = 11.dp
    val IconTextGap = 13.dp
    val DialogRadius = 24.dp
    val GroupTop = 26.dp
    val GroupBottom = 10.dp
}

/** 主动消息弹层的少量尺寸，其余沿用 SettingsDimen */
private object ProactiveDimen {
    val SwitchGap = 14.dp
    val SectionGap = 12.dp
    val SegmentGap = 14.dp
    val BlockGap = 16.dp
    val SubtitleTop = 2.dp
    val LabelBottom = 6.dp
    val FieldGap = 8.dp
    val ErrorTop = 4.dp
}

@Composable
internal fun settingsPageBackground(): Color = SettingsBackground

/** 分组标题：小号字带微字距，右侧拖一条细线收尾 */
@Composable
internal fun SettingsGroupHeader(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = SettingsDimen.GroupTop, bottom = SettingsDimen.GroupBottom),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
            color = SettingsTextSecondary
        )
        Spacer(Modifier.width(12.dp))
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = SettingsDimen.Hairline,
            color = SettingsCardBorder
        )
    }
}

/** 分组卡片：白底 + 细边框 + 极轻阴影，不靠模糊或玻璃效果 */
@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SettingsDimen.CardRadius),
        color = SettingsCard,
        border = BorderStroke(SettingsDimen.Hairline, SettingsCardBorder),
        shadowElevation = 1.dp
    ) {
        Column(content = content)
    }
}

/**
 * 分组内单行：左侧深蓝浅底图标框 + 标题，右侧当前值 + 箭头。
 * [onClick] 非空时行尾自动显示箭头并响应点击。
 */
@Composable
internal fun SettingsRow(
    title: String,
    icon: ImageVector? = null,
    subtitle: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = SettingsDimen.RowMinHeight)
            .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(SettingsDimen.IconBoxSize)
                    .background(SettingsAccentSoft, RoundedCornerShape(SettingsDimen.IconBoxRadius)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SettingsAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(SettingsDimen.IconTextGap))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = SettingsTextPrimary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = SettingsTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
        trailing?.invoke(this)
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = SettingsTextTertiary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** 分隔线左端对齐行内文字，不顶到卡片边 */
@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(
            start = SettingsDimen.RowHorizontal + SettingsDimen.IconBoxSize + SettingsDimen.IconTextGap
        ),
        thickness = SettingsDimen.Hairline,
        color = SettingsCardBorder
    )
}

/** 胶囊标签：协议、模型数量、启用状态、预置供应商 tags 共用 */
@Composable
internal fun Pill(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(backgroundColor, RoundedCornerShape(9.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 供应商头像：深蓝渐变方块，没有图片资源时用首字母 */
@Composable
internal fun ProviderAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = SettingsDimen.AvatarSize
) {
    Box(
        modifier = modifier
            .size(size)
            .background(
                Brush.linearGradient(listOf(SettingsAccent, Color(0xFF31509B))),
                RoundedCornerShape(12.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifBlank { "?" },
            style = MaterialTheme.typography.titleMedium,
            color = Color.White
        )
    }
}

@Composable
internal fun ProviderStateBadge(enabled: Boolean) {
    val color = if (enabled) SettingsAccent else SettingsTextTertiary
    Pill(
        text = if (enabled) "已启用" else "已停用",
        textColor = color,
        backgroundColor = color.copy(alpha = 0.10f)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenCharacter: () -> Unit,
    onOpenBackup: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()

    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var showDefaultModel by remember { mutableStateOf(false) }
    var showProactive by remember { mutableStateOf(false) }

    val defaultProvider = providers.firstOrNull { it.id == settings.defaultProviderId }
    val defaultModelText = settings.defaultModel.ifBlank { "未选择" }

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
                        text = "设置",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 28.sp,
                            letterSpacing = (-0.4).sp
                        ),
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "模型、人物与插件",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            item { SettingsGroupHeader("人物") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Person,
                        title = "人物设定",
                        subtitle = "名字、头像、人格",
                        value = settings.characterName.ifBlank { "阿菱" },
                        onClick = onOpenCharacter
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.VoiceChat,
                        title = "她主动发消息",
                        subtitle = proactiveSummary(
                            enabled = settings.proactiveEnabled,
                            startMinute = settings.proactiveStartMinute,
                            endMinute = settings.proactiveEndMinute,
                            startMinute2 = settings.proactiveStartMinute2,
                            endMinute2 = settings.proactiveEndMinute2,
                            dailyCount = settings.proactiveDailyCount
                        ),
                        value = if (settings.proactiveEnabled) "开" else "关",
                        onClick = { showProactive = true }
                    )
                }
            }

            item { SettingsGroupHeader("通用设置") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Speed,
                        title = "携带历史条数",
                        value = "${settings.historyLimit} 条",
                        onClick = {
                            editing = EditTarget("携带历史条数", settings.historyLimit.toString(), true) {
                                it.toIntOrNull()?.let { n -> vm.update { s -> s.copy(historyLimit = n.coerceIn(0, 100)) } }
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Thermostat,
                        title = "温度",
                        value = settings.temperature.toString(),
                        onClick = {
                            editing = EditTarget("温度 (0-2)", settings.temperature.toString(), true) {
                                it.toFloatOrNull()?.let { t -> vm.update { s -> s.copy(temperature = t.coerceIn(0f, 2f)) } }
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Tune,
                        title = "最大回复 token",
                        value = "${settings.maxTokens}",
                        onClick = {
                            editing = EditTarget("最大回复 token", settings.maxTokens.toString(), true) {
                                it.toIntOrNull()?.let { n -> vm.update { s -> s.copy(maxTokens = n.coerceIn(64, 8192)) } }
                            }
                        }
                    )
                }
            }

            item { SettingsGroupHeader("AI 配置") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.SmartToy,
                        title = "AI 供应商",
                        value = "${providers.size} 个",
                        onClick = onOpenProviders
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Storage,
                        title = "默认模型",
                        value = defaultModelText,
                        onClick = { showDefaultModel = true }
                    )
                }
            }

            item { SettingsGroupHeader("插件") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Extension,
                        title = "插件",
                        value = "记忆 · 视觉 · 语音",
                        onClick = onOpenPlugins
                    )
                }
            }

            item { SettingsGroupHeader("数据与备份") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Backup,
                        title = "备份与恢复",
                        subtitle = "会话、记忆、人格与插件配置",
                        onClick = onOpenBackup
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
            if (defaultProvider == null && providers.isNotEmpty()) {
                item {
                    Text(
                        "默认模型未指向任何供应商，聊天会回退到第一条可用供应商。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }
        }
    }

    editing?.let { target ->
        ValueEditDialog(
            title = target.title,
            initial = target.initial,
            placeholder = "",
            numeric = target.numeric,
            multiline = false,
            masked = target.masked,
            onDismiss = { editing = null },
            onConfirm = { text ->
                target.apply(text)
                editing = null
            }
        )
    }

    if (showProactive) {
        ProactiveDialog(
            enabled = settings.proactiveEnabled,
            startMinute = settings.proactiveStartMinute,
            endMinute = settings.proactiveEndMinute,
            startMinute2 = settings.proactiveStartMinute2,
            endMinute2 = settings.proactiveEndMinute2,
            dailyCount = settings.proactiveDailyCount,
            onDismiss = { showProactive = false },
            onConfirm = { draft ->
                vm.update { s ->
                    s.copy(
                        proactiveEnabled = draft.enabled,
                        proactiveStartMinute = draft.startMinute,
                        proactiveEndMinute = draft.endMinute,
                        proactiveStartMinute2 = draft.startMinute2,
                        proactiveEndMinute2 = draft.endMinute2,
                        proactiveDailyCount = draft.dailyCount
                    )
                }
                showProactive = false
            }
        )
    }

    if (showDefaultModel) {
        DefaultModelSheet(
            providers = providers,
            selectedProviderId = settings.defaultProviderId,
            selectedModel = settings.defaultModel,
            onSelect = { providerId, model ->
                vm.setDefaultModel(providerId, model)
                showDefaultModel = false
            },
            onDismiss = { showDefaultModel = false }
        )
    }
}

private class EditTarget(
    val title: String,
    val initial: String,
    val numeric: Boolean,
    val masked: Boolean = false,
    val apply: (String) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ValueEditDialog(
    title: String,
    initial: String,
    placeholder: String,
    numeric: Boolean,
    multiline: Boolean,
    masked: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, color = SettingsTextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (multiline) Modifier.heightIn(min = 120.dp) else Modifier),
                placeholder = { Text(placeholder, color = SettingsTextTertiary) },
                minLines = if (multiline) 4 else 1,
                maxLines = if (multiline) 8 else 1,
                shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SettingsAccent,
                    unfocusedBorderColor = SettingsCardBorder,
                    focusedContainerColor = SettingsBackground,
                    unfocusedContainerColor = SettingsBackground
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text
                ),
                // 密钥输入框只做遮罩，不把明文摊在界面上
                visualTransformation = if (masked) PasswordVisualTransformation()
                else VisualTransformation.None
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) {
                Text("确定", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = SettingsTextSecondary)
            }
        }
    )
}

/** 默认模型选择：按供应商分组列出模型，选中写回全局默认 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultModelSheet(
    providers: List<AIProvider>,
    selectedProviderId: String,
    selectedModel: String,
    onSelect: (providerId: String, model: String) -> Unit,
    onDismiss: () -> Unit
) {
    val usable = providers.filter { it.isUsable && it.models.isNotEmpty() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsCard
    ) {
        Text(
            text = "默认模型",
            style = MaterialTheme.typography.titleLarge,
            color = SettingsTextPrimary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)
        )
        Text(
            text = "新会话默认使用这个模型",
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextTertiary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)
        )
        if (usable.isEmpty()) {
            Text(
                text = "没有可用的模型，请先到「AI 供应商」添加并拉取模型",
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
                modifier = Modifier.padding(20.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                usable.forEach { provider ->
                    item(key = provider.id + "-header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProviderAvatar(provider.name, size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = provider.name.ifBlank { "未命名供应商" },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = SettingsTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Pill(
                                text = "${provider.models.size} 个模型",
                                textColor = SettingsTextSecondary,
                                backgroundColor = SettingsBackground
                            )
                        }
                    }
                    groupModelsByBrand(provider.models).forEach { group ->
                        item(key = provider.id + "-g-" + group.title) {
                            Text(
                                text = "${group.title}（${group.models.size}）",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextTertiary,
                                modifier = Modifier.padding(start = 58.dp, end = 20.dp, top = 6.dp, bottom = 2.dp)
                            )
                        }
                        group.models.forEach { model ->
                            val selected = provider.id == selectedProviderId && model == selectedModel
                            item(key = provider.id + "-" + model) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelect(provider.id, model) }
                                        .padding(start = 58.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = model,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) AccentBlue else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = AccentBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** 视觉供应商选择：默认供应商 / 已添加的实例 / 自定义端点 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VisionProviderSheet(
    providers: List<AIProvider>,
    selectedProviderId: String,
    customSelected: Boolean,
    onSelectDefault: () -> Unit,
    onSelectProvider: (String) -> Unit,
    onSelectCustom: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsCard
    ) {
        Text(
            text = "视觉供应商",
            style = MaterialTheme.typography.titleLarge,
            color = SettingsTextPrimary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp)
        )
        Text(
            text = "图片交给谁识别",
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextTertiary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)
        )
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            item {
                VisionChoiceRow(
                    title = "默认供应商",
                    subtitle = "跟随设置里的默认供应商",
                    selected = !customSelected && selectedProviderId.isBlank(),
                    onClick = onSelectDefault
                )
            }
            providers.forEach { provider ->
                item(key = provider.id) {
                    VisionChoiceRow(
                        title = provider.name.ifBlank { "未命名供应商" },
                        subtitle = when {
                            !provider.isUsable -> "未启用或未填 Key"
                            provider.models.isNotEmpty() -> provider.models.size.toString() +
                                " 个模型 · " + provider.effectiveModel
                            provider.effectiveModel.isNotBlank() -> provider.effectiveModel
                            else -> "还没有拉取模型"
                        },
                        selected = !customSelected && provider.id == selectedProviderId,
                        onClick = { onSelectProvider(provider.id) }
                    )
                }
            }
            item {
                VisionChoiceRow(
                    title = "自定义端点",
                    subtitle = "单独填 Base URL / API Key / 模型名",
                    selected = customSelected,
                    onClick = onSelectCustom
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun VisionChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .background(
                if (selected) SettingsAccentSoft else Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (selected) SettingsAccent else SettingsTextPrimary
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = SettingsAccent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** 分钟数转 HH:mm，界面上统一两位小时 */
private fun formatMinute(minute: Int): String {
    val safe = minute.coerceIn(0, 24 * 60 - 1)
    return (safe / 60).toString().padStart(2, '0') + ":" + (safe % 60).toString().padStart(2, '0')
}

/** 接受 "8:00" 与 "0800"，但必须落在 00:00–23:59 */
private fun parseMinute(text: String): Int? {
    val match = Regex("^(\\d{1,2}):?(\\d{2})$").find(text.trim()) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour > 23 || minute > 59) return null
    return hour * 60 + minute
}

private fun proactiveSummary(
    enabled: Boolean,
    startMinute: Int,
    endMinute: Int,
    startMinute2: Int,
    endMinute2: Int,
    dailyCount: Int
): String {
    if (!enabled) return "已关闭，她不会主动来找你"
    return "每天最多 $dailyCount 条，" +
        "${formatMinute(startMinute)}–${formatMinute(endMinute)}、" +
        "${formatMinute(startMinute2)}–${formatMinute(endMinute2)} 随机"
}

/** 弹层里编辑中的草稿，确定时一次性写回 */
private data class ProactiveDraft(
    val enabled: Boolean,
    val startMinute: Int,
    val endMinute: Int,
    val startMinute2: Int,
    val endMinute2: Int,
    val dailyCount: Int
)

/** 主动消息设置：开关、两段允许打扰的时间与每天条数一起编辑，确定后才写回 */
@Composable
private fun ProactiveDialog(
    enabled: Boolean,
    startMinute: Int,
    endMinute: Int,
    startMinute2: Int,
    endMinute2: Int,
    dailyCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (ProactiveDraft) -> Unit
) {
    var draftEnabled by remember { mutableStateOf(enabled) }
    var draftStart by remember { mutableStateOf(formatMinute(startMinute)) }
    var draftEnd by remember { mutableStateOf(formatMinute(endMinute)) }
    var draftStart2 by remember { mutableStateOf(formatMinute(startMinute2)) }
    var draftEnd2 by remember { mutableStateOf(formatMinute(endMinute2)) }
    var draftCount by remember { mutableStateOf(dailyCount.toString()) }

    val parsedStart = parseMinute(draftStart)
    val parsedEnd = parseMinute(draftEnd)
    val parsedStart2 = parseMinute(draftStart2)
    val parsedEnd2 = parseMinute(draftEnd2)
    val parsedCount = draftCount.toIntOrNull()
    // 关闭时不校验，只把字段置灰；打开时任何一段非法或重叠都禁用「确定」
    val firstError = when {
        !draftEnabled -> null
        parsedStart == null || parsedEnd == null -> "第一段时间按 HH:mm 填，例如 08:00"
        parsedEnd <= parsedStart -> "第一段的结束时间要晚于开始时间"
        else -> null
    }
    val secondError = when {
        !draftEnabled -> null
        parsedStart2 == null || parsedEnd2 == null -> "第二段时间按 HH:mm 填，例如 14:00"
        parsedEnd2 <= parsedStart2 -> "第二段的结束时间要晚于开始时间"
        else -> null
    }
    // 两段都是同一天内的闭区间，任一段未填好时不提重叠，避免重复报错
    val overlapError = if (!draftEnabled ||
        parsedStart == null || parsedEnd == null ||
        parsedStart2 == null || parsedEnd2 == null
    ) {
        null
    } else if (parsedStart < parsedEnd2 && parsedStart2 < parsedEnd) {
        "两段时间不要重叠"
    } else {
        null
    }
    val countError = when {
        !draftEnabled -> null
        parsedCount == null || parsedCount < 1 || parsedCount > 20 -> "每天条数填 1–20"
        else -> null
    }
    val canConfirm = !draftEnabled || (
        firstError == null && secondError == null &&
            overlapError == null && countError == null
        )
    val labelColor = if (draftEnabled) SettingsTextTertiary else SettingsTextTertiary.copy(alpha = 0.5f)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = {
            Text(
                text = "她主动发消息",
                style = MaterialTheme.typography.titleMedium,
                color = SettingsTextPrimary
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "允许她主动发消息",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = SettingsTextPrimary
                        )
                        Text(
                            text = "她会在合适的时候挑一句话发给你",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary,
                            modifier = Modifier.padding(top = ProactiveDimen.SubtitleTop)
                        )
                    }
                    Spacer(Modifier.width(ProactiveDimen.SwitchGap))
                    Switch(
                        checked = draftEnabled,
                        onCheckedChange = { draftEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = SettingsAccent,
                            checkedThumbColor = Color.White
                        )
                    )
                }
                Spacer(Modifier.height(ProactiveDimen.SectionGap))
                Text(
                    text = "第一段",
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    modifier = Modifier.padding(bottom = ProactiveDimen.LabelBottom)
                )
                ProactiveTimeRangeRow(
                    start = draftStart,
                    end = draftEnd,
                    startPlaceholder = "08:00",
                    endPlaceholder = "12:00",
                    enabled = draftEnabled,
                    onStartChange = { draftStart = it },
                    onEndChange = { draftEnd = it }
                )
                ProactiveErrorText(firstError)
                Spacer(Modifier.height(ProactiveDimen.SegmentGap))
                Text(
                    text = "第二段",
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    modifier = Modifier.padding(bottom = ProactiveDimen.LabelBottom)
                )
                ProactiveTimeRangeRow(
                    start = draftStart2,
                    end = draftEnd2,
                    startPlaceholder = "14:00",
                    endPlaceholder = "20:00",
                    enabled = draftEnabled,
                    onStartChange = { draftStart2 = it },
                    onEndChange = { draftEnd2 = it }
                )
                ProactiveErrorText(secondError)
                ProactiveErrorText(overlapError)
                Spacer(Modifier.height(ProactiveDimen.BlockGap))
                Text(
                    text = "每天条数（两段合计）",
                    style = MaterialTheme.typography.labelMedium,
                    color = labelColor,
                    modifier = Modifier.padding(bottom = ProactiveDimen.LabelBottom)
                )
                OutlinedTextField(
                    value = draftCount,
                    onValueChange = { text ->
                        val digits = text.filter { it.isDigit() }
                        if (digits.length <= 2) draftCount = digits
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = draftEnabled,
                    singleLine = true,
                    placeholder = { Text("8", color = SettingsTextTertiary) },
                    shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
                    colors = proactiveFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                if (countError != null) {
                    ProactiveErrorText(countError)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        ProactiveDraft(
                            enabled = draftEnabled,
                            startMinute = parsedStart ?: startMinute,
                            endMinute = parsedEnd ?: endMinute,
                            startMinute2 = parsedStart2 ?: startMinute2,
                            endMinute2 = parsedEnd2 ?: endMinute2,
                            dailyCount = (parsedCount ?: dailyCount).coerceIn(1, 20)
                        )
                    )
                },
                enabled = canConfirm
            ) {
                Text(
                    text = "确定",
                    color = if (canConfirm) SettingsAccent else SettingsTextTertiary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = SettingsTextSecondary)
            }
        }
    )
}

/** 主动消息弹层里的输入框配色，与其它设置弹窗保持一致 */
@Composable
private fun proactiveFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SettingsAccent,
    unfocusedBorderColor = SettingsCardBorder,
    focusedContainerColor = SettingsBackground,
    unfocusedContainerColor = SettingsBackground,
    disabledBorderColor = SettingsCardBorder,
    disabledContainerColor = SettingsBackground,
    disabledTextColor = SettingsTextTertiary,
    disabledPlaceholderColor = SettingsTextTertiary
)

/** 一段时段：开始 – 结束两个 HH:mm 输入，两段共用 */
@Composable
private fun ProactiveTimeRangeRow(
    start: String,
    end: String,
    startPlaceholder: String,
    endPlaceholder: String,
    enabled: Boolean,
    onStartChange: (String) -> Unit,
    onEndChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ProactiveDimen.FieldGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProactiveTimeField(
            value = start,
            placeholder = startPlaceholder,
            enabled = enabled,
            onValueChange = onStartChange,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "–",
            style = MaterialTheme.typography.bodyMedium,
            color = SettingsTextTertiary
        )
        ProactiveTimeField(
            value = end,
            placeholder = endPlaceholder,
            enabled = enabled,
            onValueChange = onEndChange,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 弹层里的校验提示，为空时不占位 */
@Composable
private fun ProactiveErrorText(text: String?) {
    if (text == null) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = SettingsDanger,
        modifier = Modifier.padding(top = ProactiveDimen.ErrorTop)
    )
}

/** 时段输入：只收数字与冒号，5 个字符以内 */
@Composable
private fun ProactiveTimeField(
    value: String,
    placeholder: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = { text ->
            if (text.length <= 5 && text.all { it.isDigit() || it == ':' }) onValueChange(text)
        },
        modifier = modifier,
        enabled = enabled,
        singleLine = true,
        placeholder = { Text(placeholder, color = SettingsTextTertiary) },
        shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
        colors = proactiveFieldColors(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
    )
}
