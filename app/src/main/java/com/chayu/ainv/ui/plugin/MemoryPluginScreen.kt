package com.chayu.ainv.ui.plugin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.ui.settings.SettingsDimen
import com.chayu.ainv.ui.settings.SettingsDivider
import com.chayu.ainv.ui.settings.SettingsGroup
import com.chayu.ainv.ui.settings.SettingsGroupHeader
import com.chayu.ainv.ui.settings.SettingsRow
import com.chayu.ainv.ui.settings.SettingsViewModel
import com.chayu.ainv.ui.settings.settingsPageBackground
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsBackground
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary

private data class IntTarget(
    val title: String,
    val current: Int,
    val min: Int,
    val max: Int,
    val onValue: (Int) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryPluginScreen(
    onBack: () -> Unit,
    onOpenMemory: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<IntTarget?>(null) }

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
                        text = "长期记忆",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        ),
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "抽取、召回与注入的规则",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            item { SettingsGroupHeader("记忆库") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Psychology,
                        title = "启用记忆",
                        subtitle = "记住聊过的事，下次聊天自动想起来",
                        trailing = {
                            Switch(
                                checked = settings.memoryEnabled,
                                onCheckedChange = { on ->
                                    vm.update { s -> s.copy(memoryEnabled = on) }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = SettingsAccent,
                                    checkedThumbColor = Color.White
                                )
                            )
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Storage,
                        title = "记忆条数上限",
                        subtitle = "往事最多留多少条，超出按时间从旧到新删",
                        value = "${settings.memoryMaxEntries}",
                        onClick = {
                            editing = IntTarget(
                                title = "记忆条数上限",
                                current = settings.memoryMaxEntries,
                                min = 50,
                                max = 2000
                            ) { n -> vm.update { s -> s.copy(memoryMaxEntries = n) } }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Timer,
                        title = "触发轮数",
                        subtitle = "同一会话攒够几轮总结一次，隔一小时也会补一次",
                        value = "${settings.memoryTriggerRounds}",
                        onClick = {
                            editing = IntTarget(
                                title = "触发轮数",
                                current = settings.memoryTriggerRounds,
                                min = 1,
                                max = 20
                            ) { n -> vm.update { s -> s.copy(memoryTriggerRounds = n) } }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Tune,
                        title = "召回条数",
                        subtitle = "每轮最多检索并注入几条相关往事",
                        value = "${settings.memoryTopK}",
                        onClick = {
                            editing = IntTarget(
                                title = "召回条数",
                                current = settings.memoryTopK,
                                min = 1,
                                max = 10
                            ) { n -> vm.update { s -> s.copy(memoryTopK = n) } }
                        }
                    )
                }
            }

            item { SettingsGroupHeader("注入预算") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.Person,
                        title = "关于我",
                        subtitle = "这一段最多注入多少字",
                        value = "${settings.memoryProfileChars} 字",
                        onClick = {
                            editing = IntTarget(
                                title = "关于我",
                                current = settings.memoryProfileChars,
                                min = 200,
                                max = 4000
                            ) { n -> vm.update { s -> s.copy(memoryProfileChars = n) } }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Edit,
                        title = "约定与偏好",
                        subtitle = "这一段最多注入多少字",
                        value = "${settings.memoryRulesChars} 字",
                        onClick = {
                            editing = IntTarget(
                                title = "约定与偏好",
                                current = settings.memoryRulesChars,
                                min = 200,
                                max = 4000
                            ) { n -> vm.update { s -> s.copy(memoryRulesChars = n) } }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.Visibility,
                        title = "相关往事",
                        subtitle = "这一段最多注入多少字",
                        value = "${settings.memoryLogsChars} 字",
                        onClick = {
                            editing = IntTarget(
                                title = "相关往事",
                                current = settings.memoryLogsChars,
                                min = 200,
                                max = 4000
                            ) { n -> vm.update { s -> s.copy(memoryLogsChars = n) } }
                        }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.FolderOpen,
                        title = "查看记忆",
                        value = "打开",
                        onClick = onOpenMemory
                    )
                }
            }
            item {
                Text(
                    "记忆分四层：关于我、约定与偏好全量注入；往事日志按当前这句话检索后注入；还没总结的对话留在待总结队列里。" +
                        "每轮结束在后台抽取一次，失败不会影响聊天。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp)
                )
            }
        }
    }

    editing?.let { target ->
        var text by remember(target) { mutableStateOf(target.current.toString()) }
        AlertDialog(
            onDismissRequest = { editing = null },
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
                    editing = null
                }) {
                    Text("确定", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}
