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
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.BatteryManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class BedtimeService : Service() {
    private val audioManager: AudioManager
        get() = getSystemService()!!

    private val sleepTimerDuration: Duration = 20.minutes

    private var timerJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    private var latestAction: String = ""

    companion object {
        // Setup service and listen for charging
        const val ACTION_INITIALIZE = "com.johndsteege.volumer.INITIALIZE"

        // Start timer
        const val ACTION_CHARGING_START = "com.johndsteege.volumer.CHARGING_START"

        // Stop timer
        const val ACTION_CHARGING_STOP = "com.johndsteege.volumer.CHARGING_STOP"

        // Stop music, mute volume, end service
        const val ACTION_TIMER_COMPLETE = "com.johndsteege.volumer.TIMER_DONE"

        // Stop timer and service
        const val ACTION_KILL_SERVICE = "com.johndsteege.volumer.KILL_SERVICE"
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> onChargingStart()
                Intent.ACTION_POWER_DISCONNECTED -> onChargingStop()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        Log.d("BedtimeService", "onCreate")

        // Create notification channel
        val channel = NotificationChannel(
            CommonStuff.NotificationHelper.BEDTIME_CHANNEL_ID,
            "Volumer Bedtime Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val notificationManager: NotificationManager = getSystemService()!!
        notificationManager.createNotificationChannel(channel)

        // Register charge connection receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(powerReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestAction = intent?.action ?: ACTION_INITIALIZE

        Log.d("BedtimeService", "onStartCommand (action $latestAction)")

        when (latestAction) {
            ACTION_INITIALIZE -> {
                onInitialize()
                return START_REDELIVER_INTENT
            }

            ACTION_CHARGING_START -> {
                onChargingStart()
                return START_REDELIVER_INTENT
            }

            ACTION_CHARGING_STOP -> {
                onChargingStop()
                return START_REDELIVER_INTENT
            }

            ACTION_TIMER_COMPLETE -> {
                onTimerComplete()
                return START_NOT_STICKY // Don't restart the service
            }

            ACTION_KILL_SERVICE -> {
                onKillService()
                return START_NOT_STICKY // Don't restart the service
            }

            else -> {
                Log.e("BedtimeService", "Unknown action $latestAction")
                onKillService()
                return START_NOT_STICKY
            }
        }

    }

    private fun onInitialize() {
        Log.d("BedtimeService", "onInitialize")

        CommonStuff.setMusicVolume(this, 4)

        if (isChargingNow()) {
            onChargingStart()
        } else {
            onChargingStop()
        }
    }

    private fun onChargingStart() {
        Log.d("BedtimeService", "onChargingStart")

        timerJob?.cancel()
        timerJob = scope.launch {
            delay(sleepTimerDuration)

            onTimerComplete()
        }

        val targetTime = getSleepEndTime()
        val targetTimeString = timeFormat(targetTime)

        val notification =
            NotificationCompat.Builder(this, CommonStuff.NotificationHelper.BEDTIME_CHANNEL_ID)
                .setContentTitle("Sleep Timer")
                .setContentText("Muting music at $targetTimeString\nSwipe to cancel timer")
                .setSmallIcon(R.drawable.charger).setUsesChronometer(true)
                .setChronometerCountDown(true).setWhen(targetTime).setShowWhen(true)
                .setOngoing(false)
                .setDeleteIntent(getPendingIntent(ACTION_KILL_SERVICE)) // Triggers on swipe away
                .build()

        foregroundNotification(notification)
    }

    private fun onChargingStop() {
        Log.d("BedtimeService", "onChargingStop")

        timerJob?.cancel()

        val notification =
            NotificationCompat.Builder(this, CommonStuff.NotificationHelper.BEDTIME_CHANNEL_ID)
                .setContentTitle("Bedtime Music")
                .setContentText("Waiting for charging to begin")
                .setSmallIcon(R.drawable.moon).setUsesChronometer(false)
                .setOngoing(false)
                .setDeleteIntent(getPendingIntent(ACTION_KILL_SERVICE)) // Triggers on swipe away
                //                .addAction( // Testing only, DELETE this button
                //                    R.drawable.baseline_timer_24,
                //                    "DEBUG: Start Timer Now",
                //                    getPendingIntent(ACTION_CHARGING_START) // Triggers on button press
                //                )
                .build()

        foregroundNotification(notification)
    }

    private fun onTimerComplete() {
        Log.d("BedtimeService", "onTimerComplete")

        CommonStuff.muteMusicAndStop(this)
        onKillService()
    }

    private fun onKillService() {
        Log.d("BedtimeService", "onKillService")

        timerJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE) // Instantly removes the notification

        refreshMuteMessage()

        stopSelf() // Kills the service
    }

    private fun foregroundNotification(notification: Notification) {
        // Log.d("BedtimeService", "foregroundNotification")

        ServiceCompat.startForeground(
            this,
            CommonStuff.NotificationHelper.BEDTIME_NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )

        refreshMuteMessage()
    }

    private fun refreshMuteMessage() {
        val muteMessageIntent = Intent(this, PersistentService::class.java).apply {
            action = PersistentService.ACTION_REFRESH_MUTE_MESSAGE
        }
        startService(muteMessageIntent)
    }

    private fun isChargingNow(): Boolean {
        val batteryStatus: Intent? =
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging =
            (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)

        return isCharging
    }

    private fun getSleepEndTime(): Long {
        return System.currentTimeMillis() + sleepTimerDuration.inWholeMilliseconds
    }

    //    private fun muteMusicAndStop() {
    //        // Log.d("BedtimeService", "muteMusicAndStop")
    //
    //        stopBackgroundMedia()
    //        setMusicVolume(0)
    //
    //        stopSelf()
    //    }
    //
    //    private fun setMusicVolume(volume: Int) {
    //        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
    //    }
    //
    //    private fun stopBackgroundMedia() {
    //        val audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
    //            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    //
    //        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
    //            .setAudioAttributes(audioAttributes).build()
    //
    //        // Requesting focus forces other active media players to pause/stop
    //        val result = audioManager.requestAudioFocus(focusRequest)
    //
    //        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { // Immediately abandon focus so your app doesn't hold onto it
    //            audioManager.abandonAudioFocusRequest(focusRequest)
    //        }
    //    }

    // Creates the PendingIntent that routes back to onStartCommand
    private fun getPendingIntent(intentAction: String): PendingIntent {
        val intent = Intent(this, BedtimeService::class.java).apply {
            action = intentAction
        }
        return PendingIntent.getService(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun timeFormat(time: Long): String {
        return DateTimeFormatter.ofPattern("h:mm").withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(time))
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(powerReceiver) // TODO: cancel notification
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}