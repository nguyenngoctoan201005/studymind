package com.example.studymind_frontend.feature.auth.di

import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.auth.data.remote.AuthApi
import com.example.studymind_frontend.feature.auth.data.remote.UserApi
import com.example.studymind_frontend.feature.auth.data.repository.AuthRepositoryImpl
import com.example.studymind_frontend.feature.auth.domain.repository.AuthRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AuthNetworkModule {

    @Provides
    @Singleton
    fun provideAuthApi(@DefaultRetrofit retrofit: Retrofit): AuthApi =
        retrofit.create(AuthApi::class.java)

    @Provides
    @Singleton
    fun provideUserApi(@DefaultRetrofit retrofit: Retrofit): UserApi =
        retrofit.create(UserApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository
}
