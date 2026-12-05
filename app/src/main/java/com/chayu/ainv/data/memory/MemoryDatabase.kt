package com.chayu.ainv.data.memory

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * 四层记忆的唯一一份库文件，固定在 files/memory.db。
 *
 * 整包备份里的 data/memory.db 就是它：导出时复制这个文件，恢复时直接替换这个文件。
 * 不能用 SQLiteOpenHelper 的默认位置 databases/，否则导入备份只写了一份应用读不到的文件，
 * 表现成「导入成功、记忆和星图还是空的」。
 *
 * 这台机器的系统 SQLite 只带 FTS3/FTS4，没有 FTS5，所以检索不建 FTS 表，
 * 由 [MemoryStore] 在内存里算 BM25。
 */
class MemoryDatabase(context: Context) {

    private val file = File(context.applicationContext.filesDir, DB_NAME)

    @Volatile
    private var connection: SQLiteDatabase? = null

    /** 与 SQLiteOpenHelper.writableDatabase 同样懒打开，close 之后下次访问自动重开 */
    val writableDatabase: SQLiteDatabase
        get() = connection?.takeIf { it.isOpen } ?: synchronized(this) {
            connection?.takeIf { it.isOpen } ?: openLocked().also { connection = it }
        }

    /** 备份辅助：关掉连接，让文件替换不被旧连接占住 */
    fun close() {
        synchronized(this) {
            val database = connection ?: return
            connection = null
            runCatching { if (database.isOpen) database.close() }
        }
    }

    private fun openLocked(): SQLiteDatabase {
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openDatabase(
            file.path,
            null,
            SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        )
        val version = db.version
        if (version == DB_VERSION) return db
        try {
            db.beginTransaction()
            try {
                if (version == 0) onCreate(db) else onUpgrade(db, version, DB_VERSION)
                db.version = DB_VERSION
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: Throwable) {
            runCatching { db.close() }
            throw e
        }
        return db
    }

    private fun onCreate(db: SQLiteDatabase) {
        db.execSQL(CREATE_PROFILE)
        db.execSQL(CREATE_RULES)
        db.execSQL(CREATE_LOGS)
    }

    /** v1 建过 FTS5 表的版本在这台机器上整库回滚，库里没有用户数据，直接重建 */
    private fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS profile_fts")
        db.execSQL("DROP TABLE IF EXISTS rules_fts")
        db.execSQL("DROP TABLE IF EXISTS logs_fts")
        db.execSQL("DROP TABLE IF EXISTS profile")
        db.execSQL("DROP TABLE IF EXISTS rules")
        db.execSQL("DROP TABLE IF EXISTS logs")
        onCreate(db)
    }

    companion object {
        const val DB_NAME = "memory.db"
        const val DB_VERSION = 2

        private const val CREATE_PROFILE = """
            CREATE TABLE profile(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              ts INTEGER NOT NULL,
              topic TEXT NOT NULL DEFAULT '用户画像',
              text TEXT NOT NULL,
              status TEXT NOT NULL DEFAULT 'active',
              review TEXT,
              updated INTEGER NOT NULL
            )
        """

        private const val CREATE_RULES = """
            CREATE TABLE rules(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              scope TEXT NOT NULL DEFAULT '__global__',
              kind TEXT NOT NULL DEFAULT 'fact',
              ts INTEGER NOT NULL,
              topic TEXT NOT NULL DEFAULT '约定与偏好',
              text TEXT NOT NULL,
              status TEXT NOT NULL DEFAULT 'active',
              review TEXT,
              updated INTEGER NOT NULL
            )
        """

        private const val CREATE_LOGS = """
            CREATE TABLE logs(
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              scope TEXT NOT NULL DEFAULT '__global__',
              ts INTEGER NOT NULL,
              topic TEXT NOT NULL,
              summary TEXT NOT NULL,
              keywords TEXT NOT NULL DEFAULT '',
              text TEXT NOT NULL,
              status TEXT NOT NULL DEFAULT 'active',
              review TEXT,
              updated INTEGER NOT NULL
            )
        """
    }
}
