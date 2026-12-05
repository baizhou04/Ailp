package com.chayu.ainv.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.MainActivity
import com.chayu.ainv.data.persona.PersonaCards
import com.chayu.ainv.data.persona.PersonaRelations
import com.chayu.ainv.data.persona.PersonaStages
import com.chayu.ainv.ui.common.rememberLocalImage
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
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

/** 人物页专用的少量尺寸，通用间距和圆角全部走 SettingsDimen */
private object CharacterDimen {
    val HeadingSize = 28.sp
    val HeadingTracking = (-0.4).sp
    val HeadingSubTop = 5.dp
    val ThumbSize = SettingsDimen.AvatarSize
    val ThumbRadius = 12.dp
    val ThumbPx = 120
    val BlockLabelGap = 4.dp
    val ChipGap = 8.dp
    val BodyLineHeight = 22.sp
    val FootnoteTop = 10.dp
    val PageBottom = 40.dp
    val DangerCapsuleHeight = 46.dp
    val DangerCapsuleTop = 10.dp
    val DangerCapsuleBottom = 8.dp
    val DangerCapsuleVertical = 10.dp
    val DangerFillAlpha = 0.08f
    val DangerBorderAlpha = 0.22f
    val DangerLineHeight = 20.sp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterScreen(
    onBack: () -> Unit,
    onOpenBoard: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val personaVm: PersonaViewModel = viewModel()
    val persona by personaVm.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pickingSelf by remember { mutableStateOf(true) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmResetGrowth by remember { mutableStateOf(false) }
    var confirmResetAll by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val forSelf = pickingSelf
            scope.launch {
                val path = withContext(Dispatchers.IO) { saveAvatar(context, uri, forSelf) }
                if (path == null) {
                    Toast.makeText(context, "头像保存失败", Toast.LENGTH_SHORT).show()
                } else {
                    vm.update { s ->
                        if (forSelf) {
                            s.copy(
                                avatarSelfPath = path,
                                avatarSelfHistory = (s.avatarSelfHistory + s.avatarSelfPath).filter { it.isNotBlank() }
                            )
                        } else {
                            s.copy(
                                avatarOtherPath = path,
                                avatarOtherHistory = (s.avatarOtherHistory + s.avatarOtherPath).filter { it.isNotBlank() }
                            )
                        }
                    }
                }
            }
        }
    }

    fun pick(isSelf: Boolean) {
        pickingSelf = isSelf
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val relationLabel = PersonaRelations.byId(persona.relationId)?.label
    val cardLabels = PersonaCards.labelsOf(persona.cards)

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SettingsDimen.PagePadding)
        ) {
            Column(Modifier.padding(start = 4.dp, top = 2.dp)) {
                Text(
                    text = "人物档案",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = CharacterDimen.HeadingSize,
                        letterSpacing = CharacterDimen.HeadingTracking
                    ),
                    color = SettingsTextPrimary
                )
                Text(
                    text = "身份和底色在第一次见面时定下，之后由相处慢慢长成",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(top = CharacterDimen.HeadingSubTop)
                )
            }

            SettingsGroupHeader("头像")
            SettingsGroup {
                SettingsRow(
                    icon = Icons.Filled.Person,
                    title = "我的头像",
                    subtitle = if (settings.avatarSelfPath.isBlank()) "未设置，点击从相册选择" else "已设置，点击更换",
                    trailing = { AvatarThumb(settings.avatarSelfPath, "我") },
                    onClick = { pick(true) }
                )
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Filled.AccountCircle,
                    title = "对方头像",
                    subtitle = if (settings.avatarOtherPath.isBlank()) "未设置，点击从相册选择" else "已设置，点击更换",
                    trailing = { AvatarThumb(settings.avatarOtherPath, "菱") },
                    onClick = { pick(false) }
                )
            }

            SettingsGroupHeader("她是谁")
            SettingsGroup {
                SettingsRow(
                    title = "名字",
                    value = persona.name.ifBlank { "未填写" }
                )
                RowDivider()
                SettingsRow(
                    title = "她怎么称呼你",
                    value = persona.callMe.ifBlank { "未填写" }
                )
                RowDivider()
                SettingsRow(
                    title = "年龄",
                    value = if (persona.age > 0) "${persona.age} 岁" else "未填写"
                )
                RowDivider()
                SettingsRow(
                    title = "性别",
                    value = persona.gender.ifBlank { "未填写" }
                )
                RowDivider()
                ReadBlock("身份", persona.identity)
                RowDivider()
                ReadBlock("外貌", persona.appearance)
            }
            Footnote("这些在第一次见面时定下，之后不再修改。")

            SettingsGroupHeader("性格底色")
            SettingsGroup {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical)
                ) {
                    if (cardLabels.isEmpty()) {
                        Text(
                            text = "未选",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SettingsTextTertiary
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(CharacterDimen.ChipGap)) {
                            cardLabels.forEach { label ->
                                Pill(
                                    text = label,
                                    textColor = SettingsAccent,
                                    backgroundColor = SettingsAccentSoft
                                )
                            }
                        }
                    }
                    Text(
                        text = "开局选定，不再更改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = CharacterDimen.BlockLabelGap)
                    )
                }
            }

            SettingsGroupHeader("她的性格")
            SettingsGroup {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical)
                ) {
                    Text(
                        text = persona.personaText.ifBlank { "还没写她的性格" },
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = CharacterDimen.BodyLineHeight),
                        color = if (persona.personaText.isBlank()) SettingsTextTertiary else SettingsTextSecondary
                    )
                }
            }
            Footnote("这是起点，之后由相处长成。")

            SettingsGroupHeader("你和她的关系")
            SettingsGroup {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(
                            text = relationLabel ?: "未设置",
                            textColor = SettingsAccent,
                            backgroundColor = SettingsAccentSoft
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "现在的阶段",
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextTertiary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = PersonaStages.label(persona.stage),
                            style = MaterialTheme.typography.titleMedium,
                            color = SettingsAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = persona.relationText.ifBlank { "还没写你们的关系" },
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = CharacterDimen.BodyLineHeight),
                        color = if (persona.relationText.isBlank()) SettingsTextTertiary else SettingsTextSecondary,
                        modifier = Modifier.padding(top = CharacterDimen.ChipGap)
                    )
                    Text(
                        text = "关系会随聊天推进，冷淡会退。",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary,
                        modifier = Modifier.padding(top = CharacterDimen.BlockLabelGap)
                    )
                }
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Filled.Psychology,
                    title = "实时看板",
                    subtitle = "她现在的情绪、关系阶段和成长",
                    onClick = onOpenBoard
                )
            }

            SettingsGroupHeader("重置")
            SettingsGroup {
                SettingsRow(
                    icon = Icons.Filled.RestartAlt,
                    title = "重置成长",
                    subtitle = "只清成长，保留身份和底色",
                    onClick = { confirmResetGrowth = true }
                )
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Filled.RestartAlt,
                    title = "恢复默认头像",
                    subtitle = "清空我的头像和对方头像",
                    onClick = { confirmReset = true }
                )
                SettingsDivider()
                DangerCapsule(
                    text = "重新开始一段关系",
                    onClick = { confirmResetAll = true },
                    modifier = Modifier.padding(
                        start = SettingsDimen.RowHorizontal,
                        end = SettingsDimen.RowHorizontal,
                        top = CharacterDimen.DangerCapsuleTop,
                        bottom = CharacterDimen.DangerCapsuleBottom
                    )
                )
            }
            Footnote("会回到第一次见面之前，聊天记录保留。")

            Spacer(
                Modifier
                    .height(CharacterDimen.PageBottom)
                    .navigationBarsPadding()
            )
        }
    }

    if (confirmResetGrowth) {
        AlertDialog(
            onDismissRequest = { confirmResetGrowth = false },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = { Text("重置成长", color = SettingsTextPrimary) },
            text = {
                Text(
                    "只清成长：她的性格、见识和三观会回到刚见面时的样子；名字、身份、底色卡和关系都保留。这个操作不能撤销。",
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    personaVm.resetGrowth()
                    confirmResetGrowth = false
                }) {
                    Text("重置", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetGrowth = false }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }

    if (confirmResetAll) {
        AlertDialog(
            onDismissRequest = { confirmResetAll = false },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            titleContentColor = SettingsTextPrimary,
            textContentColor = SettingsTextSecondary,
            title = {
                Text(
                    text = "重新开始一段关系",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Text(
                    text = "会清空她的人格、性格、你们的关系进度，以及她记住的所有事。这些清空后无法恢复。聊天记录会保留，之后回到第一次见面，重新认识她。",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = CharacterDimen.DangerLineHeight),
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetAll = false
                    personaVm.resetAll { restartApp(context) }
                }) {
                    Text("重新开始", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetAll = false }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            titleContentColor = SettingsTextPrimary,
            textContentColor = SettingsTextSecondary,
            title = {
                Text(
                    text = "恢复默认头像",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Text(
                    text = "会清空我的头像和对方头像的自定义图片，聊天页改回占位头像；清空后只能重新选图，无法撤销。",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.update { it.copy(avatarSelfPath = "", avatarOtherPath = "") }
                    confirmReset = false
                }) {
                    Text("清空", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

/** 危险操作入口：半透明红底的胶囊，和卡片内普通行区分开 */
@Composable
private fun DangerCapsule(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CharacterDimen.DangerCapsuleHeight)
            .clip(shape)
            .background(SettingsDanger.copy(alpha = CharacterDimen.DangerFillAlpha))
            .border(
                BorderStroke(SettingsDimen.Hairline, SettingsDanger.copy(alpha = CharacterDimen.DangerBorderAlpha)),
                shape
            )
            .clickable(onClick = onClick)
            .padding(vertical = CharacterDimen.DangerCapsuleVertical),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = SettingsDanger
        )
    }
}

/** 清完人格和记忆后重启回引导页 */
private fun restartApp(context: Context) {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
    }
    context.startActivity(intent)
}

/** 只读多行字段：标签在上，正文在下，正文自动换行 */
@Composable
private fun ReadBlock(label: String, value: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = SettingsTextPrimary
        )
        Text(
            text = value.ifBlank { "未填写" },
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = CharacterDimen.BodyLineHeight),
            color = if (value.isBlank()) SettingsTextTertiary else SettingsTextSecondary,
            modifier = Modifier.padding(top = CharacterDimen.BlockLabelGap)
        )
    }
}

/** 无图标行的分隔线，左端对齐行内文字 */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = SettingsDimen.RowHorizontal),
        thickness = SettingsDimen.Hairline,
        color = SettingsCardBorder
    )
}

@Composable
private fun AvatarThumb(path: String, fallback: String) {
    val image by rememberLocalImage(path, CharacterDimen.ThumbPx)
    Box(
        modifier = Modifier
            .size(CharacterDimen.ThumbSize)
            .clip(RoundedCornerShape(CharacterDimen.ThumbRadius))
            .background(SettingsAccentSoft),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = fallback,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = SettingsAccent
            )
        }
    }
}

/** 选中的图片按原扩展名存到 filesDir/avatars；文件名带时间戳，换图后路径变化才能触发重新解码 */
private fun saveAvatar(context: Context, uri: Uri, isSelf: Boolean): String? = runCatching {
    val resolver = context.contentResolver
    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolver.getType(uri)) ?: "jpg"
    val dir = File(context.filesDir, "avatars").apply { mkdirs() }
    val prefix = if (isSelf) "self" else "other"
    dir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
    val target = File(dir, "${prefix}_${System.currentTimeMillis()}.$ext")
    val input = resolver.openInputStream(uri) ?: error("无法读取图片")
    input.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
    target.absolutePath
}.getOrNull()

@Composable
private fun Footnote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = SettingsTextTertiary,
        modifier = Modifier.padding(start = 4.dp, top = CharacterDimen.FootnoteTop, bottom = 6.dp)
    )
}
