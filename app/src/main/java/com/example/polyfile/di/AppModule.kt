package com.example.polyfile.di

import com.example.polyfile.data.repository.DefaultDocumentRepository
import com.example.polyfile.data.repository.DefaultRecentFilesRepository
import com.example.polyfile.data.repository.DocumentRepository
import com.example.polyfile.data.repository.RecentFilesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Hilt module that binds the repository interfaces to their implementations. */
@Module
@InstallIn(SingletonComponent::class)
interface AppModule {

    @Binds
    fun bindDocumentRepository(implementation: DefaultDocumentRepository): DocumentRepository

    @Binds
    fun bindRecentFilesRepository(implementation: DefaultRecentFilesRepository): RecentFilesRepository
}
