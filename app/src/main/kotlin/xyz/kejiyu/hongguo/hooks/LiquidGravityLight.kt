package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.hypot

object LiquidGravityLight {

    @Volatile
    var x: Float = 0f
        private set

    @Volatile
    var y: Float = -1f
        private set

    private const val DELTA_THRESHOLD = 0.01f
    private const val SMOOTHING = 0.18f

    private var manager: SensorManager? = null
    private var sensor: Sensor? = null
    private var registered = false
    private val consumers = ArrayList<WeakReference<View>>()

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.values.size < 3) return
            val gx = event.values[0]
            val gy = event.values[1]
            val rotation = consumers.firstOrNull { it.get() != null }?.get()?.display?.rotation
                ?: Surface.ROTATION_0
            val sx: Float
            val sy: Float
            when (rotation) {
                Surface.ROTATION_90 -> { sx = -gy; sy = -gx }
                Surface.ROTATION_180 -> { sx = gx; sy = -gy }
                Surface.ROTATION_270 -> { sx = gy; sy = gx }
                else -> { sx = -gx; sy = gy }
            }
            val length = hypot(sx, sy)
            if (length < 0.1f) return
            val nx = sx / length
            val ny = -sy / length
            if (abs(nx - x) + abs(ny - y) <= DELTA_THRESHOLD) return
            var tx = x + (nx - x) * SMOOTHING
            var ty = y + (ny - y) * SMOOTHING
            val normal = hypot(tx, ty).coerceAtLeast(0.001f)
            tx /= normal
            ty /= normal
            x = tx
            y = ty
            invalidateConsumers()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun attach(context: Context, consumer: View) {
        consumers.removeAll { it.get() == null }
        if (consumers.none { it.get() === consumer }) consumers.add(WeakReference(consumer))

        if (manager == null) {
            manager = context.applicationContext
                ?.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }
        if (registered || consumers.size > 1) return
        val m = manager ?: return
        val s = sensor ?: return
        registered = m.registerListener(listener, s, SensorManager.SENSOR_DELAY_UI)
    }

    fun detach(consumer: View) {
        consumers.removeAll { it.get() === consumer || it.get() == null }
        if (registered && consumers.isEmpty()) {
            manager?.unregisterListener(listener)
            registered = false
        }
    }

    private fun invalidateConsumers() {
        for (ref in consumers) ref.get()?.takeIf { it.isShown && it.windowVisibility == View.VISIBLE }?.postInvalidateOnAnimation()
    }
}
