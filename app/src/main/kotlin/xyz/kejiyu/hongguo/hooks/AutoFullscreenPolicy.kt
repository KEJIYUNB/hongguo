package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal enum class RotationPosture(val orientation: Int) {
    PORTRAIT(1), LANDSCAPE(0), REVERSE_LANDSCAPE(8)
}

internal object AutoFullscreenContract {
    const val DATA_CLASS = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
    const val LAND_ACTIVITY = "com.dragon.read.component.shortvideo.impl.fullscreen.ShortSeriesLandActivity"
    const val SENSOR_SOURCE = "sensor_horizontal"

    fun isEnterMethod(method: Method): Boolean = !Modifier.isStatic(method.modifiers) &&
        !Modifier.isAbstract(method.modifiers) && method.returnType == Void.TYPE &&
        method.parameterTypes.map { it.name } == listOf(DATA_CLASS, "java.lang.String", "int")

    fun orientation(x: Float, y: Float, z: Float): Int {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return -1
        val horizontal = x.toDouble() * x + y.toDouble() * y
        val depth = z.toDouble() * z
        if (horizontal + depth < 1.0 || horizontal * 4.0 < depth) return -1
        val degrees = Math.round(Math.toDegrees(Math.atan2(y.toDouble(), -x.toDouble()))).toInt()
        return ((90 - degrees) % 360 + 360) % 360
    }

    fun posture(angle: Int, previous: RotationPosture? = null): RotationPosture? {
        if (angle !in 0..359) return null
        val retained = when (previous) {
            RotationPosture.PORTRAIT -> angle in 0..44 || angle in 316..359
            RotationPosture.REVERSE_LANDSCAPE -> angle in 46..134
            RotationPosture.LANDSCAPE -> angle in 226..314
            null -> false
        }
        if (retained) return previous
        return when (angle) {
            in 0..35, in 325..359 -> RotationPosture.PORTRAIT
            in 55..125 -> RotationPosture.REVERSE_LANDSCAPE
            in 235..305 -> RotationPosture.LANDSCAPE
            else -> null
        }
    }

    fun enabled(master: Boolean, feature: Boolean, supported: Boolean): Boolean =
        master && feature && supported
}

internal class RotationSettler(private val delayMillis: Long = 180L) {
    var settled: RotationPosture? = null
        private set
    var candidate: RotationPosture? = null
        private set
    private var since = 0L

    fun observe(angle: Int, now: Long): Long? {
        val posture = AutoFullscreenContract.posture(angle, candidate)
        if (posture == null) {
            candidate = null
            settled = null
            return null
        }
        if (candidate != posture) {
            candidate = posture
            since = now
        }
        if (settled == posture) return null
        return (delayMillis - (now - since)).coerceAtLeast(0L)
    }

    fun commit(now: Long): RotationPosture? {
        val posture = candidate ?: return null
        if (posture == settled || now - since < delayMillis) return null
        settled = posture
        return posture
    }

    fun current(now: Long): RotationPosture? = candidate?.takeIf {
        it == settled && now - since >= delayMillis
    }

    fun cancel() {
        candidate = null
    }

    fun clear() {
        candidate = null
        settled = null
    }
}
