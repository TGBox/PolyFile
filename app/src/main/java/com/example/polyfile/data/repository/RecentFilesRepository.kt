package com.example.polyfile.data.repository

import android.content.Context
import com.example.polyfile.data.document.DocumentFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class RecentFile(val uri: String, val name: String, val format: DocumentFormat, val openedAt: Long)

/** Remembers the documents that were opened last, newest first. */
interface RecentFilesRepository {
    val files: StateFlow<List<RecentFile>>

    /** Adds [file] and returns the entries that were dropped to stay within the size limit. */
    fun add(file: RecentFile): List<RecentFile>

    fun remove(uri: String)
}

@Singleton
class DefaultRecentFilesRepository @Inject constructor(
    @ApplicationContext context: Context,
) : RecentFilesRepository {
    private val preferences = context.getSharedPreferences("recent_files", Context.MODE_PRIVATE)
    private val _files = MutableStateFlow(load())
    override val files: StateFlow<List<RecentFile>> = _files.asStateFlow()

    override fun add(file: RecentFile): List<RecentFile> {
        val updated = listOf(file) + _files.value.filter { it.uri != file.uri }
        save(updated.take(MAX_FILES))
        return updated.drop(MAX_FILES)
    }

    override fun remove(uri: String) = save(_files.value.filter { it.uri != uri })

    private fun save(files: List<RecentFile>) {
        _files.value = files
        val json = JSONArray(
            files.map { file ->
                JSONObject()
                    .put("uri", file.uri)
                    .put("name", file.name)
                    .put("format", file.format.name)
                    .put("openedAt", file.openedAt)
            },
        )
        preferences.edit().putString(KEY, json.toString()).apply()
    }

    private fun load(): List<RecentFile> = try {
        val json = JSONArray(preferences.getString(KEY, null) ?: "[]")
        List(json.length()) { json.getJSONObject(it) }.mapNotNull { entry ->
            val format = DocumentFormat.entries.firstOrNull { it.name == entry.getString("format") }
            format?.let { RecentFile(entry.getString("uri"), entry.getString("name"), it, entry.getLong("openedAt")) }
        }
    } catch (_: JSONException) {
        emptyList()
    }

    private companion object {
        const val KEY = "files"
        const val MAX_FILES = 30
    }
}
