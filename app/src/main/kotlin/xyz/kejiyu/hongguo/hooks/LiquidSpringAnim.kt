package xyz.kejiyu.hongguo.hooks

import android.view.Choreographer
import kotlin.math.abs
import kotlin.math.sqrt

internal class LiquidSpringAnim(
    private val stiffness: Float,
    private val dampingRatio: Float,
    private val threshold: Float,
    private val onInvalidate: () -> Unit
) {
    var value: Float = 0f
        private set

    var target: Float = 0f
        private set

    var velocity: Float = 0f

    var running: Boolean = false
        private set

    var onSettle: (() -> Unit)? = null

    var onTick: ((value: Float, deltaSeconds: Float) -> Unit)? = null

    private val damping = 2f * dampingRatio * sqrt(stiffness)
    private var lastFrameTime = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (lastFrameTime == 0L) lastFrameTime = frameTimeNanos
            var dt = (frameTimeNanos - lastFrameTime) / 1_000_000_000f
            lastFrameTime = frameTimeNanos
            if (dt > 1f / 30f) dt = 1f / 30f
            if (dt <= 0f) dt = 1f / 120f

            val sub = dt * 0.5f
            repeat(2) {
                val accel = -stiffness * (value - target) - damping * velocity
                velocity += accel * sub
                value += velocity * sub
            }

            onTick?.invoke(value, dt)

            if (abs(value - target) < threshold && abs(velocity) < threshold * 30f) {
                value = target
                velocity = 0f
                running = false
                lastFrameTime = 0L
                onInvalidate()
                onSettle?.invoke()
            } else {
                onInvalidate()
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    fun snapTo(v: Float) {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        value = v
        target = v
        velocity = 0f
        running = false
        lastFrameTime = 0L
        onInvalidate()
    }

    fun animateTo(t: Float) {
        target = t
        start()
    }

    fun start() {
        if (running) return
        if (abs(value - target) < threshold && abs(velocity) < threshold * 30f) {
            value = target
            velocity = 0f
            onInvalidate()
            onSettle?.invoke()
            return
        }
        running = true
        lastFrameTime = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stop() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        running = false
        lastFrameTime = 0L
    }
}
