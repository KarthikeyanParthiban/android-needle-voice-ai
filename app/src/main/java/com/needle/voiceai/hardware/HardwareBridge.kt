package com.needle.voiceai.hardware

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log

class HardwareBridge(private val context: Context) {

    private val cameraManager by lazy { context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager }
    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val notificationManager by lazy { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }

    private var cameraId: String? = null
    var isTorchOn: Boolean = false
        private set

    init {
        try {
            cameraId = cameraManager?.cameraIdList?.firstOrNull()
        } catch (e: Exception) {
            Log.e("HardwareBridge", "Failed to get camera ID: ${e.message}")
        }
    }

    /**
     * 1. Toggle or Set Flashlight (Torch)
     */
    fun setFlashlight(enable: Boolean): Boolean {
        return try {
            cameraId?.let { id ->
                cameraManager?.setTorchMode(id, enable)
                isTorchOn = enable
                vibrate(40)
                true
            } ?: false
        } catch (e: CameraAccessException) {
            Log.e("HardwareBridge", "Camera access error: ${e.message}")
            false
        }
    }

    /**
     * 2. Set Device Audio Volume (0-100%)
     */
    fun setVolume(percent: Int, streamType: Int = AudioManager.STREAM_MUSIC): Int {
        val clamped = percent.coerceIn(0, 100)
        val maxVol = audioManager.getStreamMaxVolume(streamType)
        val targetVol = (clamped * maxVol) / 100
        audioManager.setStreamVolume(streamType, targetVol, AudioManager.FLAG_SHOW_UI)
        vibrate(30)
        return (targetVol * 100) / maxVol
    }

    fun getVolume(streamType: Int = AudioManager.STREAM_MUSIC): Int {
        val maxVol = audioManager.getStreamMaxVolume(streamType)
        val currVol = audioManager.getStreamVolume(streamType)
        return if (maxVol > 0) (currVol * 100) / maxVol else 0
    }

    /**
     * 3. Adjust Screen Brightness (0-100%)
     */
    fun setBrightness(percent: Int): Boolean {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(intent)
            return false
        }
        val clamped = percent.coerceIn(0, 100)
        val brightnessValue = (clamped * 255) / 100
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                brightnessValue
            )
            vibrate(30)
            true
        } catch (e: Exception) {
            Log.e("HardwareBridge", "Failed to set brightness: ${e.message}")
            false
        }
    }

    /**
     * 4. Toggle Do Not Disturb (DND)
     */
    fun setDoNotDisturb(enable: Boolean): Boolean {
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(intent)
            return false
        }
        return try {
            val filter = if (enable) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                         else NotificationManager.INTERRUPTION_FILTER_ALL
            notificationManager.setInterruptionFilter(filter)
            vibrate(40)
            true
        } catch (e: Exception) {
            Log.e("HardwareBridge", "Failed to toggle DND: ${e.message}")
            false
        }
    }

    /**
     * 5. Set System Alarm Clock
     */
    fun setAlarm(hour: Int, minute: Int, label: String = "Needle Alarm"): Boolean {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            vibrate(50)
            true
        } catch (e: Exception) {
            Log.e("HardwareBridge", "Failed to set alarm: ${e.message}")
            false
        }
    }

    /**
     * 6. Set System Timer
     */
    fun setTimer(durationSeconds: Int, label: String = "Timer"): Boolean {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, durationSeconds)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            vibrate(50)
            true
        } catch (e: Exception) {
            Log.e("HardwareBridge", "Failed to set timer: ${e.message}")
            false
        }
    }

    /**
     * 7. Haptic Vibration
     */
    fun vibrate(durationMs: Long) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.vibrate(durationMs)
            }
        } catch (e: Exception) {
            Log.w("HardwareBridge", "Vibrate not available: ${e.message}")
        }
    }

    /**
     * 8. Battery Diagnostics
     */
    fun getBatteryLevel(): Int {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        return batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 80
    }
}
