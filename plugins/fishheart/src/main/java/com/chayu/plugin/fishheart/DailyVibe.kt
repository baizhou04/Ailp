package com.chayu.plugin.fishheart

import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * 每日心情底色（小气象）：每天按九维轻度加权掷一次，只微调说话味道。
 * 睡眠受扰专属气象按吵醒时段与说话人视角区分文案，双向不迁怒。
 */
object DailyVibe {

    val VIBES: List<Vibe> = listOf(
        Vibe(
            key = "sunny",
            label = "晴朗·元气",
            short = "晴朗",
            hint = "今天精神挺好，说话可以轻快俏皮一点，偶尔主动逗他两句",
            weight = 1.0
        ),
        Vibe(
            key = "soft",
            label = "微风·软绵绵",
            short = "微风",
            hint = "今天整个人懒洋洋、软乎乎的，更想撒个娇、被他顺毛哄着",
            weight = 1.0
        ),
        Vibe(
            key = "clingy",
            label = "小云·有点黏人",
            short = "小云",
            hint = "今天莫名比平时更想贴近他，话里可以带一点舍不得他走的感觉",
            weight = 0.9,
            minAttachment = 55.0
        ),
        Vibe(
            key = "tsundere",
            label = "微凉·小傲娇",
            short = "微凉",
            hint = "今天有点口是心非、爱嘴硬，心里明明在意但嘴上可以稍微端一下（不是生气，别刺人）",
            weight = 0.85
        ),
        Vibe(
            key = "dreamy",
            label = "薄雾·爱发呆",
            short = "薄雾",
            hint = "今天思绪慢悠悠的，话不必多但温柔走心，偶尔冒出点轻飘飘的小念头",
            weight = 0.9
        ),
        Vibe(
            key = "playful",
            label = "星火·爱捣蛋",
            short = "星火",
            hint = "今天有点皮，爱接梗、爱打趣、爱故意逗他看他什么反应",
            weight = 0.9
        ),
        // 睡眠受扰专属气象：weight=0 平时不进入随机池
        Vibe(
            key = "overcast",
            label = "阴天·没睡好",
            short = "阴天",
            hint = "昨晚作息时间里被反复吵醒没睡踏实，今天精神有点蔫、脑子慢半拍，说话偏短偏懒，偶尔打哈欠或轻轻念叨困（不是生气）",
            weight = 0.0,
            disturbed = true
        ),
        Vibe(
            key = "drizzle",
            label = "小雨·困倦低气压",
            short = "小雨",
            hint = "昨晚作息时间里被吵醒太多次、几乎没睡好，今天整个人很倦、精力不足，带着点没睡饱的低气压和懒散小怨气，话少慢半拍，哄一哄或让着点会好受些",
            weight = 0.0,
            disturbed = true
        )
    )

    private val VIBE_MAP: Map<String, Vibe> = VIBES.associateBy { it.key }

    fun getVibe(key: String): Vibe? = VIBE_MAP[key.trim()]

    fun isDisturbedVibe(key: String): Boolean = VIBE_MAP[key.trim()]?.disturbed == true

    private fun adaptWokenPrefix(text: String, wokenScope: String): String = when (wokenScope.trim().lowercase()) {
        "extra" -> text
            .replace("昨晚作息时间里", "补睡/赖床时")
            .replace("昨晚在群里", "补睡/赖床时在群里")
            .replace("昨晚群里", "补睡/赖床时群里")
            .replace("昨晚没睡踏实", "补睡/赖床时没睡踏实")
        "mixed" -> text
            .replace("昨晚作息时间里", "昨晚作息及补睡/赖床时")
            .replace("昨晚在群里", "昨晚作息及补睡/赖床时在群里")
            .replace("昨晚群里", "昨晚作息及补睡/赖床时群里")
            .replace("昨晚没睡踏实", "昨晚作息及补睡/赖床时没睡踏实")
        else -> text
    }

    /** 面板与命令展示用的气象说明；睡眠受扰气象按吵醒时段精准区分文案。 */
    fun vibeHint(key: String, wokenScope: String = "night"): String {
        val meta = getVibe(key) ?: return ""
        return if (meta.disturbed) adaptWokenPrefix(meta.hint, wokenScope) else meta.hint
    }

    private fun driveOf(drives: Map<String, Double>?, key: String, fallback: Double): Double {
        val v = drives?.get(key) ?: fallback
        return if (v == 0.0) fallback else v
    }

    /** 按当前九维轻度加权抽取今日小气象；昨夜反复吵醒且非手动重掷时投射专属气象。 */
    fun pickDailyVibe(
        drives: Map<String, Double>? = null,
        prevKey: String = "",
        excludeKey: String = "",
        wokenLevel: String = "",
        rng: Random = Random.Default
    ): Vibe {
        val wl = wokenLevel.trim().lowercase()
        if (excludeKey.isEmpty() && wl == "heavy") return VIBE_MAP.getValue("drizzle")
        if (excludeKey.isEmpty() && wl == "mild") return VIBE_MAP.getValue("overcast")

        val att = driveOf(drives, "attachment", 50.0)
        val joy = driveOf(drives, "joy", 50.0)
        val fatigue = driveOf(drives, "fatigue", 20.0)

        val pool = mutableListOf<Pair<Vibe, Double>>()
        for (meta in VIBES) {
            if (meta.disturbed) continue
            if (excludeKey.isNotEmpty() && meta.key == excludeKey) continue
            if (meta.minAttachment > 0.0 && att < meta.minAttachment) continue
            var w = if (meta.weight == 0.0) 1.0 else meta.weight
            if (joy >= 65.0 && meta.key in listOf("sunny", "playful")) w += 0.35
            if (fatigue >= 45.0 && fatigue < 70.0 && meta.key in listOf("soft", "dreamy")) w += 0.35
            if (att >= 65.0 && meta.key == "clingy") w += 0.35
            // 尽量不连续两天同一个气象，保留新鲜感
            if (prevKey.isNotEmpty() && meta.key == prevKey) w *= 0.25
            pool.add(meta to maxOf(0.05, w))
        }
        if (pool.isEmpty()) return VIBE_MAP.getValue("sunny")

        val total = pool.sumOf { it.second }
        val roll = rng.nextDouble() * total
        var acc = 0.0
        for ((meta, w) in pool) {
            acc += w
            if (roll <= acc) return meta
        }
        return pool.last().first
    }

    /** 生气/害怕/回避，或压力/疲惫过高时自动隐身，避免出戏。 */
    fun isVibeSuppressed(
        mode: String,
        drives: Map<String, Double>? = null,
        vibeKey: String = ""
    ): Boolean {
        if ((mode.ifBlank { "calm" }) !in listOf("calm", "wronged")) return true
        val stress = driveOf(drives, "stress", 0.0)
        val fatigue = driveOf(drives, "fatigue", 0.0)
        if (isDisturbedVibe(vibeKey)) {
            return stress >= 65.0 || fatigue >= 85.0
        }
        if (stress >= 60.0) return true
        if (fatigue >= 70.0) return true
        return false
    }

    /** 生成注入进心境块的单行当日底色与稳定签名；被压制时返回空串。 */
    fun buildVibeInjection(
        vibeKey: String,
        mode: String,
        drives: Map<String, Double>? = null,
        speakerRole: String = "owner",
        ownerWoken: Int = 0,
        outsiderWoken: Int = 0,
        wokenScope: String = "night"
    ): Pair<String, String> {
        if (isVibeSuppressed(mode, drives, vibeKey)) return "" to ""
        val meta = getVibe(vibeKey) ?: return "" to ""
        val key = meta.key
        val label = meta.label
        if (!meta.disturbed) {
            return key to "今日底色（${label}）：${meta.hint}。"
        }

        val ow = maxOf(0, ownerWoken)
        val outw = maxOf(0, outsiderWoken)
        val role = speakerRole.ifBlank { "owner" }
        val scope = wokenScope.trim().lowercase()
        val scopeSfx = if (scope == "extra" || scope == "mixed") ":$scope" else ""

        fun emit(sig: String, detail: String): Pair<String, String> =
            "$sig$scopeSfx" to "今日底色（${label}）：${adaptWokenPrefix(detail, scope)}。"

        if (role == "outsider") {
            if (outw >= 3) {
                val detail = "昨晚作息时间里在群里被反复吵醒了 $outw 次、严重没睡好，" +
                    "今天对着群里带着明显没睡饱的低气压和起床气，语气偏冷偏冲、嫌吵不想多搭理"
                return emit("$key:out:heavy", detail)
            }
            if (outw >= 2) {
                val detail = "昨晚作息时间里在群里老被吵醒没睡踏实，今天精神有点蔫，" +
                    "对着群里带着没睡好的微烦和懒散小脾气，回复简短一点、别太热情"
                return emit("$key:out:mild", detail)
            }
            // 群友昨晚几乎没吵：绝不把对鱼主的怨气迁怒到群友身上，只保留客观犯困
            val detail = "昨晚没睡踏实今天有点困、精神偏懒，回复简短平和一点就好，不要把火撒到无关的人身上"
            return emit("$key:out:calm", detail)
        }

        // role == owner：面对鱼主
        if (ow >= 5) {
            val detail = "昨晚作息时间里被他反复吵醒了 $ow 次、几乎没睡好，" +
                "今天整个人很倦、低气压且带着委屈和没睡饱的小怨气，话短闷闷的，需要他好好哄一哄"
            return emit("$key:own:heavy", detail)
        }
        if (ow >= 3) {
            val detail = "昨晚作息时间里被他吵醒了 $ow 次没睡踏实，今天精神有点蔫，" +
                "对着他带着轻度小起床气和轻声嘟囔抱怨（哄一句就软下来，不是真的生气）"
            return emit("$key:own:mild", detail)
        }
        if (outw >= 2) {
            if (ow >= 2) {
                val detail = "昨晚群里太吵老被别人弄醒，他自己也吵醒过你两次，今天整个人很困没精神；" +
                    "不要把群里别人的火撒到他头上，对着他最多轻声嘟囔一句没睡好、想被哄哄"
                return emit("$key:own:mix", detail)
            }
            val detail = "昨晚在群里老被别人吵醒没睡踏实，今天有点蔫犯困；" +
                "不是怪他，绝不要把别人的火撒到他头上，对着他只是没精神、想靠着撒娇"
            return emit("$key:own:out", detail)
        }
        return emit("$key:own", meta.hint)
    }
}

@Serializable
data class Vibe(
    val key: String = "",
    val label: String = "",
    val short: String = "",
    val hint: String = "",
    val weight: Double = 1.0,
    val minAttachment: Double = 0.0,
    val disturbed: Boolean = false
)
