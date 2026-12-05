package com.chayu.ainv.core.plugin

import android.content.Context
import android.util.Log
import com.chayu.plugin.api.AinvPlugin
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件运行时：用 DexClassLoader 从插件目录加载 classes.dex，实例化入口类并按生命周期调用。
 * 插件代码只存在于插件包里，卸载目录后不再加载。
 */
object PluginRuntime {

    private const val TAG = "AinvPlugin"

    private val loaded = ConcurrentHashMap<String, LoadedPlugin>()

    class LoadedPlugin(
        val installed: InstalledPlugin,
        val plugin: AinvPlugin,
        val host: PluginHostImpl,
        val loader: DexClassLoader
    )

    fun log(message: String) {
        Log.i(TAG, message)
    }

    fun isLoaded(id: String): Boolean = loaded.containsKey(id)

    /** 读插件自带的面板数据，未加载或插件没注册时返回 null */
    fun panel(id: String): com.chayu.plugin.api.PluginPanel? =
        com.chayu.plugin.api.PluginRegistry.panel(id)

    /** 应用启动时把已启用的插件全部拉起来 */
    suspend fun startEnabled(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        PluginStore.get(app).listInstalled()
            .filter { it.enabled }
            .forEach { installed ->
                runCatching { enable(app, installed) }
                    .onFailure { Log.w(TAG, "启动插件 ${installed.manifest.id} 失败", it) }
            }
    }

    suspend fun enable(context: Context, installed: InstalledPlugin) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val entry = loaded[installed.manifest.id] ?: load(app, installed).getOrThrow()
        entry.plugin.onEnable()
    }

    fun disable(id: String) {
        val entry = loaded[id] ?: return
        runCatching { entry.plugin.onDisable() }
            .onFailure { Log.w(TAG, "停用插件 $id 失败", it) }
        unload(id)
    }

    fun unload(id: String) {
        val entry = loaded.remove(id) ?: return
        runCatching { entry.plugin.onDestroy() }
        runCatching { entry.host.destroy() }
    }

    fun unloadAll() {
        loaded.keys.toList().forEach { unload(it) }
    }

    suspend fun load(context: Context, installed: InstalledPlugin): Result<LoadedPlugin> =
        withContext(Dispatchers.IO) {
            loaded[installed.manifest.id]?.let { return@withContext Result.success(it) }
            runCatching {
                val app = context.applicationContext
                val dexFile = File(installed.dir, installed.manifest.main)
                if (!dexFile.isFile) throw IllegalStateException("插件包缺少 ${installed.manifest.main}")
                // Android 10+ 拒绝加载可写的 dex 文件
                if (!dexFile.setReadOnly()) {
                    throw IllegalStateException("无法把插件 dex 设为只读")
                }
                val optimized = File(app.codeCacheDir, "plugins/${installed.manifest.id}").apply { mkdirs() }
                val loader = DexClassLoader(
                    dexFile.absolutePath,
                    optimized.absolutePath,
                    null,
                    app.classLoader
                )
                val clazz = loader.loadClass(installed.manifest.entry)
                val plugin = clazz.getDeclaredConstructor().newInstance() as? AinvPlugin
                    ?: throw IllegalStateException("${installed.manifest.entry} 没有实现 AinvPlugin")
                val host = PluginHostImpl(app, installed.manifest.id, installed.manifest.displayName)
                host.warmUp()
                plugin.onCreate(host)
                val entry = LoadedPlugin(installed, plugin, host, loader)
                loaded[installed.manifest.id] = entry
                log("已加载插件 ${installed.manifest.id} ${installed.manifest.version}")
                entry
            }
        }
}
