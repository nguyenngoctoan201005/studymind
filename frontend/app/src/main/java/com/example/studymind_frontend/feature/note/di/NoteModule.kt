package com.example.studymind_frontend.feature.note.di

import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.note.data.remote.NoteApi
import com.example.studymind_frontend.feature.note.data.repository.NoteRepositoryImpl
import com.example.studymind_frontend.feature.note.domain.repository.NoteRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NoteNetworkModule {
    @Provides
    @Singleton
    fun provideNoteApi(@DefaultRetrofit retrofit: Retrofit): NoteApi =
        retrofit.create(NoteApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NoteRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindNoteRepository(impl: NoteRepositoryImpl): NoteRepository
}
