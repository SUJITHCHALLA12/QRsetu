package com.qrsetu.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val pa: String,
    val pn: String,
    val am: String,
    val tn: String,
    val at: Long,
)

/** Small local history in SharedPreferences — nothing leaves the device. */
class HistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("qrsetu_history", Context.MODE_PRIVATE)

    fun load(): List<HistoryEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                HistoryEntry(
                    pa = o.optString("pa"),
                    pn = o.optString("pn"),
                    am = o.optString("am"),
                    tn = o.optString("tn"),
                    at = o.optLong("at"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(entry: HistoryEntry): List<HistoryEntry> {
        val current = load().filterNot { it.pa == entry.pa && it.am == entry.am }
        val updated = (listOf(entry) + current).take(MAX)
        save(updated)
        return updated
    }

    /** Removes one entry (re-open and delete, #3); returns the new list. */
    fun remove(entry: HistoryEntry): List<HistoryEntry> {
        val updated = load().filterNot { it == entry }
        save(updated)
        return updated
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun save(entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("pa", e.pa).put("pn", e.pn)
                    .put("am", e.am).put("tn", e.tn).put("at", e.at),
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    companion object {
        private const val KEY = "entries"
        private const val MAX = 30
    }
}
