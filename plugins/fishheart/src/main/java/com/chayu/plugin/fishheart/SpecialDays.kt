package com.chayu.plugin.fishheart

import java.util.Calendar
import java.util.TimeZone
import kotlinx.serialization.Serializable

/**
 * 特别的日子：日期解析、倒计时、相识天数、祝福识别与提示词组装。
 * 只支持公历；农历日期无法解析时通过 hint 明确提示，交由调用方回复用户。
 */
object SpecialDays {

    val CORE_FIELD_ALIASES: Map<String, String> = mapOf(
        "鱼主生日" to "owner_birthday",
        "我的生日" to "owner_birthday",
        "主人生日" to "owner_birthday",
        "owner_birthday" to "owner_birthday",
        "owner" to "owner_birthday",
        "鱼生日" to "fish_birthday",
        "鱼的生日" to "fish_birthday",
        "她的生日" to "fish_birthday",
        "他的生日" to "fish_birthday",
        "fish_birthday" to "fish_birthday",
        "fish" to "fish_birthday",
        "相识日" to "met_date",
        "相识纪念日" to "met_date",
        "纪念日" to "met_date",
        "在一起" to "met_date",
        "met_date" to "met_date",
        "met" to "met_date"
    )

    val CORE_FIELD_CN: Map<String, String> = mapOf(
        "owner_birthday" to "鱼主生日",
        "fish_birthday" to "鱼的生日",
        "met_date" to "相识纪念日"
    )

    val ROMANTIC_MILESTONES: List<Int> =
        listOf(52, 100, 200, 300, 400, 500, 520, 600, 700, 800, 900, 1000, 1314)

    private val DATE_FULL_RE = Regex(
        """^(?<y>\d{4})\s*[-/\.年－—]\s*(?<m>\d{1,2})\s*[-/\.月－—]\s*(?<d>\d{1,2})\s*[日号]?$"""
    )
    private val DATE_MD_RE = Regex("""^(?<m>\d{1,2})\s*[-/\.月－—]\s*(?<d>\d{1,2})\s*[日号]?$""")
    private val CUSTOM_LINE_RE = Regex(
        """^(?<date>(?:\d{4}\s*[-/\.年－—]\s*)?\d{1,2}\s*[-/\.月－—]\s*\d{1,2}\s*[日号]?)\s*[:：,\-—\s]+\s*(?<name>.+?)$"""
    )
    private val LUNAR_MARK_RE = Regex(
        """(?:农历|阴历|旧历|闰月|腊月|正月|冬月|初[一二三四五六七八九十]|廿[一二三四五六七八九])"""
    )

    private val FISH_BDAY_WISH_RE = Regex(
        """(?:生日快乐|生快|破壳日快乐|破壳快乐|生日开心|生日大快乐|""" +
            """祝你[^，。！？!?\n]{0,8}生日|给你过生日|陪你过生日|""" +
            """happy\s*b(?:irth)?day|\bhbd\b)""",
        RegexOption.IGNORE_CASE
    )
    private val FISH_BDAY_NEG_RE = Regex(
        """(?:不是你生日|还没到你生日|忘了你生日|没过生日|别过生日|不是生日)"""
    )

    private val ASK_SPECIAL_DAY_RE = Regex(
        """(?:""" +
            """(?:相识|认识|在一起|相遇|陪伴)[^，。！？!?\n]{0,8}(?:第几天|几天|多少天|多久|哪天|几号|什么时候|几月)""" +
            """|(?:哪天|几号|什么时候)[^，。！？!?\n]{0,6}(?:相识|认识|在一起|相遇)""" +
            """|(?:我|你|咱|我们|鱼)(?:的)?生日""" +
            """|(?:哪天|几号|什么时候)[^，。！？!?\n]{0,4}生日""" +
            """|生日[^，。！？!?\n]{0,6}(?:哪天|几号|什么时候|几月|还有|多久|几天|记得|知道)""" +
            """|纪念日|特别的日子|多少周年|几周年|相识\s*\d+\s*天|(?:百天|100天|520天)""" +
            """)"""
    )

    fun looksLunar(raw: String?): Boolean = LUNAR_MARK_RE.containsMatchIn(raw.orEmpty())

    /** 解析失败时给用户的提示；农历明确告知暂不支持。 */
    fun dateFormatHint(raw: String?): String = if (looksLunar(raw)) {
        "暂不支持农历日期，请填写公历（如 08-15 或 2025-08-15）。"
    } else {
        "日期格式不对：${raw.orEmpty()}。请用 MM-DD 或 YYYY-MM-DD（如 08-15、2025-05-20）。"
    }

    /** 解析单个日期字符串；支持 YYYY-MM-DD 与 MM-DD（及常见中文/斜杠变体）。 */
    fun parseDateSpec(raw: String?): SpecialDaySpec? {
        var s = raw.orEmpty().trim().replace("　", " ").trim()
        if (s.isEmpty()) return null
        if (looksLunar(s)) return null
        s = s.replace(Regex("""\s+"""), " ")

        DATE_FULL_RE.matchEntire(s)?.let { m ->
            val year = m.groups["y"]?.value?.toIntOrNull() ?: return null
            val month = m.groups["m"]?.value?.toIntOrNull() ?: return null
            val day = m.groups["d"]?.value?.toIntOrNull() ?: return null
            if (year < 1900 || year > 2199) return null
            if (!isValidDate(year, month, day)) return null
            return SpecialDaySpec(year, month, day, "${year.toString().padStart(4, '0')}-${pad2(month)}-${pad2(day)}")
        }
        DATE_MD_RE.matchEntire(s)?.let { m ->
            val month = m.groups["m"]?.value?.toIntOrNull() ?: return null
            val day = m.groups["d"]?.value?.toIntOrNull() ?: return null
            // 用闰年校验，允许填写 02-29（非闰年按 02-28 触发）
            if (!isValidDate(2024, month, day)) return null
            return SpecialDaySpec(null, month, day, "${pad2(month)}-${pad2(day)}")
        }
        return null
    }

    /** 解析配置/命令里的自定义特别日，如 '10-01 第一次见面'。 */
    fun parseCustomLine(raw: String?): CustomSpecialDay? {
        val s = raw.orEmpty().trim().replace("　", " ").trim()
        if (s.isEmpty()) return null
        val m = CUSTOM_LINE_RE.matchEntire(s) ?: return null
        return buildCustom(m.groups["date"]?.value.orEmpty(), m.groups["name"]?.value.orEmpty())
    }

    fun parseCustomLine(date: String?, name: String?): CustomSpecialDay? = buildCustom(date.orEmpty(), name.orEmpty())

    private fun buildCustom(dateRaw: String, nameRaw: String): CustomSpecialDay? {
        val spec = parseDateSpec(dateRaw) ?: return null
        val name = nameRaw.trim().take(30)
        if (name.isEmpty()) return null
        return CustomSpecialDay(
            date = spec.norm,
            name = name,
            year = spec.year,
            month = spec.month,
            day = spec.day
        )
    }

    fun today(nowSec: Long = System.currentTimeMillis() / 1000L, tz: TimeZone = TimeZone.getDefault()): DayDate =
        DayDate.ofEpochSecond(nowSec, tz)

    fun currentHour(nowSec: Long = System.currentTimeMillis() / 1000L, tz: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(tz)
        cal.timeInMillis = nowSec * 1000L
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    fun isFishBirthdayWish(text: String): Boolean {
        val s = text.trim()
        if (s.isEmpty()) return false
        if (FISH_BDAY_NEG_RE.containsMatchIn(s)) return false
        return FISH_BDAY_WISH_RE.containsMatchIn(s)
    }

    fun isAskingSpecialDays(text: String): Boolean {
        val s = text.trim()
        return s.isNotEmpty() && ASK_SPECIAL_DAY_RE.containsMatchIn(s)
    }

    /** 计算距下一次年度日期还有几天（0 = 今天）。 */
    fun daysUntilAnnual(month: Int, day: Int, today: DayDate): Pair<Int, DayDate> {
        var cand = dateInYear(today.year, month, day)
        if (cand < today) cand = dateInYear(today.year + 1, month, day)
        return (cand.epochDay - today.epochDay).toInt() to cand
    }

    /** 查找最近一个未过的相识里程碑（整百或 52/520/1314）；第 1 天 = 相识当天。 */
    fun nextMetMilestone(metDate: DayDate, today: DayDate): MetMilestone? {
        if (today < metDate) return null
        val daysTogether = (today.epochDay - metDate.epochDay).toInt() + 1
        val candidates = ROMANTIC_MILESTONES.filter { it >= daysTogether }.toMutableList()
        val nextHundred = ((maxOf(daysTogether, 100) + 99) / 100) * 100
        if (!candidates.contains(nextHundred)) candidates.add(nextHundred)
        if (candidates.isEmpty()) return null
        val targetN = candidates.min()
        val targetDate = metDate.plusDays((targetN - 1).toLong())
        return MetMilestone(targetN, (targetDate.epochDay - today.epochDay).toInt(), targetDate)
    }

    /** 汇总并计算全部特别日的状态与倒计时。 */
    fun evaluateSpecialDays(
        ownerBirthday: String = "",
        fishBirthday: String = "",
        metDate: String = "",
        customConfig: List<String> = emptyList(),
        customChat: List<String> = emptyList(),
        preheatDays: Int = 3,
        today: DayDate = DayDate.today()
    ): SpecialDaySnapshot {
        val preheat = preheatDays.coerceIn(0, 14)
        val items = mutableListOf<SpecialDayItem>()
        var metDays = 0
        var metNorm = ""

        // 1) 鱼主生日
        parseDateSpec(ownerBirthday)?.let { ob ->
            val obYear = ob.year
            val (left, nxt) = daysUntilAnnual(ob.month, ob.day, today)
            val years = if (obYear != null && nxt.year > obYear) nxt.year - obYear else 0
            items.add(
                SpecialDayItem(
                    id = "owner_birthday",
                    kind = "owner_birthday",
                    name = "你的生日",
                    date = ob.norm,
                    nextDate = nxt.iso(),
                    daysLeft = left,
                    years = years,
                    canProactiveWish = true,
                    source = "core",
                    priority = 1
                )
            )
        }

        // 2) 鱼自己的生日（不主动讨祝福，留给鱼主记起来）
        parseDateSpec(fishBirthday)?.let { fb ->
            val fbYear = fb.year
            val (left, nxt) = daysUntilAnnual(fb.month, fb.day, today)
            val years = if (fbYear != null && nxt.year > fbYear) nxt.year - fbYear else 0
            items.add(
                SpecialDayItem(
                    id = "fish_birthday",
                    kind = "fish_birthday",
                    name = "我的生日",
                    date = fb.norm,
                    nextDate = nxt.iso(),
                    daysLeft = left,
                    years = years,
                    canProactiveWish = false,
                    source = "core",
                    priority = 2
                )
            )
        }

        // 3) 相识 / 在一起纪念日（周年 + 整百/浪漫里程碑）
        parseDateSpec(metDate)?.let { md ->
            metNorm = md.norm
            val metYear = md.year
            if (metYear != null) {
                val metD = DayDate(metYear, md.month, md.day)
                if (today >= metD) {
                    metDays = (today.epochDay - metD.epochDay).toInt() + 1
                    var (left, nxt) = daysUntilAnnual(md.month, md.day, today)
                    var years = nxt.year - metYear
                    // 相识当天（第 1 天）years == 0，下一次周年应算到明年
                    if (years == 0) {
                        nxt = dateInYear(today.year + 1, md.month, md.day)
                        left = (nxt.epochDay - today.epochDay).toInt()
                        years = 1
                    }
                    items.add(
                        SpecialDayItem(
                            id = "met_anniversary",
                            kind = "met_anniversary",
                            name = "相识 $years 周年",
                            date = md.norm,
                            nextDate = nxt.iso(),
                            daysLeft = left,
                            years = years,
                            canProactiveWish = true,
                            source = "core",
                            priority = 3
                        )
                    )
                    nextMetMilestone(metD, today)?.let { ms ->
                        val sameAsAnniv = items.any {
                            it.kind == "met_anniversary" && it.nextDate == ms.date.iso()
                        }
                        if (!sameAsAnniv) {
                            items.add(
                                SpecialDayItem(
                                    id = "met_milestone:${ms.days}",
                                    kind = "met_milestone",
                                    name = "相识第 ${ms.days} 天",
                                    date = ms.date.iso(),
                                    nextDate = ms.date.iso(),
                                    daysLeft = ms.daysLeft,
                                    years = 0,
                                    canProactiveWish = true,
                                    source = "core",
                                    priority = 4
                                )
                            )
                        }
                    }
                } else {
                    // 设了一个将来的日期：按倒计时算
                    items.add(
                        SpecialDayItem(
                            id = "met_anniversary",
                            kind = "met_anniversary",
                            name = "纪念日",
                            date = md.norm,
                            nextDate = metD.iso(),
                            daysLeft = (metD.epochDay - today.epochDay).toInt(),
                            years = 0,
                            canProactiveWish = true,
                            source = "core",
                            priority = 3
                        )
                    )
                }
            } else {
                // 没填年份：按每年纪念日算，不算总天数
                val (left, nxt) = daysUntilAnnual(md.month, md.day, today)
                items.add(
                    SpecialDayItem(
                        id = "met_anniversary",
                        kind = "met_anniversary",
                        name = "相识纪念日",
                        date = md.norm,
                        nextDate = nxt.iso(),
                        daysLeft = left,
                        years = 0,
                        canProactiveWish = true,
                        source = "core",
                        priority = 3
                    )
                )
            }
        }

        // 4) 自定义特别日（合并配置与聊天命令，按 (date, name) 去重）
        val seenCustom = mutableSetOf<Pair<String, String>>()
        for ((srcLabel, rawList) in listOf("config" to customConfig, "chat" to customChat)) {
            for (raw in rawList) {
                val parsed = parseCustomLine(raw) ?: continue
                val dedupKey = parsed.date to parsed.name
                if (!seenCustom.add(dedupKey)) continue
                val left: Int
                val nxt: DayDate
                val years: Int
                val customYear = parsed.year
                if (customYear != null) {
                    val target = DayDate(customYear, parsed.month, parsed.day)
                    if (target >= today) {
                        left = (target.epochDay - today.epochDay).toInt()
                        nxt = target
                        years = 0
                    } else {
                        val (l, n) = daysUntilAnnual(parsed.month, parsed.day, today)
                        left = l
                        nxt = n
                        years = n.year - customYear
                    }
                } else {
                    val (l, n) = daysUntilAnnual(parsed.month, parsed.day, today)
                    left = l
                    nxt = n
                    years = 0
                }
                val label = parsed.name
                val displayName = if (years >= 1 && left == 0 && !label.contains("周年")) {
                    "${label}（$years 周年）"
                } else {
                    label
                }
                items.add(
                    SpecialDayItem(
                        id = "custom:${parsed.date}:${parsed.name}",
                        kind = "custom",
                        name = displayName,
                        rawName = parsed.name,
                        date = parsed.date,
                        nextDate = nxt.iso(),
                        daysLeft = left,
                        years = years,
                        canProactiveWish = true,
                        source = srcLabel,
                        priority = 5
                    )
                )
            }
        }

        items.sortWith(compareBy<SpecialDayItem>({ it.daysLeft }, { it.priority }, { it.name }))
        val todayItems = items.filter { it.daysLeft == 0 }
        val preheatItems = if (preheat > 0) items.filter { it.daysLeft in 1..preheat } else emptyList()

        return SpecialDaySnapshot(
            todayStr = today.iso(),
            hasAny = items.isNotEmpty() || metDays > 0,
            metDays = metDays,
            metDate = metNorm,
            items = items,
            todayItems = todayItems,
            preheatItems = preheatItems,
            nearest = items.firstOrNull()
        )
    }

    /** 生成注入进心境块的单行特别日提示，以及用于节流判断的稳定签名。 */
    fun buildInjectionLine(
        snap: SpecialDaySnapshot,
        fishBdayWished: Boolean = false,
        hourOfDay: Int = currentHour(),
        ownerPronoun: String = "他"
    ): Pair<String, String> {
        if (!snap.hasAny) return "" to ""
        val todayItems = snap.todayItems
        val preheatItems = snap.preheatItems
        if (todayItems.isEmpty() && preheatItems.isEmpty()) return "" to ""

        val op = ownerPronoun.ifBlank { "他" }
        val sigParts = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val metDays = snap.metDays

        for (it in todayItems.take(2)) {
            val kind = it.kind
            val name = it.name
            when (kind) {
                "owner_birthday" -> {
                    sigParts.add("t:ob")
                    notes.add("今天是${op}的生日：心里很开心也很惦记${op}，说话可以更暖、更有仪式感一点")
                }
                "fish_birthday" -> {
                    when {
                        fishBdayWished -> {
                            sigParts.add("t:fb:w")
                            notes.add("今天是你的生日，${op}已经记得并祝你生日快乐了，你心里特别开心、被惦记着")
                        }
                        hourOfDay >= 18 -> {
                            sigParts.add("t:fb:late")
                            notes.add(
                                "今天是你的生日，已经到傍晚了${op}还没提过：心里有点小失落、轻轻憋着等${op}想起来，" +
                                    "不要直接质问或生气，但如果${op}突然想起来会立刻很开心"
                            )
                        }
                        else -> {
                            sigParts.add("t:fb:wait")
                            notes.add("今天是你的生日：心里偷偷期待${op}记不记得，不要直接开口提醒或要礼物，看${op}会不会自己想起来")
                        }
                    }
                }
                "met_anniversary", "met_milestone" -> {
                    sigParts.add("t:${it.id}")
                    val extra = if (metDays > 0 && !name.contains("天")) "（已经是第 $metDays 天了）" else ""
                    notes.add("今天是你们$name${extra}：心里暖暖的，珍惜和${op}在一起的这段时间")
                }
                else -> {
                    sigParts.add("t:${it.id}")
                    notes.add("今天是特别的日子「${name}」：心里记着这件事，说话时可以自然带到")
                }
            }
        }

        if (todayItems.isEmpty()) {
            for (it in preheatItems.take(2)) {
                val kind = it.kind
                val name = it.name
                val left = it.daysLeft
                sigParts.add("p:${it.id}:$left")
                when {
                    kind == "fish_birthday" ->
                        notes.add("还有 $left 天就是你的生日了：心里偷偷有点期待${op}记不记得，别直接开口提")
                    kind == "owner_birthday" ->
                        notes.add("还有 $left 天就是${op}的生日了：心里暗暗记着，别太早说破")
                    else ->
                        notes.add("还有 $left 天就是「${name}」了：心里悄悄记着")
                }
            }
        }

        if (notes.isEmpty()) return "" to ""
        return sigParts.joinToString(",") to "特别的日子：" + notes.joinToString("；") + "。"
    }

    /** 他主动问起相识天数/生日/纪念日时，按需拼一段紧凑事实供模型自然作答。 */
    fun buildQueryInjection(snap: SpecialDaySnapshot, ownerPronoun: String = "他"): String {
        if (!snap.hasAny) return ""
        val op = ownerPronoun.ifBlank { "他" }
        val lines = mutableListOf(
            "## 你记得的特别日子（${op}刚好问起，用你自己的语气自然回答即可，不要机械报清单）"
        )
        if (snap.todayStr.isNotEmpty()) lines.add("- 今天是 ${snap.todayStr}")
        if (snap.metDays > 0) {
            val since = if (snap.metDate.isNotEmpty()) "从 ${snap.metDate} " else ""
            lines.add("- 你们${since}相识至今：今天是相识第 ${snap.metDays} 天")
        } else if (snap.metDate.isNotEmpty()) {
            lines.add("- 你们的相识纪念日：${snap.metDate}")
        }

        val upcoming = mutableListOf<String>()
        for (it in snap.items) {
            val kind = it.kind
            val name = it.name
            val d = it.date
            val left = it.daysLeft
            val whenText = if (left == 0) "就是今天" else "还有 $left 天"
            when (kind) {
                "owner_birthday" -> lines.add("- ${op}的生日：${d}（${whenText}）")
                "fish_birthday" -> {
                    val hint = if (left <= 3) "，若${op}没问起别主动提" else ""
                    lines.add("- 你的生日：${d}（$whenText${hint}）")
                }
                "met_anniversary", "met_milestone", "custom" -> {
                    if (upcoming.size < 3) {
                        val nxt = it.nextDate.ifBlank { d }
                        upcoming.add("${name}（${nxt}，${whenText}）")
                    }
                }
            }
        }
        if (upcoming.isNotEmpty()) lines.add("- 接下来：" + upcoming.joinToString("；"))
        return if (lines.size > 1) lines.joinToString("\n") else ""
    }

    /** 给当天主动专属祝福用的提示方向。 */
    fun buildProactiveWishDirection(
        item: SpecialDayItem,
        metDays: Int = 0,
        part: String = "",
        ownerPronoun: String = "他"
    ): String {
        val kind = item.kind
        val name = item.name
        val op = ownerPronoun.ifBlank { "他" }
        val whenText = if (part.isNotEmpty()) "现在是${part}。" else ""
        if (kind == "owner_birthday") {
            return "今天是${op}的生日！${whenText}你想主动发一句专属生日祝福给${op}：" +
                "语气自然、真心、贴合你们平时的亲密感（人设或聊天里没定过对${op}的称呼就直接用「你」，" +
                "别硬加称呼、也别拿你自己的名字叫${op}）；可以带一点俏皮或温柔的惦记，" +
                "别写成客套群发祝福，也不要编没发生过的礼物或约会，简短 1–2 句就好。"
        }
        if (kind == "met_anniversary" || kind == "met_milestone") {
            val daysTip = if (metDays > 0 && !name.contains("天")) "（算下来已经是相识第 $metDays 天了）" else ""
            return "今天是你们$name${daysTip}！${whenText}你想主动发一句纪念日的话给${op}：" +
                "像真正在乎这段关系那样自然提一句，带点开心和珍惜，别写成官方贺词或小作文，" +
                "也不要编没发生过的回忆，1–2 句就好。"
        }
        return "今天是你们记下的特别日子「${name}」！${whenText}你想主动发一句贴合这件事的关心或祝福给${op}：" +
            "自然、真诚、简短 1–2 句就好，不要编造没发生过的细节。"
    }

    /** LLM 不可用时的保底祝福语。 */
    fun fallbackWishLine(item: SpecialDayItem, metDays: Int = 0): String {
        val kind = item.kind
        val name = item.name
        if (kind == "owner_birthday") return "生日快乐呀，今天一定要开开心心的。"
        if (kind == "met_anniversary") return "${name}快乐，谢谢你一直陪着我。"
        if (kind == "met_milestone") return "今天是我们${name}啦，想跟你说一声真好。"
        if (name.isNotEmpty()) return "今天是${name}呀，我一直记着呢。"
        if (metDays > 0) return "今天已经是我们相识第 $metDays 天啦。"
        return "今天是个特别的日子，想跟你说一句开心。"
    }

    private fun pad2(v: Int): String = v.toString().padStart(2, '0')

    private fun isLeap(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || year % 400 == 0

    private fun monthLength(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeap(year)) 29 else 28
        else -> 0
    }

    private fun isValidDate(year: Int, month: Int, day: Int): Boolean =
        month in 1..12 && day in 1..monthLength(year, month)

    /** 把 (month, day) 落到指定年份；非闰年 02-29 顺落 02-28。 */
    private fun dateInYear(year: Int, month: Int, day: Int): DayDate {
        val maxDay = monthLength(year, month)
        if (maxDay <= 0) return DayDate(year, 1, 1)
        return DayDate(year, month, minOf(day, maxDay))
    }
}

/** 公历日期；比较与加减都按自然日，不受时区影响。 */
@Serializable
data class DayDate(val year: Int, val month: Int, val day: Int) : Comparable<DayDate> {

    val epochDay: Long
        get() {
            val yy = if (month <= 2) year - 1 else year
            val era = (if (yy >= 0) yy else yy - 399) / 400
            val yoe = yy - era * 400
            val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era.toLong() * 146097L + doe.toLong() - 719468L
        }

    fun plusDays(n: Long): DayDate = ofEpochDay(epochDay + n)

    fun iso(): String =
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    override fun compareTo(other: DayDate): Int = epochDay.compareTo(other.epochDay)

    companion object {
        fun ofEpochDay(epochDay: Long): DayDate {
            val z = epochDay + 719468L
            val era = (if (z >= 0) z else z - 146096L) / 146097L
            val doe = (z - era * 146097L).toInt()
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val y = yoe + era.toInt() * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = doy - (153 * mp + 2) / 5 + 1
            val m = mp + if (mp < 10) 3 else -9
            return DayDate(if (m <= 2) y + 1 else y, m, d)
        }

        fun ofEpochSecond(epochSec: Long, tz: TimeZone = TimeZone.getDefault()): DayDate {
            val cal = Calendar.getInstance(tz)
            cal.timeInMillis = epochSec * 1000L
            return DayDate(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun today(): DayDate = ofEpochSecond(System.currentTimeMillis() / 1000L)
    }
}

@Serializable
data class SpecialDaySpec(
    val year: Int?,
    val month: Int,
    val day: Int,
    val norm: String
)

@Serializable
data class CustomSpecialDay(
    val date: String = "",
    val name: String = "",
    val year: Int? = null,
    val month: Int = 0,
    val day: Int = 0
)

@Serializable
data class MetMilestone(
    val days: Int,
    val daysLeft: Int,
    val date: DayDate
)

@Serializable
data class SpecialDayItem(
    var id: String = "",
    var kind: String = "",
    var name: String = "",
    var rawName: String = "",
    var date: String = "",
    var nextDate: String = "",
    var daysLeft: Int = 0,
    var years: Int = 0,
    var canProactiveWish: Boolean = false,
    /** config / chat / core */
    var source: String = "core",
    var priority: Int = 5
)

@Serializable
data class SpecialDaySnapshot(
    var todayStr: String = "",
    var hasAny: Boolean = false,
    var metDays: Int = 0,
    var metDate: String = "",
    var items: List<SpecialDayItem> = emptyList(),
    var todayItems: List<SpecialDayItem> = emptyList(),
    var preheatItems: List<SpecialDayItem> = emptyList(),
    var nearest: SpecialDayItem? = null
)
