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
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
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
import kotlin.time.Duration.Companion.seconds

class VolumeService : Service() {
    private val channelId = "volumer_channel"
    private val notificationId = 1
    private val sleepTimerDuration: Duration = 15.seconds // 20.minutes

    private var timerJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    // Define a custom action string for stopping the service
    companion object {
        const val ACTION_START_TIMER = "com.johndsteege.volumer.START_TIMER"
        const val ACTION_STOP_SERVICE = "com.johndsteege.volumer.STOP_SERVICE"
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> startTimer()
                Intent.ACTION_POWER_DISCONNECTED -> stopTimer()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        setMusicVolume(4)

        // Check battery status right now
        val batteryStatus: Intent? =
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging =
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        createNotificationChannel()

        val notification: Notification

        if (isCharging) {
            startTimer()
            notification = buildSleepNotification()
        } else {
            notification = buildBedtimeNotification()
        }

        startWithNotification(notification)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(powerReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("VolumeService", "onStartCommand")

        // Intercept the intent actions
        if (intent?.action == ACTION_STOP_SERVICE) {
            timerJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE) // Instantly removes the notification
            stopSelf() // Kills the service
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START_TIMER) {
            startTimer()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    private fun startWithNotification(notification: Notification) {

        ServiceCompat.startForeground(
            this,
            notificationId,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
        )
    }

    private fun sleepDurationFromNow(): Long {
        return System.currentTimeMillis() + sleepTimerDuration.inWholeMilliseconds
    }

    private fun startTimer() {
        Log.d("VolumeService", "startTimer")

        timerJob?.cancel()
        timerJob = scope.launch {
            updateNotificationToTimer()

            delay(sleepTimerDuration)

            muteMusicAndStop()
        }
    }

    private fun stopTimer() {
        Log.d("VolumeService", "stopTimer")

        timerJob?.cancel()
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(notificationId, buildBedtimeNotification())
    }

    private fun setMusicVolume(volume: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
    }

    private fun muteMusicAndStop() {
        Log.d("VolumeService", "muteMusicAndStop")

        stopBackgroundMedia()
        setMusicVolume(0)

        stopSelf()
    }

    private fun stopBackgroundMedia() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .build()

        // Requesting focus forces other active media players to pause/stop
        val result = audioManager.requestAudioFocus(focusRequest)

        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            // Immediately abandon focus so your app doesn't hold onto it
            audioManager.abandonAudioFocusRequest(focusRequest)
        }
    }

    // Creates the PendingIntent that routes back to onStartCommand
    private fun getPendingIntent(intentAction: String): PendingIntent {
        val intent = Intent(this, VolumeService::class.java).apply {
            action = intentAction
        }
        return PendingIntent.getService(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildBedtimeNotification(): Notification {
        Log.d("VolumeService", "buildWaitingNotification")

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Bedtime Music")
            .setContentText("Waiting for charging to begin")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setUsesChronometer(false)
            .setOngoing(false) // Set to false so users on Android <13 can swipe it away
            .setDeleteIntent(getPendingIntent(ACTION_STOP_SERVICE)) // Triggers on swipe away
            .addAction(
                R.drawable.baseline_timer_24,
                "Start Timer Now",
                getPendingIntent(ACTION_START_TIMER) // Triggers on button press
            )
            .build()
    }

    private fun timeFormat(time: Long): String {
        return DateTimeFormatter.ofPattern("h:mm")
            .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
    }

    private fun buildSleepNotification(): Notification {
        Log.d("VolumeService", "buildSleepNotification")

        val targetTime = sleepDurationFromNow()
        val targetTimeString = timeFormat(targetTime)

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Sleep Timer")
            .setContentText("Muting music at $targetTimeString\nSwipe to cancel timer")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(targetTime)
            .setShowWhen(true)
            .setOngoing(false) // Set to false so users on Android <13 can swipe it away
            .setDeleteIntent(getPendingIntent(ACTION_STOP_SERVICE)) // Triggers on swipe away
//            .addAction(
//                android.R.drawable.ic_menu_close_clear_cancel,
//                "Cancel Timer",
//                getPendingIntent(ACTION_STOP_SERVICE) // Triggers on button press
//            )
            .build()
    }

    private fun updateNotificationToTimer() {
        Log.d("VolumeService", "updateNotificationToTimer")

        val notification = buildSleepNotification()

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(notificationId, notification)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            channelId,
            "Volumer Background Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(powerReceiver)
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}