package com.example.studymind_frontend.feature.subject.di

import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.subject.data.remote.SubjectApi
import com.example.studymind_frontend.feature.subject.data.repository.SubjectRepositoryImpl
import com.example.studymind_frontend.feature.subject.domain.repository.SubjectRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SubjectNetworkModule {

    @Provides
    @Singleton
    fun provideSubjectApi(@DefaultRetrofit retrofit: Retrofit): SubjectApi =
        retrofit.create(SubjectApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SubjectRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindSubjectRepository(impl: SubjectRepositoryImpl): SubjectRepository
}
