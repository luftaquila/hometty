package io.luftaquila.hometty.platform

import android.app.NotificationManager
import android.content.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import io.luftaquila.hometty.core.CliUsageException
import io.luftaquila.hometty.resources.R as TextR
import java.util.concurrent.ConcurrentHashMap

/** Brightness, volume, the flashlight and vibration. */
class DeviceControls(private val context: Context, private val device: DeviceAccess) {
    fun brightness(value: String): String {
        if (!Settings.System.canWrite(context)) {
            device.settings(Settings.ACTION_MANAGE_WRITE_SETTINGS, true)
            error(context.getString(TextR.string.message_no_write_settings_permission))
        }
        if (value == "auto")
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            )
        else {
            val percent =
                value.toIntOrNull()?.takeIf { it in 0..100 }
                    ?: throw CliUsageException("brightness: expected 0-100 or auto")
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                ((percent * 255) / 100).coerceAtLeast(1),
            )
        }
        return "brightness: $value"
    }

    fun volume(value: String?): String {
        val audio = context.getSystemService(AudioManager::class.java)
        if (value == null)
            return "volume: ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
        if (value in listOf("normal", "silent", "vibrate")) {
            if (
                !context
                    .getSystemService(NotificationManager::class.java)
                    .isNotificationPolicyAccessGranted
            ) {
                device.settings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                error(context.getString(TextR.string.message_no_do_not_disturb_access))
            }
            audio.ringerMode =
                when (value) {
                    "normal" -> AudioManager.RINGER_MODE_NORMAL
                    "silent" -> AudioManager.RINGER_MODE_SILENT
                    else -> AudioManager.RINGER_MODE_VIBRATE
                }
        } else {
            val percent =
                value.toIntOrNull()?.takeIf { it in 0..100 }
                    ?: throw CliUsageException("volume: expected 0-100, normal, silent or vibrate")
            audio.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                percent * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 100,
                AudioManager.FLAG_SHOW_UI,
            )
        }
        return "volume: $value"
    }

    /** Torch state per camera as Android reports it, so a toggle follows changes made elsewhere. */
    private val torches = ConcurrentHashMap<String, Boolean>()

    init {
        runCatching {
            context
                .getSystemService(CameraManager::class.java)
                .registerTorchCallback(
                    object : CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                            torches[cameraId] = enabled
                        }

                        override fun onTorchModeUnavailable(cameraId: String) {
                            torches[cameraId] = false
                        }
                    },
                    Handler(Looper.getMainLooper()),
                )
        }
    }

    fun flash(value: String?): String {
        val camera = context.getSystemService(CameraManager::class.java)
        val id =
            camera.cameraIdList.firstOrNull {
                camera
                    .getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ==
                    true
            } ?: error(context.getString(TextR.string.message_no_flashlight_hardware))
        // The first report comes from the main thread just after registration.
        repeat(25) { if (!torches.containsKey(id)) Thread.sleep(20) }
        val next =
            when (value) {
                "on" -> true
                "off" -> false
                null -> torches[id] != true
                else -> error(context.getString(TextR.string.message_on_off_expected))
            }
        camera.setTorchMode(id, next)
        return "flash: ${if (next) "on" else "off"}"
    }

    fun vibrate(milliseconds: Long) {
        if (milliseconds !in 1..5000) throw CliUsageException("vibrate: expected 1-5000 milliseconds")
        context
            .getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
