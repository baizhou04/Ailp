package com.chayu.ainv.ui.chat

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 聊天页的尺寸、间距与字号，界面里不再直接写 dp/sp */
internal object ChatDimen {
    // 顶栏
    val BarHeight = 48.dp
    val BarSideButton = 40.dp
    val BarIconSize = 24.dp
    val BarTitleSize = 17.sp
    val BarSubtitleSize = 11.sp
    val BarPadH = 4.dp

    // 头像
    val AvatarSize = 44.dp
    val AvatarRadius = 6.dp
    val AvatarTextSize = 16.sp
    val AvatarImagePx = 132

    // 气泡
    val BubbleRadius = 8.dp
    val BubblePadH = 12.dp
    val BubblePadV = 10.dp
    val BubbleMaxWidth = 260.dp
    val BubbleTextSize = 16.sp
    val BubbleLineHeight = 23.sp
    val BubbleGap = 8.dp

    // 消息间距
    val GapSameSpeaker = 6.dp
    val GapOtherSpeaker = 14.dp
    val SectionPadH = 12.dp
    val SectionPadV = 12.dp

    // 时间分隔
    val TimeTextSize = 12.sp
    val TimePadTop = 10.dp
    val TimePadBottom = 8.dp

    // 图片与文件消息
    val ImageMaxWidth = 180.dp
    val ImageMaxHeight = 240.dp
    val ImageMinWidth = 80.dp
    val ImagePlaceholderWidth = 120.dp
    val ImagePlaceholderHeight = 90.dp
    val ImageRadius = 4.dp
    val ImageThumbPx = 540
    val ImagePreviewPx = 1440
    val FileIconSize = 34.dp
    val FileIconGap = 10.dp
    val FileNameMaxWidth = 170.dp
    val FileNameSize = 15.sp
    val FileMetaSize = 11.sp
    val FileMaxNameLines = 2

    // 语音消息条（高度略高于单行行高，保证可点）
    val VoiceBarMinWidth = 90.dp
    val VoiceBarMaxWidth = 220.dp
    val VoiceBarPerSecond = 2.5.dp
    val VoiceBarHeight = 24.dp
    val VoiceBarRadius = 16.dp
    val VoiceBarPadH = 12.dp
    val VoiceBarIconSize = 16.dp
    val VoiceBarIconGap = 6.dp
    val VoiceBarTextSize = 13.sp

    // 图片识图状态与预览里的证据面板
    val VisionStatusSize = 11.sp
    val VisionStatusGap = 4.dp
    val VisionStatusMaxLines = 2
    val ImageCaptionSize = 14.sp
    val ImageCaptionGap = 6.dp
    val VisionPanelPadH = 16.dp
    val VisionPanelPadV = 12.dp
    val VisionPanelMaxHeight = 240.dp
    val VisionPanelTitleSize = 13.sp
    val VisionPanelMetaSize = 12.sp
    val VisionPanelTextSize = 13.sp
    val VisionPanelTextLineHeight = 19.sp
    val VisionPanelGap = 8.dp
    val VisionPanelLabelGap = 3.dp
    val VisionPanelSectionGap = 10.dp

    // 输入栏
    val InputBarPadH = 8.dp
    val InputBarPadV = 8.dp
    val InputButton = 40.dp
    val InputIconSize = 24.dp
    val InputFieldRadius = 6.dp
    val InputFieldMinHeight = 40.dp
    val InputFieldMaxLines = 5
    val InputTextSize = 16.sp
    val InputGap = 8.dp
    val StatusTextSize = 11.sp

    // 发送前附件预选
    val PendingThumb = 52.dp
    val PendingThumbRadius = 8.dp
    val PendingTitleSize = 14.sp
    val PendingHintSize = 11.sp
    val PendingPadH = 12.dp
    val PendingPadV = 8.dp
    val PendingGap = 10.dp

    // 录音浮层
    val RecordBubbleWidth = 118.dp
    val RecordBubbleHeight = 54.dp
    val RecordBubbleRadius = 10.dp
    val RecordTailWidth = 15.dp
    val RecordTailHeight = 7.dp
    val RecordWaveWidth = 62.dp
    val RecordWaveHeight = 24.dp
    const val RecordWaveBars = 26
    val RecordTextGap = 12.dp

    // + 面板
    const val PanelColumns = 4
    val PanelIconBox = 52.dp
    val PanelIconRadius = 12.dp
    val PanelIconSize = 24.dp
    val PanelLabelSize = 12.sp
    val PanelLabelGap = 6.dp
    val PanelRowGap = 24.dp
    val PanelTopRadius = 16.dp
    val PanelPadH = 12.dp
    val PanelPadV = 20.dp
    val PanelCellPadV = 4.dp

    /** 相邻消息间隔超过它才插时间分隔 */
    const val TimeGapMs = 5 * 60 * 1000L
}
