package com.example.studymind_frontend.feature.flashcard.di

import com.example.studymind_frontend.core.network.AiRetrofit
import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.flashcard.data.remote.FlashcardAiApi
import com.example.studymind_frontend.feature.flashcard.data.remote.FlashcardApi
import com.example.studymind_frontend.feature.flashcard.data.repository.FlashcardRepositoryImpl
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FlashcardNetworkModule {
    @Provides
    @Singleton
    fun provideFlashcardApi(@DefaultRetrofit retrofit: Retrofit): FlashcardApi =
        retrofit.create(FlashcardApi::class.java)

    @Provides
    @Singleton
    fun provideFlashcardAiApi(@AiRetrofit retrofit: Retrofit): FlashcardAiApi =
        retrofit.create(FlashcardAiApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class FlashcardRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindFlashcardRepository(impl: FlashcardRepositoryImpl): FlashcardRepository
}
