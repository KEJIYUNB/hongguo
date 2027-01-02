package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal fun Bitmap?.glassTarget(width: Int, height: Int): Bitmap {
    if (this != null && !isRecycled && isMutable && this.width == width && this.height == height) {
        eraseColor(android.graphics.Color.TRANSPARENT)
        return this
    }
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
}

internal class LiquidVideoBackdrop(private val invalidate: () -> Unit) {
    private class Frame {
        var bitmap: Bitmap? = null
        var spare: Bitmap? = null
        var rect = Rect()
        var pending = false
        var retryAt = 0L
        var status = Int.MIN_VALUE
    }

    private val frames = WeakHashMap<SurfaceView, Frame>()
    private val main = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var generation = 0

    fun prepare(root: View, region: Rect) {
        if (secureWindow(root.context)) {
            release()
            return
        }
        val rootLocation = IntArray(2)
        val location = IntArray(2)
        root.getLocationInWindow(rootLocation)
        val visible = HashSet<SurfaceView>()
        fun visit(view: View) {
            if (view.visibility != View.VISIBLE || view.alpha <= 0f) return
            if (view is SurfaceView) {
                val global = Rect()
                if (!view.getGlobalVisibleRect(global)) return
                view.getLocationInWindow(location)
                val offsetX = location[0] - rootLocation[0]
                val offsetY = location[1] - rootLocation[1]
                val local = Rect(region)
                local.offset(-offsetX, -offsetY)
                if (!local.intersect(0, 0, view.width, view.height)) return
                val screen = IntArray(2)
                view.getLocationOnScreen(screen)
                global.offset(-screen[0], -screen[1])
                if (!local.intersect(global)) return
                visible.add(view)
                request(view, local)
            } else if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(root)
        frames.keys.toList().filter { it !in visible }.forEach { frames.remove(it) }
    }

    private fun request(view: SurfaceView, local: Rect) {
        val state = frames.getOrPut(view) { Frame() }
        if (state.pending || SystemClock.uptimeMillis() < state.retryAt || !view.holder.surface.isValid) return
        val surface = view.holder.surfaceFrame
        if (surface.width() <= 0 || surface.height() <= 0 || view.width <= 0 || view.height <= 0) return
        val source = sourceRect(local, view.width, view.height, surface.width(), surface.height())
        if (source.isEmpty) return
        val bitmap = state.spare.glassTarget((local.width() * 0.5f).roundToInt().coerceAtLeast(1),
            (local.height() * 0.5f).roundToInt().coerceAtLeast(1))
        state.spare = null
        state.pending = true
        val token = generation
        fun complete(result: Int) {
            state.pending = false
            if (token != generation || frames[view] !== state) {
                bitmap.recycle()
                return
            }
            if (result == PixelCopy.SUCCESS) {
                state.spare = state.bitmap
                state.bitmap = bitmap
                state.rect = Rect(local)
                state.retryAt = 0L
                invalidate()
            } else {
                bitmap.recycle()
                state.retryAt = SystemClock.uptimeMillis() + 250L
                if (result == PixelCopy.ERROR_SOURCE_INVALID) {
                    state.bitmap = null
                    state.retryAt = Long.MAX_VALUE
                }
            }
            if (state.status != result) {
                state.status = result
                LogUtil.info("液态玻璃视频取帧 | status=$result | class=${view.javaClass.name} | region=$local")
            }
        }
        try {
            PixelCopy.request(view, source, bitmap, { result -> complete(result) }, main)
        } catch (error: IllegalArgumentException) {
            complete(PixelCopy.ERROR_SOURCE_INVALID)
        }
    }

    fun drawInto(draw: () -> Unit) {
        val previous = current
        current = this
        try {
            draw()
        } finally {
            current = previous
        }
    }

    internal fun drawSurface(view: SurfaceView, canvas: Canvas): Boolean {
        if (canvas.isHardwareAccelerated) return false
        val state = frames[view] ?: return false
        val bitmap = state.bitmap ?: return false
        canvas.drawBitmap(bitmap, null, RectF(state.rect), paint)
        return true
    }

    fun release() {
        generation++
        frames.clear()
    }

    companion object {
        private var current: LiquidVideoBackdrop? = null

        internal fun sourceRect(local: Rect, viewWidth: Int, viewHeight: Int, bufferWidth: Int,
                                bufferHeight: Int): Rect = Rect(
            (local.left.toFloat() * bufferWidth / viewWidth).toInt().coerceIn(0, bufferWidth),
            (local.top.toFloat() * bufferHeight / viewHeight).toInt().coerceIn(0, bufferHeight),
            kotlin.math.ceil(local.right.toDouble() * bufferWidth / viewWidth).toInt().coerceIn(0, bufferWidth),
            kotlin.math.ceil(local.bottom.toDouble() * bufferHeight / viewHeight).toInt().coerceIn(0, bufferHeight)
        )

        private fun secureWindow(context: Context): Boolean {
            var owner: Context? = context
            repeat(12) {
                if (owner is Activity) return ((owner as Activity).window.attributes.flags and
                    WindowManager.LayoutParams.FLAG_SECURE) != 0
                owner = (owner as? ContextWrapper)?.baseContext ?: return false
            }
            return false
        }

        fun install(module: MainHook) {
            try {
                for (name in listOf("draw", "dispatchDraw")) {
                    val draw = SurfaceView::class.java.getDeclaredMethod(name, Canvas::class.java)
                    module.hook(draw).setId("liquidGlassVideoSnapshot_$name")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(XposedInterface.Hooker { chain ->
                            val view = chain.thisObject as? SurfaceView
                            val canvas = chain.getArg(0) as? Canvas
                            if (view != null && canvas != null && current?.drawSurface(view, canvas) == true) null
                            else chain.proceed()
                        })
                }
            } catch (error: Throwable) {
                LogUtil.warn("液态玻璃视频快照 Hook 失败: $error")
            }
        }
    }
}
