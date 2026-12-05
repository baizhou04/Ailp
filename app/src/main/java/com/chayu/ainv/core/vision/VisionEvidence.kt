package com.chayu.ainv.core.vision

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

@Serializable
data class VisionEvidence(
    val summary: String = "",
    val ocr: VisionOcr = VisionOcr(),
    val layout: VisionLayout = VisionLayout(),
    val semantics: VisionSemantics = VisionSemantics(),
    val visual: VisionVisual = VisionVisual(),
    val uncertainty: List<String> = emptyList()
) {

    /**
     * 压成给纯文本模型看的紧凑证据块。
     * 总长截断到 [PROMPT_LIMIT]：证据只是补充上下文，太长会把聊天历史挤掉。
     */
    fun toPromptBlock(): String {
        val lines = buildList {
            add(HEADER)
            summary.trim().takeIf { it.isNotEmpty() }?.let { add("概述：$it") }

            val fullText = ocr.fullText.trim()
            if (fullText.isNotEmpty()) add("文字：" + clip(fullText, TEXT_LIMIT))

            val regions = layout.regions
                .sortedBy { it.readingOrder }
                .take(REGION_LIMIT)
                .mapNotNull { region ->
                    val text = clip(region.text.trim(), REGION_TEXT_LIMIT)
                    listOf(region.type.trim(), text).filter { it.isNotEmpty() }
                        .joinToString("｜").takeIf { it.isNotEmpty() }
                }
            if (regions.isNotEmpty()) add("版面：" + regions.joinToString("；"))

            val entities = semantics.entities
                .take(ENTITY_LIMIT)
                .mapNotNull { entity ->
                    val name = entity.name.trim()
                    if (name.isEmpty()) return@mapNotNull null
                    val type = entity.type.trim()
                    if (type.isEmpty()) name else "$name($type)"
                }
            if (entities.isNotEmpty()) add("实体：" + entities.joinToString("、"))

            val relations = semantics.relations
                .take(RELATION_LIMIT)
                .mapNotNull { relation ->
                    val subject = relation.subject.trim()
                    val objectText = relation.objectName.trim()
                    if (subject.isEmpty() && objectText.isEmpty()) return@mapNotNull null
                    "$subject -${relation.predicate.trim()}-> $objectText"
                }
            if (relations.isNotEmpty()) add("关系：" + relations.joinToString("；"))

            val uncertain = uncertainty.map { it.trim() }.filter { it.isNotEmpty() }.take(UNCERTAINTY_LIMIT)
            if (uncertain.isNotEmpty()) add("不确定：" + uncertain.joinToString("；"))
        }
        val block = lines.joinToString("\n")
        return if (block.length <= PROMPT_LIMIT) block else block.take(PROMPT_LIMIT - 1).trimEnd() + "…"
    }

    companion object {
        private const val HEADER = "[图片识别证据]"
        private const val PROMPT_LIMIT = 1500
        private const val TEXT_LIMIT = 600
        private const val REGION_LIMIT = 6
        private const val REGION_TEXT_LIMIT = 80
        private const val ENTITY_LIMIT = 8
        private const val RELATION_LIMIT = 5
        private const val UNCERTAINTY_LIMIT = 3

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /**
         * 只接受字段齐全的证据 JSON：缺任何一个必需字段都返回 null（判定为识别失败），
         * 不用默认值去猜模型到底给了什么。
         */
        fun parse(raw: String): VisionEvidence? {
            if (raw.isBlank()) return null
            // 模型有时会包一层 markdown 围栏，先去掉围栏再取首尾花括号
            val unfenced = raw.replace("```json", "").replace("```", "")
            val start = unfenced.indexOf('{')
            val end = unfenced.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val trimmed = unfenced.substring(start, end + 1)
            val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return null
            if (!hasRequiredFields(root)) return null
            return runCatching { json.decodeFromJsonElement(VisionEvidence.serializer(), root) }.getOrNull()
        }

        private fun hasRequiredFields(root: JsonObject): Boolean {
            if (!isString(root["summary"])) return false
            val ocr = root["ocr"] as? JsonObject ?: return false
            if (!isString(ocr["full_text"])) return false
            if (!isArray(ocr["lines"])) return false
            val layout = root["layout"] as? JsonObject ?: return false
            if (!isArray(layout["regions"])) return false
            val semantics = root["semantics"] as? JsonObject ?: return false
            if (!isArray(semantics["entities"])) return false
            return isArray(root["uncertainty"])
        }

        private fun isString(element: JsonElement?): Boolean =
            element is JsonPrimitive && element.isString

        private fun isArray(element: JsonElement?): Boolean = element is JsonArray

        private fun clip(text: String, limit: Int): String =
            if (text.length <= limit) text else text.take(limit) + "…"
    }
}

@Serializable
data class VisionOcr(
    @SerialName("full_text") val fullText: String = "",
    val lines: List<VisionLine> = emptyList()
)

@Serializable
data class VisionLine(
    val text: String = "",
    val language: String = ""
)

@Serializable
data class VisionLayout(
    val regions: List<VisionRegion> = emptyList()
)

@Serializable
data class VisionRegion(
    val type: String = "",
    @SerialName("reading_order") val readingOrder: Int = 0,
    val text: String = ""
)

@Serializable
data class VisionSemantics(
    val scene: String = "",
    val intent: String = "",
    val entities: List<VisionEntity> = emptyList(),
    val relations: List<VisionRelation> = emptyList()
)

@Serializable
data class VisionEntity(
    val name: String = "",
    val type: String = "",
    val evidence: String = ""
)

@Serializable
data class VisionRelation(
    val subject: String = "",
    val predicate: String = "",
    // object 是 Kotlin 关键字，字段名只作反序列化映射用
    @SerialName("object") val objectName: String = ""
)

@Serializable
data class VisionVisual(
    @SerialName("dominant_colors") val dominantColors: List<String> = emptyList(),
    val style: String = "",
    val notes: List<String> = emptyList()
)
