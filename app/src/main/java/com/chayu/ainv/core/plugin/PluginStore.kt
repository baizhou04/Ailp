package com.chayu.ainv.core.plugin

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** 已安装插件：清单 + 启停状态 + 落盘目录 */
data class InstalledPlugin(
    val manifest: PluginManifest,
    val enabled: Boolean,
    val installedAt: Long,
    val dir: File
)

@Serializable
private data class PluginState(
    val enabled: Boolean = true,
    val installedAt: Long = 0L
)

/**
 * 插件安装目录管理：导入 zip、扫描已安装插件、卸载、启停。
 * 插件包里有清单与 classes.dex，代码由 [PluginRuntime] 动态加载。
 */
class PluginStore private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private val rootDir: File
        get() = File(appContext.filesDir, PLUGINS_DIR)

    fun listInstalled(): List<InstalledPlugin> {
        val root = rootDir
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { load(it) }
            .sortedBy { it.installedAt }
    }

    fun find(id: String): InstalledPlugin? = listInstalled().firstOrNull { it.manifest.id == id }

    /** 导入插件包；已安装同 id 视为升级，保留原有启停状态 */
    suspend fun install(input: InputStream): Result<InstalledPlugin> = withContext(Dispatchers.IO) {
        runCatching {
            val staging = File(appContext.cacheDir, "plugin-${System.currentTimeMillis()}")
            try {
                extract(input, staging)
                val packageFile = findPackageJson(staging)
                    ?: throw IOException("插件包里没有 package.json")
                val contentRoot = packageFile.parentFile ?: throw IOException("插件包结构异常")
                val manifest = when (val parsed = parsePluginManifest(packageFile.readText())) {
                    is PluginParseResult.Ok -> parsed.manifest
                    is PluginParseResult.Failed -> throw IOException(parsed.message)
                }
                if (!File(contentRoot, manifest.main).isFile) {
                    throw IOException("插件包里没有 ${manifest.main}")
                }

                val existing = listInstalled()
                val previous = existing.firstOrNull { it.manifest.id == manifest.id }

                val target = File(rootDir, manifest.id)
                if (target.exists()) {
                    PluginRuntime.disable(manifest.id)
                    target.deleteRecursively()
                }
                target.mkdirs()
                copyTree(contentRoot, target)

                val installedAt = previous?.installedAt ?: System.currentTimeMillis()
                val enabled = previous?.enabled ?: true
                writeState(target, PluginState(enabled = enabled, installedAt = installedAt))

                val installed = InstalledPlugin(
                    manifest = manifest,
                    enabled = enabled,
                    installedAt = installedAt,
                    dir = target
                )
                migrateLegacyConfig(manifest.id)
                if (enabled) {
                    runCatching { PluginRuntime.enable(appContext, installed) }
                }
                installed
            } finally {
                runCatching { staging.deleteRecursively() }
            }
        }
    }

    /** 卸载插件包；[clearData] 为 true 时一并清除插件配置 */
    suspend fun uninstall(id: String, clearData: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val installed = find(id) ?: throw IOException("插件未安装")
            runCatching { PluginRuntime.disable(id) }
            if (clearData) clearPluginData(id)
            if (!installed.dir.deleteRecursively()) throw IOException("删除插件目录失败")
            Unit
        }
    }

    suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val installed = find(id) ?: throw IOException("插件未安装")
            if (enabled) PluginRuntime.enable(appContext, installed) else PluginRuntime.disable(id)
            writeState(installed.dir, PluginState(enabled = enabled, installedAt = installed.installedAt))
            Unit
        }
    }

    /** 只清除插件配置与数据，保留插件包本身 */
    suspend fun clearData(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            find(id) ?: throw IOException("插件未安装")
            clearPluginData(id)
            Unit
        }
    }

    /** 旧版本把 QQ 配置存在 AppSettings 里，首次安装插件时搬一次，避免重新填 AppID */
    private suspend fun migrateLegacyConfig(id: String) {
        if (id != "qqbot") return
        val prefs = appContext.getSharedPreferences("plugin_config_$id", Context.MODE_PRIVATE)
        if (prefs.getString("appId", "").orEmpty().isNotEmpty()) return
        val settings = runCatching { com.chayu.ainv.data.SettingsRepository(appContext).settings.first() }
            .getOrNull() ?: return
        if (settings.qqBotAppId.isBlank()) return
        prefs.edit()
            .putString("appId", settings.qqBotAppId)
            .putString("appSecret", settings.qqBotAppSecret)
            .putBoolean("replyAll", settings.qqBotReplyAll)
            .apply()
    }

    private fun clearPrefs(id: String) {
        appContext.getSharedPreferences("plugin_config_$id", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    /** 配置与插件专属数据目录一起清，避免情绪状态这类数据被当成配置遗迹 */
    private fun clearPluginData(id: String) {
        clearPrefs(id)
        runCatching { File(appContext.filesDir, "plugin-data/$id").deleteRecursively() }
    }

    private fun load(dir: File): InstalledPlugin? {
        val packageFile = File(dir, PACKAGE_FILE).takeIf { it.isFile } ?: return null
        val manifest = when (val parsed = parsePluginManifest(packageFile.readText())) {
            is PluginParseResult.Ok -> parsed.manifest
            is PluginParseResult.Failed -> return null
        }
        val state = readState(dir)
        return InstalledPlugin(
            manifest = manifest,
            enabled = state.enabled,
            installedAt = state.installedAt,
            dir = dir
        )
    }

    private fun readState(dir: File): PluginState = runCatching {
        json.decodeFromString<PluginState>(File(dir, STATE_FILE).readText())
    }.getOrDefault(PluginState())

    private fun writeState(dir: File, state: PluginState) {
        File(dir, STATE_FILE).writeText(json.encodeToString(state))
    }

    private fun extract(input: InputStream, target: File) {
        target.mkdirs()
        var total = 0L
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                if (name.isBlank() || name.startsWith("/") || name.contains("..")) {
                    throw IOException("插件包里有非法路径：$name")
                }
                if (entry.isDirectory) {
                    File(target, name).mkdirs()
                    zip.closeEntry()
                    continue
                }
                val out = File(target, name)
                out.parentFile?.mkdirs()
                var size = 0L
                out.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read <= 0) break
                        size += read
                        total += read
                        if (size > MAX_FILE_BYTES || total > MAX_TOTAL_BYTES) {
                            throw IOException("插件包过大")
                        }
                        output.write(buffer, 0, read)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun findPackageJson(root: File): File? {
        val direct = File(root, PACKAGE_FILE)
        if (direct.isFile) return direct
        return root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { File(it, PACKAGE_FILE).takeIf { f -> f.isFile } }
            .firstOrNull()
    }

    private fun copyTree(from: File, to: File) {
        from.listFiles().orEmpty().forEach { file ->
            val dest = File(to, file.name)
            if (file.isDirectory) {
                dest.mkdirs()
                copyTree(file, dest)
            } else {
                file.copyTo(dest, overwrite = true)
            }
        }
    }

    companion object {
        private const val PLUGINS_DIR = "plugins"
        private const val PACKAGE_FILE = "package.json"
        private const val STATE_FILE = ".state.json"

        private const val MAX_FILE_BYTES = 16L * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024

        @Volatile
        private var instance: PluginStore? = null

        fun get(context: Context): PluginStore =
            instance ?: synchronized(this) {
                instance ?: PluginStore(context).also { instance = it }
            }
    }
}
