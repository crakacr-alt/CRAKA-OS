package dev.omalauncher.craka

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

internal enum class CoreMode { Council }

internal enum class CoreRole { Architect, Developer, Reviewer, Tester }

internal data class CoreNote(val id: Long, val title: String, val body: String)
internal data class CoreEvent(val role: CoreRole, val model: String, val text: String)
internal data class CoreTask(val id: String, val mode: CoreMode, val request: String, val state: String, val events: List<CoreEvent>)

internal class CoreStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "craka-core.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE VIRTUAL TABLE notes USING fts4(title, body, tokenize=unicode61)")
        db.execSQL("CREATE TABLE tasks (id TEXT PRIMARY KEY, mode TEXT NOT NULL, request TEXT NOT NULL, state TEXT NOT NULL, events TEXT NOT NULL, updated INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun notes(query: String = ""): List<CoreNote> {
        if (query.isBlank()) return searchableNotes(null)
        val expression = assistantMemoryMatch(query) ?: return emptyList()
        return searchableNotes(expression)
    }

    fun referenceNotes(query: String): List<CoreNote> {
        val expression = assistantMemoryMatch(query) ?: return emptyList()
        return searchableNotes(expression).take(4)
    }

    private fun searchableNotes(expression: String?): List<CoreNote> = readableDatabase.query(
        "notes", arrayOf("rowid", "title", "body"), expression?.let { "notes MATCH ?" },
        expression?.let { arrayOf(it) }, null, null, "rowid DESC", "150",
    ).use { cursor ->
        buildList { while (cursor.moveToNext()) add(CoreNote(cursor.getLong(0), cursor.getString(1), cursor.getString(2))) }
    }

    fun saveNote(title: String, body: String, id: Long? = null) {
        val values = noteValues(title, body)
        val db = writableDatabase
        if (id == null) {
            check(db.longForCount("notes") < 150) { "The local note limit is 150." }
            db.insertOrThrow("notes", null, values)
        } else check(db.update("notes", values, "rowid = ?", arrayOf(id.toString())) == 1)
    }

    fun deleteNote(id: Long) {
        writableDatabase.delete("notes", "rowid = ?", arrayOf(id.toString()))
    }

    fun backup(): ByteArray = JSONObject().put("version", 1).put("notes", JSONArray(notes().map {
        JSONObject().put("title", it.title).put("body", it.body)
    })).toString(2).encodeToByteArray()

    fun importNotes(input: ByteArray): Int {
        require(input.size <= 2 * 1024 * 1024)
        val root = JSONObject(input.decodeToString(throwOnInvalidSequence = true))
        require(root.optInt("version") == 1)
        val list = root.getJSONArray("notes")
        require(list.length() <= 150)
        val records = List(list.length()) { index ->
            val item = list.getJSONObject(index)
            noteValues(item.getString("title"), item.getString("body"))
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            check(db.longForCount("notes") + records.size <= 150)
            records.forEach { db.insertOrThrow("notes", null, it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return records.size
    }

    fun saveTask(task: CoreTask) {
        if (looksLikeSecret(task.request) || task.events.any { looksLikeSecret(it.text) }) return
        val values = ContentValues().apply {
            put("id", task.id)
            put("mode", task.mode.name)
            put("request", task.request)
            put("state", task.state)
            put("updated", System.currentTimeMillis())
            put("events", JSONArray(task.events.map { event ->
                JSONObject().put("role", event.role.name).put("model", event.model).put("text", event.text.take(12000))
            }).toString())
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            check(db.insertWithOnConflict("tasks", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            db.execSQL("DELETE FROM tasks WHERE id IN (SELECT id FROM tasks ORDER BY updated DESC LIMIT -1 OFFSET 24)")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun tasks(): List<CoreTask> = readableDatabase.query(
        "tasks", arrayOf("id", "mode", "request", "state", "events"), null, null, null, null, "updated DESC", "24",
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                val json = JSONArray(cursor.getString(4))
                val events = List(json.length()) { index ->
                    val event = json.getJSONObject(index)
                    CoreEvent(CoreRole.valueOf(event.getString("role")), event.getString("model"), event.getString("text"))
                }
                add(CoreTask(cursor.getString(0), CoreMode.valueOf(cursor.getString(1)), cursor.getString(2), cursor.getString(3), events))
            }
        }
    }

    fun deleteTask(id: String) {
        writableDatabase.delete("tasks", "id = ?", arrayOf(id))
    }

    private fun noteValues(title: String, body: String): ContentValues {
        val name = title.trim()
        val text = body.trim()
        require(name.length in 1..96 && text.length in 1..8000)
        require(name.none(Char::isISOControl))
        require(!looksLikeSecret(name + "\n" + text)) { "Use secure settings for credentials." }
        return ContentValues().apply { put("title", name); put("body", text) }
    }
}

private fun SQLiteDatabase.longForCount(table: String): Long = rawQuery("SELECT count(*) FROM $table", null)
    .use { check(it.moveToFirst()); it.getLong(0) }

internal fun memoryTerms(query: String): List<String> =
    Regex("[\\p{L}\\p{N}]{3,48}").findAll(query.take(1800)).map { it.value }.distinct().take(12).toList()

internal fun looksLikeSecret(text: String): Boolean =
    Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----|\\bsk-[A-Za-z0-9_-]{18,}\\b|\\bgh[pousr]_[A-Za-z0-9]{28,}\\b|(?i)\\b(?:password|api[_ -]?key|token)\\s*[:=]\\s*\\S{8,}")
        .containsMatchIn(text)


internal fun assistantMayUseNotes(onPhone: Boolean, optedIn: Boolean): Boolean = onPhone && optedIn

internal fun assistantMemoryMatch(query: String): String? =
    memoryTerms(query).joinToString(" OR ") { "\"$it\"" }.takeIf(String::isNotBlank)
