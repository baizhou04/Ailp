package com.chayu.ainv.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 采样解码本地图片：先用 inJustDecodeBounds 量尺寸再按 targetPx 逐级减半，
 * 避免聊天里的大图直接整张进内存。
 */
fun decodeSampled(path: String, targetPx: Int): Bitmap? {
    if (path.isBlank()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx || bounds.outHeight / (sample * 2) >= targetPx) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching { BitmapFactory.decodeFile(path, options) }.getOrNull()
}

/** 头像、缩略图、预览图都从这里取，解码在 IO 线程，路径变化时自动重新解码 */
@Composable
fun rememberLocalImage(path: String, targetPx: Int): State<ImageBitmap?> =
    produceState<ImageBitmap?>(null, path, targetPx) {
        value = withContext(Dispatchers.IO) {
            decodeSampled(path, targetPx)?.asImageBitmap()
        }
    }

/** 文件消息要显示大小，stat 也算 IO，不能在组合里做 */
@Composable
fun rememberFileSize(path: String): State<Long> =
    produceState<Long>(0L, path) {
        value = withContext(Dispatchers.IO) {
            runCatching { File(path).length() }.getOrDefault(0L)
        }
    }
