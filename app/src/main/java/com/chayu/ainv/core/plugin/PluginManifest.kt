package com.chayu.ainv.core.plugin

import com.chayu.ainv.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 插件包清单：功能代码在包内的 classes.dex 里，由宿主动态加载，
 * 清单只描述入口、版本与给宿主渲染的配置表单。
 */
data class PluginManifest(
    val id: String,
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val author: String,
    val license: String,
    val keywords: List<String>,
    /** 包内 dex 文件名，默认 classes.dex */
    val main: String,
    /** 入口类全名，实现 com.chayu.plugin.api.AinvPlugin */
    val entry: String,
    val minAppVersion: String,
    val settings: List<PluginSettingField>,
    /** 插件声明的一次性动作，宿主在详情页渲染成按钮 */
    val actions: List<PluginAction>
)

/**
 * 插件动作：需录音的动作（seconds > 0）由宿主录满指定秒数后交给插件，
 * 不需要音频的 seconds 为 0。
 */
data class PluginAction(
    val id: String,
    val label: String,
    val hint: String = "",
    val seconds: Int = 0,
    /** 是否允许从文件管理器选一段音频（宿主会统一转成 WAV 再交给插件） */
    val audioFile: Boolean = false
)

data class PluginSettingField(
    val key: String,
    val label: String,
    /** text / secret / textarea / switch / number / select / multiselect */
    val type: String,
    val placeholder: String = "",
    val hint: String = "",
    /** 首次安装时的默认值，统一用字符串表达，按 type 解析 */
    val defaultValue: String = "",
    /** select / multiselect 的候选项 */
    val options: List<PluginSettingOption> = emptyList(),
    /** number 的取值范围 */
    val min: Double? = null,
    val max: Double? = null,
    /** 设置页里的分组标题，同一标题的字段归在一张卡片 */
    val group: String = "",
    /** hidden 的字段只存值，不在设置页展示 */
    val hidden: Boolean = false,
    /** 仅当同批设置里 [showWhenKey] 的当前值等于 [showWhenValue] 时才展示 */
    val showWhenKey: String = "",
    val showWhenValue: String = "",
    /** 候选项由插件实时拉取（选中时先加载，失败回退到 options） */
    val remote: Boolean = false
)

data class PluginSettingOption(val value: String, val label: String)

sealed interface PluginParseResult {
    data class Ok(val manifest: PluginManifest) : PluginParseResult
    data class Failed(val message: String) : PluginParseResult
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

fun parsePluginManifest(text: String, appVersion: String = BuildConfig.VERSION_NAME): PluginParseResult {
    val root = runCatching { json.parseToJsonElement(text).jsonObject }
        .getOrElse { return PluginParseResult.Failed("package.json 不是合法的 JSON") }

    val name = root.str("name").trim()
    if (name.isEmpty()) return PluginParseResult.Failed("package.json 缺少 name")

    val chayu = root["chayu"] as? JsonObject
    val entry = chayu?.str("entry").orEmpty().trim()
    if (entry.isEmpty()) return PluginParseResult.Failed("package.json 缺少 chayu.entry（插件入口类）")

    val minAppVersion = chayu?.str("minAppVersion").orEmpty().trim()
    if (minAppVersion.isNotEmpty() && compareVersion(appVersion, minAppVersion) < 0) {
        return PluginParseResult.Failed("需要 App $minAppVersion 或更高版本（当前 $appVersion）")
    }

    return PluginParseResult.Ok(
        PluginManifest(
            id = sanitizePluginId(name),
            name = name,
            displayName = root.str("displayName").trim().ifBlank { name },
            version = root.str("version").trim().ifBlank { "0.0.0" },
            description = root.str("description").trim(),
            author = root.str("author").trim(),
            license = root.str("license").trim(),
            keywords = root["keywords"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { k -> k.isNotBlank() } }
                .orEmpty(),
            main = root.str("main").trim().ifBlank { "classes.dex" },
            entry = entry,
            minAppVersion = minAppVersion,
            settings = parseSettings(chayu?.get("settings")),
            actions = parseActions(chayu?.get("actions"))
        )
    )
}

private fun parseSettings(element: kotlinx.serialization.json.JsonElement?): List<PluginSettingField> {
    if (element !is JsonArray) return emptyList()
    return element.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        val key = obj.str("key").trim()
        if (key.isEmpty()) return@mapNotNull null
        PluginSettingField(
            key = key,
            label = obj.str("label").trim().ifBlank { key },
            type = obj.str("type").trim().ifBlank { "text" },
            placeholder = obj.str("placeholder").trim(),
            hint = obj.str("hint").trim(),
            defaultValue = obj.str("default").trim(),
            options = parseOptions(obj["options"]),
            min = obj.str("min").trim().toDoubleOrNull(),
            max = obj.str("max").trim().toDoubleOrNull(),
            group = obj.str("group").trim(),
            hidden = obj.str("type").trim() == "hidden",
            showWhenKey = (obj["showWhen"] as? JsonObject)?.str("key").orEmpty().trim(),
            showWhenValue = (obj["showWhen"] as? JsonObject)?.str("value").orEmpty().trim(),
            remote = obj.str("remote").trim().toBoolean()
        )
    }
}

private fun parseActions(element: kotlinx.serialization.json.JsonElement?): List<PluginAction> {
    if (element !is JsonArray) return emptyList()
    return element.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        val id = obj.str("id").trim()
        if (id.isEmpty()) return@mapNotNull null
        PluginAction(
            id = id,
            label = obj.str("label").trim().ifBlank { id },
            hint = obj.str("hint").trim(),
            seconds = obj.str("seconds").trim().toIntOrNull()?.coerceIn(0, 60) ?: 0,
            audioFile = obj.str("audioFile").trim().toBoolean()
        )
    }
}

private fun parseOptions(element: kotlinx.serialization.json.JsonElement?): List<PluginSettingOption> {    if (element !is JsonArray) return emptyList()
    return element.mapNotNull { item ->
        when (item) {
            is JsonObject -> {
                val value = item.str("value").trim()
                if (value.isEmpty()) null else PluginSettingOption(value, item.str("label").trim().ifBlank { value })
            }
            else -> item.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }
                ?.let { PluginSettingOption(it, it) }
        }
    }
}

fun sanitizePluginId(raw: String): String {
    val cleaned = raw.trim().lowercase().map { ch ->
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '-'
    }.joinToString("").trim('-', '.')
    return cleaned.ifBlank { "plugin" }
}

fun compareVersion(a: String, b: String): Int {
    val left = a.split('.')
    val right = b.split('.')
    for (i in 0 until maxOf(left.size, right.size)) {
        val x = left.getOrNull(i).orEmpty().substringBefore('-')
        val y = right.getOrNull(i).orEmpty().substringBefore('-')
        val xn = x.toIntOrNull()
        val yn = y.toIntOrNull()
        val cmp = if (xn != null && yn != null) xn.compareTo(yn) else x.compareTo(y)
        if (cmp != 0) return cmp
    }
    return 0
}

private fun JsonObject.str(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
