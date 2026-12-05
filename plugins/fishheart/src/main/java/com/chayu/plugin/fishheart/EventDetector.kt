package com.chayu.plugin.fishheart

/**
 * 「鱼的心」中文文本事件识别，移植自 AstrBot 插件 main.py 的纯文本判定函数。
 *
 * 只做文本 → 事件的纯函数判定，不持有状态、不依赖平台事件对象；
 * 关键词表、否定词、反问排除与边界过滤全部按原实现逐条保留。
 * 事件名沿用原插件口径（user_msg / praise_soft / seeking / explain / care / dismissive …）。
 */
object EventDetector {

    /** 识别选项：含蓄夸奖开关、群聊/鱼主身份（随结果透传），以及原实现依赖的档位与残余责怪。 */
    data class Options(
        val praiseSoft: Boolean = true,
        val groupMode: Boolean = false,
        val isOwner: Boolean = true,
        val speakerKey: String = "owner",
        val mode: String = EmotionConst.MODE_CALM,
        val blamePressure: Double = 0.0
    )

    /** 单条识别结果：事件名 + 权重 + 说话人信息，raw 为同句的结构化判定摘要。 */
    data class Hit(
        val event: String,
        val weight: Double,
        val speakerKey: String = "owner",
        val isOwner: Boolean = true,
        val raw: String = ""
    )

    /** 夸奖档位：明确夸奖 / 含蓄夸奖 / 不算。 */
    enum class PraiseKind(val code: String) {
        NONE(""),
        PRAISE("praise"),
        SOFT("praise_soft")
    }

    /** 责怪强度：重责 / 中责 / 轻责 / 不记。 */
    enum class BlameLevel(val code: String) {
        NONE(""),
        MILD("blame_mild"),
        MID("blame_mid"),
        HARD("blame_hard")
    }

    /** 晚安档位：明确道晚安 / 只说自己要去睡 / 不算。 */
    enum class GoodnightKind(val code: String) {
        NONE(""),
        GOODNIGHT("goodnight"),
        SLEEP("sleep")
    }

    /** 转发剥离结果：用户本人发言 + 是否含转发块。 */
    data class ForwardedText(val text: String, val hadForward: Boolean)

    /** 一句中文文本识别出的事件与档位。 */
    data class EventHits(
        val praiseKind: PraiseKind = PraiseKind.NONE,
        val blameLevel: BlameLevel = BlameLevel.NONE,
        val isFake: Boolean = false,
        val isFakeComfort: Boolean = false,
        val isDismissive: Boolean = false,
        val isComfort: Boolean = false,
        val isAffection: Boolean = false,
        val isCare: Boolean = false,
        val isSeek: Boolean = false,
        val needExplain: Boolean = false,
        val goodnightKind: GoodnightKind = GoodnightKind.NONE,
        val wakeUp: Boolean = false,
        val earlySleepUrge: Boolean = false,
        val isSkipReply: Boolean = false,
        val hadForward: Boolean = false
    )

    // ---------------------------------------------------------------- 关键词表

    private val KW_BLAME_EXEMPT = listOf(
        "不讨厌你", "不烦你", "没烦你", "不怪你", "不是你的错",
        "不是说你", "没说你", "不是骂你", "不是没用", "没用多久",
        "笨蛋", "笨笨", "笨手笨脚", "笨鸟",
        "小笨蛋", "小笨鱼", "笨鱼", "笨笨鱼", "笨蛋鱼", "小笨蛋鱼",
        "小傻鱼", "傻鱼", "小傻子"
    )

    private val PET_NAMES = listOf(
        "小笨蛋", "小笨鱼", "笨鱼", "笨笨鱼", "笨蛋鱼", "小笨蛋鱼",
        "小傻鱼", "傻鱼", "小傻子", "笨笨", "笨蛋", "大肥鱼"
    )

    private val KW_BLAME_MILD = listOf(
        "你怎么", "为什么总是", "别这样", "这样不行", "这样不对",
        "你不对", "不应该"
    )

    private val KW_MILD_EXEMPT = listOf(
        "你怎么看", "你怎么想", "你怎么说", "你怎么打算",
        "你怎么弄", "你怎么过", "你怎么了", "你怎么啦"
    )

    private val KW_FAKE = listOf(
        "行了别闹", "别闹了", "至于吗", "多大点事", "行了行了", "随便你", "你开心就好", "小题大做"
    )

    private val KW_FAKE_EXEMPT = listOf(
        "随便你点", "随便你选", "随便你挑", "随便你买", "随便你吃", "随便你去"
    )

    private val GUN_OK_TAIL = listOf("吧", "啊", "呀", "开", "蛋", "出去", "你")

    private val GUN_BAD_TAIL = listOf(
        "烫", "动", "轮", "筒", "雪", "珠", "轴", "落", "来", "去",
        "回", "过", "进", "下", "上", "边"
    )

    private const val GUN_LEAD_OK = "，,。！？!?、 \n你给我"

    private val KW_BLAME_HARD_DIRECT = listOf(
        "闭嘴", "废物", "傻逼", "讨厌你", "没用的东西", "滚开", "滚蛋",
        "别烦我"
    )

    private val KW_BLAME_HARD_NEED_YOU = listOf("烦死了", "恶心")

    private val KW_BLAME_MID_DIRECT = listOf("说了多少遍", "不听话")

    private val KW_BLAME_MID_NEED_YOU = listOf("你又这样", "你又来", "怎么又", "每次都", "没用")

    private val KW_BEN_INSULT = listOf(
        "真笨", "好笨", "太笨", "笨死", "笨得", "笨猪", "笨狗",
        "笨东西", "你笨", "笨啊", "笨呢", "是不是笨", "蠢"
    )

    private val KW_AFFECTION = listOf(
        "抱抱", "亲亲", "贴贴", "抱着你", "搂着你",
        "摸摸头", "摸头", "揉揉头", "拍拍头", "顺毛", "蹭蹭", "牵手", "拉拉手", "牵牵手",
        "想你"
    )

    private val KW_COMFORT_CARE = listOf(
        "对不起", "抱歉", "我错了", "别生气", "不气了", "哄",
        "我在呢", "乖", "没事的", "原谅", "辛苦了", "好啦"
    )

    private val KW_COMFORT = KW_COMFORT_CARE + KW_AFFECTION

    private val KW_PRAISE = listOf(
        "厉害", "真棒", "太棒", "好棒", "优秀", "了不起", "佩服",
        "可爱", "喜欢你", "爱你", "谢谢"
    )

    private val KW_PRAISE_SOFT = listOf(
        "小棉袄", "贴心", "懂事", "温柔", "贤惠", "善良", "体贴", "乖巧",
        "省心", "乖宝宝", "乖孩子", "真乖", "好乖", "最乖", "很乖", "挺乖",
        "这么乖", "真听话", "好听话", "小天使"
    )

    private val PRAISE_SOFT_THIRD = listOf(
        "我妈", "我爸", "我女儿", "我儿子", "我朋友", "我室友",
        "我舍友", "我同事", "我妹", "我姐", "我哥", "我弟",
        "他们", "她们", "别人", "他", "她"
    )

    private val PRAISE_SOFT_OBJECT = listOf(
        "这件", "那条", "这首", "这本", "这部", "这个", "那个", "这些", "那些",
        "孩子", "小孩", "小朋友", "狗", "猫", "歌", "电影", "书", "衣服", "裙子",
        "好看", "好听", "好吃", "好玩", "好喝"
    )

    private val PRAISE_SOFT_COMFORT = listOf("别闹", "别哭", "别气", "别怕", "别急", "别吵", "不哭")

    private val KW_SEEK_SELF = listOf(
        "难受", "不开心", "委屈", "想哭", "哭了", "撑不住",
        "害怕", "好怕", "有点怕"
    )

    private val KW_SEEK_PHRASE = listOf("抱抱我", "要抱")

    private val KW_EXPLAIN = listOf(
        "听我解释", "我解释一下", "我解释", "我说清楚", "我跟你说清楚",
        "我不是那个意思", "我没那个意思", "我没有那个意思", "我不是故意",
        "不是故意", "我不是有意的", "我之所以", "是因为我", "因为当时",
        "我承认", "我刚才在", "我刚才因为", "我刚才不是", "我刚才在忙",
        "我刚才没看到", "我刚才没注意", "我刚才手机", "我刚才开会",
        "我刚才加班", "我刚才睡着了", "我刚刚在", "我刚刚因为", "我刚刚不是",
        "我刚刚没", "我刚刚手机", "我当时在", "我当时", "当时我",
        "你先听我说", "你听我说", "听我说", "手机没电", "手机静音",
        "没看到消息", "我没看到", "我没注意", "没注意看", "没来得及回",
        "消息被刷", "在忙没看到"
    )

    private val KW_GOODNIGHT = listOf("晚安", "我睡了", "去睡了", "睡觉了", "先睡", "睡啦", "去睡")

    private val KW_GOODNIGHT_SLEEP_ONLY = KW_GOODNIGHT.filter { it != "晚安" }

    private val BLAME_WORDS = KW_BLAME_HARD_DIRECT + KW_BLAME_HARD_NEED_YOU +
        KW_BLAME_MID_DIRECT + KW_BLAME_MID_NEED_YOU +
        KW_BEN_INSULT + KW_BLAME_MILD

    private val BLAME_WORDS_WITH_BUYING = BLAME_WORDS
    private val BLAME_WORDS_WITHOUT_BUYING = BLAME_WORDS.filter { it != "不应该" }

    private val NEGATIVE_MODES = setOf(
        EmotionConst.MODE_WRONGED,
        EmotionConst.MODE_ANGRY,
        EmotionConst.MODE_AFRAID,
        EmotionConst.MODE_SHUT
    )

    private val ANGRY_OR_WORSE = setOf(
        EmotionConst.MODE_ANGRY,
        EmotionConst.MODE_AFRAID,
        EmotionConst.MODE_SHUT
    )

    // ---------------------------------------------------------------- 预编译正则

    private val MILD_QUESTION_RE = Regex(
        """你怎么(?:会)?(?:知道|发现|看出|看出来|判断|确定|猜到|""" +
            """想到|找到|学会|做到|弄到|打开|操作|设置)"""
    )

    private val MILD_STATE_QUESTION_RE = Regex(
        """你怎么(?:还|还这么|这么)?""" +
            """(?:醒着|醒了|醒|没睡|不睡|睡|起|来|回|在|到|走|去|""" +
            """忙|有空|这么(?:晚|早|久))"""
    )

    private val MILD_PRAISE_RE = Regex(
        """你怎么(?:会|能|可以)?(?:这么|那么|如此|真|太|好|越来越|越发)""" +
            """(?:可爱|棒|厉害|优秀|了不起|乖|乖巧|贴心|懂事|温柔|善良|体贴|""" +
            """贤惠|省心|听话|聪明|甜|好看|漂亮|美|帅|招人喜欢|让人喜欢|讨人喜欢|""" +
            """好(?!意思|像|吧|吗|了))"""
    )

    private val DEFENSE_CLAUSE_RE = Regex(
        """(?:谁|他)(?:敢)?(?:骂|说|欺负|惹|凶)你[^，。！？!?；;\n]*"""
    )

    private val REPORT_CLAUSE_RE = Regex(
        """([^，,。！？!?；;\n]{1,10})""" +
            """(?:说|說|骂|罵|讲|講|嫌|觉得|覺得|吐槽|抱怨)你""" +
            """[^，,。！？!?；;\n]*"""
    )

    private val REPORT_FIRST_PERSON_RE = Regex(
        """(?:^|[^跟对對向同和朝给給替帮幫让讓叫])""" +
            """我(?:自己|个人|個人|本人|们|們)?""" +
            """(?:也|都|就|才|又|还|還|还是|還是|真|真的|真心|很|好|太|挺|非常|特别|特別|""" +
            """有点|有點|有些|一直|总是|總是|总|總|老|老是|倒|反而|其实|其實|实在|實在|""" +
            """确实|確實|的确|的確|只是|只|就是|本来|本來|原本|简直|簡直|完全|彻底|徹底|""" +
            """现在|現在|刚才|剛才|刚刚|剛剛|突然|忽然|好像|似乎|仿佛|大概|可能|是|""" +
            """越来越|越來越|越发|越發)*${'$'}"""
    )

    private val REPORT_NEG_RE = Regex(
        """(?:不(?:太|算|会|會|敢|想|是|是在|怎么|怎麼)?|""" +
            """没|沒|没有|沒有|并非|並非|未|别|別|莫|勿|从未|從未|从没|從沒|没在|沒在)${'$'}"""
    )

    private val CLAUSE_IMPERATIVE_RE = Regex(
        """^(?:你给我|给我)?""" +
            """(?:闭嘴|滚(?:开|蛋|出去)?|别烦我|别这样|少废话)""" +
            """(?:吧|啊|呀|了|啦)?${'$'}"""
    )

    private val CLAUSE_SPLIT_RE = Regex("""([，,。！？!?；;\n])""")

    private val FORWARD_BLOCK_HEADER_RE = Regex(
        """^\s*\[(?:聊天记录|合并转发|转发(?:的)?聊天记录|转发消息|转发)\]\s*(?:${'$'}|[:：]|\s+)"""
    )

    private val FORWARD_SPEAKER_LINE_RE = Regex("""^\s*QQ用户(?:\s*\(\d+\))?\s*[:：]""")

    private val INLINE_REPLY_TAG_RE = Regex("""^\s*\[(?:回复|引用)[^\]]{1,120}\]\s*""")

    private val PRAISE_STRONG_RE = Regex(
        """你(真|太|好)棒""" +
            """|你(真|太|好)厉害""" +
            """|你真(优秀|可爱|了不起)""" +
            """|你真好|你对我真好|真好(呀|啊|呢)""" +
            """|(真|太|好)牛(逼|啊|了|！|!|${'$'})""" +
            """|夸(夸)?你|值得夸|该夸夸"""
    )

    private val PRAISE_NEG_RE = Regex(
        """不(够|太)?(厉害|棒|优秀|可爱|乖巧|贴心|懂事|温柔|乖|省心|听话|善良)"""
    )

    private val PRAISE_BARE_GUAI_RE = Regex("""^乖(呀|哦|啦|哈|～|~|!|！|。|，|,)*${'$'}""")

    private val PRAISE_SOFT_QUESTION_RE = Regex("""是不是|有没有|难道""")

    private val AFFECTION_EXTRA_RE = Regex(
        """(?:摸摸|揉揉|拍拍)你(?:的)?头|(?:牵着|拉着|牵牵|拉拉)你(?:的)?手"""
    )

    private val COMFORT_NEG_RE = Regex(
        """(?:不想要|不想|不要|不给|不让|不准|不许|不跟你|不和你|不|别|没)""" +
            """(?:再)?(?:跟你|和你|给我|让我|来|去)?""" +
            """(?:贴贴|抱抱我|抱抱|抱你|抱我|亲亲|抱着你|搂着你|搂你|""" +
            """摸摸你(?:的)?头|揉揉你(?:的)?头|拍拍你(?:的)?头|""" +
            """摸摸头|摸头|揉揉头|拍拍头|顺毛|蹭蹭|""" +
            """牵手|拉拉手|牵牵手|(?:牵着|拉着|牵牵|拉拉)你(?:的)?手)"""
    )

    private val MISS_NEG_RE = Regex("""(?<!不是)(?:不想你|没想你|别想你)""")

    private val CENGCENG_BAD_RE = Regex("""蹭蹭(?:热|网|饭|课|车|空|灰|泥|油|鞋|地|墙)""")

    private val SEEK_PHRASE_RE = Regex(
        """(?<!不)(?<!别)(?<!没)(?<!不想)(?<!不要)(?<!不想要)(?<!没想)(?:抱抱我|要抱)"""
    )

    private val GOODNIGHT_NEG_RE = Regex(
        """(?:千万别|先别|可别|别|不要|不想|不准|不许|不能|不|还没|没)""" +
            """(?:给我|跟我|对我|和你|跟你|再|快|早点|急着|这么早)?""" +
            """(?:说|道)?""" +
            """(?:晚安|去睡|先睡|睡觉|睡啦|睡了|睡)"""
    )

    private val GOODNIGHT_CLAUSE_RE = Regex("""[^，,。！!？?；;\n]+[？?]?""")

    private val GOODNIGHT_META_RE = Regex(
        """(?:睡前(?:自然)?(?:道|发|主动)?晚安|晚安(?:功能|模式|提示|机制|开关|抓包|拆台|测试|模板|文案|脚本|配置|触发|消息|词)""" +
            """|(?:道|说)(?:过|完)晚安|(?:发|回|说)了(?:个|一声|一句)?晚安""" +
            """|(?:功能|机制|触发|测试|配置|开关|抓包|拆台|代码|逻辑|规则))"""
    )

    private val GOODNIGHT_Q_WORDS_RE = Regex(
        """(?:是不是|有没有|要不要|能不|行不|怎么|为什么|为啥|几点|什么时候|干嘛|难道)"""
    )

    private val GOODNIGHT_TAIL_Q_RE = Regex(
        """(?:晚安|我睡了|去睡了|睡觉了|先睡|睡啦|去睡)(?:了)?(?:吗|么|没(?:有)?|不|嘛)?[？?]""" +
            """|(?:晚安|我睡了|去睡了|睡觉了|先睡|睡啦|去睡)(?:了)?(?:吗|么|没(?:有)?)(?=${'$'}|[？?！!~～\s])"""
    )

    private val GOODNIGHT_URGE_HER_RE = Regex(
        """(?:(?<![陪跟和给帮替想爱抱亲哄])(?:你|您)[^，,。！!？?；;\n]{0,4}""" +
            """|(?:快点|快|赶紧|早点|赶快|抓紧|乖乖|好好)(?:去)?""" +
            """|(?:叫|让|劝|催|陪|哄|带)(?:你|您))""" +
            """(?:去睡了|睡觉了|先睡|睡啦|去睡)"""
    )

    private val GOODNIGHT_SELF_SLEEP_RE = Regex(
        """(?<![给帮替叫让劝催陪哄带])我(?:也|先|就|要|得|准备|打算|快|早点|赶紧|先去|也去|要去|准备去|打算去|快去|早点去|补(?:个)?觉|困了|累了){0,3}""" +
            """(?:睡了|去睡了|睡觉了|先睡|睡啦|去睡)"""
    )

    private val GOODNIGHT_THIRD_RE = Regex(
        """(?:室友|舍友|同学|同事|朋友|家人|我爸|我妈|老爸|老妈|我哥|我姐|我弟|我妹|""" +
            """儿子|女儿|孩子|小孩|猫|狗|宠物|别人|群友|老板|领导|他们|她们|他|她|它)"""
    )

    private val GOODNIGHT_THIRD_GN_RE = Regex(
        """(?:(?:给|跟|对|向)(?:室友|舍友|同学|同事|朋友|家人|我爸|我妈|老板|领导|别人|群友|他们|她们|他|她)[^，,。！!？?；;\n]{0,4}晚安""" +
            """|(?:室友|舍友|同学|同事|朋友|家人|我爸|我妈|老板|领导|别人|群友|他们|她们|他|她)[^，,。！!？?；;\n]{0,4}(?:说|发|道|回)[^，,。！!？?；;\n]{0,2}晚安)"""
    )

    private val GOODNIGHT_PAST_OR_IF_RE = Regex(
        """(?:昨天|昨晚(?!安)|昨夜|前天|之前|以前|上次|那次|那晚(?!安)|如果|要是|假如|万一|假设)"""
    )

    private val EARLY_SLEEP_URGE_RE = Regex(
        """(?:早点睡|早些睡|早点去睡|早些去睡|早点休息|早些休息|快去睡|快睡吧|先去睡|先睡吧|去睡觉吧|去睡吧|乖乖去睡|乖乖睡觉|别太晚睡)"""
    )

    private val EARLY_SLEEP_URGE_NEG_RE = Regex(
        """(?:别|不要|不用|不必|先别|别急着|不急着|不想|没想|还没|还没到|不用急着)""" +
            """(?:这么早|太早|早点|早些|快|先|去)?""" +
            """(?:睡|去睡|睡觉|休息)"""
    )

    private val EARLY_SLEEP_STAY_AWAKE_HER_RE = Regex(
        """(?:你|您)(?:先)?(?:别|不要|不用|不必|先别)(?:这么早|太早|急着)?(?:去)?(?:睡|休息)""" +
            """|(?:别|不要)(?:这么早|太早)(?:去)?(?:睡|休息)"""
    )

    private val EARLY_SLEEP_FUTURE_OR_HABIT_RE = Regex(
        """(?:明天|明晚|后天|下周|下次|以后|改天|平时|每天|往后)"""
    )

    private val WAKE_UP_NEG_RE = Regex(
        """(?:还没|没|不想|不要|不|别|未)(?:这么早|那么早|太早|早点)?(?:睡)?(?:醒|起床|起来)"""
    )

    private val WAKE_UP_FUTURE_RE = Regex(
        """(?:昨天|昨晚(?!安)|昨夜|前天|明天|后天|明早|等(?:我|会儿|一会)?|待会|回头|如果|要是|假如|万一)"""
    )

    private val WAKE_UP_HIT_RE = Regex(
        """(?:(?:刚)?睡醒(?:了|啦)|刚醒|刚睡醒|刚眯醒|补完觉|午睡醒|醒了|醒啦|""" +
            """(?:刚)?起床(?:了|啦)|刚起床|我起来(?:了|啦)|起来啦|早安|早上好)"""
    )

    private val WAKE_UP_ASK_RE = Regex(
        """(?:醒|起床|起来)(?:了)?(?:吗|么|没(?:有)?)(?=${'$'}|[？?！!~～\s])"""
    )

    private val YOU_RE = Regex("""(?:你|您)""")

    private val CHAT_CHECKIN_SKIP_PURE_RE = Regex(
        """^[\s`*_\[\]【】()（）"'“”「」『』]*SKIP[\s`*_\[\]【】()（）"'“”「」『』。.!！]*${'$'}""",
        RegexOption.IGNORE_CASE
    )

    private val CHAT_CHECKIN_SKIP_WITH_REASON_RE = Regex(
        """^[\s`*_\[\]【】()（）"'“”「」『』]*SKIP[\s`*_\[\]【】()（）"'“”「」『』]*[：:（(\-—,，]""",
        RegexOption.IGNORE_CASE
    )

    private val THINK_PAIR_RE = Regex(
        """<(think|thinking|thought)>[\s\S]*?</\1>""",
        RegexOption.IGNORE_CASE
    )

    private val THINK_UNCLOSED_RE = Regex(
        """<(?:think|thinking|thought)>[\s\S]*${'$'}""",
        RegexOption.IGNORE_CASE
    )

    private val THINK_STRAY_CLOSE_RE = Regex(
        """^[\s\S]*?</(?:think|thinking|thought)>\s*""",
        RegexOption.IGNORE_CASE
    )

    private val THINK_CLOSE_RE = Regex(
        """</(?:think|thinking|thought)>""",
        RegexOption.IGNORE_CASE
    )

    private val FENCE_RE = Regex(
        """^```[a-zA-Z0-9_-]*\s*\n?(.*?)\n?```${'$'}""",
        RegexOption.DOT_MATCHES_ALL
    )

    // ---------------------------------------------------------------- 对外入口

    /**
     * 识别一句文本，返回事件列表（按优先级排列）。
     *
     * 主事件与原 `_perceive_events` 的判定顺序一致：敷衍式哄 → 责怪三档 → 不耐烦 →
     * 说清楚 → 含蓄夸奖 → 真诚哄 / 亲昵 / 安抚 → 晚安 / 夸奖 / 撒娇 → 普通说话；
     * wake_up / early_sleep_urge / skip_reply 在原代码里属于独立场景判定，作为附加命中一并返回。
     * 权重固定 1.0：原插件的渠道权重与群友系数在应用事件时按会话计算，识别层不预先折算。
     */
    fun detect(text: String, options: Options = Options()): List<Hit> {
        val forwarded = stripForwardedText(text)
        val t = forwarded.text
        if (t.isEmpty()) {
            return if (forwarded.hadForward) listOf(hit("user_msg", options, "")) else emptyList()
        }

        val hits = analyzeStripped(
            t,
            forwarded.hadForward,
            options.mode,
            options.blamePressure,
            options.praiseSoft
        )
        val out = ArrayList<Hit>(4)
        val primary = primaryEvent(hits)
        if (primary.isNotEmpty()) out.add(hit(primary, options, summary(hits)))
        if (hits.wakeUp) out.add(hit("wake_up", options, ""))
        if (hits.earlySleepUrge) out.add(hit("early_sleep_urge", options, ""))
        if (hits.isSkipReply) out.add(hit("skip_reply", options, ""))
        return out
    }

    /**
     * 结构化识别：返回全部档位与布尔判定，供需要明细的调用方使用。
     *
     * 主事件仍按原顺序只取最高优先级的一档；`mode` 与 `blamePressure` 用于对齐
     * 原实现里「负向档才判敷衍」「非日常档才算解释」「日常档低压力时哄记为亲昵」的分支。
     */
    fun analyze(
        text: String,
        mode: String = EmotionConst.MODE_CALM,
        blamePressure: Double = 0.0,
        softPraise: Boolean = true
    ): EventHits {
        val forwarded = stripForwardedText(text)
        return analyzeStripped(forwarded.text, forwarded.hadForward, mode, blamePressure, softPraise)
    }

    private fun primaryEvent(h: EventHits): String = when {
        h.isFakeComfort -> "fake_comfort"
        h.blameLevel != BlameLevel.NONE -> h.blameLevel.code
        h.isDismissive -> "dismissive"
        h.needExplain -> "explain"
        h.praiseKind == PraiseKind.SOFT -> "praise_soft"
        h.isComfort -> "comfort"
        h.isAffection -> "affection"
        h.isCare -> "care"
        h.goodnightKind != GoodnightKind.NONE -> "goodnight"
        h.praiseKind == PraiseKind.PRAISE -> "praise"
        h.isSeek -> "seeking"
        else -> "user_msg"
    }

    private fun hit(event: String, options: Options, raw: String): Hit = Hit(
        event = event,
        weight = 1.0,
        speakerKey = options.speakerKey,
        isOwner = options.isOwner,
        raw = raw
    )

    private fun summary(h: EventHits): String = buildString {
        append("blameLevel=").append(if (h.blameLevel == BlameLevel.NONE) "none" else h.blameLevel.code)
        append(";praiseKind=").append(if (h.praiseKind == PraiseKind.NONE) "none" else h.praiseKind.code)
        append(";goodnightKind=").append(if (h.goodnightKind == GoodnightKind.NONE) "none" else h.goodnightKind.code)
        append(";fake=").append(h.isFake)
        append(";fakeComfort=").append(h.isFakeComfort)
        append(";dismissive=").append(h.isDismissive)
        append(";comfort=").append(h.isComfort)
        append(";affection=").append(h.isAffection)
        append(";care=").append(h.isCare)
        append(";seeking=").append(h.isSeek)
        append(";explain=").append(h.needExplain)
        append(";wakeUp=").append(h.wakeUp)
        append(";earlySleepUrge=").append(h.earlySleepUrge)
        append(";skipReply=").append(h.isSkipReply)
        append(";hadForward=").append(h.hadForward)
    }

    private fun analyzeStripped(
        t: String,
        hadForward: Boolean,
        mode: String,
        blamePressure: Double,
        softPraise: Boolean
    ): EventHits {
        var hits = EventHits(hadForward = hadForward)
        if (t.isEmpty()) return hits

        hits = hits.copy(wakeUp = hitsWakeUp(t), earlySleepUrge = hitsEarlySleepUrge(t))

        var dismissiveOnly = false
        if (mode in NEGATIVE_MODES && hitsFake(t)) {
            if (hasComfortKw(cleanComfortText(t))) {
                return hits.copy(isFake = true, isFakeComfort = true)
            }
            dismissiveOnly = true
            hits = hits.copy(isFake = true)
        }

        val blameText = stripDefense(stripThirdParty(t))
        val level = when {
            hitsBlameHard(blameText) -> BlameLevel.HARD
            hitsBlameMid(blameText) -> BlameLevel.MID
            hitsBlameMild(blameText) -> BlameLevel.MILD
            else -> BlameLevel.NONE
        }
        if (level != BlameLevel.NONE) return hits.copy(blameLevel = level)

        if (dismissiveOnly) {
            return if (mode in ANGRY_OR_WORSE) {
                hits.copy(blameLevel = BlameLevel.MILD, isDismissive = true)
            } else {
                hits.copy(isDismissive = true)
            }
        }

        if (mode != EmotionConst.MODE_CALM && hitsExplain(t)) {
            return hits.copy(needExplain = true)
        }

        val praise = hitsPraise(t, softPraise)
        if (praise == PraiseKind.SOFT) return hits.copy(praiseKind = PraiseKind.SOFT)

        if (hitsComfort(t)) {
            val coax = t.contains("乖") && PRAISE_SOFT_COMFORT.any { t.contains(it) }
            return when {
                coax -> hits.copy(isComfort = true)
                mode != EmotionConst.MODE_CALM || blamePressure > 0.5 -> hits.copy(isComfort = true)
                hitsAffection(t) -> hits.copy(isAffection = true)
                else -> hits.copy(isCare = true)
            }
        }

        return hits.copy(
            goodnightKind = goodnightKind(t),
            praiseKind = praise,
            isSeek = hitsSeek(t),
            isSkipReply = isChatCheckinSkipReply(t)
        )
    }

    // ---------------------------------------------------------------- 敷衍

    /** 判断是否命中「敷衍」，但「随便你点什么都行」是把选择权给他，不算。 */
    fun hitsFake(text: String): Boolean {
        for (k in KW_FAKE) {
            if (!text.contains(k)) continue
            if (k == "随便你" && KW_FAKE_EXEMPT.any { text.contains(it) }) continue
            return true
        }
        return false
    }

    // ---------------------------------------------------------------- 责怪

    /** 把「其实不是在骂她」的说法先抹掉，再拿去做责怪匹配。 */
    fun blameProbe(text: String): String {
        var probe = text
        for (k in KW_BLAME_EXEMPT) {
            if (probe.contains(k)) probe = probe.replace(k, "□".repeat(k.length))
        }
        return probe
    }

    /** 判断是否构成重责（含「滚」单独使用的边界判定）。 */
    fun hitsBlameHard(text: String): Boolean {
        val probe = blameProbe(text)
        if (KW_BLAME_HARD_DIRECT.any { probe.contains(it) }) return true
        if (probe.contains("你") && KW_BLAME_HARD_NEED_YOU.any { probe.contains(it) }) return true
        return hitsGun(probe)
    }

    /** 判断是否构成中责（要求句中出现「你」，昵称句里的「笨」按打趣算）。 */
    fun hitsBlameMid(text: String): Boolean {
        val probe = blameProbe(text)
        if (KW_BLAME_MID_DIRECT.any { probe.contains(it) }) return true
        if (!probe.contains("你")) return false
        if (KW_BLAME_MID_NEED_YOU.any { probe.contains(it) }) return true
        if (PET_NAMES.any { text.contains(it) }) return false
        return KW_BEN_INSULT.any { probe.contains(it) }
    }

    /** 判断是否构成轻责：「你怎么看」「你怎么了」是提问，不是责怪。 */
    fun hitsBlameMild(text: String): Boolean {
        if (PET_NAMES.any { text.contains(it) }) return false
        for (k in KW_BLAME_MILD) {
            if (!text.contains(k)) continue
            if (k == "你怎么" && (
                KW_MILD_EXEMPT.any { text.contains(it) } ||
                    MILD_QUESTION_RE.containsMatchIn(text) ||
                    MILD_STATE_QUESTION_RE.containsMatchIn(text) ||
                    MILD_PRAISE_RE.containsMatchIn(text)
                )
            ) continue
            if (k == "不应该" && !hitsBuying(text)) continue
            return true
        }
        return false
    }

    /** 判断「不应该」是否明确指向她：只认「你 + 不应该 + 动词」，反问确认不算。 */
    fun hitsBuying(text: String): Boolean {
        var start = 0
        while (true) {
            val i = text.indexOf("不应该", start)
            if (i < 0) return false
            start = i + 1
            if (i == 0 || text[i - 1] != '你') continue
            if (text.substring(i + 3, minOf(i + 4, text.length)) == "是") continue
            return true
        }
    }

    /** 判断句子里有没有值得让模型再判一次的责怪词。 */
    fun hasBlameCandidate(text: String): Boolean {
        if (text.isEmpty()) return false
        val words = if (hitsBuying(text)) BLAME_WORDS_WITH_BUYING else BLAME_WORDS_WITHOUT_BUYING
        return words.any { text.contains(it) } || hitsGun(text)
    }

    /** 判断「滚」是否单独使用（滚烫 / 滚动 / 滚去睡 都不算）。 */
    fun hitsGun(text: String): Boolean {
        if (text.contains("给我滚") || text.contains("滚出去")) return true
        var start = 0
        while (true) {
            val i = text.indexOf('滚', start)
            if (i < 0) return false
            start = i + 1
            if (i > 0 && text[i - 1] !in GUN_LEAD_OK) continue
            val tail = text.substring(i + 1)
            if (tail.isNotEmpty() && GUN_BAD_TAIL.any { tail.startsWith(it) }) continue
            if (tail.isEmpty() || text[i + 1] in "，,。！？!?、 \n") return true
            if (GUN_OK_TAIL.any { tail.startsWith(it) }) return true
        }
    }

    // ---------------------------------------------------------------- 过滤

    /** 抹掉没有第二人称、也不是对她祈使的小句（旁人 / 转述不凑成责怪）。 */
    fun stripThirdParty(text: String): String {
        val parts = splitKeepingSeparators(text)
        val out = StringBuilder(text.length)
        for (part in parts) {
            if (part.isEmpty()) continue
            if (part.matches(CLAUSE_SPLIT_RE)) {
                out.append(part)
                continue
            }
            if (part.contains("你") || CLAUSE_IMPERATIVE_RE.containsMatchIn(part.trim())) {
                out.append(part)
            } else {
                out.append("□".repeat(part.length))
            }
        }
        return out.toString()
    }

    /** 摘掉替她出头的从句与第三方转述，只留下冲她本人的话。 */
    fun stripDefense(text: String): String {
        val probe = DEFENSE_CLAUSE_RE.replace(text, "")
        return REPORT_CLAUSE_RE.replace(probe) { m ->
            val sub = m.groupValues[1]
            when {
                REPORT_NEG_RE.containsMatchIn(sub) -> ""
                REPORT_FIRST_PERSON_RE.containsMatchIn(sub) -> m.value
                else -> ""
            }
        }
    }

    private fun splitKeepingSeparators(text: String): List<String> {
        val parts = ArrayList<String>()
        var last = 0
        for (m in CLAUSE_SPLIT_RE.findAll(text)) {
            parts.add(text.substring(last, m.range.first))
            parts.add(m.value)
            last = m.range.last + 1
        }
        parts.add(text.substring(last))
        return parts
    }

    // ---------------------------------------------------------------- 转发剥离

    /**
     * 剥离合并转发聊天记录与内联引用前缀，返回用户本人发言与是否含转发块。
     *
     * 只保留文本标记层（[聊天记录] / [转发] 截断、QQ用户: 行、[回复 ...] 括注）；
     * 原实现里的消息链组件层依赖 AstrBot 事件对象，改成纯文本输入后不再处理。
     */
    fun stripForwardedText(text: String): ForwardedText {
        var hadForward = false
        var source = text

        for (attempt in 0 until 3) {
            val m = INLINE_REPLY_TAG_RE.find(source) ?: break
            if (m.range.first != 0) break
            source = source.substring(m.range.last + 1)
        }

        if (source.isBlank()) return ForwardedText("", hadForward)

        val keptLines = ArrayList<String>()
        for (line in source.lines()) {
            if (FORWARD_BLOCK_HEADER_RE.containsMatchIn(line)) {
                hadForward = true
                break
            }
            if (FORWARD_SPEAKER_LINE_RE.containsMatchIn(line)) {
                hadForward = true
                continue
            }
            keptLines.add(line)
        }

        return ForwardedText(keptLines.joinToString("\n").trim(), hadForward)
    }

    // ---------------------------------------------------------------- 夸奖

    /**
     * 夸奖识别：返回 PRAISE（明确）/ SOFT（含蓄）/ NONE（不算）。
     *
     * `soft = false` 时退回旧口径，只认明确夸奖词。
     */
    fun hitsPraise(text: String, soft: Boolean = true): PraiseKind {
        val t = text.trim()
        if (t.isEmpty() || PRAISE_NEG_RE.containsMatchIn(t)) return PraiseKind.NONE
        if (KW_PRAISE.any { t.contains(it) } || PRAISE_STRONG_RE.containsMatchIn(t)) {
            return PraiseKind.PRAISE
        }
        if (soft && hitsPraiseSoft(t)) return PraiseKind.SOFT
        return PraiseKind.NONE
    }

    /** 间接夸奖：必须能确认是在夸她，而不是在说别人、哄小孩或反问。 */
    fun hitsPraiseSoft(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || PRAISE_SOFT_COMFORT.any { t.contains(it) }) return false
        val tail = t.trimEnd('。', '！', '!', '～', '~', ' ')
        if (tail.endsWith("吗") || tail.endsWith("么") || tail.endsWith("不")) return false
        if (PRAISE_SOFT_QUESTION_RE.containsMatchIn(t)) return false
        val hit = KW_PRAISE_SOFT.any { t.contains(it) } || PRAISE_BARE_GUAI_RE.matches(t)
        if (!hit) return false
        if (!t.contains("你") && PRAISE_SOFT_THIRD.any { t.contains(it) }) return false
        if (!t.contains("你") && (
            t.length > 6 || PRAISE_SOFT_OBJECT.any { t.contains(it) }
            )
        ) return false
        return true
    }

    // ---------------------------------------------------------------- 哄 / 亲昵

    /** 判断「乖 / 抱抱 / 想你 / 贴贴 / 摸摸头 / 蹭蹭」说的是别人或别的东西，不算对她。 */
    fun comfortNotForHer(text: String): Boolean {
        val t = text.trim()
        if (t.contains("你")) return false
        return (PRAISE_SOFT_THIRD + PRAISE_SOFT_OBJECT).any { t.contains(it) }
    }

    /** 剥掉否定亲近表达、否定想念与非亲昵语境的「蹭蹭」，再用于亲昵 / 哄她判定。 */
    fun cleanComfortText(text: String): String {
        var cleaned = COMFORT_NEG_RE.replace(text, "")
        cleaned = MISS_NEG_RE.replace(cleaned, "")
        return CENGCENG_BAD_RE.replace(cleaned, "")
    }

    /** 判断清洗后的文本是否含亲昵举动或想念的关键词。 */
    fun hasAffectionKw(cleaned: String): Boolean {
        return KW_AFFECTION.any { cleaned.contains(it) } || AFFECTION_EXTRA_RE.containsMatchIn(cleaned)
    }

    /** 判断清洗后的文本是否含哄 / 安抚 / 亲昵的关键词。 */
    fun hasComfortKw(cleaned: String): Boolean {
        return KW_COMFORT.any { cleaned.contains(it) } || AFFECTION_EXTRA_RE.containsMatchIn(cleaned)
    }

    /** 判断是否包含面向她的亲昵举动或想念（抱抱 / 贴贴 / 亲亲 / 摸摸头 / 牵手 / 想你等）。 */
    fun hitsAffection(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || PRAISE_NEG_RE.containsMatchIn(t) || comfortNotForHer(t)) return false
        val cleaned = cleanComfortText(t)
        if (!hasAffectionKw(cleaned)) return false
        val askHug = cleaned.contains("抱抱我") && !(
            KW_AFFECTION.any { it != "抱抱" && cleaned.contains(it) } ||
                AFFECTION_EXTRA_RE.containsMatchIn(cleaned)
            )
        return !askHug
    }

    /** 判断是否构成真诚哄 / 安抚 / 亲昵（「抱抱我」讨抱让给撒娇，排除夸奖否定与第三方）。 */
    fun hitsComfort(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || PRAISE_NEG_RE.containsMatchIn(t) || comfortNotForHer(t)) return false
        val cleaned = cleanComfortText(t)
        if (!hasComfortKw(cleaned)) return false
        val askHug = cleaned.contains("抱抱我") && !(
            KW_COMFORT.any { it != "抱抱" && cleaned.contains(it) } ||
                AFFECTION_EXTRA_RE.containsMatchIn(cleaned)
            )
        return !askHug
    }

    // ---------------------------------------------------------------- 撒娇 / 解释

    /** 求安慰 / 撒娇：只认「在说自己的情绪」，问她情绪不算。 */
    fun hitsSeek(text: String): Boolean {
        if (SEEK_PHRASE_RE.containsMatchIn(COMFORT_NEG_RE.replace(text, ""))) return true
        val hasMe = text.contains("我")
        val hasYou = text.contains("你")
        for (k in KW_SEEK_SELF) {
            var i = text.indexOf(k)
            while (i >= 0) {
                val before = text.substring(maxOf(0, i - 3), i)
                if (before.contains("我")) return true
                if (before.contains("你") || (hasYou && !hasMe)) {
                    i = text.indexOf(k, i + 1)
                    continue
                }
                if (!hasYou) return true
                i = text.indexOf(k, i + 1)
            }
        }
        return false
    }

    /** 判断是否是他在解释原因 / 当时的想法（只认明确的第一人称解释）。 */
    fun hitsExplain(text: String): Boolean = KW_EXPLAIN.any { text.contains(it) }

    // ---------------------------------------------------------------- 作息

    /**
     * 判定是否向她道晚安或说自己要去睡：GOODNIGHT / SLEEP / NONE。
     *
     * 先剔除否定与劝留表达，再排除问句、第二人称劝睡、第三方主语、功能讨论与过去 / 假设语境。
     */
    fun goodnightKind(text: String): GoodnightKind {
        val t = text.trim()
        if (t.isEmpty()) return GoodnightKind.NONE
        var found = GoodnightKind.NONE
        for (m in GOODNIGHT_CLAUSE_RE.findAll(t)) {
            val rawSeg = m.value.trim()
            if (rawSeg.isEmpty()) continue
            val hasQmark = rawSeg.endsWith("?") || rawSeg.endsWith("？")
            val seg = GOODNIGHT_NEG_RE.replace(rawSeg, "").trim()
            if (seg.isEmpty() || KW_GOODNIGHT.none { seg.contains(it) }) continue
            if (GOODNIGHT_META_RE.containsMatchIn(rawSeg)) continue
            if (hasQmark || GOODNIGHT_Q_WORDS_RE.containsMatchIn(seg) ||
                GOODNIGHT_TAIL_Q_RE.containsMatchIn(seg)
            ) continue
            if (seg.contains("晚安")) {
                if (GOODNIGHT_THIRD_GN_RE.containsMatchIn(seg) ||
                    GOODNIGHT_PAST_OR_IF_RE.containsMatchIn(seg)
                ) continue
                return GoodnightKind.GOODNIGHT
            }
            if (KW_GOODNIGHT_SLEEP_ONLY.any { seg.contains(it) }) {
                if (GOODNIGHT_PAST_OR_IF_RE.containsMatchIn(seg)) continue
                if (!GOODNIGHT_SELF_SLEEP_RE.containsMatchIn(seg)) {
                    if (GOODNIGHT_THIRD_RE.containsMatchIn(seg)) continue
                    if (GOODNIGHT_URGE_HER_RE.containsMatchIn(seg)) continue
                }
                if (found == GoodnightKind.NONE) found = GoodnightKind.SLEEP
            }
        }
        return found
    }

    /** 判断是否在道晚安或说自己要去睡。 */
    fun hitsGoodnight(text: String): Boolean = goodnightKind(text) != GoodnightKind.NONE

    /** 判定鱼主是否在催她早点去睡（排除否定、劝留、问句、第三方与泛指）。 */
    fun hitsEarlySleepUrge(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        if (EARLY_SLEEP_STAY_AWAKE_HER_RE.containsMatchIn(t)) return false
        for (m in GOODNIGHT_CLAUSE_RE.findAll(t)) {
            val rawSeg = m.value.trim()
            if (rawSeg.isEmpty()) continue
            val hasQmark = rawSeg.endsWith("?") || rawSeg.endsWith("？")
            val seg = EARLY_SLEEP_URGE_NEG_RE
                .replace(GOODNIGHT_NEG_RE.replace(rawSeg, ""), "")
                .trim()
            if (seg.isEmpty()) continue
            if (!(EARLY_SLEEP_URGE_RE.containsMatchIn(seg) ||
                    GOODNIGHT_URGE_HER_RE.containsMatchIn(seg))
            ) continue
            if (GOODNIGHT_META_RE.containsMatchIn(rawSeg)) continue
            if (hasQmark || GOODNIGHT_Q_WORDS_RE.containsMatchIn(seg) ||
                GOODNIGHT_TAIL_Q_RE.containsMatchIn(seg)
            ) continue
            if (GOODNIGHT_PAST_OR_IF_RE.containsMatchIn(seg) ||
                EARLY_SLEEP_FUTURE_OR_HABIT_RE.containsMatchIn(seg)
            ) continue
            if (GOODNIGHT_THIRD_RE.containsMatchIn(seg) && !YOU_RE.containsMatchIn(seg)) continue
            return true
        }
        return false
    }

    /** 判断鱼主是否在报自己醒来 / 早安（排除否定、问她、未来计划与第三方）。 */
    fun hitsWakeUp(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        for (m in GOODNIGHT_CLAUSE_RE.findAll(t)) {
            val rawSeg = m.value.trim()
            if (rawSeg.isEmpty() || rawSeg.endsWith("?") || rawSeg.endsWith("？")) continue
            if (GOODNIGHT_Q_WORDS_RE.containsMatchIn(rawSeg) ||
                WAKE_UP_ASK_RE.containsMatchIn(rawSeg)
            ) continue
            if (WAKE_UP_FUTURE_RE.containsMatchIn(rawSeg)) continue
            val seg = WAKE_UP_NEG_RE.replace(rawSeg, "").trim()
            if (seg.isEmpty() || !WAKE_UP_HIT_RE.containsMatchIn(seg)) continue
            if (GOODNIGHT_THIRD_RE.containsMatchIn(seg)) continue
            if (seg.contains("你") && !seg.contains("我") &&
                !seg.contains("早安") && !seg.contains("早上好")
            ) continue
            return true
        }
        return false
    }

    // ---------------------------------------------------------------- 模型输出

    /** 清除思考模型输出里的思维链标签（DeepSeek-R1 / Qwen3 等）。 */
    fun stripThinkTags(raw: String): String {
        if (raw.isEmpty()) return ""
        var s = THINK_PAIR_RE.replace(raw, "")
        s = THINK_UNCLOSED_RE.replace(s, "")
        if (THINK_CLOSE_RE.containsMatchIn(s)) {
            s = THINK_STRAY_CLOSE_RE.replace(s, "")
        }
        return s.trim()
    }

    /** 判断模型输出是否为停聊轻问的弃权标记 SKIP（兼容代码块 / 粗体 / 理由，不误拦正文含 skip）。 */
    fun isChatCheckinSkipReply(raw: String): Boolean {
        var stripped = stripThinkTags(raw).trim()
        if (stripped.isEmpty()) return false
        val fence = FENCE_RE.find(stripped)
        if (fence != null && fence.range.first == 0) {
            stripped = fence.groupValues[1].trim()
        }
        if (stripped.isEmpty()) return false
        if (CHAT_CHECKIN_SKIP_PURE_RE.containsMatchIn(stripped) ||
            CHAT_CHECKIN_SKIP_WITH_REASON_RE.containsMatchIn(stripped)
        ) return true
        val firstLine = stripped.lines().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        if (firstLine.isNotEmpty() && (
            CHAT_CHECKIN_SKIP_PURE_RE.containsMatchIn(firstLine) ||
                CHAT_CHECKIN_SKIP_WITH_REASON_RE.containsMatchIn(firstLine)
            )
        ) return true
        return false
    }
}
