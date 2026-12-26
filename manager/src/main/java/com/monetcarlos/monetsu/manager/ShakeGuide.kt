package com.monetcarlos.monetsu.manager

import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

internal const val SHAKE_GUIDE_KEY = "shake_for_guide"

@Composable
internal fun ShakeGuide(lifecycle: Lifecycle, @StringRes page: Int, @StringRes instruction: Int, available: Boolean = true) {
    val context = LocalContext.current
    val prefs = MonetSUSettings.getPreferences()
    var enabled by remember { mutableStateOf(prefs.getBoolean(SHAKE_GUIDE_KEY, false)) }
    var open by remember(page) { mutableStateOf(false) }

    DisposableEffect(prefs) {
        val change = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SHAKE_GUIDE_KEY || key == null) enabled = prefs.getBoolean(SHAKE_GUIDE_KEY, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(change)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(change) }
    }

    if (enabled && available && !open) {
        DisposableEffect(lifecycle, context, page) {
            val manager = context.getSystemService(SensorManager::class.java)
            val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            var previousPeak = 0L
            var above = false
            val shake = object : SensorEventListener {
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                override fun onSensorChanged(event: SensorEvent) {
                    val peak = event.values.sumOf { (it * it).toDouble() } > 23 * 23
                    if (peak && !above) {
                        val interval = event.timestamp - previousPeak
                        if (interval in 150_000_000L..750_000_000L) open = true
                        previousPeak = event.timestamp
                    }
                    above = peak
                }
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> if (sensor != null) {
                        manager.registerListener(shake, sensor, SensorManager.SENSOR_DELAY_UI)
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        manager.unregisterListener(shake)
                        previousPeak = 0L
                        above = false
                    }
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                manager.unregisterListener(shake)
            }
        }
    }

    if (open && enabled && available) {
        Dialog(onDismissRequest = { open = false }) {
            val entrance = rememberDialogEntrance()
            GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                FixedDialogLayout(
                    padding = 20.dp, spacing = 14.dp,
                    header = {
                        Label(stringResource(R.string.ms_current_screen_guide), 21, weight = FontWeight.Bold)
                    },
                    footer = {
                        Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth()) { open = false }
                    },
                ) {
                    Label(stringResource(page), 17, weight = FontWeight.Medium)
                    Label(stringResource(instruction), 15, muted())
                }
            }
        }
    }
}
