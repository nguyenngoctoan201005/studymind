package com.example.studymind_frontend.feature.chat.di

import com.example.studymind_frontend.core.network.AiRetrofit
import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.chat.data.remote.ChatAiApi
import com.example.studymind_frontend.feature.chat.data.remote.ChatApi
import com.example.studymind_frontend.feature.chat.data.repository.ChatRepositoryImpl
import com.example.studymind_frontend.feature.chat.domain.repository.ChatRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ChatNetworkModule {

    @Provides
    @Singleton
    fun provideChatApi(@DefaultRetrofit retrofit: Retrofit): ChatApi =
        retrofit.create(ChatApi::class.java)

    @Provides
    @Singleton
    fun provideChatAiApi(@AiRetrofit retrofit: Retrofit): ChatAiApi =
        retrofit.create(ChatAiApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ChatRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository
}
