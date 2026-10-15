package com.johndsteege.volumer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

class PersistentService : Service() {

    private var latestAction: String = ""

    companion object {
        const val ACTION_INITIALIZE = "com.johndsteege.volumer.INITIALIZE"

        const val ACTION_KILL_SERVICE = "com.johndsteege.volumer.KILL_SERVICE"

    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)

                if (streamType == AudioManager.STREAM_MUSIC) {
                    val streamValue =
                        intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                    onVolumeChanged(streamValue)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        Log.d("PersistentService", "onCreate")

        createNotificationChannel(
            NotificationHelper.PERSISTENT_CHANNEL_ID,
            "Volumer Persistent Service",
            NotificationManager.IMPORTANCE_NONE
        )
        createNotificationChannel(
            NotificationHelper.MUTE_MESSAGE_CHANNEL_ID,
            "Volumer Mute Message",
            NotificationManager.IMPORTANCE_LOW
        )

        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        registerReceiver(volumeReceiver, filter, RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestAction = intent?.action ?: BedtimeService.ACTION_INITIALIZE

        Log.d("PersistentService", "onStartCommand (action $latestAction)")

        when (latestAction) {
            ACTION_INITIALIZE -> {
                onInitialize()
                return START_REDELIVER_INTENT
            }

            ACTION_KILL_SERVICE -> {
                onKillService()
                return START_NOT_STICKY
            }

            else -> {
                Log.e("PersistentService", "Unknown action $latestAction")
                onKillService()
                return START_NOT_STICKY
            }
        }

    }

    private fun createNotificationChannel(
        channel_id: String,
        channel_name: String,
        importance: Int
    ) {
        val channel = NotificationChannel(
            channel_id,
            channel_name,
            importance
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun onInitialize() {
        Log.d("PersistentService", "onInitialize")

        val deleteIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, PersistentService::class.java).apply {
                action = ACTION_KILL_SERVICE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification =
            NotificationCompat.Builder(this, NotificationHelper.PERSISTENT_CHANNEL_ID)
                .setContentTitle("Volumer")
                .setContentText("Volumer persistent service notification")
                .setSmallIcon(R.drawable.hearing)
                .setOngoing(false)
                .setDeleteIntent(deleteIntent) // Triggers on swipe away
                .build()

        foregroundNotification(notification)

    }

    private fun onVolumeChanged(volume: Int) {
        Log.d("PersistentService", "onVolumeChanged")
        //        Toast.makeText(this, "Volume: $volume", Toast.LENGTH_SHORT).show()

        // TODO: don't show if bluetooth connected, or bedtime notification is shown

        if (volume <= 0) {
            hideMuteMessageNotification()
        } else {
            showMuteMessageNotification()
        }
    }

    private fun showMuteMessageNotification() {
        Log.d("PersistentService", "showMuteMessageNotification")

        val actionIntent = PendingIntent.getBroadcast(
            this,
            0,
            Intent(this, MuteMessageReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // TODO: swipe to snooze
        val notification =
            NotificationCompat.Builder(this, NotificationHelper.MUTE_MESSAGE_CHANNEL_ID)
                .setContentTitle("Mute Audio")
                .setContentText("Click to mute media volume.\nSwipe to snooze.")
                .setSmallIcon(R.drawable.mute)
                .setOngoing(false)
                .addAction(R.drawable.mute, "Mute", actionIntent)
                .build()

        // show notification
        val notificationManager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NotificationHelper.MUTE_MESSAGE_NOTIFICATION_ID, notification)
    }

    private fun hideMuteMessageNotification() {
        Log.d("PersistentService", "hideMuteMessageNotification")
        val notificationManager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NotificationHelper.MUTE_MESSAGE_NOTIFICATION_ID)
    }

    private fun onKillService() {
        Log.d("PersistentService", "onKillService")
        stopReceiver()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun foregroundNotification(notification: Notification) {
        // Log.d("PersistentService", "foregroundNotification")

        ServiceCompat.startForeground(
            this,
            NotificationHelper.PERSISTENT_NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
    }

    private fun stopReceiver() {
        try {
            unregisterReceiver(volumeReceiver)
        } catch (e: IllegalArgumentException) {
            // Do nothing; receiver was already unregistered
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopReceiver()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}