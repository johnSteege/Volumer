package com.johndsteege.volumer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.AUDIO_SERVICE
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log

class MuteMessageReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        Log.d("MuteMessageReceiver", "onReceive")

        if (context != null) {
            muteMusicAndStop(context)
        } else {
            Log.w("MuteMessageReceiver", "Context is null")
        }
    }

    private fun muteMusicAndStop(context: Context) {
        // Log.d("BedtimeService", "muteMusicAndStop")

        stopBackgroundMedia(context)
        setMusicVolume(context, 0)
    }

    private fun stopBackgroundMedia(context: Context) {
        val audioManager = context.getSystemService(AUDIO_SERVICE) as AudioManager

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

    private fun setMusicVolume(context: Context, volume: Int) {
        val audioManager = context.getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
    }
}