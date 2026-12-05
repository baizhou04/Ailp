package com.chayu.ainv.data

import android.content.Context
import com.chayu.ainv.BuildConfig
import com.chayu.ainv.data.memory.MemoryDatabase
import com.chayu.ainv.data.memory.MemoryStore
import com.chayu.ainv.data.model.AppSettings
import com.chayu.ainv.data.model.Conversation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 整包备份与恢复：设置、人格档案、供应商、会话、记忆库、待总结队列、插件包与插件数据、
 * 插件配置、头像与聊天媒体。
 * 不直接拷 DataStore 的 pb，设置始终按 [AppSettings] JSON 读写，换设备后字段迁移由模型默认值兜底。
 */
object BackupManager {

    data class BackupSummary(
        val conversations: Int = 0,
        val memories: Int = 0,
        val mediaFiles: Int = 0,
        val hasPersona: Boolean = false,
        val pluginDataFiles: Int = 0,
        val pluginConfigFiles: Int = 0,
        val exportedAt: Long = 0L
    )

    @Serializable
    private data class BackupManifest(
        val format: Int? = null,
        val appVersion: String = "",
        val exportedAt: Long = 0L,
        val conversations: Int = 0,
        val memories: Int = 0,
        val mediaFiles: Int = 0,
        val hasPersona: Boolean = false,
        val pluginDataFiles: Int = 0,
        val pluginConfigFiles: Int = 0
    )

    private const val FORMAT = 2
    private const val MANIFEST = "manifest.json"
    private const val SETTINGS_ENTRY = "data/settings.json"
    private const val DB_ENTRY = "data/memory.db"
    private const val PERSONA_ENTRY = "data/persona.json"
    private const val PERSONA_FILE = "persona/profile.json"
    private const val CONVERSATIONS = "conversations.json"
    private const val PROVIDERS = "providers.json"
    private const val PENDING = "memories_pending.json"
    private const val AVATARS_DIR = "avatars"
    private const val MEDIA_DIR = "chat_media"
    private const val PLUGINS_DIR = "plugins"
    private const val PLUGIN_DATA_DIR = "plugin-data"
    private const val PREFS_DIR = "shared_prefs"
    private const val PLUGIN_PREFS_PREFIX = "plugin_config_"
    private val MEDIA_DIRS = listOf(AVATARS_DIR, MEDIA_DIR)

    private const val MSG_NOT_BACKUP = "不是有效的茶余闲谈备份"
    private const val MSG_TOO_NEW = "备份版本过高，请升级应用"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun export(context: Context, out: OutputStream): Result<BackupSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val filesDir = context.filesDir
                val workDir = File(context.cacheDir, "backup-${System.currentTimeMillis()}")
                try {
                    val settings = SettingsRepository(context).settings.first()
                    val conversations = readConversations(File(filesDir, CONVERSATIONS))
                    val media = collectMedia(filesDir)
                    val plugins = collectTree(filesDir, PLUGINS_DIR)
                    val pluginData = collectTree(filesDir, PLUGIN_DATA_DIR)
                    val pluginConfigs = collectPluginConfigs(context)
                    val personaFile = File(filesDir, PERSONA_FILE)
                    val hasPersona = personaFile.isFile
                    val store = MemoryStore.get(context)
                    val counted = store.memoriesCount()
                    val snapshot = File(workDir, "memory.db")
                    val hasDb = store.snapshotTo(snapshot)
                    val summary = BackupSummary(
                        conversations = conversations.size,
                        memories = if (hasDb) counted else 0,
                        mediaFiles = media.size,
                        hasPersona = hasPersona,
                        pluginDataFiles = pluginData.size,
                        pluginConfigFiles = pluginConfigs.size,
                        exportedAt = System.currentTimeMillis()
                    )
                    val manifest = BackupManifest(
                        format = FORMAT,
                        appVersion = BuildConfig.VERSION_NAME,
                        exportedAt = summary.exportedAt,
                        conversations = summary.conversations,
                        memories = summary.memories,
                        mediaFiles = summary.mediaFiles,
                        hasPersona = summary.hasPersona,
                        pluginDataFiles = summary.pluginDataFiles,
                        pluginConfigFiles = summary.pluginConfigFiles
                    )

                    ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                        zip.putBytes(MANIFEST, json.encodeToString(manifest).toByteArray())
                        zip.putBytes(SETTINGS_ENTRY, json.encodeToString(settings).toByteArray())
                        listOf(PROVIDERS, CONVERSATIONS, PENDING).forEach { name ->
                            val file = File(filesDir, name)
                            if (file.isFile) zip.putFile("data/$name", file)
                        }
                        if (hasDb) zip.putFile(DB_ENTRY, snapshot)
                        if (hasPersona) zip.putFile(PERSONA_ENTRY, personaFile)
                        plugins.forEach { (file, entry) -> zip.putFile(entry, file) }
                        pluginData.forEach { (file, entry) -> zip.putFile(entry, file) }
                        pluginConfigs.forEach { (file, entry) -> zip.putFile(entry, file) }
                        media.forEach { (file, entry) -> zip.putFile(entry, file) }
                        zip.finish()
                        zip.flush()
                    }
                    summary
                } finally {
                    runCatching { workDir.deleteRecursively() }
                }
            }.onFailure { if (it is CancellationException) throw it }
        }

    suspend fun import(context: Context, input: InputStream): Result<BackupSummary> =
        withContext(Dispatchers.IO) {
            val staging = File(context.cacheDir, "restore-${System.currentTimeMillis()}")
            try {
                Result.success(importFrom(context, input, staging))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { staging.deleteRecursively() }
            }
        }

    private suspend fun importFrom(context: Context, input: InputStream, staging: File): BackupSummary {
        val filesDir = context.filesDir
        staging.deleteRecursively()
        try {
            unzip(input, staging)
        } catch (e: Exception) {
            throw IllegalStateException("解压备份失败：${reason(e)}", e)
        }
        val manifest = readManifest(staging)
        val settings = parseSettings(staging)
        val restoredConversations = parseConversations(staging)
        restoreDatabase(context, staging)
        restoreDataFiles(filesDir, staging)
        skipLegacyMemoryMigration(context)
        val mediaFiles = restoreMedia(filesDir, staging)
        restorePlugins(filesDir, staging)
        if (settings != null) restoreSettings(context, filesDir, settings)
        val conversations = restoreConversations(filesDir, restoredConversations)
        val hasPersona = restorePersona(filesDir, staging)
        val pluginDataFiles = restorePluginData(filesDir, staging)
        val pluginConfigFiles = restorePluginConfigs(context, staging)
        val memories = MemoryStore.get(context).memoriesCount()
        return BackupSummary(
            conversations = conversations,
            memories = memories,
            mediaFiles = mediaFiles,
            hasPersona = hasPersona,
            pluginDataFiles = pluginDataFiles,
            pluginConfigFiles = pluginConfigFiles,
            exportedAt = manifest.exportedAt
        )
    }

    private fun readManifest(staging: File): BackupManifest {
        val file = File(staging, MANIFEST)
        if (!file.isFile) throw IllegalStateException(MSG_NOT_BACKUP)
        val manifest = try {
            json.decodeFromString<BackupManifest>(file.readText())
        } catch (e: Exception) {
            throw IllegalStateException(MSG_NOT_BACKUP, e)
        }
        val format = manifest.format ?: throw IllegalStateException(MSG_NOT_BACKUP)
        if (format > FORMAT) throw IllegalStateException(MSG_TOO_NEW)
        return manifest
    }

    private fun parseSettings(staging: File): AppSettings? {
        val source = File(staging, SETTINGS_ENTRY)
        if (!source.isFile) return null
        return try {
            json.decodeFromString<AppSettings>(source.readText())
        } catch (e: Exception) {
            throw IllegalStateException("解析备份设置失败：${reason(e)}", e)
        }
    }

    private fun parseConversations(staging: File): List<Conversation>? {
        val source = File(staging, "data/$CONVERSATIONS")
        if (!source.isFile) return null
        return try {
            json.decodeFromString<List<Conversation>>(source.readText())
        } catch (e: Exception) {
            throw IllegalStateException("解析备份会话失败：${reason(e)}", e)
        }
    }

    private fun restoreDatabase(context: Context, staging: File) {
        val filesDir = context.filesDir
        val source = File(staging, DB_ENTRY)
        try {
            MemoryStore.get(context).closeForRestore()
            listOf(
                MemoryDatabase.DB_NAME,
                "${MemoryDatabase.DB_NAME}-wal",
                "${MemoryDatabase.DB_NAME}-shm",
                "${MemoryDatabase.DB_NAME}-journal"
            ).forEach { name ->
                val file = File(filesDir, name)
                if (file.exists() && !file.delete()) throw IllegalStateException("删不掉 $name")
            }
            if (source.isFile) source.copyTo(File(filesDir, MemoryDatabase.DB_NAME), overwrite = true)
        } catch (e: Exception) {
            throw IllegalStateException("恢复记忆库失败：${reason(e)}", e)
        }
    }

    /** 包里的待总结队列是新结构，别让「旧 JSON 迁移」把它当遗留文件归档掉 */
    private fun skipLegacyMemoryMigration(context: Context) {
        runCatching {
            context.getSharedPreferences("memory_migrate", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("legacy_json_migrated", true)
                .apply()
        }
    }

    private fun restoreDataFiles(filesDir: File, staging: File) {
        try {
            listOf(CONVERSATIONS, PROVIDERS, PENDING).forEach { name ->
                val source = File(staging, "data/$name")
                if (source.isFile) copyAtomically(source, File(filesDir, name))
            }
        } catch (e: Exception) {
            throw IllegalStateException("恢复数据文件失败：${reason(e)}", e)
        }
    }

    private fun restoreMedia(filesDir: File, staging: File): Int {
        var count = 0
        try {
            MEDIA_DIRS.forEach { name ->
                val target = File(filesDir, name)
                if (target.exists()) target.deleteRecursively()
                target.mkdirs()
                val source = File(staging, "media/$name")
                if (!source.isDirectory) return@forEach
                forEachFile(source) { file ->
                    val relative = file.relativeTo(source).invariantSeparatorsPath
                    val dest = File(target, relative)
                    dest.parentFile?.mkdirs()
                    file.copyTo(dest, overwrite = true)
                    count++
                }
            }
        } catch (e: Exception) {
            throw IllegalStateException("恢复媒体文件失败：${reason(e)}", e)
        }
        return count
    }

    private suspend fun restoreSettings(context: Context, filesDir: File, settings: AppSettings) {
        try {
            SettingsRepository(context).save(fixSettings(settings, File(filesDir, AVATARS_DIR)))
        } catch (e: Exception) {
            throw IllegalStateException("恢复设置失败：${reason(e)}", e)
        }
    }

    private fun restoreConversations(filesDir: File, restored: List<Conversation>?): Int {
        val target = File(filesDir, CONVERSATIONS)
        if (restored == null && !target.isFile) return 0
        try {
            val mediaDir = File(filesDir, MEDIA_DIR)
            val list = restored ?: readConversations(target)
            val fixed = list.map { conversation ->
                conversation.copy(
                    messages = conversation.messages.map { message ->
                        message.copy(mediaPath = fixMediaPath(message.mediaPath, mediaDir))
                    }
                )
            }
            writeAtomically(target, json.encodeToString(fixed).toByteArray())
            return fixed.size
        } catch (e: Exception) {
            throw IllegalStateException("修正会话媒体路径失败：${reason(e)}", e)
        }
    }

    private fun fixSettings(settings: AppSettings, avatarDir: File): AppSettings {
        fun fix(path: String): String = fixAvatarPath(path, avatarDir)
        return settings.copy(
            avatarSelfPath = fix(settings.avatarSelfPath),
            avatarOtherPath = fix(settings.avatarOtherPath),
            avatarSelfHistory = settings.avatarSelfHistory.map { fix(it) }.filter { it.isNotBlank() },
            avatarOtherHistory = settings.avatarOtherHistory.map { fix(it) }.filter { it.isNotBlank() }
        )
    }

    private fun fixAvatarPath(path: String, avatarDir: File): String {
        if (path.isBlank()) return ""
        val file = File(path)
        if (file.isFile) return path
        val name = file.name
        if (name.isBlank()) return ""
        val candidate = File(avatarDir, name)
        return if (candidate.isFile) candidate.absolutePath else ""
    }

    private fun fixMediaPath(path: String, mediaDir: File): String {
        if (path.isBlank()) return path
        val file = File(path)
        if (file.isFile) return path
        val name = file.name
        if (name.isBlank()) return path
        val candidate = File(mediaDir, name)
        return if (candidate.isFile) candidate.absolutePath else path
    }

    private fun unzip(input: InputStream, dest: File) {
        dest.mkdirs()
        val root = dest.canonicalFile
        val rootPrefix = root.path + File.separator
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = entry.name.replace('\\', '/')
                if (path.isBlank()) {
                    zip.closeEntry()
                    continue
                }
                val target = File(root, path)
                if (path.startsWith("/") || path.split('/').contains("..") ||
                    !target.canonicalPath.startsWith(rootPrefix)
                ) {
                    throw IllegalArgumentException("备份包里存在非法路径：${entry.name}")
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output -> zip.copyTo(output) }
                }
                zip.closeEntry()
            }
        }
    }

    /** 整目录按相对路径平铺进 zip 条目，插件包和插件数据共用 */
    private fun collectTree(filesDir: File, dirName: String): List<Pair<File, String>> {
        val root = File(filesDir, dirName)
        val result = ArrayList<Pair<File, String>>()
        forEachFile(root) { file ->
            val relative = file.relativeTo(root).invariantSeparatorsPath
            result += file to "$dirName/$relative"
        }
        return result
    }

    /** 只认 plugin_config_*.xml，别的 shared_prefs 留给系统自己维护 */
    private fun collectPluginConfigs(context: Context): List<Pair<File, String>> {
        val root = File(context.applicationContext.dataDir, PREFS_DIR)
        if (!root.isDirectory) return emptyList()
        return root.listFiles().orEmpty()
            .filter { it.isFile && isPluginConfigPref(it.name) }
            .map { it to "$PREFS_DIR/${it.name}" }
    }

    private fun isPluginConfigPref(name: String): Boolean =
        name.startsWith(PLUGIN_PREFS_PREFIX) && name.endsWith(".xml")

    private fun restorePersona(filesDir: File, staging: File): Boolean {
        val source = File(staging, PERSONA_ENTRY)
        if (!source.isFile) return false
        try {
            val target = File(filesDir, PERSONA_FILE)
            target.parentFile?.mkdirs()
            copyAtomically(source, target)
            return true
        } catch (e: Exception) {
            throw IllegalStateException("恢复人格档案失败：${reason(e)}", e)
        }
    }

    /** 旧备份没有 plugin-data 条目，保留本机已有数据 */
    private fun restorePluginData(filesDir: File, staging: File): Int {
        val source = File(staging, PLUGIN_DATA_DIR)
        if (!source.isDirectory) return 0
        var count = 0
        try {
            val target = File(filesDir, PLUGIN_DATA_DIR)
            if (target.exists()) target.deleteRecursively()
            target.mkdirs()
            forEachFile(source) { file ->
                val relative = file.relativeTo(source).invariantSeparatorsPath
                val dest = File(target, relative)
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
                count++
            }
        } catch (e: Exception) {
            throw IllegalStateException("恢复插件数据失败：${reason(e)}", e)
        }
        return count
    }

    /** 插件配置写到 dataDir/shared_prefs，进程内的旧实例靠导入后的自动重启丢掉 */
    private fun restorePluginConfigs(context: Context, staging: File): Int {
        val source = File(staging, PREFS_DIR)
        if (!source.isDirectory) return 0
        var count = 0
        try {
            val target = File(context.applicationContext.dataDir, PREFS_DIR)
            target.mkdirs()
            source.listFiles().orEmpty().forEach { file ->
                if (!file.isFile || !isPluginConfigPref(file.name)) return@forEach
                copyAtomically(file, File(target, file.name))
                count++
            }
        } catch (e: Exception) {
            throw IllegalStateException("恢复插件配置失败：${reason(e)}", e)
        }
        return count
    }

    private fun restorePlugins(filesDir: File, staging: File) {
        try {
            val source = File(staging, PLUGINS_DIR)
            val target = File(filesDir, PLUGINS_DIR)
            if (target.exists()) target.deleteRecursively()
            if (!source.isDirectory) return
            target.mkdirs()
            forEachFile(source) { file ->
                val relative = file.relativeTo(source).invariantSeparatorsPath
                val dest = File(target, relative)
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
            }
        } catch (e: Exception) {
            throw IllegalStateException("恢复插件失败：${reason(e)}", e)
        }
    }

    private fun collectMedia(filesDir: File): List<Pair<File, String>> {
        val result = ArrayList<Pair<File, String>>()
        MEDIA_DIRS.forEach { name ->
            val dir = File(filesDir, name)
            forEachFile(dir) { file ->
                val relative = file.relativeTo(dir).invariantSeparatorsPath
                result += file to "media/$name/$relative"
            }
        }
        return result
    }

    /** 递归遍历普通文件，跳过符号链接，避免跟到别处或兜圈 */
    private fun forEachFile(dir: File, action: (File) -> Unit) {
        if (!dir.isDirectory || isSymlink(dir)) return
        val children = dir.listFiles() ?: return
        children.forEach { child ->
            if (isSymlink(child)) return@forEach
            if (child.isDirectory) forEachFile(child, action) else if (child.isFile) action(child)
        }
    }

    private fun isSymlink(file: File): Boolean =
        runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)

    private fun readConversations(file: File): List<Conversation> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<Conversation>>(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun copyAtomically(source: File, target: File) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        source.inputStream().use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun ZipOutputStream.putBytes(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun ZipOutputStream.putFile(name: String, file: File) {
        val target = this
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(target) }
        closeEntry()
    }

    private fun reason(error: Throwable): String =
        error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
}
