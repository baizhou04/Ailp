package com.chayu.ainv.data.persona

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 人格档案的读写。档案存在 filesDir/persona/profile.json，
 * 只有首次引导、成长引擎和冷落记录会写，人物页只读展示。
 */
class PersonaRepository private constructor(context: Context) {

    private val file = File(context.filesDir, "persona/profile.json")

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private val _profile = MutableStateFlow(load())

    val profile: StateFlow<PersonaProfile> = _profile.asStateFlow()

    fun current(): PersonaProfile = _profile.value

    fun save(next: PersonaProfile) {
        _profile.value = next
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(PersonaProfile.serializer(), next))
        }
    }

    /** 首次引导走完：一次性写死基本信息、底色、性格描述和关系起点 */
    fun completeOnboarding(
        name: String,
        callMe: String,
        age: Int,
        gender: String,
        identity: String,
        appearance: String,
        cards: List<String>,
        personaText: String,
        relationId: String
    ): PersonaProfile {
        val relation = PersonaRelations.byId(relationId) ?: PersonaRelations.all.first()
        val next = PersonaProfile(
            onboardingDone = true,
            name = name.trim(),
            callMe = callMe.trim(),
            age = age,
            gender = gender,
            identity = identity.trim(),
            appearance = appearance.trim(),
            cards = cards.take(PersonaCards.MAX_PICK),
            personaText = personaText.trim(),
            relationId = relation.id,
            relationText = relation.opening,
            stage = relation.stage,
            dims = PersonaCards.seedDims(cards),
            bonds = relation.bonds,
            habits = PersonaCards.seedHabits(cards),
            lastChatAt = System.currentTimeMillis()
        )
        save(next)
        return next
    }

    /** 对方说了一句话：记时间和轮数，冷落累积或缓解，隔太久还会掉点亲近 */
    fun recordInteraction(text: String) {
        val current = _profile.value
        val now = System.currentTimeMillis()
        val level = PersonaPrompt.neglectAt(current, now)
        val soothing = PersonaPrompt.isSoothing(text)
        val trimmed = text.trim()
        val adjusted = level + when {
            soothing -> -25
            trimmed.length <= 3 -> 5
            else -> -8
        }
        val gapHours = if (current.lastChatAt > 0L) (now - current.lastChatAt) / 3_600_000L else 0L
        val bonds = if (gapHours >= 24) {
            val days = (gapHours / 24).toInt().coerceAtMost(7)
            current.bonds.copy(
                closeness = (current.bonds.closeness - days * 2).coerceIn(0, 100),
                attraction = (current.bonds.attraction - days).coerceIn(0, 100),
                dependence = (current.bonds.dependence - days).coerceIn(0, 100)
            )
        } else {
            current.bonds
        }
        save(
            current.copy(
                turns = current.turns + 1,
                lastChatAt = now,
                neglect = adjusted.coerceIn(0, 100),
                bonds = bonds
            )
        )
    }

    /** 新的一天：换成当天在时段内随机排好的计划点 */
    fun setProactivePlan(date: String, plan: List<Int>) {
        save(_profile.value.copy(proactivePlanDate = date, proactivePlan = plan, proactivePlanIndex = 0))
    }

    /** 跳过已经错过太久的计划点 */
    fun setProactiveIndex(index: Int) {
        save(_profile.value.copy(proactivePlanIndex = index))
    }

    /** 发出一条后推进到下一个计划点 */
    fun recordProactive(nextIndex: Int, now: Long = System.currentTimeMillis()) {
        save(_profile.value.copy(proactivePlanIndex = nextIndex, lastProactiveAt = now))
    }

    /** 对方说过「这个点别找我」就记下来，主动消息会避开；同一时段只保留最新说法 */
    fun learnQuietHour(text: String) {
        val window = QuietHours.detect(text) ?: return
        val current = _profile.value
        if (current.quietHours.any { it == window }) return
        val merged = current.quietHours
            .filterNot { it.startMinute == window.startMinute && it.endMinute == window.endMinute } + window
        save(current.copy(quietHours = merged.takeLast(MAX_QUIET_HOURS)))
    }

    fun applyGrowth(
        warmth: Int,
        clingy: Int,
        blunt: Int,
        curious: Int,
        sensitive: Int,
        closeness: Int,
        trust: Int,
        attraction: Int,
        dependence: Int,
        stageDelta: Int,
        habits: List<String>,
        knowledge: List<String>,
        values: List<String>,
        experiences: List<String>,
        likes: List<String>,
        dislikes: List<String>,
        phrases: List<String>,
        opinions: List<String>,
        summary: String
    ) {
        val current = _profile.value
        val dims = current.dims
        val bonds = current.bonds
        val nextBonds = PersonaBonds(
            closeness = (bonds.closeness + closeness).coerceIn(0, 100),
            trust = (bonds.trust + trust).coerceIn(0, 100),
            attraction = (bonds.attraction + attraction).coerceIn(0, 100),
            dependence = (bonds.dependence + dependence).coerceIn(0, 100)
        )
        val nextStage = shiftStage(current, nextBonds, stageDelta)
        save(
            current.copy(
                dims = PersonaDims(
                    warmth = (dims.warmth + warmth).coerceIn(0, 100),
                    clingy = (dims.clingy + clingy).coerceIn(0, 100),
                    blunt = (dims.blunt + blunt).coerceIn(0, 100),
                    curious = (dims.curious + curious).coerceIn(0, 100),
                    sensitive = (dims.sensitive + sensitive).coerceIn(0, 100)
                ),
                bonds = nextBonds,
                stage = nextStage,
                lastStageTurn = if (nextStage != current.stage) current.turns else current.lastStageTurn,
                habits = merge(current.habits, habits, MAX_HABITS),
                knowledge = merge(current.knowledge, knowledge, MAX_KNOWLEDGE),
                values = merge(current.values, values, MAX_VALUES),
                experiences = merge(current.experiences, experiences, MAX_EXPERIENCES),
                likes = merge(current.likes, likes, MAX_LIKES),
                dislikes = merge(current.dislikes, dislikes, MAX_DISLIKES),
                phrases = merge(current.phrases, phrases, MAX_PHRASES),
                opinions = merge(current.opinions, opinions, MAX_OPINIONS),
                growthCount = current.growthCount + 1,
                lastGrowthAt = System.currentTimeMillis(),
                lastGrowthTurn = current.turns,
                growthLog = (current.growthLog + GrowthEvent(System.currentTimeMillis(), current.turns, summary))
                    .takeLast(MAX_LOG)
            )
        )
    }

    /** 关系一次只走一档，且两次变化至少隔一段时间；向前需要关系数值撑得住 */
    private fun shiftStage(current: PersonaProfile, bonds: PersonaBonds, delta: Int): String {
        if (delta == 0) return current.stage
        if (current.turns - current.lastStageTurn < STAGE_COOLDOWN_TURNS) return current.stage
        val index = PersonaStages.index(current.stage)
        if (delta > 0) {
            if (bonds.closeness < 40 && bonds.attraction < 35) return current.stage
            return PersonaStages.byIndex(index + 1)
        }
        if (bonds.closeness > 30) return current.stage
        return PersonaStages.byIndex(index - 1)
    }

    /** 重新开始：人格档案回到未引导状态，成长、关系与冷落全部清空 */
    fun resetAll() {
        save(PersonaProfile())
    }

    /** 只清成长，保留引导里定下的身份、底色、性格描述和关系 */
    fun resetGrowth() {
        val current = _profile.value
        val relation = PersonaRelations.byId(current.relationId)
        save(
            current.copy(
                dims = PersonaCards.seedDims(current.cards),
                bonds = relation?.bonds ?: PersonaBonds(),
                stage = relation?.stage ?: PersonaStages.FRIEND,
                habits = PersonaCards.seedHabits(current.cards),
                knowledge = emptyList(),
                values = emptyList(),
                experiences = emptyList(),
                likes = emptyList(),
                dislikes = emptyList(),
                phrases = emptyList(),
                opinions = emptyList(),
                growthCount = 0,
                lastGrowthAt = 0L,
                lastGrowthTurn = 0,
                lastStageTurn = 0,
                growthLog = emptyList(),
                neglect = 0,
                lastChatAt = System.currentTimeMillis()
            )
        )
    }

    private fun merge(old: List<String>, added: List<String>, limit: Int): List<String> {
        val result = old.toMutableList()
        added.map { it.trim() }.filter { it.isNotEmpty() }.forEach { item ->
            if (result.none { it == item || it.contains(item) || item.contains(it) }) result += item
        }
        return result.takeLast(limit)
    }

    private fun load(): PersonaProfile = runCatching {
        if (!file.isFile) return PersonaProfile()
        json.decodeFromString(PersonaProfile.serializer(), file.readText())
    }.getOrDefault(PersonaProfile())

    companion object {
        private const val MAX_HABITS = 8
        private const val MAX_KNOWLEDGE = 20
        private const val MAX_VALUES = 6
        private const val MAX_EXPERIENCES = 12
        private const val MAX_LIKES = 8
        private const val MAX_DISLIKES = 6
        private const val MAX_PHRASES = 6
        private const val MAX_OPINIONS = 8
        private const val MAX_LOG = 20
        private const val MAX_QUIET_HOURS = 5
        private const val STAGE_COOLDOWN_TURNS = 30

        @Volatile
        private var instance: PersonaRepository? = null

        fun get(context: Context): PersonaRepository =
            instance ?: synchronized(this) {
                instance ?: PersonaRepository(context.applicationContext).also { instance = it }
            }
    }
}
