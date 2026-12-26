package com.example.polyfile.data.repository

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for loading and storing sample entries.
 */
interface SampleRepository {
    suspend fun getItems(): List<String>
    suspend fun addItem(title: String)
}

/**
 * Default repository combining optional Room persistence and Retrofit remote data.
 */
@Singleton
class DefaultSampleRepository @Inject constructor(
) : SampleRepository {
    private val fallbackItems = mutableListOf("Willkommen bei PolyFile")

    override suspend fun getItems(): List<String> {
        return fallbackItems.toList()
    }

    override suspend fun addItem(title: String) {
        fallbackItems.add(title)
    }
}