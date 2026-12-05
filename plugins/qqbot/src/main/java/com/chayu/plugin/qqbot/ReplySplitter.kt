package com.chayu.plugin.qqbot

/** 把一条回复拆成 1~3 条连着发，像真人聊天；带代码块或命令的内容保持整条。 */
internal object ReplySplitter {

    fun split(raw: String, max: Int = 3): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        if (text.contains("```")) return listOf(text)
        val lines = text.split('\n')
            .map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("· ").trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val parts = mutableListOf<String>()
        for (line in lines) {
            if (parts.size < max) {
                parts += line
            } else {
                parts[parts.lastIndex] = parts[parts.lastIndex] + line
            }
        }
        return parts.map { it.take(MAX_CHARS) }
    }

    /** 一条发完后停顿多久，按字数粗略模拟打字 */
    fun typingDelayMs(text: String): Long =
        (500L + text.length * 70L).coerceIn(700L, 2200L) + kotlin.random.Random.nextLong(0, 400)

    private const val MAX_CHARS = 300
}
