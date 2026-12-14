package com.nrlptt.pttapp.platform.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

object FcmTokenBus {
    val tokens = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 2)
}

class FcmTokenStore(context: Context) {
    private val preferences = context.getSharedPreferences("fcm_token", Context.MODE_PRIVATE)
    var token: String
        get() = preferences.getString("token", "").orEmpty()
        set(value) { preferences.edit().putString("token", value).apply() }
}

class SpeakingNotificationHandler(context: Context) {
    private val appContext = context.applicationContext
    private val store = SharedPreferencesPushRegistrationStore(appContext)
    private val evaluator = SpeakingPushEvaluator(store::load)

    fun handle(data: Map<String, String>): Boolean {
        val current = store.load() ?: return false
        val alert = evaluator.evaluate(data, current.generation) ?: return false
        val manager = appContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "通联讲话提醒", NotificationManager.IMPORTANCE_HIGH))
        }
        val open = PendingIntent.getActivity(appContext, alert.groupId.hashCode(),
            Intent().setClassName(appContext.packageName, "com.nrlptt.pttapp.MainActivity"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID).setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(alert.groupName.ifBlank { "群组 ${alert.groupId}" })
            .setContentText("${alert.speakerName} 正在讲话").setContentIntent(open).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }

    fun clear() = appContext.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)

    companion object {
        const val CHANNEL_ID = "incoming-speaking"
        const val NOTIFICATION_ID = 20
    }
}

class NrlFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        FcmTokenStore(this).token = token
        FcmTokenBus.tokens.tryEmit(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        SpeakingNotificationHandler(this).handle(message.data)
    }
}
