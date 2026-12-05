package com.chayu.ainv.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.core.vision.VisionEvidence
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_APP
import com.chayu.ainv.data.model.CONVERSATION_SOURCE_QQ_GROUP
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.Conversation
import com.chayu.ainv.data.model.MESSAGE_KIND_FILE
import com.chayu.ainv.data.model.MESSAGE_KIND_TEXT
import com.chayu.ainv.data.model.MESSAGE_KIND_IMAGE
import com.chayu.ainv.data.model.MESSAGE_KIND_AUDIO
import com.chayu.ainv.data.model.Role
import com.chayu.ainv.ui.common.rememberFileSize
import com.chayu.ainv.ui.common.rememberLocalImage
import com.chayu.ainv.ui.theme.ChatAvatarPlaceholder
import com.chayu.ainv.ui.theme.ChatBarDivider
import com.chayu.ainv.ui.theme.ChatBubbleOther
import com.chayu.ainv.ui.theme.ChatBubbleSelf
import com.chayu.ainv.ui.theme.ChatBubbleText
import com.chayu.ainv.ui.theme.ChatEvidenceDivider
import com.chayu.ainv.ui.theme.ChatEvidenceLabel
import com.chayu.ainv.ui.theme.ChatEvidencePanel
import com.chayu.ainv.ui.theme.ChatEvidenceText
import com.chayu.ainv.ui.theme.ChatImagePlaceholder
import com.chayu.ainv.ui.theme.ChatInputField
import com.chayu.ainv.ui.theme.ChatPageBackground
import com.chayu.ainv.ui.theme.ChatPanelLabel
import com.chayu.ainv.ui.theme.ChatSendGreen
import com.chayu.ainv.ui.theme.ChatTimeText
import com.chayu.ainv.ui.theme.ErrorRed
import com.chayu.ainv.ui.theme.TextTertiary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val OTHER_AVATAR_FALLBACK = "菱"
private const val SELF_AVATAR_FALLBACK = "我"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onOpenSettings: () -> Unit,
    onOpenCall: (String) -> Unit,
    vm: ChatViewModel = viewModel()
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val voice by vm.voiceState.collectAsStateWithLifecycle()
    val recordLevel by vm.recordLevel.collectAsStateWithLifecycle()
    val visionPending by vm.visionPending.collectAsStateWithLifecycle()
    val pendingAttachment by vm.pendingAttachment.collectAsStateWithLifecycle()
    val quotedMessage by vm.quotedMessage.collectAsStateWithLifecycle()
    val appSettings by vm.appSettings.collectAsStateWithLifecycle()
    val coldHint by vm.coldHint.collectAsStateWithLifecycle()
    val playingAudio by vm.playingAudio.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val context = LocalContext.current

    var input by remember { mutableStateOf("") }
    var showSessions by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showPanel by remember { mutableStateOf(false) }
    var voiceMode by remember { mutableStateOf(false) }
    var recordingCancel by remember { mutableStateOf(false) }
    var previewMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var actionMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMic = granted
        if (granted) vm.startRecord()
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { vm.attachImage(it) } }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.attachFile(it) } }

    val takePicture = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok -> if (ok) cameraUri?.let { vm.attachImage(it) } }

    fun startCamera() {
        val uri = newCameraUri(context)
        cameraUri = uri
        takePicture.launch(uri)
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else toast(context, "没有相机权限，无法拍摄")
    }

    val messages = state.current?.messages.orEmpty()
    var bottomBarHeight by remember { mutableIntStateOf(0) }
    val nearBottom = remember { mutableStateOf(true) }

    // 跟踪用户是否停在列表底部，翻看历史时不强行拉回
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to info.totalItemsCount
        }.collect { (last, total) ->
            nearBottom.value = total == 0 || last >= total - 1
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content) {
        if (messages.isNotEmpty() && nearBottom.value) listState.animateScrollToItem(messages.lastIndex)
    }

    // 底部栏高度变化（键盘/面板弹出）：直接滚到最新一条，让最后一条露在输入框上方
    LaunchedEffect(bottomBarHeight) {
        if (messages.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.delay(60)
        listState.scrollToItem(messages.lastIndex)
    }

    if (showSessions) {
        ModalBottomSheet(
            onDismissRequest = { showSessions = false },
            containerColor = Color.White
        ) {
            SessionSheet(
                sessions = state.conversations,
                currentId = state.currentId,
                onSelect = { id ->
                    vm.switchChat(id)
                    showSessions = false
                },
                onDelete = { id -> vm.deleteChat(id) },
                onNew = {
                    vm.newChat()
                    showSessions = false
                }
            )
        }
    }

    previewMessageId?.let { id ->
        messages.firstOrNull { it.id == id }?.let { message ->
            ImagePreviewDialog(
                path = message.mediaPath,
                evidence = message.evidence,
                onDismiss = { previewMessageId = null }
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = ChatPageBackground,
            topBar = {
                Surface(color = ChatPageBackground) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .height(ChatDimen.BarHeight)
                                .padding(horizontal = ChatDimen.BarPadH),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showSessions = true },
                                modifier = Modifier.size(ChatDimen.BarSideButton)
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowLeft,
                                    contentDescription = "会话列表",
                                    tint = ChatBubbleText,
                                    modifier = Modifier.size(ChatDimen.BarIconSize)
                                )
                            }
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = appSettings.characterName.ifBlank { "阿菱" },
                                        fontSize = ChatDimen.BarTitleSize,
                                        color = ChatBubbleText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (state.streaming) {
                                        Text(
                                            text = "对方正在输入…",
                                            fontSize = ChatDimen.BarSubtitleSize,
                                            color = TextTertiary
                                        )
                                    } else if (state.current?.source != null &&
                                        state.current?.source != CONVERSATION_SOURCE_APP
                                    ) {
                                        Text(
                                            text = "QQ 会话 · 这里的回复只在本机继续",
                                            fontSize = ChatDimen.BarSubtitleSize,
                                            color = TextTertiary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { showMenu = true },
                                    modifier = Modifier.size(ChatDimen.BarSideButton)
                                ) {
                                    Icon(
                                        Icons.Filled.MoreHoriz,
                                        contentDescription = "更多",
                                        tint = ChatBubbleText,
                                        modifier = Modifier.size(ChatDimen.BarIconSize)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("新对话") },
                                        enabled = !state.streaming,
                                        onClick = {
                                            showMenu = false
                                            vm.newChat()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("设置") },
                                        onClick = {
                                            showMenu = false
                                            onOpenSettings()
                                        }
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = ChatBarDivider)
                    }
                }
            },
            bottomBar = {
                Box(Modifier.onSizeChanged { bottomBarHeight = it.height }) {
                ChatBottomBar(
                    input = input,
                    onValueChange = { input = it },
                    sending = state.streaming,
                    voice = voice,
                    pending = pendingAttachment,
                    onClearPending = { vm.clearPendingAttachment() },
                    quote = quotedMessage,
                    onClearQuote = { vm.clearQuote() },
                    showPanel = showPanel,
                    onShowPanelChange = { showPanel = it },
                    voiceMode = voiceMode,
                    onVoiceModeChange = { voiceMode = it },
                    onRecordingCancelChange = { recordingCancel = it },
                    onSend = {
                        val text = input
                        input = ""
                        vm.send(text)
                    },
                    onMicStart = {
                        if (!appSettings.voiceEnabled) {
                            toast(context, "语音插件已关闭，可在插件页打开")
                        } else if (hasMic) {
                            vm.startRecord()
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onMicStop = { vm.stopRecordAndSend() },
                    onMicCancel = { vm.cancelRecord() },
                    onEmoji = { toast(context, "表情功能还没做") },
                    onGallery = {
                        showPanel = false
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onCamera = {
                        showPanel = false
                        val granted = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
                    },
                    onVideoCall = {
                        showPanel = false
                        state.currentId?.let(onOpenCall)
                    },
                    onVoiceCall = {
                        showPanel = false
                        if (!appSettings.voiceEnabled) {
                            toast(context, "语音插件已关闭，可在插件页打开")
                        } else {
                            state.currentId?.let(onOpenCall)
                        }
                    },
                    onRedPacket = { toast(context, "红包暂未开放") },
                    onGift = { toast(context, "礼物暂未开放") },
                    onTransfer = { toast(context, "转账暂未开放") },
                    onFile = {
                        showPanel = false
                        filePicker.launch(arrayOf("*/*"))
                    }
                )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (messages.isEmpty()) {
                    EmptyState(modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = ChatDimen.SectionPadV)
                    ) {
                        itemsIndexed(messages, key = { _, m -> m.id }) { index, message ->
                            val prev = messages.getOrNull(index - 1)
                            val showTime = needTimeDivider(prev, message)
                            val topGap = when {
                                index == 0 -> 0.dp
                                prev?.role == message.role && !showTime -> ChatDimen.GapSameSpeaker
                                else -> ChatDimen.GapOtherSpeaker
                            }
                            Column(Modifier.padding(top = topGap)) {
                                if (showTime) TimeDivider(message.timestamp)
                                MessageRow(
                                    message = message,
                                    showAvatar = prev == null || prev.role != message.role || showTime,
                                    streaming = state.streaming,
                                    selfAvatar = appSettings.avatarSelfPath,
                                    otherAvatar = appSettings.avatarOtherPath,
                                    visionPending = visionPending[message.id],
                                    onPreviewImage = { previewMessageId = it },
                                    onRetryVision = { vm.retryVision(it) },
                                    onPlayAudio = { vm.playAudio(it) },
                                    playingAudio = playingAudio,
                                    onLongPress = { actionMessage = it }
                                )
                            }
                        }
                    }
                }

                state.error?.let { err ->
                    ErrorBanner(text = err)
                }

                coldHint?.let { hint ->
                    ColdBanner(text = hint)
                }

                voice.error?.let { err ->
                    ErrorBanner(text = err)
                }
            }
        }
        actionMessage?.let { msg ->
            MessageActionSheet(
                canCopy = (msg.kind == MESSAGE_KIND_TEXT || msg.kind == MESSAGE_KIND_AUDIO) &&
                    msg.content.isNotBlank(),
                onCopy = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("消息", msg.content))
                    toast(context, "已复制")
                    actionMessage = null
                },
                onQuote = {
                    vm.quoteMessage(msg)
                    actionMessage = null
                },
                onDismiss = { actionMessage = null }
            )
        }
        if (voice.recording) {
            RecordingOverlay(canceled = recordingCancel, level = recordLevel)
        }
    }
}

private fun newCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun toast(context: Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}

@Composable
private fun ErrorBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(ChatDimen.BubbleRadius),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ChatDimen.SectionPadH, vertical = ChatDimen.GapSameSpeaker)
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(ChatDimen.BubblePadV)
        )
    }
}

@Composable
private fun ColdBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(ChatDimen.BubbleRadius),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ChatDimen.SectionPadH, vertical = ChatDimen.GapSameSpeaker)
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(ChatDimen.BubblePadV)
        )
    }
}

@Composable
private fun TimeDivider(timestamp: Long) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ChatDimen.TimePadTop, bottom = ChatDimen.TimePadBottom),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = formatTimeDivider(timestamp),
            fontSize = ChatDimen.TimeTextSize,
            color = ChatTimeText
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    message: ChatMessage,
    showAvatar: Boolean,
    streaming: Boolean,
    selfAvatar: String,
    otherAvatar: String,
    visionPending: String?,
    onPreviewImage: (String) -> Unit,
    onRetryVision: (String) -> Unit,
    onPlayAudio: (String) -> Unit,
    playingAudio: String?,
    onLongPress: (ChatMessage) -> Unit
) {
    val isUser = message.role == Role.USER
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ChatDimen.SectionPadH),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (isUser) {
            Box(
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { onLongPress(message) }
                )
            ) {
                MessageContent(
                    message = message,
                    isUser = true,
                    streaming = streaming,
                    visionPending = visionPending,
                    onPreviewImage = onPreviewImage,
                    onRetryVision = onRetryVision,
                    onPlayAudio = onPlayAudio,
                    playing = playingAudio == message.mediaPath
                )
            }
            Spacer(Modifier.width(ChatDimen.BubbleGap))
            AvatarSlot(path = selfAvatar, fallback = SELF_AVATAR_FALLBACK, visible = showAvatar)
        } else {
            AvatarSlot(path = otherAvatar, fallback = OTHER_AVATAR_FALLBACK, visible = showAvatar)
            Spacer(Modifier.width(ChatDimen.BubbleGap))
            Box(
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { onLongPress(message) }
                )
            ) {
                MessageContent(
                    message = message,
                    isUser = false,
                    streaming = streaming,
                    visionPending = visionPending,
                    onPreviewImage = onPreviewImage,
                    onRetryVision = onRetryVision,
                    onPlayAudio = onPlayAudio,
                    playing = playingAudio == message.mediaPath
                )
            }
        }
    }
}

@Composable
private fun AvatarSlot(path: String, fallback: String, visible: Boolean) {
    if (!visible) {
        // 同一人连续发言时头像只出现一次，但位置要留着，气泡才对得齐
        Spacer(Modifier.size(ChatDimen.AvatarSize))
        return
    }
    val bitmap by rememberLocalImage(path, ChatDimen.AvatarImagePx)
    Box(
        modifier = Modifier
            .size(ChatDimen.AvatarSize)
            .clip(RoundedCornerShape(ChatDimen.AvatarRadius))
            .background(ChatAvatarPlaceholder),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(text = fallback, color = Color.White, fontSize = ChatDimen.AvatarTextSize)
        }
    }
}

@Composable
private fun MessageContent(
    message: ChatMessage,
    isUser: Boolean,
    streaming: Boolean,
    visionPending: String?,
    onPreviewImage: (String) -> Unit,
    onRetryVision: (String) -> Unit,
    onPlayAudio: (String) -> Unit,
    playing: Boolean
) {
    val typing = !isUser && message.content.isEmpty() && streaming
    when {
        typing -> Bubble(isUser = isUser) {
            Text(
                text = "正在输入…",
                fontSize = ChatDimen.TimeTextSize,
                color = ChatTimeText
            )
        }

        message.kind == MESSAGE_KIND_IMAGE -> ImageBubble(
            message = message,
            visionPending = visionPending,
            onPreviewImage = onPreviewImage,
            onRetryVision = onRetryVision
        )

        message.kind == MESSAGE_KIND_FILE -> FileBubble(isUser = isUser, message = message)

        message.kind == MESSAGE_KIND_AUDIO -> AudioBubble(
            message = message,
            isUser = isUser,
            playing = playing,
            onPlayAudio = onPlayAudio
        )

        else -> Bubble(isUser = isUser) {
            Column {
                if (message.senderName.isNotBlank()) {
                    Text(
                        text = message.senderName,
                        fontSize = ChatDimen.TimeTextSize,
                        color = ChatTimeText,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                if (message.quoteText.isNotBlank()) {
                    QuoteBlock(message.quoteSender, message.quoteText)
                }
                Text(
                    text = message.content,
                    style = TextStyle(
                        fontSize = ChatDimen.BubbleTextSize,
                        lineHeight = ChatDimen.BubbleLineHeight
                    ),
                    color = ChatBubbleText
                )
            }
        }
    }
}

/** wav：24000Hz、16bit、单声道，每秒 48000 字节 */
private const val WAV_BYTES_PER_SECOND = 48000L

/** 读本地 wav 字节数换算时长（整秒，至少 1 秒）；路径为空或文件不存在返回 null */
private fun audioSeconds(path: String): Int? {
    if (path.isBlank()) return null
    val file = File(path)
    if (!file.exists()) return null
    return (file.length() / WAV_BYTES_PER_SECOND).toInt().coerceAtLeast(1)
}

/** 语音条宽度随时长增长，从最短到最长之间线性插值 */
private fun voiceBarWidth(seconds: Int): Dp {
    val steps = (seconds - 1).coerceAtLeast(0).toFloat()
    return (ChatDimen.VoiceBarMinWidth + ChatDimen.VoiceBarPerSecond * steps)
        .coerceIn(ChatDimen.VoiceBarMinWidth, ChatDimen.VoiceBarMaxWidth)
}

/** 语音消息气泡：不显示文字正文，只放引用与本条语音 */
@Composable
private fun AudioBubble(
    message: ChatMessage,
    isUser: Boolean,
    playing: Boolean,
    onPlayAudio: (String) -> Unit
) {
    val path = message.mediaPath
    val seconds = remember(path) { audioSeconds(path) }
    Bubble(isUser = isUser) {
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            if (message.senderName.isNotBlank()) {
                Text(
                    text = message.senderName,
                    fontSize = ChatDimen.TimeTextSize,
                    color = ChatTimeText,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            if (message.quoteText.isNotBlank()) {
                QuoteBlock(message.quoteSender, message.quoteText)
            }
            if (seconds == null) {
                VoiceExpiredBar(isUser = isUser)
            } else {
                VoiceBar(
                    path = path,
                    seconds = seconds,
                    playing = playing,
                    isUser = isUser,
                    onPlayAudio = onPlayAudio
                )
            }
        }
    }
}

/** 可点击的语音条：左边图标、右边秒数，点击交给 ViewModel 播放 */
@Composable
private fun VoiceBar(
    path: String,
    seconds: Int,
    playing: Boolean,
    isUser: Boolean,
    onPlayAudio: (String) -> Unit
) {
    val tint = when {
        playing -> if (isUser) Color.White else ChatSendGreen
        isUser -> Color.White
        else -> ChatBubbleText
    }
    Row(
        modifier = Modifier
            .width(voiceBarWidth(seconds))
            .height(ChatDimen.VoiceBarHeight)
            .clickable { onPlayAudio(path) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (playing) {
            PlayingWaveIcon(isUser = isUser)
        } else {
            VoiceWaveIcon(tint = tint)
        }
        Text(
            text = "${seconds}″",
            fontSize = ChatDimen.VoiceBarTextSize,
            color = tint
        )
    }
}

/** 微信式声波图标：左侧一个点加三道弧 */
@Composable
private fun VoiceWaveIcon(tint: Color) {
    Canvas(modifier = Modifier.size(ChatDimen.VoiceBarIconSize)) {
        val centerX = size.width * 0.2f
        val centerY = size.height / 2
        val stroke = 1.6.dp.toPx()
        drawCircle(color = tint, radius = stroke * 0.9f, center = Offset(centerX, centerY))
        listOf(0.36f, 0.58f, 0.8f).forEach { ratio ->
            val radius = size.height * ratio
            drawArc(
                color = tint,
                startAngle = -55f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(centerX - radius, centerY - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}

/** 播放中的声波图标，轻微呼吸闪烁以区分状态 */
@Composable
private fun PlayingWaveIcon(isUser: Boolean) {
    val transition = rememberInfiniteTransition(label = "voicePlaying")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voicePlayingAlpha"
    )
    Icon(
        imageVector = Icons.Filled.GraphicEq,
        contentDescription = "正在播放",
        tint = if (isUser) Color.White else ChatSendGreen,
        modifier = Modifier
            .size(ChatDimen.VoiceBarIconSize)
            .alpha(alpha)
    )
}

/** 文件缺失时的占位：不可点，只提示语音已失效 */
@Composable
private fun VoiceExpiredBar(isUser: Boolean) {
    Row(
        modifier = Modifier
            .widthIn(min = ChatDimen.VoiceBarMinWidth)
            .height(ChatDimen.VoiceBarHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.VolumeOff,
            contentDescription = null,
            tint = if (isUser) Color.White.copy(alpha = 0.7f) else ChatPanelLabel,
            modifier = Modifier.size(ChatDimen.VoiceBarIconSize)
        )
        Spacer(Modifier.width(ChatDimen.VoiceBarIconGap))
        Text(
            text = "语音已失效",
            fontSize = ChatDimen.VoiceBarTextSize,
            color = ChatPanelLabel
        )
    }
}

/** 气泡顶部的引用块：发送者 + 被引用内容摘要 */
@Composable
private fun QuoteBlock(sender: String, text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = ChatDimen.ImageCaptionGap)
            .background(ChatPageBackground, RoundedCornerShape(ChatDimen.PendingThumbRadius))
            .padding(horizontal = ChatDimen.PendingPadH, vertical = ChatDimen.PendingPadV)
    ) {
        Text(
            text = "$sender：",
            fontSize = ChatDimen.PendingHintSize,
            color = ChatSendGreen
        )
        Text(
            text = text,
            fontSize = ChatDimen.PendingHintSize,
            color = ChatTimeText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Bubble(isUser: Boolean, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .widthIn(max = ChatDimen.BubbleMaxWidth)
            .clip(RoundedCornerShape(ChatDimen.BubbleRadius))
            .background(if (isUser) ChatBubbleSelf else ChatBubbleOther)
            .padding(horizontal = ChatDimen.BubblePadH, vertical = ChatDimen.BubblePadV)
    ) {
        content()
    }
}

@Composable
private fun ImageBubble(
    message: ChatMessage,
    visionPending: String?,
    onPreviewImage: (String) -> Unit,
    onRetryVision: (String) -> Unit
) {
    val bitmap by rememberLocalImage(message.mediaPath, ChatDimen.ImageThumbPx)
    val image = bitmap
    val size = if (image != null) imageBoxSize(image.width, image.height) else DpSize(
        ChatDimen.ImagePlaceholderWidth,
        ChatDimen.ImagePlaceholderHeight
    )
    val pending = visionPending.orEmpty()
    val failed = pending.startsWith(VISION_PENDING_FAILED)
    val status = when {
        pending == VISION_PENDING_RUNNING -> "识图中…"
        failed -> VISION_PENDING_FAILED + pending.removePrefix(VISION_PENDING_FAILED) + "（点此重试）"
        message.evidence.isNotBlank() -> "已识图 · 点击查看"
        else -> null
    }
    // 图片可以和文字一起发，占位符本身不展示
    val caption = message.content.takeIf { it.isNotBlank() && it != "[图片]" }
    Column(
        modifier = Modifier.width(
            size.width.coerceAtLeast(ChatDimen.ImagePlaceholderWidth)
        )
    ) {
        if (message.quoteText.isNotBlank()) {
            QuoteBlock(message.quoteSender, message.quoteText)
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(ChatDimen.ImageRadius))
                .background(ChatImagePlaceholder)
                .clickable(enabled = image != null) { onPreviewImage(message.id) },
            contentAlignment = Alignment.Center
        ) {
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = "图片消息",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(text = "图片", fontSize = ChatDimen.TimeTextSize, color = ChatTimeText)
            }
        }
        if (caption != null) {
            Text(
                text = caption,
                fontSize = ChatDimen.ImageCaptionSize,
                color = ChatBubbleText,
                modifier = Modifier.padding(top = ChatDimen.ImageCaptionGap)
            )
        }
        if (status != null) {
            Text(
                text = status,
                fontSize = ChatDimen.VisionStatusSize,
                color = if (failed) ErrorRed else TextTertiary,
                maxLines = ChatDimen.VisionStatusMaxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = ChatDimen.VisionStatusGap)
                    .clickable {
                        if (failed) onRetryVision(message.id)
                        else if (message.evidence.isNotBlank()) onPreviewImage(message.id)
                    }
            )
        }
    }
}

/** 按原图比例缩到最大 180x240，太小的图放大到最小宽度，避免缩略图小得看不清 */
private fun imageBoxSize(width: Int, height: Int): DpSize {
    if (width <= 0 || height <= 0) {
        return DpSize(ChatDimen.ImagePlaceholderWidth, ChatDimen.ImagePlaceholderHeight)
    }
    val ratio = width.toFloat() / height.toFloat()
    var w = ChatDimen.ImageMaxWidth
    var h = w / ratio
    if (h > ChatDimen.ImageMaxHeight) {
        h = ChatDimen.ImageMaxHeight
        w = h * ratio
    }
    if (w < ChatDimen.ImageMinWidth) {
        w = ChatDimen.ImageMinWidth
        h = w / ratio
    }
    return DpSize(w, h)
}

@Composable
private fun FileBubble(isUser: Boolean, message: ChatMessage) {
    val size by rememberFileSize(message.mediaPath)
    Bubble(isUser = isUser) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.InsertDriveFile,
                contentDescription = null,
                tint = ChatBubbleText,
                modifier = Modifier.size(ChatDimen.FileIconSize)
            )
            Spacer(Modifier.width(ChatDimen.FileIconGap))
            Column(modifier = Modifier.widthIn(max = ChatDimen.FileNameMaxWidth)) {
                Text(
                    text = message.fileName.ifBlank { "文件" },
                    fontSize = ChatDimen.FileNameSize,
                    color = ChatBubbleText,
                    maxLines = ChatDimen.FileMaxNameLines,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatFileSize(size),
                    fontSize = ChatDimen.FileMetaSize,
                    color = TextTertiary
                )
            }
        }
    }
}

@Composable
private fun ImagePreviewDialog(path: String, evidence: String, onDismiss: () -> Unit) {
    val bitmap by rememberLocalImage(path, ChatDimen.ImagePreviewPx)
    val parsed = remember(evidence) { VisionEvidence.parse(evidence) }
    // 从「已识图 · 点击查看」进来就是为了看证据，默认展开；面板仍可收起
    var expanded by rememberSaveable { mutableStateOf(true) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                val image = bitmap
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = "图片预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (parsed != null) {
                EvidencePanel(
                    evidence = parsed,
                    expanded = expanded,
                    onToggle = { expanded = !expanded }
                )
            }
        }
    }
}

/** 预览底部的可折叠识别结果：结构化展示给人看，复制出去的才是喂给模型的证据块 */
@Composable
private fun EvidencePanel(evidence: VisionEvidence, expanded: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    Surface(color = ChatEvidencePanel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(
                        horizontal = ChatDimen.VisionPanelPadH,
                        vertical = ChatDimen.VisionPanelPadV
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "识别结果",
                    fontSize = ChatDimen.VisionPanelTitleSize,
                    color = ChatEvidenceText,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "复制",
                    fontSize = ChatDimen.VisionPanelMetaSize,
                    color = ChatSendGreen,
                    modifier = Modifier
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("图片识别证据", evidence.toPromptBlock())
                            )
                            toast(context, "识别结果已复制")
                        }
                        .padding(horizontal = ChatDimen.VisionPanelGap)
                )
                Text(
                    text = if (expanded) "收起" else "展开",
                    fontSize = ChatDimen.VisionPanelMetaSize,
                    color = ChatEvidenceLabel
                )
            }
            if (expanded) {
                HorizontalDivider(thickness = 1.dp, color = ChatEvidenceDivider)
                Column(
                    modifier = Modifier
                        .heightIn(max = ChatDimen.VisionPanelMaxHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = ChatDimen.VisionPanelPadH,
                            vertical = ChatDimen.VisionPanelPadV
                        ),
                    verticalArrangement = Arrangement.spacedBy(ChatDimen.VisionPanelSectionGap)
                ) {
                    EvidenceSection("概述", listOf(evidence.summary))
                    EvidenceSection("文字", listOf(evidence.ocr.fullText))
                    EvidenceSection(
                        "版面",
                        evidence.layout.regions.sortedBy { it.readingOrder }.map { region ->
                            listOf(region.type, region.text).filter { it.isNotBlank() }.joinToString("｜")
                        }
                    )
                    EvidenceSection(
                        "实体",
                        evidence.semantics.entities.map { entity ->
                            if (entity.type.isBlank()) entity.name else "${entity.name}（${entity.type}）"
                        }
                    )
                    EvidenceSection(
                        "关系",
                        evidence.semantics.relations.map { relation ->
                            "${relation.subject} -${relation.predicate}-> ${relation.objectName}"
                        }
                    )
                    EvidenceSection("不确定", evidence.uncertainty)
                }
            }
        }
    }
}

@Composable
private fun EvidenceSection(label: String, items: List<String>) {
    val lines = items.map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(ChatDimen.VisionPanelLabelGap)) {
        Text(
            text = label,
            fontSize = ChatDimen.VisionPanelMetaSize,
            color = ChatEvidenceLabel
        )
        Text(
            text = lines.joinToString("\n"),
            fontSize = ChatDimen.VisionPanelTextSize,
            lineHeight = ChatDimen.VisionPanelTextLineHeight,
            color = ChatEvidenceText
        )
    }
}

@Composable
private fun SessionSheet(
    sessions: List<Conversation>,
    currentId: String?,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ChatDimen.PanelPadH, vertical = ChatDimen.TimePadBottom),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "会话",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onNew) { Text("新对话") }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
        ) {
            items(sessions, key = { it.id }) { conv ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(conv.id) }
                        .padding(horizontal = ChatDimen.PanelPadH, vertical = ChatDimen.SectionPadV),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = conv.title.ifBlank { "新对话" },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (conv.id == currentId) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (conv.source != CONVERSATION_SOURCE_APP) {
                                Text(
                                    text = if (conv.source == CONVERSATION_SOURCE_QQ_GROUP) "QQ群" else "QQ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                        Text(
                            text = sessionSummary(conv),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onDelete(conv.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除会话", tint = TextTertiary)
                    }
                }
            }
        }
        Spacer(Modifier.height(ChatDimen.SectionPadV))
    }
}

private fun sessionSummary(conv: Conversation): String {
    val last = conv.messages.lastOrNull { it.content.isNotBlank() } ?: return "还没有消息"
    val text = when (last.kind) {
        MESSAGE_KIND_IMAGE -> "[图片]"
        MESSAGE_KIND_FILE -> "[文件]"
        else -> last.content
    }
    return text.take(30)
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text("还没有消息，说点什么吧", color = ChatTimeText)
    }
}

@Composable
private fun ChatBottomBar(
    input: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    voice: VoiceState,
    pending: PendingAttachment?,
    onClearPending: () -> Unit,
    quote: QuotedMessage?,
    onClearQuote: () -> Unit,
    showPanel: Boolean,
    onShowPanelChange: (Boolean) -> Unit,
    voiceMode: Boolean,
    onVoiceModeChange: (Boolean) -> Unit,
    onRecordingCancelChange: (Boolean) -> Unit,
    onSend: () -> Unit,
    onMicStart: () -> Unit,
    onMicStop: () -> Unit,
    onMicCancel: () -> Unit,
    onEmoji: () -> Unit,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    onVideoCall: () -> Unit,
    onVoiceCall: () -> Unit,
    onRedPacket: () -> Unit,
    onGift: () -> Unit,
    onTransfer: () -> Unit,
    onFile: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    var imeHeightPx by remember { mutableIntStateOf(0) }
    var imeNowPx by remember { mutableIntStateOf(0) }
    var imeRequested by remember { mutableStateOf(false) }

    // 只记录键盘的最大高度：键盘弹出动画中会多次回调，取最大值才能与最终高度一致
    LaunchedEffect(Unit) {
        snapshotFlow { ime.getBottom(density) }.collect { px ->
            imeNowPx = px
            if (px > imeHeightPx) imeHeightPx = px
        }
    }

    val panelHeight = if (imeHeightPx > 0)
        with(density) { imeHeightPx.toDp() }
    else 280.dp

    // 点输入框时先让面板继续撑住同一块高度，等键盘完全展开再收起，避免中途交接造成下坠
    LaunchedEffect(imeNowPx) {
        val fullyOpen = imeHeightPx > 0 && imeNowPx >= imeHeightPx * 0.98
        if (imeRequested && fullyOpen) {
            imeRequested = false
            onShowPanelChange(false)
        }
    }
    LaunchedEffect(imeRequested) {
        if (imeRequested) {
            kotlinx.coroutines.delay(700)
            if (imeRequested && imeNowPx == 0) {
                imeRequested = false
                onShowPanelChange(false)
            }
        }
    }

    val keyboardVisible = imeNowPx > 0
    val needNavPadding = !showPanel && !keyboardVisible

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 底部空间只由三者之一提供：面板占位、键盘 padding、或导航栏 padding，不叠加
            .then(if (showPanel) Modifier else Modifier.imePadding())
            .then(if (needNavPadding) Modifier.navigationBarsPadding() else Modifier)
    ) {
        if (quote != null) {
            QuoteBar(quote = quote, onClear = onClearQuote)
        }
        if (pending != null) {
            PendingAttachmentBar(attachment = pending, onClear = onClearPending)
        }
        InputBar(
            value = input,
            onValueChange = onValueChange,
            sending = sending,
            hasAttachment = pending != null,
            recording = voice.recording,
            recognizing = voice.recognizing,
            speaking = voice.speaking,
            voiceMode = voiceMode,
            onVoiceModeChange = onVoiceModeChange,
            onRecordingCancelChange = onRecordingCancelChange,
            onSend = onSend,
            onMicStart = onMicStart,
            onMicStop = onMicStop,
            onMicCancel = onMicCancel,
            onEmoji = onEmoji,
            onTypingFocus = { if (showPanel) imeRequested = true },
            onPlus = {
                if (showPanel) {
                    onShowPanelChange(false)
                } else {
                    // 先让面板出现，再清焦点收键盘，顺序反过来可能被键盘收起打断
                    imeRequested = false
                    onShowPanelChange(true)
                    focusManager.clearFocus()
                }
            }
        )
        if (showPanel) {
            PlusPanel(
                height = panelHeight,
                onGallery = onGallery,
                onCamera = onCamera,
                onVideoCall = onVideoCall,
                onVoiceCall = onVoiceCall,
                onRedPacket = onRedPacket,
                onGift = onGift,
                onTransfer = onTransfer,
                onFile = onFile
            )
        }
    }
}

/** 选中但未发送的附件：显示缩略图和提示，发送时与文字合并成一条消息 */
@Composable
private fun PendingAttachmentBar(attachment: PendingAttachment, onClear: () -> Unit) {
    val thumb by rememberLocalImage(attachment.path, 240)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ChatPageBackground)
            .padding(horizontal = ChatDimen.PendingPadH, vertical = ChatDimen.PendingPadV),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(ChatDimen.PendingThumb)
                .clip(RoundedCornerShape(ChatDimen.PendingThumbRadius))
                .background(ChatImagePlaceholder),
            contentAlignment = Alignment.Center
        ) {
            val bitmap = thumb
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Filled.InsertDriveFile,
                    contentDescription = null,
                    tint = ChatTimeText,
                    modifier = Modifier.size(ChatDimen.FileIconSize)
                )
            }
        }
        Spacer(Modifier.width(ChatDimen.PendingGap))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (attachment.kind == MESSAGE_KIND_IMAGE) "图片" else attachment.name,
                fontSize = ChatDimen.PendingTitleSize,
                color = ChatBubbleText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "可在输入框补充说明，发送时一起发出去",
                fontSize = ChatDimen.PendingHintSize,
                color = ChatTimeText
            )
        }
        IconButton(onClick = onClear) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "移除附件",
                tint = ChatTimeText,
                modifier = Modifier.size(ChatDimen.InputIconSize)
            )
        }
    }
}

/** 输入框上方的引用条：显示被引用的消息，发送后自动消失 */
@Composable
private fun QuoteBar(quote: QuotedMessage, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ChatPageBackground)
            .padding(horizontal = ChatDimen.PendingPadH, vertical = ChatDimen.PendingPadV),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "引用 ${quote.sender}",
                fontSize = ChatDimen.PendingHintSize,
                color = ChatSendGreen
            )
            Text(
                text = quote.text,
                fontSize = ChatDimen.PendingHintSize,
                color = ChatTimeText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onClear) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "取消引用",
                tint = ChatTimeText,
                modifier = Modifier.size(ChatDimen.InputIconSize)
            )
        }
    }
}

/** 长按消息的菜单：复制、引用 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageActionSheet(
    canCopy: Boolean,
    onCopy: () -> Unit,
    onQuote: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = "消息",
                fontSize = ChatDimen.BarTitleSize,
                color = ChatBubbleText,
                modifier = Modifier.padding(
                    horizontal = ChatDimen.SectionPadH,
                    vertical = ChatDimen.BubblePadV
                )
            )
            if (canCopy) {
                MessageActionItem("复制", onCopy)
                HorizontalDivider(thickness = 1.dp, color = ChatBarDivider)
            }
            MessageActionItem("引用", onQuote)
            Spacer(Modifier.height(ChatDimen.PanelRowGap))
        }
    }
}

@Composable
private fun MessageActionItem(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = ChatDimen.BubbleTextSize,
        color = ChatBubbleText,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = ChatDimen.SectionPadH, vertical = ChatDimen.BubblePadV + 4.dp)
    )
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    hasAttachment: Boolean,
    recording: Boolean,
    recognizing: Boolean,
    speaking: Boolean,
    onSend: () -> Unit,
    onMicStart: () -> Unit,
    onMicStop: () -> Unit,
    onMicCancel: () -> Unit,
    onEmoji: () -> Unit,
    onTypingFocus: () -> Unit,
    voiceMode: Boolean,
    onVoiceModeChange: (Boolean) -> Unit,
    onRecordingCancelChange: (Boolean) -> Unit,
    onPlus: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    Surface(color = Color.White) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = ChatBarDivider)
            if (recording || recognizing || speaking) {
                Text(
                    text = when {
                        recording -> "正在聆听…松开发送"
                        recognizing -> "正在识别…"
                        else -> "正在朗读…"
                    },
                    fontSize = ChatDimen.StatusTextSize,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(
                        horizontal = ChatDimen.SectionPadH,
                        vertical = ChatDimen.GapSameSpeaker
                    )
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = ChatDimen.InputBarPadH,
                        vertical = ChatDimen.InputBarPadV
                    ),
                verticalAlignment = Alignment.Bottom
            ) {
                RoundBarButton(active = recording) {
                    Box(
                        modifier = Modifier
                            .size(ChatDimen.InputButton)
                            .clickable {
                                if (recording || recognizing) return@clickable
                                if (!voiceMode) focusManager.clearFocus()
                                onVoiceModeChange(!voiceMode)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (voiceMode) Icons.Filled.Keyboard else Icons.Filled.Mic,
                            contentDescription = if (voiceMode) "切换到键盘" else "切换到语音",
                            tint = if (recording) MaterialTheme.colorScheme.primary else ChatBubbleText,
                            modifier = Modifier.size(ChatDimen.InputIconSize)
                        )
                    }
                }
                Spacer(Modifier.width(ChatDimen.InputGap))
                if (voiceMode) {
                    HoldToTalkBar(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ChatDimen.InputFieldMinHeight),
                        disabled = sending || recognizing,
                        onStart = onMicStart,
                        onCancelStateChange = onRecordingCancelChange,
                        onFinish = onMicStop,
                        onCancel = onMicCancel
                    )
                } else {
                TextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = ChatDimen.InputFieldMinHeight)
                        .onFocusChanged { if (it.isFocused) onTypingFocus() },
                    placeholder = {
                        Text("说点什么…", color = ChatTimeText, fontSize = ChatDimen.InputTextSize)
                    },
                    textStyle = TextStyle(fontSize = ChatDimen.InputTextSize),
                    maxLines = ChatDimen.InputFieldMaxLines,
                    shape = RoundedCornerShape(ChatDimen.InputFieldRadius),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = ChatInputField,
                        unfocusedContainerColor = ChatInputField,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (value.isNotBlank() || hasAttachment) onSend() })
                )
                }
                Spacer(Modifier.width(ChatDimen.InputGap))
                if ((value.isNotBlank() || hasAttachment) && !sending) {
                    Box(
                        modifier = Modifier
                            .size(ChatDimen.InputButton)
                            .clip(CircleShape)
                            .background(ChatSendGreen)
                            .clickable { onSend() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Send,
                            contentDescription = "发送",
                            tint = Color.White,
                            modifier = Modifier.size(ChatDimen.InputIconSize)
                        )
                    }
                } else {
                    RoundBarButton(onClick = onEmoji) {
                        Icon(
                            Icons.Filled.EmojiEmotions,
                            contentDescription = "表情",
                            tint = ChatBubbleText,
                            modifier = Modifier.size(ChatDimen.InputIconSize)
                        )
                    }
                }
                Spacer(Modifier.width(ChatDimen.InputGap))
                RoundBarButton(onClick = onPlus) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "更多功能",
                        tint = ChatBubbleText,
                        modifier = Modifier.size(ChatDimen.InputIconSize)
                    )
                }
            }
        }
    }
}

/** 语音模式下的长条：按住录音，左滑取消，松手直接转文字发送 */
@Composable
private fun HoldToTalkBar(
    modifier: Modifier = Modifier,
    disabled: Boolean = false,
    onStart: () -> Unit,
    onCancelStateChange: (Boolean) -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit
) {
    val cancelThreshold = with(LocalDensity.current) { 90.dp.toPx() }
    val restoreThreshold = cancelThreshold * 0.6f
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(ChatDimen.InputFieldRadius))
            .background(ChatInputField)
            .pointerInput(disabled) {
                if (disabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onStart()
                    var canceled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val dy = change.position.y - down.position.y
                        // 上滑进入红区才取消；滑回来就恢复发送，不会因为手抖误取消
                        val shouldCancel = if (canceled) dy < -restoreThreshold else dy < -cancelThreshold
                        if (shouldCancel != canceled) {
                            canceled = shouldCancel
                            onCancelStateChange(canceled)
                        }
                        change.consume()
                    }
                    onCancelStateChange(false)
                    if (canceled) onCancel() else onFinish()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("按住 说话", fontSize = ChatDimen.InputTextSize, color = ChatBubbleText)
    }
}

/** 录音浮层：微信式绿色语音气泡（带小尾巴）+ 实时声纹，滑进取消区时变红 */
@Composable
private fun RecordingOverlay(canceled: Boolean, level: Float) {
    val bubbleColor = if (canceled) ErrorRed else ChatSendGreen
    val waveColor = if (canceled) Color.White else Color(0xFF2C2A27)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .width(ChatDimen.RecordBubbleWidth)
                    .height(ChatDimen.RecordBubbleHeight)
                    .clip(RoundedCornerShape(ChatDimen.RecordBubbleRadius))
                    .background(bubbleColor),
                contentAlignment = Alignment.Center
            ) {
                VoiceWaveform(level = level, color = waveColor)
            }
            Canvas(
                modifier = Modifier
                    .width(ChatDimen.RecordTailWidth)
                    .height(ChatDimen.RecordTailHeight)
            ) {
                val tail = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width / 2f, size.height)
                    close()
                }
                drawPath(tail, bubbleColor)
            }
            Spacer(Modifier.height(ChatDimen.RecordTextGap))
            Text(
                text = if (canceled) "松开 取消" else "松手 发语音",
                color = Color.White,
                fontSize = ChatDimen.InputTextSize
            )
        }
    }
}

/** 声纹：历史音量从右往左推进，说话大声就跳得高，安静时只剩细线 */
@Composable
private fun VoiceWaveform(level: Float, color: Color) {
    val currentLevel by rememberUpdatedState(level)
    val bars by produceState(initialValue = List<Float>(ChatDimen.RecordWaveBars) { 0f }) {
        val history = FloatArray(ChatDimen.RecordWaveBars)
        while (true) {
            kotlinx.coroutines.delay(45)
            for (i in 0 until history.lastIndex) history[i] = history[i + 1]
            // 起音立刻跟上，收音缓慢回落，波形才不会一格一格地闪
            history[history.lastIndex] = maxOf(
                currentLevel.coerceIn(0f, 1f),
                history[history.lastIndex - 1] * 0.8f
            )
            value = history.toList()
        }
    }
    Canvas(
        modifier = Modifier
            .width(ChatDimen.RecordWaveWidth)
            .height(ChatDimen.RecordWaveHeight)
    ) {
        val period = size.width / ChatDimen.RecordWaveBars
        val barWidth = period * 0.62f
        bars.forEachIndexed { index, sample ->
            val barHeight = (0.1f + 0.9f * sample) * size.height
            drawRoundRect(
                color = color,
                topLeft = Offset(
                    index * period + (period - barWidth) / 2f,
                    (size.height - barHeight) / 2f
                ),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}

/** 输入栏上的圆形按钮：白底 + 深色线框图标，按下态由 [active] 控制 */
@Composable
private fun RoundBarButton(
    active: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(ChatDimen.InputButton)
            .clip(CircleShape)
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.White)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

private fun needTimeDivider(prev: ChatMessage?, current: ChatMessage): Boolean {
    if (prev == null) return true
    if (current.timestamp - prev.timestamp > ChatDimen.TimeGapMs) return true
    val a = Calendar.getInstance().apply { timeInMillis = prev.timestamp }
    val b = Calendar.getInstance().apply { timeInMillis = current.timestamp }
    return a.get(Calendar.YEAR) != b.get(Calendar.YEAR) ||
        a.get(Calendar.DAY_OF_YEAR) != b.get(Calendar.DAY_OF_YEAR)
}

private fun formatTimeDivider(timestamp: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay) "HH:mm" else "M月d日 HH:mm"
    return SimpleDateFormat(pattern, Locale.CHINA).format(Date(timestamp))
}

private fun formatFileSize(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.CHINA, "%.1f KB", bytes / 1024f)
    else -> String.format(Locale.CHINA, "%.1f MB", bytes / 1024f / 1024f)
}
