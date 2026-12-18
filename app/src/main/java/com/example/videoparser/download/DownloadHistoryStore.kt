package com.example.videoparser.download

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class DownloadRecord(val id: String, val title: String, val mediaUri: String, val completedAt: Long)

class DownloadHistoryStore(context: Context) {
    private val preferences = context.getSharedPreferences("download_history", Context.MODE_PRIVATE)

    fun list(): List<DownloadRecord> = runCatching {
        val array = JSONArray(preferences.getString(KEY_RECORDS, "[]"))
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            DownloadRecord(item.optString("id"), item.optString("title"), item.optString("uri"), item.optLong("completedAt"))
        }.sortedByDescending { it.completedAt }
    }.getOrDefault(emptyList())

    fun add(title: String, uri: Uri) = addAll(listOf(title to uri))

    fun addAll(downloads: List<Pair<String, Uri>>) {
        if (downloads.isEmpty()) return
        val now = System.currentTimeMillis()
        val additions = downloads.map { (title, uri) ->
            DownloadRecord(uri.lastPathSegment.orEmpty(), title, uri.toString(), now)
        }
        save(mergeDownloadRecords(list(), additions, MAX_RECORDS))
    }

    fun remove(id: String) = save(list().filterNot { it.id == id })

    fun clear() {
        preferences.edit().remove(KEY_RECORDS).apply()
    }

    private fun save(records: List<DownloadRecord>) {
        val array = JSONArray()
        records.take(MAX_RECORDS).forEach { record ->
            array.put(JSONObject().put("id", record.id).put("title", record.title).put("uri", record.mediaUri).put("completedAt", record.completedAt))
        }
        preferences.edit().putString(KEY_RECORDS, array.toString()).apply()
    }

    private companion object { const val KEY_RECORDS = "records"; const val MAX_RECORDS = 100 }
}

internal fun mergeDownloadRecords(
    existing: List<DownloadRecord>,
    additions: List<DownloadRecord>,
    maxRecords: Int
): List<DownloadRecord> {
    require(maxRecords >= 0) { "记录上限不能小于 0" }
    val latestByUri = LinkedHashMap<String, DownloadRecord>()
    (existing + additions).sortedByDescending { it.completedAt }.forEach { record ->
        latestByUri.putIfAbsent(record.mediaUri, record)
    }
    return latestByUri.values.take(maxRecords)
}
