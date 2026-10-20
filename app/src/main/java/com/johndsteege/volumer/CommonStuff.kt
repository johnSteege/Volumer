package com.johndsteege.volumer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.KeyEvent
import androidx.core.content.getSystemService

class CommonStuff {
    object NotificationHelper {
        const val PERSISTENT_CHANNEL_ID = "channel_volumer_persistent"
        const val PERSISTENT_NOTIFICATION_ID = 1983

        const val BEDTIME_CHANNEL_ID = "channel_volumer_bedtime"
        const val BEDTIME_NOTIFICATION_ID = 2983

        const val MUTE_MESSAGE_CHANNEL_ID = "channel_volumer_mutemessage"
        const val MUTE_MESSAGE_NOTIFICATION_ID = 3983
    }

    companion object {

         fun muteMusicAndStop(context: Context) {
            stopBackgroundMedia(context)
            setMusicVolume(context, 0)
        }

        private fun stopBackgroundMedia(context: Context) {
            val audioManager: AudioManager = context.getSystemService()!!

            // First attempt
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP))

            // Seconds attempt
            val audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

            val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttributes).build()

            // Requesting focus forces other active media players to pause/stop
            val result = audioManager.requestAudioFocus(focusRequest)

            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { // Immediately abandon focus so your app doesn't hold onto it
                audioManager.abandonAudioFocusRequest(focusRequest)
            }
        }

         fun setMusicVolume(context: Context, volume: Int) {
            val audioManager: AudioManager = context.getSystemService()!!
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
        }
    }

}