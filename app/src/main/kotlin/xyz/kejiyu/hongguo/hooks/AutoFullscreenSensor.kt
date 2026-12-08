package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.SystemClock
import xyz.kejiyu.hongguo.LogUtil

internal class AutoFullscreenSensor(
    context: Context,
    private val handler: Handler,
    private val onOrientation: (Int) -> Unit,
) {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private var active: SensorEventListener? = null
    private var received = false
    private var focused = false
    private var startedAt = 0L
    private var restarted = false
    private val firstSample = Runnable {
        if (active != null && focused && !received && !restarted) {
            restarted = true
            LogUtil.info("横屏自动全屏：前台350ms仍无原始采样，仅重订阅一次")
            stop()
            register()
        }
    }

    fun start(hasFocus: Boolean): Boolean {
        if (active != null) return true
        focused = hasFocus
        startedAt = SystemClock.uptimeMillis()
        return register()
    }

    fun onFocus(): Boolean {
        if (active == null) return false
        if (focused) return true
        focused = true
        if (received) return true
        LogUtil.info("横屏自动全屏：首次焦点到达且无原始采样，重新订阅一次")
        restarted = true
        stop()
        return register()
    }

    private fun register(): Boolean {
        val sensorManager = manager ?: return false
        val sensor = runCatching { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }.getOrNull() ?: return false
        received = false
        var previous = Int.MIN_VALUE
        var stale = false
        val callback = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

            override fun onSensorChanged(event: SensorEvent) {
                if (active !== this || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
                val age = (SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000L
                if (!received) {
                    received = true
                    LogUtil.info("横屏自动全屏：原始采样首包 | after=${SystemClock.uptimeMillis() - startedAt}ms | age=${age}ms")
                }
                val expired = age < -50L || age > 750L
                if (expired != stale) {
                    stale = expired
                    LogUtil.info("横屏自动全屏：采样时效变化 | stale=$expired | age=${age}ms")
                }
                val angle = if (expired || event.values.size < 3) -1 else AutoFullscreenContract.orientation(
                    event.values[0], event.values[1], event.values[2],
                )
                if (previous != angle) {
                    previous = angle
                    onOrientation(angle)
                }
            }
        }
        active = callback
        val registered = runCatching {
            sensorManager.registerListener(callback, sensor, SensorManager.SENSOR_DELAY_UI, 0, handler)
        }.getOrDefault(false)
        if (registered && focused && !restarted) handler.postDelayed(firstSample, 350L)
        if (!registered) {
            stop()
            LogUtil.warn("横屏自动全屏：原始采样订阅失败，等待下一次前台交接")
        }
        return registered
    }

    fun stop() {
        handler.removeCallbacks(firstSample)
        val callback = active
        active = null
        if (callback != null) runCatching { manager?.unregisterListener(callback) }
    }
}
