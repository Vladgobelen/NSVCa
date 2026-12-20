package com.example.nsvca

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class MyFirebaseMessagingService : FirebaseMessagingService() {
    companion object {
        private const val TAG = "FCM-Service"
        private const val CHANNEL_ID = "nsvca_channel"
        var cachedToken: String? = null
    }

    // 🔥 ЛОГ: Создание сервиса
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "🔥🔥🔥 MyFirebaseMessagingService CREATED")
    }

    // 🔥 ЛОГ: Уничтожение сервиса
    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "💀 MyFirebaseMessagingService DESTROYED")
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        cachedToken = token
        Log.d(TAG, "✅✅✅ New FCM Token: $token")
        // TODO: Отправить токен на сервер
        // sendTokenToServer(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        Log.d(TAG, "📨📨📨 Received message: ${message.from}")

        // 1. Показываем системное уведомление в шторке
        val notification = message.notification
        if (notification != null) {
            showNotification(
                title = notification.title ?: "Новое уведомление",
                body = notification.body ?: ""
            )
        }

        // 2. 🔥 ПЕРЕДАЕМ ДАННЫЕ В WEBVIEW
        // Получаем дополнительные данные из уведомления (если они есть)
        val roomId = message.data["roomId"] ?: ""
        val title = notification?.title ?: "Новое сообщение"
        val body = notification?.body ?: ""

        Log.d(TAG, "📨 RoomId: $roomId, Title: $title, Body: $body")

        // Отправляем данные в MainActivity, чтобы он передал их в WebView
        // Создаем Intent с данными
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("fcm_title", title)
            putExtra("fcm_body", body)
            putExtra("fcm_roomId", roomId)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }

    private fun showNotification(title: String, body: String) {
        Log.d(TAG, "🔔🔔🔔 Showing notification: $title - $body")
        
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Создаём канал для Android 8+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NSVCa Уведомления",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Уведомления из чата NSVCa"
                enableLights(true)
                enableVibration(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    null
                )
            }
            notificationManager.createNotificationChannel(channel)
            Log.d(TAG, "🔔 Notification channel created")
        }

        // Intent для открытия приложения
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )

        // Строим уведомление
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .build()

        // Показываем уведомление
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
        Log.d(TAG, "🔔 Notification shown")
    }
}
