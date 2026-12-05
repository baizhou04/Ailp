package com.chayu.plugin.fishheart

import kotlinx.serialization.json.Json
import java.io.File

/**
 * 状态落盘。写在插件的专属数据目录里，升级插件包不会清空；
 * 写盘用临时文件替换，并保留上一份备份，避免掉电或崩溃把整颗心写坏。
 */
class EmotionStore(dir: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val file = File(dir, "state.json")
    private val backup = File(dir, "state.bak.json")

    init {
        dir.mkdirs()
    }

    @Synchronized
    fun load(): EmotionState {
        read(file)?.let { return it }
        return read(backup) ?: EmotionState(lastTick = now())
    }

    @Synchronized
    fun save(state: EmotionState) {
        state.version = EmotionConst.STATE_VERSION
        val text = runCatching { json.encodeToString(EmotionState.serializer(), state) }.getOrNull() ?: return
        val tmp = File(file.parentFile, "state.json.tmp")
        runCatching {
            tmp.writeText(text)
            if (file.isFile && file.length() > 0) {
                file.copyTo(backup, overwrite = true)
            }
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    private fun read(source: File): EmotionState? {
        if (!source.isFile) return null
        val raw = runCatching { source.readText() }.getOrNull() ?: return null
        if (raw.isBlank()) return null
        return runCatching { json.decodeFromString(EmotionState.serializer(), raw) }.getOrNull()
    }

    private fun now(): Long = System.currentTimeMillis() / 1000
}
