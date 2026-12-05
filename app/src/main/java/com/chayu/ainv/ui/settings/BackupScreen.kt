package com.chayu.ainv.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chayu.ainv.MainActivity
import com.chayu.ainv.data.BackupManager
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 等结果弹窗渲染出来再杀进程重启 */
private const val AutoRestartDelayMs = 900L

/** 备份页专用尺寸，通用间距与圆角全部走 SettingsDimen */
private object BackupDimen {
    val HeadingSize = 28.sp
    val HeadingTracking = (-0.4).sp
    val NoteRadius = 12.dp
    val NotePadding = 12.dp
    val NoteIconSize = 15.dp
    val NoteGap = 8.dp
    val BulletGap = 7.dp
    val ProgressSize = 28.dp
    val ProgressStroke = 2.5.dp
    val ProgressPadding = 26.dp
    val ErrorMaxHeight = 260.dp
    val FootnoteTop = 12.dp
    val PageBottom = 40.dp
}

private data class BackupCounts(
    val conversations: Int,
    val memories: Int,
    val mediaFiles: Int,
    val hasPersona: Boolean,
    val pluginDataFiles: Int,
    val pluginConfigFiles: Int
)

private data class BackupOutcome(
    val title: String,
    val message: String,
    val counts: BackupCounts? = null,
    val isError: Boolean = false,
    val needRestart: Boolean = false
)

private val BackupBullets = listOf(
    "会话与全部聊天记录",
    "长期记忆与记忆库",
    "人格档案、人格设定与双方头像",
    "已装插件包、插件数据与插件配置",
    "AI 供应商、默认模型与 API Key",
    "媒体文件：聊天图片与语音"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var confirmExport by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<BackupOutcome?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busyLabel = "正在打包备份…"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: error("无法写入所选文件，请换一个保存位置")
                    stream.use { BackupManager.export(context, it).getOrThrow() }
                }
            }
            busyLabel = null
            result.fold(
                onSuccess = { summary ->
                    val counts = summary.toCounts()
                    outcome = BackupOutcome(
                        title = "导出完成",
                        message = "备份文件已保存",
                        counts = counts
                    )
                    Toast.makeText(
                        context,
                        "已导出：会话 ${counts.conversations} / 记忆 ${counts.memories} / 媒体 ${counts.mediaFiles} / 插件数据 ${counts.pluginDataFiles}",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onFailure = { error ->
                    outcome = BackupOutcome(
                        title = "导出失败",
                        message = errorText(error),
                        isError = true
                    )
                }
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingImport = uri
    }

    val confirmImport: (Uri) -> Unit = { uri ->
        pendingImport = null
        scope.launch {
            busyLabel = "正在恢复备份…"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error("无法读取所选文件，请重新选择")
                    stream.use { BackupManager.import(context, it).getOrThrow() }
                }
            }
            busyLabel = null
            result.fold(
                onSuccess = { summary ->
                    val counts = summary.toCounts()
                    outcome = BackupOutcome(
                        title = "导入完成",
                        message = "已恢复设置、人格、插件、记忆、会话与媒体，App 正在自动重启…",
                        counts = counts,
                        needRestart = true
                    )
                    Toast.makeText(context, "导入完成，正在重启 App", Toast.LENGTH_SHORT).show()
                    Handler(Looper.getMainLooper()).postDelayed(
                        { restartApp(context) },
                        AutoRestartDelayMs
                    )
                },
                onFailure = { error ->
                    outcome = BackupOutcome(
                        title = "导入失败",
                        message = errorText(error),
                        isError = true
                    )
                }
            )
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
                bottom = BackupDimen.PageBottom
            )
        ) {
            item {
                Column(Modifier.padding(start = 4.dp, top = 2.dp, bottom = 6.dp)) {
                    Text(
                        text = "备份与恢复",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = BackupDimen.HeadingSize,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = BackupDimen.HeadingTracking
                        ),
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "会话、记忆、人格、插件配置与媒体文件一起打包",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            item { SettingsGroupHeader("导出") }
            item {
                SettingsGroup {
                    BackupWarningNote()
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Filled.FileUpload,
                        title = "导出备份",
                        subtitle = "生成 zip 文件，可存到本机或云盘",
                        onClick = { confirmExport = true }
                    )
                }
            }

            item { SettingsGroupHeader("导入") }
            item {
                SettingsGroup {
                    SettingsRow(
                        icon = Icons.Filled.FileDownload,
                        title = "导入备份",
                        subtitle = "选择 zip 备份文件，覆盖本机现有数据",
                        onClick = { importLauncher.launch(arrayOf("application/zip")) }
                    )
                }
            }

            item { SettingsGroupHeader("说明") }
            item {
                SettingsGroup {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = SettingsDimen.RowHorizontal,
                            vertical = SettingsDimen.RowVertical
                        )
                    ) {
                        BackupBullets.forEachIndexed { index, line ->
                            Row(
                                modifier = Modifier.padding(top = if (index == 0) 0.dp else BackupDimen.BulletGap),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SettingsTextTertiary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SettingsTextSecondary
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "备份文件为明文 zip，请像保管密码一样保管它；恢复后请确认各供应商的密钥仍然有效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(
                        start = 4.dp,
                        end = 4.dp,
                        top = BackupDimen.FootnoteTop
                    )
                )
                Spacer(Modifier.height(24.dp).navigationBarsPadding())
            }
        }
    }

    if (confirmExport) {
        BackupConfirmDialog(
            title = "本次备份包含密钥，是否继续",
            message = "导出的 zip 里有 API Key、QQ 机器人 AppSecret 等敏感信息，不要发给别人。",
            confirmText = "继续导出",
            confirmColor = SettingsAccent,
            onDismiss = { confirmExport = false },
            onConfirm = {
                confirmExport = false
                exportLauncher.launch(defaultBackupFileName())
            }
        )
    }

    pendingImport?.let { uri ->
        BackupConfirmDialog(
            title = "确认导入这份备份？",
            message = "会覆盖本机现有会话、记忆、人格、插件配置与头像，无法撤销；导入完成后 App 会自动重启。",
            confirmText = "覆盖并导入",
            confirmColor = SettingsDanger,
            onDismiss = { pendingImport = null },
            onConfirm = { confirmImport(uri) }
        )
    }

    busyLabel?.let { label -> BackupProgressDialog(label) }

    outcome?.let { current ->
        BackupResultDialog(
            outcome = current,
            onDismiss = { outcome = null },
            onRestart = { restartApp(context) }
        )
    }
}

@Composable
private fun BackupWarningNote() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SettingsDimen.RowHorizontal,
                vertical = SettingsDimen.RowVertical
            )
            .background(
                SettingsDanger.copy(alpha = 0.06f),
                RoundedCornerShape(BackupDimen.NoteRadius)
            )
            .padding(BackupDimen.NotePadding),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = SettingsDanger,
            modifier = Modifier.size(BackupDimen.NoteIconSize)
        )
        Spacer(Modifier.width(BackupDimen.NoteGap))
        Text(
            text = "备份包含 API Key、QQ 机器人 AppSecret 等敏感信息，请妥善保管，不要发给别人。",
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextSecondary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BackupConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    confirmColor: Color,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = SettingsTextPrimary
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = SettingsTextSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmText, color = confirmColor, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = SettingsTextSecondary)
            }
        }
    )
}

@Composable
private fun BackupProgressDialog(label: String) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            color = SettingsCard,
            border = BorderStroke(SettingsDimen.Hairline, SettingsCardBorder),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(BackupDimen.ProgressPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(BackupDimen.ProgressSize),
                    color = SettingsAccent,
                    strokeWidth = BackupDimen.ProgressStroke
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "请勿退出 App",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupResultDialog(
    outcome: BackupOutcome,
    onDismiss: () -> Unit,
    onRestart: () -> Unit
) {
    val locked = outcome.needRestart
    AlertDialog(
        onDismissRequest = { if (!locked) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !locked,
            dismissOnClickOutside = !locked
        ),
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = {
            Text(
                text = outcome.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (outcome.isError) SettingsDanger else SettingsTextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = BackupDimen.ErrorMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = outcome.message,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    color = SettingsTextSecondary
                )
                outcome.counts?.let { counts ->
                    Text(
                        text = "会话 ${counts.conversations}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "记忆 ${counts.memories}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "媒体文件 ${counts.mediaFiles}",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "插件数据 ${counts.pluginDataFiles} 个文件",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = "插件配置 ${counts.pluginConfigFiles} 项",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextPrimary
                    )
                    Text(
                        text = if (counts.hasPersona) "人格档案 已包含" else "人格档案 未包含",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextPrimary
                    )
                }
            }
        },
        confirmButton = {
            if (outcome.needRestart) {
                TextButton(onClick = onRestart) {
                    Text("立即重启", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(
                        "知道了",
                        color = if (outcome.isError) SettingsDanger else SettingsAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    )
}

private fun defaultBackupFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "chayu-ainv-backup-$stamp.zip"
}

private fun BackupManager.BackupSummary.toCounts() = BackupCounts(
    conversations = conversations,
    memories = memories,
    mediaFiles = mediaFiles,
    hasPersona = hasPersona,
    pluginDataFiles = pluginDataFiles,
    pluginConfigFiles = pluginConfigFiles
)

/** 失败信息不能只有一句空话：异常无 message 时退回类型名，并把 cause 一并带上 */
private fun errorText(error: Throwable): String {
    val own = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
    val cause = error.cause?.message?.takeIf { it.isNotBlank() }
    return if (cause != null) "$own（$cause）" else own
}

/** 导入后内存里的状态全部过期，清掉任务栈重开进程上的界面 */
private fun restartApp(context: Context) {
    val appContext = context.applicationContext
    val intent = Intent(appContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    appContext.startActivity(intent)
    Process.killProcess(Process.myPid())
}
