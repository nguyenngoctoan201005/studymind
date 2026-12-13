package com.example.studymind_frontend.feature.study.di

import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.study.data.remote.StudyApi
import com.example.studymind_frontend.feature.study.data.repository.StudyRepositoryImpl
import com.example.studymind_frontend.feature.study.domain.repository.StudyRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StudyNetworkModule {
    @Provides
    @Singleton
    fun provideStudyApi(@DefaultRetrofit retrofit: Retrofit): StudyApi =
        retrofit.create(StudyApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StudyRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindStudyRepository(impl: StudyRepositoryImpl): StudyRepository
}
