package br.com.psdurco.onviflocalcam

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Armazenamento SQLite de eventos de diagnóstico (congelamentos, reconexões,
 * erros), com expurgo automático para não crescer sem limite:
 * - remove eventos mais antigos que [RETENTION_DAYS] dias;
 * - mantém no máximo [MAX_ROWS] eventos (os mais recentes).
 */
class Db(context: Context) : SQLiteOpenHelper(context, "onviflocalcam.db", null, 1) {

    companion object {
        private const val RETENTION_DAYS = 7L
        private const val MAX_ROWS = 2000
        private const val PURGE_THRESHOLD = 5000
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE events (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "ts INTEGER NOT NULL, " +
                "camera TEXT NOT NULL, " +
                "type TEXT NOT NULL, " +
                "detail TEXT)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS events")
        onCreate(db)
    }

    /** Registra um evento e aplica o expurgo por tamanho quando necessário. */
    fun logEvent(camera: String, type: String, detail: String = "") {
        runCatching {
            writableDatabase.insert("events", null, ContentValues().apply {
                put("ts", System.currentTimeMillis())
                put("camera", camera)
                put("type", type)
                put("detail", detail)
            })
            val count = runCatching {
                readableDatabase.rawQuery("SELECT COUNT(*) FROM events", null).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
            }.getOrDefault(0)
            if (count > PURGE_THRESHOLD) {
                writableDatabase.delete(
                    "events",
                    "id NOT IN (SELECT id FROM events ORDER BY id DESC LIMIT $MAX_ROWS)",
                    null
                )
            }
        }
    }

    /** Remove eventos antigos (chamado na inicialização do app). */
    fun purgeExpired() {
        runCatching {
            val cutoff = System.currentTimeMillis() - (RETENTION_DAYS * 24L * 3600L * 1000L)
            writableDatabase.delete("events", "ts < ?", arrayOf(cutoff.toString()))
        }
    }

    fun recentEvents(limit: Int = 30): List<String> {
        return runCatching {
            val out = ArrayList<String>()
            readableDatabase.query("events", null, null, null, null, null, "id DESC", limit.toString())
                .use { cur ->
                    while (cur.moveToNext()) {
                        val ts = cur.getLong(cur.getColumnIndexOrThrow("ts"))
                        val camera = cur.getString(cur.getColumnIndexOrThrow("camera"))
                        val type = cur.getString(cur.getColumnIndexOrThrow("type"))
                        val detail = cur.getString(cur.getColumnIndexOrThrow("detail"))
                        val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(ts))
                        out.add(listOf(time, camera, type, detail).filter { it.isNotBlank() }.joinToString(" — "))
                    }
                }
            out
        }.getOrDefault(emptyList())
    }
}
