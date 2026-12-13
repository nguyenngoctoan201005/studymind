package com.example.studymind_frontend.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.studymind_frontend.core.network.AuthDataStore
import com.example.studymind_frontend.core.network.UserPrefsDataStore
import com.example.studymind_frontend.core.security.CryptoManager
import com.example.studymind_frontend.core.security.EncryptedDataStoreTokenStorage
import com.example.studymind_frontend.core.security.KeystoreCryptoManager
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.core.storage.DataStoreReminderPreferences
import com.example.studymind_frontend.core.storage.DataStoreThemePreferences
import com.example.studymind_frontend.core.storage.DefaultPdfCacheManager
import com.example.studymind_frontend.core.storage.PdfCacheManager
import com.example.studymind_frontend.core.storage.ReminderPreferences
import com.example.studymind_frontend.core.storage.ThemePreferences
import com.example.studymind_frontend.feature.flashcard.reminder.FlashcardReminderScheduler
import com.example.studymind_frontend.feature.flashcard.reminder.WorkManagerFlashcardReminderScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

    @Provides
    @Singleton
    @AuthDataStore
    fun provideAuthDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        produceFile = {
            context.preferencesDataStoreFile(EncryptedDataStoreTokenStorage.DATASTORE_FILE_NAME)
        }
    )

    @Provides
    @Singleton
    @UserPrefsDataStore
    fun provideUserPrefsDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        produceFile = {
            context.preferencesDataStoreFile(DataStoreThemePreferences.DATASTORE_FILE_NAME)
        }
    )

    @Provides
    @Singleton
    fun provideCryptoManager(): CryptoManager = KeystoreCryptoManager()

    @Provides
    @Singleton
    fun provideTokenStorage(
        @AuthDataStore authDataStore: DataStore<Preferences>,
        cryptoManager: CryptoManager
    ): TokenStorage = EncryptedDataStoreTokenStorage(
        dataStore = authDataStore,
        cryptoManager = cryptoManager
    )

    @Provides
    @Singleton
    fun provideThemePreferences(
        @UserPrefsDataStore userPrefsDataStore: DataStore<Preferences>
    ): ThemePreferences = DataStoreThemePreferences(userPrefsDataStore)

    @Provides
    @Singleton
    fun provideReminderPreferences(
        @UserPrefsDataStore userPrefsDataStore: DataStore<Preferences>
    ): ReminderPreferences = DataStoreReminderPreferences(userPrefsDataStore)

    @Provides
    @Singleton
    fun provideFlashcardReminderScheduler(
        @ApplicationContext context: Context
    ): FlashcardReminderScheduler = WorkManagerFlashcardReminderScheduler(context)

    @Provides
    @Singleton
    fun providePdfCacheManager(
        @ApplicationContext context: Context
    ): PdfCacheManager = DefaultPdfCacheManager(context.cacheDir)
}
