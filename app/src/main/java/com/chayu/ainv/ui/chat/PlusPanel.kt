package com.chayu.ainv.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Redeem
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chayu.ainv.ui.theme.ChatPanelIcon
import com.chayu.ainv.ui.theme.ChatPanelLabel

private class PanelEntry(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

/**
 * 输入栏 + 号面板：图标方块 + 文字，四列网格。
 * 高度由调用方传入（与键盘等高），面板出现时占住键盘的位置，输入栏不会跳动。
 */
@Composable
internal fun PlusPanel(
    height: Dp,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    onVideoCall: () -> Unit,
    onVoiceCall: () -> Unit,
    onRedPacket: () -> Unit,
    onGift: () -> Unit,
    onTransfer: () -> Unit,
    onFile: () -> Unit
) {
    val entries = listOf(
        PanelEntry("相册", Icons.Filled.PhotoLibrary, onGallery),
        PanelEntry("拍摄", Icons.Filled.PhotoCamera, onCamera),
        PanelEntry("视频通话", Icons.Filled.Videocam, onVideoCall),
        PanelEntry("语音通话", Icons.Filled.Phone, onVoiceCall),
        PanelEntry("红包", Icons.Filled.Redeem, onRedPacket),
        PanelEntry("礼物", Icons.Filled.CardGiftcard, onGift),
        PanelEntry("转账", Icons.Filled.AccountBalanceWallet, onTransfer),
        PanelEntry("文件", Icons.Filled.Folder, onFile)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(Color.White)
            .navigationBarsPadding()
            .padding(horizontal = ChatDimen.PanelPadH, vertical = ChatDimen.PanelPadV),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        entries.chunked(ChatDimen.PanelColumns).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { entry ->
                    PanelCell(entry = entry, modifier = Modifier.weight(1f))
                }
                repeat(ChatDimen.PanelColumns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PanelCell(entry: PanelEntry, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clickable(onClick = entry.onClick)
            .padding(vertical = ChatDimen.PanelCellPadV),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(ChatDimen.PanelIconBox)
                .shadow(2.dp, RoundedCornerShape(ChatDimen.PanelIconRadius))
                .background(Color.White, RoundedCornerShape(ChatDimen.PanelIconRadius)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = entry.label,
                tint = ChatPanelIcon,
                modifier = Modifier.size(ChatDimen.PanelIconSize)
            )
        }
        Spacer(Modifier.height(ChatDimen.PanelLabelGap))
        Text(
            text = entry.label,
            fontSize = ChatDimen.PanelLabelSize,
            color = ChatPanelLabel
        )
    }
}
