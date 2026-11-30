package com.omnipad.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.omnipad.BridgeForegroundService
import com.omnipad.R
import com.omnipad.shell.Profile
import kotlinx.coroutines.delay

/** OmniPad's virtual pad as Android sees it, or null. */
private fun virtualPadDevice(profileId: Int): android.view.InputDevice? {
    val wanted = Profile.forId(profileId)
    return android.view.InputDevice.getDeviceIds().asSequence()
        .mapNotNull { android.view.InputDevice.getDevice(it) }
        .firstOrNull { it.vendorId == wanted.vendor && it.productId == wanted.product && it.name == wanted.deviceName }
}

/** Vibrates OmniPad's virtual pad through Android, exactly like a game would. */
fun testVirtualPadRumble(context: Context, profileId: Int) {
    val vibrator = virtualPadDevice(profileId)?.vibratorManager?.defaultVibrator
    if (vibrator == null || !vibrator.hasVibrator()) {
        Toast.makeText(context, context.getString(R.string.main_toast_virtual_pad_missing), Toast.LENGTH_SHORT).show()
        return
    }
    vibrator.vibrate(android.os.VibrationEffect.createOneShot(500, 255))
}

/** Test screen "Vibration": OmniPad rumbles that player's real controllers itself (same path as a game). */
fun testPlayerRumble(context: Context, slot: Int) {
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    Thread {
        if (!BridgeForegroundService.testRumble(slot)) main.post {
            Toast.makeText(context, context.getString(R.string.main_toast_player_not_found, slot), Toast.LENGTH_SHORT).show()
        }
    }.start()
}

/** Live accelerometer / gyroscope values read through Android's InputDevice sensor API. */
@Composable
fun MotionReadout(profileId: Int) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(context.getString(R.string.card_motion_searching)) }
    // The virtual pad appears a moment after "Start": look it up again every 500 ms until found.
    var device by remember { mutableStateOf<android.view.InputDevice?>(null) }
    LaunchedEffect(profileId) {
        while (device == null) {
            device = virtualPadDevice(profileId)?.takeIf {
                it.sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE) != null
            }
            if (device == null) delay(500)
        }
    }
    DisposableEffect(profileId, device) {
        val sm = device?.sensorManager
        val accel = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        val gyro = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)
        var a = FloatArray(3)
        var g = FloatArray(3)
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                if (e.sensor.type == android.hardware.Sensor.TYPE_ACCELEROMETER) a = e.values.copyOf() else g = e.values.copyOf()
                text = context.getString(
                    R.string.card_motion_readout,
                    "%.2f".format(a[0]), "%.2f".format(a[1]), "%.2f".format(a[2]),
                    "%.3f".format(g[0]), "%.3f".format(g[1]), "%.3f".format(g[2]),
                )
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
        }
        if (accel == null && gyro == null) {
            text = context.getString(R.string.card_motion_no_sensors)
        } else {
            accel?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
            gyro?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
        }
        onDispose { sm?.unregisterListener(listener) }
    }
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
}
