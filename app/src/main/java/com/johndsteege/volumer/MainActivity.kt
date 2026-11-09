package com.johndsteege.volumer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.johndsteege.volumer.ui.theme.VolumerTheme

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startBedtimeService()
            onMuteMessageClick()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // apply theme from Theme.kt


        setContent {
            VolumerTheme() {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }

    private fun onBedtimeButtonClick() {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun startBedtimeService() {
        val serviceIntent = Intent(this, BedtimeService::class.java)
        startForegroundService(serviceIntent)
        finish()
    }

    private fun onMuteMessageClick() {
        val serviceIntent = Intent(this, PersistentService::class.java)
        startForegroundService(serviceIntent)
    }

    //    private fun onCheckAudioDevicesClick() {
    //        getActiveAudioOutputDevices()
    //    }
    //
    //    private fun getActiveAudioOutputDevices(): List<AudioDeviceInfo> {
    //        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    //        val outputDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    //
    //        var text = "Devices: "
    //
    //        outputDevices.forEach { device ->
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
    //        }
    //
    //        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    //
    //        return outputDevices.toList()
    //    }


    @Composable
    fun MainScreen() {
        Column(
            modifier = Modifier
                .systemBarsPadding()
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            //            Button(onClick = { onCheckAudioDevicesClick() }) {
            //                Text("Check audio devices")
            //            }
            Button(onClick = { onMuteMessageClick() }) {
                Text("Mute Audio Message", fontSize = 24.sp)
            }
            Button(onClick = { onBedtimeButtonClick() }) {
                Text("Bedtime Volume", fontSize = 24.sp)
            }
        }
    }
}