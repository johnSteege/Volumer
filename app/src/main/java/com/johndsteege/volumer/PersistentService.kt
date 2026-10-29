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
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Calendar
import java.util.concurrent.TimeUnit

class PersistentService : Service() {

    private val notificationManager: NotificationManager
        get() = getSystemService()!!

    private val audioManager: AudioManager
        get() = getSystemService()!!

    private var latestAction: String = ""
    private var latestVolumeProcessed = 0
    private var latestVolumeTime: Long = 0
    private val debounceTimeout: Long = 5000L

    private var snoozeJob: Job? = null
    private val snoozeScope = CoroutineScope(Dispatchers.Main + Job())
    private val snoozeDuration: Duration = 10.minutes

    companion object {
        const val ACTION_INITIALIZE = "com.johndsteege.volumer.INITIALIZE"
        const val ACTION_SNOOZE_MUTE_MESSAGE = "com.johndsteege.volumer.SNOOZE_MUTE_MESSAGE"

        const val ACTION_REFRESH_MUTE_MESSAGE = "com.johndsteege.volumer.REFRESH_MUTE_MESSAGE"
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

        // Log.d("PersistentService", "onCreate")

        createNotificationChannel(
            CommonStuff.NotificationHelper.PERSISTENT_CHANNEL_ID,
            "Volumer Persistent Service",
            NotificationManager.IMPORTANCE_NONE
        )
        createNotificationChannel(
            CommonStuff.NotificationHelper.MUTE_MESSAGE_CHANNEL_ID,
            "Volumer Mute Message",
            NotificationManager.IMPORTANCE_LOW
        )

        registerReceiver(
            volumeReceiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            RECEIVER_EXPORTED
        )

        scheduleBedtimeTask(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestAction = intent?.action ?: BedtimeService.ACTION_INITIALIZE

        // Log.d("PersistentService", "onStartCommand (action $latestAction)")

        when (latestAction) {
            ACTION_INITIALIZE -> {
                onInitialize()
                return START_REDELIVER_INTENT
            }

            ACTION_SNOOZE_MUTE_MESSAGE -> {
                snoozeMuteMessage()
                return START_NOT_STICKY
            }

            ACTION_REFRESH_MUTE_MESSAGE -> {
                onVolumeChanged(getCurrentVolume(), true)
                return START_NOT_STICKY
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
        channelId: String,
        channelName: String,
        importance: Int
    ) {
        val channel = NotificationChannel(
            channelId,
            channelName,
            importance
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun onInitialize() {
        // Log.d("PersistentService", "onInitialize")

        val deleteIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, PersistentService::class.java).apply {
                action = ACTION_KILL_SERVICE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification =
            NotificationCompat.Builder(this, CommonStuff.NotificationHelper.PERSISTENT_CHANNEL_ID)
                .setContentTitle("Volumer")
                .setContentText("Volumer persistent service notification")
                .setSmallIcon(R.drawable.hearing)
                .setOngoing(false)
                .setDeleteIntent(deleteIntent) // Triggers on swipe away
                .build()

        foregroundNotification(notification)
    }

    private fun onVolumeChanged(volume: Int, forceRefresh: Boolean = false) {
        // Log.d("PersistentService", "onVolumeChanged")

        if(!forceRefresh) {
            // Debouncing to avoid processing rapid volume changes
            if (SystemClock.elapsedRealtime() - latestVolumeTime < debounceTimeout) {
                if ((volume > 0) == (latestVolumeProcessed > 0)) {
                    // Volume is similar to latest and still within debounce time
                    return
                }
            }
        }

        Log.i("PersistentService", "Volume: $volume")

        var shouldShow = true

        if (volume <= 0 || isBedtimeNotificationShown() || isAudioDeviceConnected()) {
            shouldShow = false
        }

        if (shouldShow) {
            showMuteMessageNotification()
        } else {
            hideMuteMessageNotification()
        }

        latestVolumeProcessed = volume
        latestVolumeTime = SystemClock.elapsedRealtime()
    }

    private fun getCurrentVolume(): Int {
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun isMuteMessageNotificationShown(): Boolean {
        return notificationManager.activeNotifications.any { it.id == CommonStuff.NotificationHelper.MUTE_MESSAGE_NOTIFICATION_ID }
    }

    private fun isBedtimeNotificationShown(): Boolean {
        return notificationManager.activeNotifications.any { it.id == CommonStuff.NotificationHelper.BEDTIME_NOTIFICATION_ID }
    }

    private fun isAudioDeviceConnected(): Boolean {

        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val devicesToCheck = arrayOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        )

        var result = false

        outputDevices.forEach { device ->

            if (devicesToCheck.contains(device.type)) {
                result = true
            }

            //            when (device.type) {
            //                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            //                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
            //                    // Bluetooth headset or speaker
            //                    text += " Bluetooth "
            //                }
            //                AudioDeviceInfo.TYPE_WIRED_HEADSET,
            //                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> {
            //                    // 3.5mm or wired headphones
            //                    text += " Wired "
            //                }
            //                AudioDeviceInfo.TYPE_USB_HEADSET,
            //                AudioDeviceInfo.TYPE_USB_DEVICE -> {
            //                    // USB-C audio output
            //                    text += " USB "
            //                }
            //                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> {
            //                    // Phone speaker
            //                    text += " Speaker "
            //                }
            //                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> {
            //                    // Phone earpiece
            //                    text += " Earpiece "
            //                }
            //                else -> {
            //                    // Unknown device type
            //                    text += " Unknown "
            //                }
            //            }
        }

        return result
    }

    private fun snoozeMuteMessage() {
        snoozeJob?.cancel()
        snoozeJob = snoozeScope.launch {
            delay(snoozeDuration)

            onVolumeChanged(getCurrentVolume())
        }
    }

    private fun showMuteMessageNotification() {
        // Log.d("PersistentService", "showMuteMessageNotification")

        val actionIntent = PendingIntent.getBroadcast(
            this,
            0,
            Intent(this, MuteMessageReceiver::class.java).apply {
                action = MuteMessageReceiver.ACTION_MUTE_AUDIO
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, PersistentService::class.java).apply {
                action = ACTION_SNOOZE_MUTE_MESSAGE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification =
            NotificationCompat.Builder(this, CommonStuff.NotificationHelper.MUTE_MESSAGE_CHANNEL_ID)
                .setContentTitle("Mute Audio")
                .setContentText("Click to mute media volume.\nSwipe to snooze.")
                .setSmallIcon(R.drawable.mute)
                .setOngoing(false)
                .setDeleteIntent(cancelIntent) // Triggers on user swipe away
                .addAction(R.drawable.mute, "Mute", actionIntent)
                .setContentIntent(actionIntent)
                .build()

        notificationManager.notify(
            CommonStuff.NotificationHelper.MUTE_MESSAGE_NOTIFICATION_ID,
            notification
        )

        snoozeJob?.cancel()
    }

    private fun hideMuteMessageNotification() {
        // Log.d("PersistentService", "hideMuteMessageNotification")
        notificationManager.cancel(CommonStuff.NotificationHelper.MUTE_MESSAGE_NOTIFICATION_ID)

        snoozeJob?.cancel()
    }

    private fun scheduleBedtimeTask(context: Context) {
        val currentDate = Calendar.getInstance()
        val dueDate = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 22) // 10 PM
            set(Calendar.MINUTE, 30)      // 30 mins
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            // If 10:30 PM has already passed today, schedule for tomorrow
            if (before(currentDate)) {
                add(Calendar.HOUR_OF_DAY, 24)
            }
        }

        val initialDelay = dueDate.timeInMillis - currentDate.timeInMillis

        // Repeat every 24 hours
        val dailyWorkRequest = PeriodicWorkRequestBuilder<BedtimeWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build()

        // Enqueue unique periodic work to prevent duplicate schedules on app re-launches
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "BedtimeTask",
            ExistingPeriodicWorkPolicy.KEEP,
            dailyWorkRequest
        )
    }

    private fun onKillService() {
        // Log.d("PersistentService", "onKillService")
        notificationManager.cancel(CommonStuff.NotificationHelper.MUTE_MESSAGE_NOTIFICATION_ID)
        stopReceiver()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun foregroundNotification(notification: Notification) {
        // Log.d("PersistentService", "foregroundNotification")

        ServiceCompat.startForeground(
            this,
            CommonStuff.NotificationHelper.PERSISTENT_NOTIFICATION_ID,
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