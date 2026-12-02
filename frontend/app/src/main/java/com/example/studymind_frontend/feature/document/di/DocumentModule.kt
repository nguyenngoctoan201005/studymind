package com.example.studymind_frontend.feature.document.di

import android.content.Context
import com.example.studymind_frontend.core.network.AiRetrofit
import com.example.studymind_frontend.core.network.DefaultRetrofit
import com.example.studymind_frontend.feature.document.data.remote.DocumentApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryAiApi
import com.example.studymind_frontend.feature.document.data.remote.DocumentSummaryApi
import com.example.studymind_frontend.feature.document.data.repository.DocumentRepositoryImpl
import com.example.studymind_frontend.feature.document.data.repository.DocumentSummaryRepositoryImpl
import com.example.studymind_frontend.feature.document.data.storage.AndroidPdfDeviceSaver
import com.example.studymind_frontend.feature.document.data.storage.PdfDeviceSaver
import com.example.studymind_frontend.feature.document.domain.repository.DocumentRepository
import com.example.studymind_frontend.feature.document.domain.repository.DocumentSummaryRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DocumentNetworkModule {

    @Provides
    @Singleton
    fun provideDocumentApi(@DefaultRetrofit retrofit: Retrofit): DocumentApi =
        retrofit.create(DocumentApi::class.java)

    @Provides
    @Singleton
    fun provideDocumentSummaryApi(@DefaultRetrofit retrofit: Retrofit): DocumentSummaryApi =
        retrofit.create(DocumentSummaryApi::class.java)

    @Provides
    @Singleton
    fun provideDocumentSummaryAiApi(@AiRetrofit retrofit: Retrofit): DocumentSummaryAiApi =
        retrofit.create(DocumentSummaryAiApi::class.java)

    @Provides
    @Singleton
    fun providePdfDeviceSaver(@ApplicationContext context: Context): PdfDeviceSaver =
        AndroidPdfDeviceSaver(context)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DocumentRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindDocumentRepository(impl: DocumentRepositoryImpl): DocumentRepository

    @Binds
    @Singleton
    abstract fun bindDocumentSummaryRepository(
        impl: DocumentSummaryRepositoryImpl
    ): DocumentSummaryRepository
}
