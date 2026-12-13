package com.example.studymind_frontend.feature.quiz.di

import com.example.studymind_frontend.core.network.AiRetrofit
import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.quiz.data.remote.QuizAiApi
import com.example.studymind_frontend.feature.quiz.data.remote.QuizApi
import com.example.studymind_frontend.feature.quiz.data.repository.QuizRepositoryImpl
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object QuizNetworkModule {
    @Provides
    @Singleton
    fun provideQuizApi(@DefaultRetrofit retrofit: Retrofit): QuizApi =
        retrofit.create(QuizApi::class.java)

    @Provides
    @Singleton
    fun provideQuizAiApi(@AiRetrofit retrofit: Retrofit): QuizAiApi =
        retrofit.create(QuizAiApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class QuizRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindQuizRepository(impl: QuizRepositoryImpl): QuizRepository
}
