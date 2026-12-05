package com.chayu.ainv.data.model

/** 关于用户的长期事实与偏好，每轮全量注入 */
data class ProfileItem(
    val id: Long,
    val ts: Long,
    val topic: String,
    val text: String
)

/** 以后要遵守的约定或红线，每轮全量注入 */
data class RuleItem(
    val id: Long,
    val scope: String,
    val kind: String,
    val ts: Long,
    val topic: String,
    val text: String
)

/** 往事日志，只在 bm25 检索命中时注入 */
data class LogItem(
    val id: Long,
    val scope: String,
    val ts: Long,
    val topic: String,
    val summary: String,
    val keywords: String,
    val text: String
)
