package com.chayu.ainv.data.memory

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.chayu.ainv.data.model.LogItem
import com.chayu.ainv.data.model.MemoryEntry
import com.chayu.ainv.data.model.ProfileItem
import com.chayu.ainv.data.model.RuleItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.ln

/**
 * 记忆主表与 FTS 表的读写入口。
 * 两张表靠 rowid 对齐，插入与删除必须在同一事务里成对执行，否则检索结果会与主表错位。
 */
class MemoryStore private constructor(context: Context) {

    private val helper = MemoryDatabase(context.applicationContext)

    private val db: SQLiteDatabase
        get() = helper.writableDatabase

    /** 检索索引在写入/删除后置空，下次检索重建；几百条的规模重建可忽略 */
    @Volatile
    private var indexCache: LogIndex? = null

    private class IndexedDoc(val item: LogItem, val tf: Map<String, Double>, val length: Int)

    private class LogIndex(val docs: List<IndexedDoc>, val idf: Map<String, Double>, val avgLength: Double)

    private fun buildIndex(): LogIndex {
        val items = db.rawQuery(
            "SELECT id, scope, ts, topic, summary, keywords, text FROM logs WHERE $ACTIVE ORDER BY ts DESC, id DESC",
            null
        ).use { c -> c.toLogs() }
        val docs = items.map { log ->
            val tf = HashMap<String, Double>()
            var length = 0
            fun addField(text: String, weight: Double) {
                tokens(text).forEach { token ->
                    tf[token] = (tf[token] ?: 0.0) + weight
                    length++
                }
            }
            addField(log.summary, 3.0)
            addField(log.keywords, 2.0)
            addField(log.text, 1.0)
            addField(log.topic, 1.0)
            IndexedDoc(log, tf, length)
        }
        val df = HashMap<String, Int>()
        docs.forEach { doc -> doc.tf.keys.forEach { df[it] = (df[it] ?: 0) + 1 } }
        val total = docs.size
        val idf = df.mapValues { (_, count) ->
            ln(1.0 + (total - count + 0.5) / (count + 0.5))
        }
        val avg = if (total == 0) 0.0 else docs.sumOf { it.length }.toDouble() / total
        return LogIndex(docs, idf, avg)
    }

    fun profile(): List<ProfileItem> = db.rawQuery(
        "SELECT id, ts, topic, text FROM profile WHERE $ACTIVE ORDER BY id ASC",
        null
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(ProfileItem(id = c.getLong(0), ts = c.getLong(1), topic = c.getString(2), text = c.getString(3)))
            }
        }
    }

    fun rules(): List<RuleItem> = db.rawQuery(
        "SELECT id, scope, kind, ts, topic, text FROM rules WHERE $ACTIVE " +
            "ORDER BY CASE kind WHEN 'redline' THEN 0 WHEN 'pref' THEN 1 WHEN 'state' THEN 2 ELSE 3 END, id ASC",
        null
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    RuleItem(
                        id = c.getLong(0),
                        scope = c.getString(1),
                        kind = c.getString(2),
                        ts = c.getLong(3),
                        topic = c.getString(4),
                        text = c.getString(5)
                    )
                )
            }
        }
    }

    fun logs(limit: Int = DEFAULT_LIST_LIMIT): List<LogItem> = db.rawQuery(
        "SELECT id, scope, ts, topic, summary, keywords, text FROM logs WHERE $ACTIVE ORDER BY ts DESC, id DESC LIMIT ?",
        arrayOf(limit.coerceAtLeast(1).toString())
    ).use { c -> c.toLogs() }

    /** 中文逐字、英文整词；BM25 用内存索引算，因为系统 SQLite 没有 FTS5 */
    fun search(query: String, limit: Int): List<LogItem> {
        val terms = queryTerms(query) ?: return emptyList()
        val index = indexCache ?: buildIndex().also { indexCache = it }
        if (index.docs.isEmpty() || index.avgLength <= 0.0) return emptyList()
        val scored = ArrayList<Pair<LogItem, Double>>()
        index.docs.forEach { doc ->
            var score = 0.0
            terms.forEach { term ->
                val tf = doc.tf[term] ?: return@forEach
                val idf = index.idf[term] ?: return@forEach
                val norm = K1 * (1 - B + B * doc.length / index.avgLength)
                score += idf * (tf * (K1 + 1)) / (tf + norm)
            }
            if (score > 0.0) scored += doc.item to score
        }
        return scored.sortedByDescending { it.second }.take(limit.coerceAtLeast(1)).map { it.first }
    }

    fun logsTotal(): Int = db.rawQuery("SELECT COUNT(*) FROM logs WHERE $ACTIVE", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    /** 返回 false 表示全文完全相同，已经存过 */
    fun insertProfile(text: String, topic: String = "用户画像", ts: Long = System.currentTimeMillis()): Boolean {
        if (text.isBlank()) return false
        if (exists("profile", "text", text)) return false
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("ts", ts)
                put("topic", topic)
                put("text", text)
                put("status", "active")
                put("updated", now)
            }
            val id = db.insert("profile", null, values)
            if (id < 0) return false
            db.setTransactionSuccessful()
            indexCache = null
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun insertRule(
        text: String,
        kind: String,
        topic: String = "约定与偏好",
        scope: String = "__global__",
        ts: Long = System.currentTimeMillis()
    ): Boolean {
        if (text.isBlank()) return false
        if (exists("rules", "text", text)) return false
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("scope", scope)
                put("kind", kind)
                put("ts", ts)
                put("topic", topic)
                put("text", text)
                put("status", "active")
                put("updated", now)
            }
            val id = db.insert("rules", null, values)
            if (id < 0) return false
            db.setTransactionSuccessful()
            indexCache = null
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun insertLog(
        topic: String,
        summary: String,
        keywords: String,
        text: String,
        scope: String = "__global__",
        ts: Long = System.currentTimeMillis()
    ): Boolean {
        if (summary.isBlank() && text.isBlank()) return false
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("scope", scope)
                put("ts", ts)
                put("topic", topic)
                put("summary", summary)
                put("keywords", keywords)
                put("text", text)
                put("status", "active")
                put("updated", now)
            }
            val id = db.insert("logs", null, values)
            if (id < 0) return false
            db.setTransactionSuccessful()
            indexCache = null
            return true
        } finally {
            db.endTransaction()
        }
    }

    /** 只保留最近 [maxEntries] 条日志，超出的按 ts 从旧到新删除 */
    fun pruneLogs(maxEntries: Int) {
        val limit = maxEntries.coerceAtLeast(1)
        val overflow = logsTotal() - limit
        if (overflow <= 0) return
        val ids = db.rawQuery(
            "SELECT id FROM logs ORDER BY ts ASC, id ASC LIMIT ?",
            arrayOf(overflow.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        db.beginTransaction()
        try {
            ids.forEach { id -> db.delete("logs", "id = ?", arrayOf(id.toString())) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        indexCache = null
    }

    fun deleteProfile(id: Long) = deleteRow("profile", id)

    fun deleteRule(id: Long) = deleteRow("rules", id)

    fun deleteLog(id: Long) = deleteRow("logs", id)

    fun clearProfile() = clearTable("profile")

    fun clearRules() = clearTable("rules")

    fun clearLogs() = clearTable("logs")

    /** 改名后把旧名字从已有记忆里换掉，事实本身保留 */
    fun renameEntity(oldName: String, newName: String) {
        if (oldName.isBlank() || newName.isBlank() || oldName == newName) return
        val now = System.currentTimeMillis()
        val like = "%" + oldName + "%"
        runCatching {
            db.execSQL(
                "UPDATE profile SET text = replace(text, ?, ?), updated = ? WHERE text LIKE ?",
                arrayOf<Any>(oldName, newName, now, like)
            )
            db.execSQL(
                "UPDATE rules SET text = replace(text, ?, ?), updated = ? WHERE text LIKE ?",
                arrayOf<Any>(oldName, newName, now, like)
            )
            db.execSQL(
                "UPDATE logs SET text = replace(text, ?, ?), summary = replace(summary, ?, ?), " +
                    "keywords = replace(keywords, ?, ?), updated = ? WHERE text LIKE ? OR summary LIKE ?",
                arrayOf<Any>(oldName, newName, oldName, newName, oldName, newName, now, like, like)
            )
        }
    }

    /**
     * 备份辅助：把库落盘后复制到 [target]。先 checkpoint 再 close，
     * 复制完不主动重开，下次访问 db 时会自己重开。
     * 拿不到库或复制失败都返回 false，不抛。
     */
    suspend fun snapshotTo(target: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val database = helper.writableDatabase
            val path = database.path ?: return@runCatching false
            runCatching {
                database.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            }
            helper.close()
            indexCache = null
            val source = File(path)
            if (!source.isFile) return@runCatching false
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            target.isFile
        }.getOrDefault(false)
    }

    /** 备份辅助：恢复前关库，让文件名替换不被旧连接占住 */
    fun closeForRestore() {
        runCatching { helper.close() }
        indexCache = null
    }

    /** 备份辅助：记忆条数。库里没有 memory 表时按三张主表合计，取不到返回 0 */
    fun memoriesCount(): Int = runCatching {
        val database = helper.writableDatabase
        runCatching {
            database.rawQuery("SELECT COUNT(*) FROM memory", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrElse {
            listOf("profile", "rules", "logs").sumOf { table ->
                database.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
            }
        }
    }.getOrDefault(0)

    /** 旧 JSON 记忆一次性搬进 logs，原文已经不在文件里，只能以日志形式留档 */
    fun importLegacy(entries: List<MemoryEntry>) {
        db.beginTransaction()
        try {
            entries.forEach { entry ->
                val summary = entry.summary.trim()
                if (summary.isEmpty()) return@forEach
                val facts = entry.keyFacts.take(3).joinToString("；")
                insertLog(
                    topic = "旧记忆",
                    summary = summary,
                    keywords = entry.topics.joinToString("｜"),
                    text = if (facts.isEmpty()) summary else "$summary；$facts",
                    ts = entry.createdAt
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun deleteRow(table: String, id: Long) {
        db.delete(table, "id = ?", arrayOf(id.toString()))
        indexCache = null
    }

    private fun clearTable(table: String) {
        db.delete(table, null, null)
        indexCache = null
    }

    private fun exists(table: String, column: String, value: String): Boolean =
        db.rawQuery("SELECT 1 FROM $table WHERE $column = ? LIMIT 1", arrayOf(value)).use { it.moveToFirst() }

    /**
     * 旧版本把库建在 SQLiteOpenHelper 默认的 databases/ 下，而整包备份按 files/memory.db 存取，
     * 于是导入过备份的机器有两个库：应用读 databases/ 那个（导入后新攒的几条），备份恢复的几十条
     * 躺在 files/memory.db 里没人读。这里把旧库内容按正文去重并进正式库，再把旧文件改名归档，只跑一次。
     */
    private fun adoptLegacyDatabase(context: Context) {
        val canonical = File(context.filesDir, MemoryDatabase.DB_NAME)
        val legacy = context.getDatabasePath(MemoryDatabase.DB_NAME)
        if (!legacy.isFile || legacy.length() == 0L) return
        if (legacy.canonicalPath == canonical.canonicalPath) return
        val database = helper.writableDatabase
        database.execSQL("ATTACH DATABASE ? AS legacy_db", arrayOf(legacy.path))
        try {
            database.beginTransaction()
            try {
                database.execSQL(MERGE_PROFILE)
                database.execSQL(MERGE_RULES)
                database.execSQL(MERGE_LOGS)
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        } finally {
            runCatching { database.execSQL("DETACH DATABASE legacy_db") }
        }
        indexCache = null
        val archived = File(legacy.parentFile, legacy.name + ".merged")
        if (archived.exists()) archived.delete()
        if (!legacy.renameTo(archived)) return
        listOf("-journal", "-wal", "-shm").forEach { suffix ->
            File(legacy.parentFile, legacy.name + suffix).delete()
        }
    }

    private fun Cursor.toLogs(): List<LogItem> {
        val result = mutableListOf<LogItem>()
        while (moveToNext()) {
            result += LogItem(
                id = getLong(0),
                scope = getString(1),
                ts = getLong(2),
                topic = getString(3),
                summary = getString(4),
                keywords = getString(5),
                text = getString(6)
            )
        }
        return result
    }

    init {
        runCatching { adoptLegacyDatabase(context.applicationContext) }
            .onFailure { Log.w(TAG, "旧库合并失败：${it.message ?: it.javaClass.simpleName}") }
    }

    companion object {
        private const val TAG = "MemoryStore"

        private const val DEFAULT_LIST_LIMIT = 500

        private const val MERGE_PROFILE =
            "INSERT INTO main.profile(ts, topic, text, status, review, updated) " +
                "SELECT ts, topic, text, status, review, updated FROM legacy_db.profile " +
                "WHERE NOT EXISTS (SELECT 1 FROM main.profile old WHERE old.text = legacy_db.profile.text)"

        private const val MERGE_RULES =
            "INSERT INTO main.rules(scope, kind, ts, topic, text, status, review, updated) " +
                "SELECT scope, kind, ts, topic, text, status, review, updated FROM legacy_db.rules " +
                "WHERE NOT EXISTS (SELECT 1 FROM main.rules old " +
                "WHERE old.text = legacy_db.rules.text AND old.scope = legacy_db.rules.scope)"

        private const val MERGE_LOGS =
            "INSERT INTO main.logs(scope, ts, topic, summary, keywords, text, status, review, updated) " +
                "SELECT scope, ts, topic, summary, keywords, text, status, review, updated FROM legacy_db.logs " +
                "WHERE NOT EXISTS (SELECT 1 FROM main.logs old " +
                "WHERE old.ts = legacy_db.logs.ts AND old.summary = legacy_db.logs.summary)"

        private const val ACTIVE = "status = 'active' AND (review IS NULL OR review <> 'retracted')"

        private const val K1 = 1.2
        private const val B = 0.75

        private val HAN = Regex("[\\u4e00-\\u9fa5]")
        private val WORD = Regex("[A-Za-z0-9_]+")

        @Volatile
        private var instance: MemoryStore? = null

        fun get(context: Context): MemoryStore =
            instance ?: synchronized(this) {
                instance ?: MemoryStore(context).also { instance = it }
            }

        /** 汉字拆成单字、英文/数字取整词并小写，与原来 FTS5 的 seg 列取词方式一致 */
        private fun tokens(text: String): List<String> {
            val result = ArrayList<String>()
            HAN.findAll(text).forEach { result += it.value }
            WORD.findAll(text).forEach { result += it.value.lowercase(Locale.ROOT) }
            return result
        }

        private fun queryTerms(query: String): List<String>? {
            val cleaned = query.filterNot { it.isISOControl() }
            val terms = LinkedHashSet<String>()
            HAN.findAll(cleaned).forEach { terms += it.value }
            WORD.findAll(cleaned).forEach { terms += it.value.lowercase(Locale.ROOT) }
            return terms.takeIf { it.isNotEmpty() }?.toList()
        }
    }
}
