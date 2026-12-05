package com.chayu.plugin.fishheart

import kotlinx.serialization.Serializable

/**
 * 小约定：纯本地 0-token 短期承诺捕捉、去重、兑现判断与温和提示。
 * 最多 max_active 条、默认 14 天自然淡掉，不与长期记忆或念头池抢槽位。
 */
object PromiseEngine {

    const val DEFAULT_EXPIRE_DAYS: Int = 14
    const val DEFAULT_MAX_ACTIVE: Int = 3

    private val CLAUSE_DELIMS = "。！？!?\n；;"

    private val QUESTION_RE = Regex(
        """(?:[?？]\s*$|(?:吗|嘛|好不好|行不行|可以吗|成不成|是不是|要不要|能不能)[?？\s]*$|你答应|答应我)"""
    )
    private val PROMISE_NEG_RE = Regex(
        """(?:不敢答应|先不答应|不答应|没答应|算了|不去了|不去啦|没空|没时间|抽不出|""" +
            """别指望|做不到|不买|不陪|不带|才不|不想|忘了吧|开玩笑|骗你的|逗你的)"""
    )
    private val REPORT_RE = Regex("""(?:他说|她说|别人说|他们说|朋友说|老师说|老板说)""")

    private val PROMISE_EXPLICIT_RE = Regex(
        """(?:我)?(?:答应你|向你保证|保证|跟你说好了|说好了|拉钩(?:上吊)?)""" +
            """(?:[,，、\s]*(?:我一定会|我肯定会|我一定|我肯定|我会|我要|一定会|肯定会|一定|肯定|绝对|到时候|之后|以后))*""" +
            """[,，、\s]*(?<body>.{4,32})"""
    )
    private val PROMISE_WAIT_RE = Regex(
        """(?:等我|等这周|等下周|等周末|等明天|等放假|等考完|等下班|等忙完|等回来|等有空)""" +
            """(?<when>[^，。！？!?\n]{0,10}?)""" +
            """(?:[,，、\s]*(?:一定|肯定|就|再|好好|一定好好))*""" +
            """(?<act>(?:陪你|带你去?|给你买|给你带|给你做|请你吃|请你喝|请你|送你|跟你一起|帮你).{2,22})"""
    )
    private val PROMISE_TIME_RE = Regex(
        """(?<when>这周末|下周末|周末|明天|后天|下周|下次|改天|放假|考完试?)""" +
            """(?:[,，、\s]*(?:我|一定|肯定|会|要|一定会))*""" +
            """(?<act>(?:陪你|带你去?|给你买|给你带|给你做|请你吃|请你喝|送你|一起去?).{2,22})"""
    )

    private val LEAD_TRIM_RE = Regex(
        """^(?:[,，、:：\s]+|(?:我一定会|我肯定会|我一定|我肯定|我会|我要|一定会|肯定会|一定|肯定|绝对|到时候))+"""
    )
    private val TAIL_TRIM_RE = Regex(
        """(?:[，,、~～!！。.\s]+|(?:呀|啊|哦|喔|啦|嘛|吧|呢|哈+|的啦|了哈|了呀|了哦|咯|喔))+?$"""
    )

    private val STOP_WORDS = listOf(
        "这周末", "下周末", "周末", "明天", "后天", "下周", "下次", "改天", "放假",
        "到时候", "以后", "之后", "一起", "好好", "一定", "肯定", "绝对",
        "给你", "陪你", "带你", "请你", "送你", "跟你", "帮你", "我们",
        "一下", "一次", "一个", "那个", "这个", "答应", "说好", "保证", "拉钩",
        "考完试", "考完", "下班", "忙完", "有空", "回来"
    )
    private val CJK_OR_WORD_RE = Regex("[\\u4e00-\\u9fff]+|[a-zA-Z0-9]{2,}")
    private val CJK_ONLY_RE = Regex("[\\u4e00-\\u9fff]+")

    private val DONE_NEG_RE = Regex(
        """(?:还没|没有|没去|没买|没看|没吃|没喝|没做到|没来得及|没买到|没看到|没吃到|""" +
            """忘买了|忘了买|差点忘了|不买了|不去了|不看了|还没开始|""" +
            """下次再|明天再|改天再|等会再|一会儿再|以后再|过两天再|算了|去不了|买不到|看不了)"""
    )
    private val DONE_SIGNAL_RE = Regex(
        """(?:兑现|买到了|买回来|买好了|买给你了|买了|送你了|带回来了|做好了|""" +
            """看完了|在看|正在看|去看了|吃到了|吃完了|喝上了|""" +
            """来陪你|陪你了|陪你聊|做到了|办到了|完成了|搞定了|安排上了|已经.{1,10}了)"""
    )
    private val EXPLICIT_DONE_RE = Regex(
        """(?:答应你的.{0,6}兑现|小约定.{0,6}兑现|说好的.{0,6}兑现|约定兑现|说到做到)"""
    )
    private val DEFER_SIGNAL_RE = Regex(
        """(?:下次再|明天再|改天再|以后再|过两天再|下周再|往后推|推迟|延后|""" +
            """忘买了|忘了买|忘记买|完全忘了|给忘了|忘掉了|""" +
            """算了吧|算了不|不买了|不去了|不看了|不吃了|不做了|""" +
            """去不了|买不到|看不了|做不到|鸽了|放鸽子|食言)"""
    )
    private val DEFER_EXEMPT_RE = Regex(
        """(?:绝不放鸽子|不会放鸽子|不放鸽子|绝不鸽|不会鸽|不鸽|""" +
            """绝不食言|不会食言|不食言|没有忘|没忘|不会忘|""" +
            """不会推迟|不推迟|不会延后|不延后|""" +
            """差点(?:忘了买|忘记买|忘买了|给忘了|忘掉了|忘了|忘记))"""
    )

    fun extractKeywords(body: String): List<String> {
        var s = body.trim()
        if (s.isEmpty()) return emptyList()
        for (sw in STOP_WORDS) s = s.replace(sw, " ")
        val chunks = CJK_OR_WORD_RE.findAll(s).map { it.value }.toList()
        val out = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        fun add(tok: String) {
            val t = tok.trim().lowercase()
            if (t.length < 2 || seen.contains(t)) return
            seen.add(t)
            out.add(t)
        }

        for (ch in chunks) {
            if (ch.length < 2) continue
            add(ch)
            // 4 字以上中文串拆 2 字词片，提高口语命中率
            if (CJK_ONLY_RE.matches(ch) && ch.length >= 4) {
                for (i in 0 until ch.length - 1) add(ch.substring(i, i + 2))
            } else if (CJK_ONLY_RE.matches(ch) && ch.length == 3) {
                add(ch.substring(1))
                add(ch.substring(0, 2))
            }
        }
        return out.take(8)
    }

    /** 按句末标点切分，并把标点留在各自句尾，方便准确识别每句是否为问句。 */
    fun splitClauses(raw: String): List<String> {
        val s = raw.trim()
        if (s.isEmpty()) return emptyList()
        val clauses = mutableListOf<String>()
        val buf = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (CLAUSE_DELIMS.indexOf(c) >= 0) {
                var j = i
                while (j < s.length && CLAUSE_DELIMS.indexOf(s[j]) >= 0) j++
                buf.append(s, i, j)
                val clause = buf.toString().trim()
                if (clause.isNotEmpty()) clauses.add(clause)
                buf.setLength(0)
                i = j
            } else {
                buf.append(c)
                i++
            }
        }
        val tail = buf.toString().trim()
        if (tail.isNotEmpty()) clauses.add(tail)
        return clauses
    }

    private fun cleanBody(raw: String): String {
        var s = raw.trim().replace("　", " ")
        for (i in 0 until 3) {
            val ns = TAIL_TRIM_RE.replace(s, "").trim()
            if (ns == s) break
            s = ns
        }
        s = Regex("""\s+""").replace(s, " ").trim()
        return s.take(28)
    }

    /** 从鱼主私聊一句话里尝试提取明确的小约定短句；无明确承诺返回空串。 */
    fun extractPromise(text: String): String {
        val raw = text.trim()
        if (raw.length < 5) return ""
        for (clause in splitClauses(raw)) {
            if (clause.length < 5 || clause.length > 60) continue
            if (QUESTION_RE.containsMatchIn(clause)) continue
            if (PROMISE_NEG_RE.containsMatchIn(clause)) continue
            if (REPORT_RE.containsMatchIn(clause)) continue

            var body = ""
            var m = PROMISE_EXPLICIT_RE.find(clause)
            if (m != null) {
                body = LEAD_TRIM_RE.replace(m.groups["body"]?.value ?: "", "").trim()
            }
            if (body.isEmpty()) {
                m = PROMISE_WAIT_RE.find(clause)
                if (m != null) {
                    val whenText = (m.groups["when"]?.value ?: "").trim(' ', '，', ',', '、')
                    val act = (m.groups["act"]?.value ?: "").trim()
                    body = if (whenText.isNotEmpty()) "$whenText$act" else act
                }
            }
            if (body.isEmpty()) {
                m = PROMISE_TIME_RE.find(clause)
                if (m != null) {
                    val whenText = (m.groups["when"]?.value ?: "").trim()
                    val act = (m.groups["act"]?.value ?: "").trim()
                    body = "$whenText$act"
                }
            }

            body = cleanBody(body)
            if (body.length < 4) continue
            // 必须至少有 1 个核心实词，挡住「我一定会的」「给你好好弄」这类空洞话
            if (extractKeywords(body).isEmpty()) continue
            return body
        }
        return ""
    }

    /** 判断两条约定是否说的是同一件事（去重用）。 */
    fun isSimilarPromise(a: String, b: String): Boolean {
        val sa = a.trim().lowercase()
        val sb = b.trim().lowercase()
        if (sa.isEmpty() || sb.isEmpty()) return false
        if (sa == sb || sb.contains(sa) || sa.contains(sb)) return true
        val ka = extractKeywords(sa).toSet()
        val kb = extractKeywords(sb).toSet()
        if (ka.isEmpty() || kb.isEmpty()) return false
        val inter = ka.intersect(kb)
        if (inter.isEmpty()) return false
        return inter.size.toDouble() / minOf(ka.size, kb.size) >= 0.5
    }

    /**
     * 清理过期或坏格式的约定，返回 (有效列表, 本次刚过期的列表)。
     * 有效列表按记下时间升序，并截断到最新 maxActive 条。
     */
    fun prunePromisesWithExpired(
        rows: List<PromiseItem>?,
        nowTs: Long = System.currentTimeMillis() / 1000L,
        expireDays: Int = DEFAULT_EXPIRE_DAYS,
        maxActive: Int = DEFAULT_MAX_ACTIVE
    ): Pair<List<PromiseItem>, List<PromiseItem>> {
        val ttl = maxOf(1, expireDays).toLong() * 86400L
        val cap = maxOf(1, minOf(10, maxActive))
        val clean = mutableListOf<PromiseItem>()
        val expired = mutableListOf<PromiseItem>()
        for (row in rows.orEmpty()) {
            val text = row.text.trim()
            val ts = row.ts
            if (text.isEmpty() || ts <= 0L) continue
            val kws = if (row.kws.isEmpty()) extractKeywords(text) else row.kws
            val item = row.copy(
                text = text.take(30),
                src = row.src.ifBlank { "auto" },
                kws = kws.map { it.trim() }.filter { it.isNotEmpty() }.take(8).toMutableList()
            )
            if (nowTs - ts > ttl) {
                expired.add(item)
            } else {
                clean.add(item)
            }
        }
        clean.sortBy { it.ts }
        expired.sortBy { it.ts }
        return clean.takeLast(cap) to expired
    }

    fun prunePromises(
        rows: List<PromiseItem>?,
        nowTs: Long = System.currentTimeMillis() / 1000L,
        expireDays: Int = DEFAULT_EXPIRE_DAYS,
        maxActive: Int = DEFAULT_MAX_ACTIVE
    ): List<PromiseItem> = prunePromisesWithExpired(rows, nowTs, expireDays, maxActive).first

    private fun keywordsOf(row: PromiseItem): List<String> =
        if (row.kws.isNotEmpty()) row.kws else extractKeywords(row.text)

    /** 判断鱼主这句话是不是在明确推脱、遗忘或取消某条活跃的小约定。 */
    fun matchDeferredPromise(text: String, rows: List<PromiseItem>?): PromiseItem? {
        val s = text.trim()
        val active = rows.orEmpty().filter { it.text.trim().isNotEmpty() }
        if (s.isEmpty() || active.isEmpty()) return null
        for (clause in splitClauses(s)) {
            if (QUESTION_RE.containsMatchIn(clause) || REPORT_RE.containsMatchIn(clause)) continue
            if (DONE_SIGNAL_RE.containsMatchIn(clause)) continue
            val probe = DEFER_EXEMPT_RE.replace(clause) { m -> "□".repeat(m.value.length) }
            if (!DEFER_SIGNAL_RE.containsMatchIn(probe)) continue
            val low = clause.lowercase()
            for (row in active) {
                for (kw in keywordsOf(row)) {
                    if (kw.length >= 2 && low.contains(kw.lowercase())) return row
                }
            }
        }
        return null
    }

    /** 判断鱼主这句话是不是兑现了某条活跃的小约定。 */
    fun matchCompletedPromise(text: String, rows: List<PromiseItem>?): PromiseItem? {
        val s = text.trim()
        val active = rows.orEmpty().filter { it.text.trim().isNotEmpty() }
        if (s.isEmpty() || active.isEmpty()) return null
        for (clause in splitClauses(s)) {
            if (DONE_NEG_RE.containsMatchIn(clause)) continue
            if (!DONE_SIGNAL_RE.containsMatchIn(clause)) continue
            val low = clause.lowercase()
            for (row in active) {
                for (kw in keywordsOf(row)) {
                    if (kw.length >= 2 && low.contains(kw.lowercase())) return row
                }
            }
            if (active.size == 1 && EXPLICIT_DONE_RE.containsMatchIn(clause)) return active[0]
        }
        return null
    }

    /** 生成温和的单行小约定提醒（仅日常档、无当天特别日、且记下满 minAgeHours 小时）。 */
    fun buildPromiseInjection(
        rows: List<PromiseItem>?,
        nowTs: Long = System.currentTimeMillis() / 1000L,
        mode: String = "calm",
        hasTodaySpecial: Boolean = false,
        minAgeHours: Double = 18.0,
        ownerPronoun: String = "他"
    ): Pair<String, String> {
        if (mode.ifBlank { "calm" } != "calm" || hasTodaySpecial) return "" to ""
        val need = maxOf(0.0, minAgeHours) * 3600.0
        val due = rows.orEmpty()
            .filter { it.text.trim().isNotEmpty() && (nowTs - it.ts) >= need }
            .sortedBy { it.ts }
        if (due.isEmpty()) return "" to ""
        // 挑最早记下的那一条轻轻提一下，绝不同时塞多条啰嗦
        val picked = due.first()
        val ageDays = maxOf(1, ((nowTs - picked.ts) / 86400L).toInt())
        val ageStr = if (ageDays == 1) "昨天" else "$ageDays 天前"
        val txt = picked.text.trim()
        val op = ownerPronoun.ifBlank { "他" }
        val sig = "${txt.take(12)}:$ageDays"
        val line = "心里记着一个小约定：「${txt}」（${ageStr}记下的）；" +
            "聊到附近可以顺嘴轻轻提一句，如果${op}已经做完或正在做就顺势开心接住，别反复催。"
        return sig to line
    }

    /** 注入用的单行小约定提醒（只读，不改状态）。 */
    fun hint(
        rows: List<PromiseItem>?,
        nowTs: Long = System.currentTimeMillis() / 1000L,
        mode: String = "calm",
        hasTodaySpecial: Boolean = false,
        minAgeHours: Double = 18.0,
        ownerPronoun: String = "他"
    ): String {
        val active = prunePromises(rows, nowTs)
        return buildPromiseInjection(active, nowTs, mode, hasTodaySpecial, minAgeHours, ownerPronoun).second
    }

    /** 记下一条小约定（带去重与上限裁剪）；返回 (是否记下, 给用户看的结果文案)。 */
    fun addPromise(
        rows: MutableList<PromiseItem>,
        text: String,
        src: String = "manual",
        nowTs: Long = System.currentTimeMillis() / 1000L,
        expireDays: Int = DEFAULT_EXPIRE_DAYS,
        maxActive: Int = DEFAULT_MAX_ACTIVE
    ): Pair<Boolean, String> {
        val body = text.trim().take(30)
        if (body.length < 2) return false to "请写清楚约定内容（至少 2 个字）。"
        val active = prunePromises(rows, nowTs, expireDays, maxActive).toMutableList()
        for (row in active) {
            if (isSimilarPromise(row.text, body)) {
                return false to "已经有相似的小约定了：「${row.text}」。"
            }
        }
        active.add(PromiseItem(text = body, ts = nowTs, src = src, kws = extractKeywords(body).toMutableList()))
        val cap = maxOf(1, minOf(10, maxActive))
        rows.clear()
        rows.addAll(active.takeLast(cap))
        return true to "已记下小约定：「${body}」。"
    }

    /** 把某条约定移除并返回其文本（情绪结算由调用方负责）。 */
    fun completePromise(rows: MutableList<PromiseItem>, target: PromiseItem): String? {
        val txt = target.text.trim()
        val before = rows.size
        rows.removeAll { it === target || it.text == target.text }
        return if (rows.size != before) txt else null
    }
}

@Serializable
data class PromiseItem(
    var text: String = "",
    var ts: Long = 0L,
    var src: String = "auto",
    var kws: MutableList<String> = mutableListOf()
)
