package com.chayu.plugin.fishheart

import kotlinx.serialization.Serializable

/**
 * 一条近期对话，注入与主动开口都按时间线读它。
 */
@Serializable
data class RecentLine(
    var role: String = "user",
    var text: String = "",
    var at: Long = 0L,
    var sender: String = "",
    var sessionKey: String = "",
    /** 来源：app / qq_c2c / qq_group */
    var source: String = ""
)

@Serializable
data class BlameLog(
    var text: String = "",
    var at: Long = 0L,
    var channel: String = "",
    var level: String = ""
)

@Serializable
data class RewardLog(
    var kind: String = "",
    var text: String = "",
    var at: Long = 0L,
    var selfHealed: Boolean = false
)

@Serializable
data class LetGo(
    var kind: String = "",
    var text: String = "",
    var at: Long = 0L
)

@Serializable
data class WokenNight(
    var day: String = "",
    var owner: Int = 0,
    var outsider: Int = 0,
    var extraSleep: Int = 0,
    var lastOwnerTs: Long = 0L,
    var lastOutsiderTs: Long = 0L
)

@Serializable
data class GuaranteePlan(
    var key: String = "",
    var leadMin: Int = 0,
    var targetMin: Int = -1,
    var lastLead: Int = 0,
    var lastTarget: Int = -1
)

@Serializable
data class ChatCheckin(
    var umo: String = "",
    var ownerTs: Long = 0L,
    var botTs: Long = 0L,
    var dueTs: Long = 0L,
    var expiresTs: Long = 0L,
    var delayMin: Double = 0.0,
    var lastSentTs: Long = 0L,
    var lastText: String = "",
    var day: String = "",
    var count: Int = 0,
    var lastOwnerText: String = "",
    var lastOwnerTs: Long = 0L,
    var lastOwnerUmo: String = ""
)

@Serializable
data class GoodnightNotice(
    var day: String = "",
    var leadMin: Int = 0,
    var lastLead: Int = 0,
    var sentDay: String = "",
    var skippedDay: String = "",
    var lastSentTs: Long = 0L,
    var lastText: String = "",
    var lastTryTs: Long = 0L
)

@Serializable
data class SpecialDaysState(
    var overrides: MutableMap<String, String> = mutableMapOf(),
    var custom: MutableList<String> = mutableListOf(),
    var settledDay: String = "",
    var settledIds: MutableList<String> = mutableListOf(),
    var wishedDay: String = "",
    var wishedIds: MutableList<String> = mutableListOf(),
    var fishBdayWishedDay: String = "",
    var lastWishTryTs: Long = 0L
)

@Serializable
data class DailyVibeState(
    var day: String = "",
    var key: String = "",
    var ownerWoken: Int = 0,
    var outsiderWoken: Int = 0,
    var wokenScope: String = "night",
    var note: String = ""
)

@Serializable
data class DoubtMeta(
    var lastGoodnightTs: Long = 0L,
    var lastGoodnightStyle: String = "",
    var goodnightCaughtTs: Long = 0L,
    var dmIgnoreGroupCount: Int = 0,
    var dmIgnoreCaughtTs: Long = 0L,
    var lastCalmRecoverTs: Long = 0L,
    var proactiveDm: Boolean = true,
    var sleepCatchDmDueTs: Long = 0L,
    var sleepCatchDmExpiresTs: Long = 0L,
    var sleepCatchDmCatchTs: Long = 0L,
    var sleepCatchDmLastTs: Long = 0L,
    var sleepCatchDmLastText: String = "",
    var sleepCatchDmText: String = "",
    var sleepCatchDmStyle: String = "",
    var cooldowns: MutableMap<String, Long> = mutableMapOf()
)

/**
 * 整颗心的持久化状态。字段用驼峰命名，文件由本插件独占，不需要兼容原 Python 的 state.json。
 */
@Serializable
data class EmotionState(
    var version: Int = EmotionConst.STATE_VERSION,
    var drives: MutableMap<String, Double> = EmotionConst.BASELINE.toMutableMap(),
    var expectation: Double = 0.0,
    var blamePressure: Double = 0.0,
    var mode: String = EmotionConst.MODE_CALM,
    var thoughts: MutableList<Thought> = mutableListOf(),
    var desire: Double = 0.0,
    var desireAwakened: Boolean = false,
    var desireEverAwakened: Boolean = false,
    var desireUnlockSince: Long = 0L,
    var lastDesireInject: Long = 0L,
    var lastDesireSig: String = "",
    var desireInjectState: MutableMap<String, Long> = mutableMapOf(),
    var desirePeakUntil: Long = 0L,
    var desireUnsatisfied: Boolean = false,
    var desireUnsatisfiedMode: String = "",
    var lastDesireUnsatMode: String = "",
    var desireLog: MutableList<String> = mutableListOf(),
    var desireDriftLastTs: Long = 0L,
    var desireIntimateLastTs: Long = 0L,
    var adultConsentUntil: Long = 0L,
    var adultConsentStanding: Boolean = false,
    var adultSceneConsentUntil: Long = 0L,
    var adultAskUntil: Long = 0L,
    var adultPaused: Boolean = false,
    var adultPausedReason: String = "",
    var adultPausedUntil: Long = 0L,
    var adultPausedDay: String = "",
    var adultDocSceneDone: Boolean = false,
    var adultDocDoneUmos: MutableMap<String, Boolean> = mutableMapOf(),
    var adultModeOpenedTs: Long = 0L,
    var adultModeDocTs: Long = 0L,
    var adultSceneStartedTs: Long = 0L,
    var adultSceneLastTs: Long = 0L,
    var adultSceneIntimate: Boolean = false,
    var desireInterruptedTs: Long = 0L,
    var sageUntil: Long = 0L,
    var sageLastTs: Long = 0L,
    var lastTick: Long = 0L,
    var lastInjection: Long = 0L,
    var lastInjectionMode: String = "",
    var lastInjectionSig: String = "",
    var injectState: MutableMap<String, Long> = mutableMapOf(),
    var lastUserMsg: Long = 0L,
    var lastPrivateMsg: Long = 0L,
    var lastOwnerGroupMsg: Long = 0L,
    var lastAssistantMsg: Long = 0L,
    var lastProactive: Long = 0L,
    var lastGuaranteeTs: Long = 0L,
    var guaranteePlan: GuaranteePlan = GuaranteePlan(),
    var chatCheckin: ChatCheckin = ChatCheckin(),
    var goodnightNotice: GoodnightNotice = GoodnightNotice(),
    var lastProactiveText: String = "",
    var proactiveTopics: MutableList<String> = mutableListOf(),
    var proactiveDay: String = "",
    var proactiveCount: Int = 0,
    var awaitingReply: Boolean = false,
    var penalized6h: Boolean = false,
    var penalized24h: Boolean = false,
    var comfortStreak: Int = 0,
    var accountStreak: Int = 0,
    var blameNoticedTs: Long = 0L,
    var blameLog: MutableList<BlameLog> = mutableListOf(),
    var mindKnot: Boolean = false,
    var angerTargets: MutableMap<String, Double> = mutableMapOf(),
    var sleepDay: String = "",
    var sleepStayUp: Boolean = false,
    var sleepStayUpMinutes: Int = 0,
    var sleepStayUpReason: String = "",
    var sleepWakeShiftMinutes: Int = 0,
    var sleepAllNighter: Boolean = false,
    var sleepOversleepDay: String = "",
    var sleepOversleepStartTs: Long = 0L,
    var sleepOversleepUntilTs: Long = 0L,
    var sleepGroggyStartTs: Long = 0L,
    var sleepGroggyUntilTs: Long = 0L,
    var sleepGroggyBedtime: String = "",
    var sleepGroggyWake: String = "",
    var sleepAnDay: String = "",
    var sleepAnStartTs: Long = 0L,
    var sleepAnWakeTs: Long = 0L,
    var sleepAnNapEarliestTs: Long = 0L,
    var sleepAnNextBedTs: Long = 0L,
    var sleepAnMaxTs: Long = 0L,
    var sleepNapStartTs: Long = 0L,
    var sleepNapUntilTs: Long = 0L,
    var sleepLastNapWakeTs: Long = 0L,
    var sleepLastWakeTs: Long = 0L,
    var sleepInsomnia: Boolean = false,
    var sleepInsomniaReason: String = "",
    var sleepInsomniaCheckedDay: String = "",
    var sleepInsomniaSetTs: Long = 0L,
    var sleepEarlySleep: Boolean = false,
    var sleepEarlyMinutes: Int = 0,
    var sleepEarlyWakeShift: Int = 0,
    var sleepEarlyReason: String = "",
    var sleepEarlyCheckedDay: String = "",
    var sleepEarlyBedTs: Long = 0L,
    var sleepPrevPoorDay: String = "",
    var sleepWellRestedStartTs: Long = 0L,
    var sleepWellRestedUntilTs: Long = 0L,
    var sleepWellRestedAppliedDay: String = "",
    var dream: DreamState = DreamState(),
    var sleepChatHoldDay: String = "",
    var sleepChatHoldUntilTs: Long = 0L,
    var sleepChatHoldLastTs: Long = 0L,
    var lastWokenTs: Long = 0L,
    var wokenNight: WokenNight = WokenNight(),
    var prevWokenNight: WokenNight = WokenNight(),
    var wokenHangoverDay: String = "",
    var wokenHangoverSrcDay: String = "",
    var wokenHangoverTs: Long = 0L,
    var lastSettleTs: Long = 0L,
    var lastLetGo: LetGo = LetGo(),
    var recentRewards: MutableList<RewardLog> = mutableListOf(),
    var silentStreak: Int = 0,
    var lastSilentTs: Long = 0L,
    var unanswered: MutableList<String> = mutableListOf(),
    var silentStreakGroup: Int = 0,
    var unansweredGroup: MutableList<String> = mutableListOf(),
    var groupGrace: Int = 0,
    var groupBlames: MutableList<String> = mutableListOf(),
    var groupTail: MutableList<RecentLine> = mutableListOf(),
    var eventHeat: MutableMap<String, Long> = mutableMapOf(),
    var praiseRecent: MutableMap<String, MutableList<Long>> = mutableMapOf(),
    var dailyGain: MutableMap<String, Double> = mutableMapOf(),
    var dailyGainDay: String = "",
    var umo: String = "",
    var lastOwnerDmUmo: String = "",
    var recent: MutableList<RecentLine> = mutableListOf(),
    var recentEvents: MutableList<String> = mutableListOf(),
    var specialDays: SpecialDaysState = SpecialDaysState(),
    var dailyVibe: DailyVibeState = DailyVibeState(),
    var promises: MutableList<PromiseItem> = mutableListOf(),
    var doubt: Double = 0.0,
    var doubtLog: MutableList<DoubtRow> = mutableListOf(),
    var doubtGuardedMembers: MutableMap<String, GuardedMember> = mutableMapOf(),
    var doubtMeta: DoubtMeta = DoubtMeta()
)
