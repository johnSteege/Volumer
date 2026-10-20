package com.johndsteege.volumer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.AUDIO_SERVICE
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log
import androidx.core.content.getSystemService

class MuteMessageReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_MUTE_AUDIO = "com.johndsteege.volumer.MUTE_AUDIO"
//        const val ACTION_NOTIFICATION_CANCEL = "com.johndsteege.volumer.NOTIFICATION_CANCEL"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        Log.d("MuteMessageReceiver", "onReceive")

        if (context != null) {

            when (intent?.action) {
                ACTION_MUTE_AUDIO -> {
                    CommonStuff.muteMusicAndStop(context)
                }

//                ACTION_NOTIFICATION_CANCEL -> {
//                    val serviceIntent = Intent(context, PersistentService::class.java).apply {
//                        action = PersistentService.ACTION_SNOOZE_MUTE_MESSAGE
//                    }
//                    context.startForegroundService(serviceIntent)
//                }

                else -> {
                    Log.w("MuteMessageReceiver", "Unknown action ${intent?.action}")
                }
            }

        } else {
            Log.w("MuteMessageReceiver", "Context is null")
        }
    }

//    private fun muteMusicAndStop(context: Context) {
//        // Log.d("BedtimeService", "muteMusicAndStop")
//
//        stopBackgroundMedia(context)
//        setMusicVolume(context, 0)
//    }
//
//    private fun stopBackgroundMedia(context: Context) {
//        val audioManager: AudioManager = context.getSystemService()!!
//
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
//
//    private fun setMusicVolume(context: Context, volume: Int) {
//        val audioManager: AudioManager = context.getSystemService()!!
//        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
//    }
}