package com.example.dividendupdates.messaging

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import com.example.dividendupdates.R
import com.example.dividendupdates.data.CorporateActionEntity
import com.example.dividendupdates.data.LocalStore
import com.example.dividendupdates.MainActivity
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AppFirebaseMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.data["title"] ?: message.notification?.title ?: "Corporate Action"
        val source = message.data["source"] ?: message.notification?.body ?: "Corporate Action"
        val link = message.data["link"] ?: ""
        val publishedAtText = message.data["publishedAt"] ?: ""
        val type = message.data["type"] ?: inferType(title, source)
        val dividendCategory = message.data["dividendCategory"] ?: ""
        val exDate = message.data["exDate"] ?: ""
        val recordDate = message.data["recordDate"] ?: ""
        val dividendPerShare = message.data["dividendPerShare"] ?: ""
        val faceValue = message.data["faceValue"] ?: ""
        val description = message.data["description"] ?: ""
        val id = message.data["id"] ?: stableId(title, source, link, publishedAtText)

        val entity = CorporateActionEntity(
            id = id,
            title = title,
            source = source,
            link = link,
            publishedAtText = publishedAtText,
            type = type,
            dividendCategory = dividendCategory,
            exDate = exDate,
            recordDate = recordDate,
            dividendPerShare = dividendPerShare,
            faceValue = faceValue,
            description = description,
            receivedAt = System.currentTimeMillis()
        )

        CoroutineScope(Dispatchers.IO).launch {
            LocalStore.insert(applicationContext, entity)
        }

        showNotification(entity)
    }

    override fun onNewToken(token: String) {
        // Topic subscriptions are handled in MainActivity; token can be sent to backend if needed.
    }

    private fun showNotification(entity: CorporateActionEntity) {
        val channelId = "corporate_actions"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Corporate Actions",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("action_id", entity.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            entity.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(entity.title)
            .setContentText(entity.source)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    private fun stableId(title: String, source: String, link: String, publishedAt: String): String {
        val input = listOf(title, source, link, publishedAt).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun inferType(title: String, source: String): String {
        val text = "${title.lowercase()} ${source.lowercase()}"
        return when {
            text.contains("dividend") -> "DIVIDEND"
            text.contains("bonus") -> "BONUS"
            text.contains("split") -> "SPLIT"
            else -> "OTHER"
        }
    }
}
