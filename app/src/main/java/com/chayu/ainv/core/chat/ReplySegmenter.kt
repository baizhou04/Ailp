package com.chayu.ainv.core.chat

/**
 * 把流式生成的回复切成一条条短消息：模型按约定用换行分条，
 * 没换行时在句末标点处补刀，避免一整段长文糊在同一个气泡里。
 */
class ReplySegmenter(private val maxChars: Int = 40) {

    private val pending = StringBuilder()

    private var splitting = true

    /** 喂入一段增量，返回已经完整的消息 */
    fun feed(delta: String): List<String> {
        pending.append(delta)
        // 代码块、命令这类内容不分条，整段留在同一个气泡
        if (pending.contains("```")) splitting = false
        if (!splitting) return emptyList()
        val done = mutableListOf<String>()
        while (true) {
            val breakAt = pending.indexOf("\n")
            if (breakAt < 0) break
            take(done, pending.substring(0, breakAt))
            pending.delete(0, breakAt + 1)
        }
        while (pending.length > maxChars) {
            val cut = pending.indexOfFirst { it in TERMINATORS }
            if (cut < 0 || cut >= maxChars) break
            take(done, pending.substring(0, cut + 1))
            pending.delete(0, cut + 1)
        }
        return done
    }

    /** 当前还没发出去的那一条 */
    fun pending(): String = pending.toString().trim()

    /** 生成结束，取出剩下的内容 */
    fun flush(): String {
        val rest = pending.toString().trim()
        pending.clear()
        return rest
    }

    private fun take(out: MutableList<String>, raw: String) {
        val text = raw.trim()
            .removePrefix("- ").removePrefix("* ").removePrefix("· ")
            .replace(Regex("^\\d+[.、]\\s*"), "")
            .trim()
        if (text.isNotEmpty()) out += text
    }

    private companion object {
        const val TERMINATORS = "。！？!?～~…"
    }
}

/** 一条消息发完后停顿多久，按字数粗略模拟打字时间 */
fun replyTypingDelayMs(text: String): Long {
    val base = 500L + text.length * 70L
    return base.coerceIn(700L, 2200L) + kotlin.random.Random.nextLong(0, 400)
}
