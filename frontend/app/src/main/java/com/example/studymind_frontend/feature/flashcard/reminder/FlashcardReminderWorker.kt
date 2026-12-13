package com.example.studymind_frontend.feature.flashcard.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.studymind_frontend.MainActivity
import com.example.studymind_frontend.R
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.security.TokenStorage
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface FlashcardReminderWorkerEntryPoint {
    fun flashcardRepository(): FlashcardRepository
    fun tokenStorage(): TokenStorage
}

class FlashcardReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            FlashcardReminderWorkerEntryPoint::class.java
        )

        val token = entryPoint.tokenStorage().getAccessToken()
        if (token.isNullOrBlank()) {
            return Result.success()
        }

        return when (val dueRes = entryPoint.flashcardRepository().getDueCards(limit = 1)) {
            is AppResult.Success -> {
                val dueCount = dueRes.data.totalDueCount
                if (dueCount > 0L) {
                    showDueNotification(dueCount)
                }
                Result.success()
            }
            is AppResult.Error -> Result.retry()
        }
    }

    private fun showDueNotification(dueCount: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureNotificationChannel()

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Đến giờ ôn tập Flashcards")
            .setContentText("Bạn có $dueCount thẻ ghi nhớ đến hạn ôn tập SM-2 hôm nay.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Nhắc ôn tập Flashcards",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Thông báo nhắc nhẹ hàng ngày khi có thẻ Flashcard SM-2 đến hạn ôn."
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "studymind_flashcard_reminders"
        const val NOTIFICATION_ID = 4101
    }
}
