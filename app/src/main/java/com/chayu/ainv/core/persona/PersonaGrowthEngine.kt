package com.chayu.ainv.core.persona

import android.content.Context
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.model.ChatMessage
import com.chayu.ainv.data.model.Role
import com.chayu.ainv.data.persona.PersonaCards
import com.chayu.ainv.data.persona.PersonaProfile
import com.chayu.ainv.data.persona.PersonaPrompt
import com.chayu.ainv.data.persona.PersonaRepository
import com.chayu.ainv.data.persona.PersonaStages
import com.chayu.plugin.api.PluginBus
import com.chayu.plugin.api.PluginTopics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 人格成长：每 N 轮把最近的对话提炼成档案的小幅变化。
 * 只做微调，单次每维最多 ±6，避免性格突变。
 */
object PersonaGrowthEngine {

    private const val TURNS_PER_GROWTH = 15

    private const val MIN_GAP_MS = 30 * 60 * 1000L

    private const val MAX_DELTA = 6

    private const val MAX_BOND_DELTA = 8

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val mutex = Mutex()

    private val recent = ArrayDeque<Pair<String, String>>()

    @Volatile
    private var started = false

    @Volatile
    private var growing = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        PluginBus.subscribe(PluginTopics.CHAT_MESSAGE) { payload ->
            runCatching { onMessage(app, payload) }
        }
    }

    private fun onMessage(context: Context, payload: String) {
        val obj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return
        val role = obj.str("role")
        val text = obj.str("text").trim()
        if (text.isEmpty()) return
        synchronized(recent) {
            recent.addLast(role to text.take(300))
            while (recent.size > 24) recent.removeFirst()
        }
        if (role != "user") return
        val repo = PersonaRepository.get(context)
        repo.recordInteraction(text)
        repo.learnQuietHour(text)
        val profile = repo.current()
        val now = System.currentTimeMillis()
        if (profile.turns - profile.lastGrowthTurn < TURNS_PER_GROWTH) return
        if (now - profile.lastGrowthAt < MIN_GAP_MS) return
        if (growing) return
        growing = true
        scope.launch {
            try {
                mutex.withLock { grow(context, repo) }
            } finally {
                growing = false
            }
        }
    }

    private suspend fun grow(context: Context, repo: PersonaRepository) {
        val settingsRepo = SettingsRepository(context)
        val settings = settingsRepo.settings.first()
        val providerRepo = ProviderRepository.get(context)
        providerRepo.ensureLoaded(settings)
        val provider = providerRepo.resolve(settings, null, null)
        if (provider.baseUrl.isBlank() || provider.effectiveModel.isBlank()) return
        val profile = repo.current()
        val lines = synchronized(recent) { recent.toList() }
            .joinToString("\n") { (role, text) -> if (role == "user") "对方：$text" else "你：$text" }
        if (lines.isBlank()) return
        val prompt = buildString {
            append("当前档案：").append(describe(profile)).append("\n\n")
            append("最近的对话：\n").append(lines)
        }
        val chatSettings = settings.copy(
            systemPrompt = SYSTEM_PROMPT,
            maxTokens = 4096,
            historyLimit = 1
        )
        val buffer = StringBuilder()
        LlmClient().streamChat(
            provider,
            chatSettings,
            listOf(ChatMessage(role = Role.USER, content = prompt))
        ).collect { buffer.append(it) }
        val result = parse(buffer.toString()) ?: return
        repo.applyGrowth(
            warmth = result.warmth,
            clingy = result.clingy,
            blunt = result.blunt,
            curious = result.curious,
            sensitive = result.sensitive,
            closeness = result.closeness,
            trust = result.trust,
            attraction = result.attraction,
            dependence = result.dependence,
            stageDelta = result.stage,
            habits = result.habits,
            knowledge = result.knowledge,
            values = result.values,
            experiences = result.experiences,
            likes = result.likes,
            dislikes = result.dislikes,
            phrases = result.phrases,
            opinions = result.opinions,
            summary = result.summary
        )
    }

    private fun describe(profile: PersonaProfile): String = buildString {
        if (profile.name.isNotBlank()) append("她叫=").append(profile.name).append("；")
        if (profile.age > 0) append("年龄=").append(profile.age).append("；")
        if (profile.identity.isNotBlank()) append("身份=").append(profile.identity).append("；")
        if (profile.personaText.isNotBlank()) append("性格起点=").append(profile.personaText).append("；")
        if (profile.relationText.isNotBlank()) append("起点关系=").append(profile.relationText).append("；")
        append("当前阶段=").append(PersonaStages.label(profile.stage)).append("；")
        append("亲近=").append(profile.bonds.closeness)
        append(" 信任=").append(profile.bonds.trust)
        append(" 心动=").append(profile.bonds.attraction)
        append(" 依赖=").append(profile.bonds.dependence).append("；")
        val cards = profile.cards.mapNotNull { PersonaCards.byId(it)?.label }
        if (cards.isNotEmpty()) append("底色=").append(cards.joinToString("、")).append("；")
        append("热络=").append(profile.dims.warmth)
        append(" 黏人=").append(profile.dims.clingy)
        append(" 直率=").append(profile.dims.blunt)
        append(" 好奇=").append(profile.dims.curious)
        append(" 敏感=").append(profile.dims.sensitive).append("；")
        if (profile.habits.isNotEmpty()) append("习惯=").append(profile.habits.joinToString("；")).append("；")
        if (profile.knowledge.isNotEmpty()) append("记得=").append(profile.knowledge.takeLast(8).joinToString("；")).append("；")
        if (profile.values.isNotEmpty()) append("在意=").append(profile.values.joinToString("；")).append("；")
        if (profile.experiences.isNotEmpty()) append("经历=").append(profile.experiences.takeLast(6).joinToString("；")).append("；")
        if (profile.likes.isNotEmpty()) append("喜欢=").append(profile.likes.joinToString("；")).append("；")
        if (profile.dislikes.isNotEmpty()) append("不喜欢=").append(profile.dislikes.joinToString("；")).append("；")
        if (profile.opinions.isNotEmpty()) append("看法=").append(profile.opinions.takeLast(5).joinToString("；")).append("；")
        if (profile.phrases.isNotEmpty()) append("口头禅=").append(profile.phrases.joinToString("；"))
    }

    private data class Growth(
        val warmth: Int,
        val clingy: Int,
        val blunt: Int,
        val curious: Int,
        val sensitive: Int,
        val closeness: Int,
        val trust: Int,
        val attraction: Int,
        val dependence: Int,
        val stage: Int,
        val habits: List<String>,
        val knowledge: List<String>,
        val values: List<String>,
        val experiences: List<String>,
        val likes: List<String>,
        val dislikes: List<String>,
        val phrases: List<String>,
        val opinions: List<String>,
        val summary: String
    )

    private fun parse(raw: String): Growth? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }
            .getOrNull() ?: return null
        fun delta(key: String) = obj[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()
            ?.coerceIn(-MAX_DELTA, MAX_DELTA) ?: 0
        fun bond(key: String) = obj[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()
            ?.coerceIn(-MAX_BOND_DELTA, MAX_BOND_DELTA) ?: 0
        fun list(key: String, limit: Int): List<String> =
            (obj[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                ?.filter { it.isNotEmpty() }?.take(limit) ?: emptyList()
        return Growth(
            warmth = delta("warmth"),
            clingy = delta("clingy"),
            blunt = delta("blunt"),
            curious = delta("curious"),
            sensitive = delta("sensitive"),
            closeness = bond("closeness"),
            trust = bond("trust"),
            attraction = bond("attraction"),
            dependence = bond("dependence"),
            stage = (obj["stage"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0)
                .coerceIn(-1, 1),
            habits = list("habits", 1),
            knowledge = list("knowledge", 2),
            values = list("values", 1),
            experiences = list("experiences", 1),
            likes = list("likes", 1),
            dislikes = list("dislikes", 1),
            phrases = list("phrases", 1),
            opinions = list("opinions", 1),
            summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty().trim().take(16)
        )
    }

    private fun JsonObject.str(key: String) =
        this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    private const val SYSTEM_PROMPT =
        "你在整理一个人的人格与关系档案。根据最近的聊天，判断她的性格和你们的关系该怎么变。\n" +
            "只输出 JSON，不要解释：\n" +
            "{\"warmth\":整数,\"clingy\":整数,\"blunt\":整数,\"curious\":整数,\"sensitive\":整数," +
            "\"closeness\":整数,\"trust\":整数,\"attraction\":整数,\"dependence\":整数,\"stage\":整数," +
            "\"habits\":[],\"knowledge\":[],\"values\":[],\"experiences\":[],\"likes\":[]," +
            "\"dislikes\":[],\"phrases\":[],\"opinions\":[],\"summary\":\"不超过12字\"}\n" +
            "规则：\n" +
            "- 性格五维（热络、黏人、直率、好奇、敏感）是 -6 到 6 的微调，慢慢变，不要大起大落\n" +
            "- 关系四维（亲近、信任、心动、依赖）是 -8 到 8 的微调；聊天热络、被关心、被回应就涨，冷淡、吵架、敷衍就降\n" +
            "- stage 只能是 -1、0、1：1 表示关系往前走一档（朋友→熟人→亲近→暧昧→恋人），-1 表示往回退一档；" +
            "只有这轮对话出现明确的推进或退后信号时才给，平时填 0\n" +
            "- habits 是她新的说话/相处习惯，最多 1 条，只写反复出现过的\n" +
            "- knowledge 是关于对方的新事实（工作、作息、喜好、最近在忙的），最多 2 条，每条不超过 20 字\n" +
            "- values 是她新表现出的在意或不能接受的事，最多 1 条\n" +
            "- experiences 是她自己的经历或做过的事，最多 1 条；likes/dislikes 是她的喜好，各最多 1 条\n" +
            "- phrases 是她反复说的口头禅，最多 1 条；opinions 是她对某件事的看法，最多 1 条\n" +
            "- 没有变化就全填 0 和空数组；summary 用一句话概括这次变化"
}
