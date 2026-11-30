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

    fun posture(angle: Int): RotationPosture? = when (angle) {
        in 0..25, in 335..359 -> RotationPosture.PORTRAIT
        in 65..115 -> RotationPosture.REVERSE_LANDSCAPE
        in 245..295 -> RotationPosture.LANDSCAPE
        else -> null
    }

    fun enabled(master: Boolean, feature: Boolean, systemRotate: Boolean, supported: Boolean): Boolean =
        master && feature && systemRotate && supported
}

internal class RotationSettler(private val delayMillis: Long = 650L) {
    var settled: RotationPosture? = null
        private set
    private var candidate: RotationPosture? = null
    private var since = 0L

    fun observe(angle: Int, now: Long): Long? {
        val posture = AutoFullscreenContract.posture(angle)
        if (posture == null) {
            candidate = null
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

    fun cancel() {
        candidate = null
    }

    fun clear() {
        candidate = null
        settled = null
    }
}
