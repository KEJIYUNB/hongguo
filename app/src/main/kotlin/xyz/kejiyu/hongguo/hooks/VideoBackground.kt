package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object VideoBackgroundStore {
    const val ENABLED = "video_solid_background"
    const val COLOR = "video_solid_background_color"
    var enabled = false
        private set
    var color = Color.BLACK
        private set

    fun load(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(ENABLED, false)
        color = prefs.getInt(COLOR, Color.BLACK) or Color.BLACK
    }

    fun setEnabled(prefs: SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(ENABLED, value)?.apply()
    }

    fun setColor(prefs: SharedPreferences?, value: Int) {
        color = value or Color.BLACK
        prefs?.edit()?.putInt(COLOR, color)?.apply()
    }
}

internal object VideoBackground {
    const val ROUND = "com.dragon.read.component.shortvideo.impl.v2.view.holder.RoundFrameLayout"
    private class State(var native: Drawable?, val applied: ColorDrawable)
    private val saved = WeakHashMap<View, State>()
    private val internal = ThreadLocal<Boolean>()
    private var preview: Int? = null

    private fun active(): Boolean = Hooks.gMasterOn && VideoBackgroundStore.enabled
    private fun color(): Int = preview ?: VideoBackgroundStore.color
    private fun supported(): Boolean = Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == CnHost.CODE ||
        Hooks.gPkg == "com.phoenix.read.oversea.gp" && Hooks.gTargetVersionCode == 74332L

    private fun write(view: View, drawable: Drawable?) {
        val left = view.paddingLeft
        val top = view.paddingTop
        val right = view.paddingRight
        val bottom = view.paddingBottom
        internal.set(true)
        try {
            view.background = drawable
            if (view.paddingLeft != left || view.paddingTop != top || view.paddingRight != right || view.paddingBottom != bottom)
                view.setPadding(left, top, right, bottom)
        } finally { internal.remove() }
    }

    private fun renderer(view: View): Boolean = view is android.view.TextureView || view is android.view.SurfaceView ||
        view.javaClass.name.let { it.contains("TextureContainerLayout") || it.contains("SurfaceContainerLayout") ||
            it.contains("LayerHostMediaLayout") || it.contains("SimpleMediaView") || it.contains("VideoPatchLayout") }

    private fun apply(view: View) {
        if (renderer(view)) return
        val state = saved[view] ?: State(view.background, ColorDrawable(color())).also { saved[view] = it }
        if (view.background !== state.applied) state.native = view.background
        if (state.applied.color != color()) state.applied.color = color()
        if (view.background !== state.applied) write(view, state.applied)
    }

    internal fun applyRound(round: View) {
        if (!supported() || !active() || round !is FrameLayout || round.javaClass.name != ROUND) return
        val parent = round.parent as? ViewGroup ?: return
        if (renderer(parent)) return
        apply(parent)
        apply(round)
    }

    private fun scan(root: View) {
        if (root.javaClass.name == ROUND) {
            applyRound(root)
            return
        }
        if (renderer(root)) return
        if (root is ViewGroup) for (index in 0 until root.childCount) scan(root.getChildAt(index))
    }

    fun refresh(root: View? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        if (!active() || !supported()) {
            restore()
            return
        }
        if (root != null) scan(root)
        else {
            for ((holder, _) in Hooks.shortVideoHolderSnapshot()) Hooks.shortVideoHolderRoot(holder)?.let(::scan)
            for (view in saved.keys.toList()) apply(view)
        }
    }

    fun preview(value: Int?) {
        preview = value?.or(Color.BLACK)
        if (Looper.myLooper() != Looper.getMainLooper()) return
        if (active() && supported()) for (view in saved.keys.toList()) apply(view)
        else restore()
        StatusBarContrast.refresh(invalidate = true)
    }

    internal fun hasCurrentBackdrop(): Boolean = active() && saved.any { (view, state) ->
        view.background === state.applied && Hooks.isInsideCurrentActivityDecor(view)
    }

    fun restore() {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        if (saved.isEmpty()) return
        for ((view, state) in saved.entries.toList()) if (view.background === state.applied) write(view, state.native)
        saved.clear()
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (!supported()) return
        runCatching {
            val round = Class.forName(ROUND, false, loader)
            require(FrameLayout::class.java.isAssignableFrom(round))
            val holder = Class.forName(Hooks.gNames.holderBaseS1, false, loader)
            val bind = holder.declaredMethods.single {
                !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                    it.parameterTypes.map { type -> type.name } == listOf(CommentTargetPolicy.DATA_CLASS)
            }
            val itemView = generateSequence(holder) { it.superclass }.mapNotNull { type ->
                runCatching { type.getDeclaredField("itemView") }.getOrNull()
            }.first().apply { isAccessible = true }
            module.hook(bind).setId("solidVideoBind").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    if (active()) (itemView.get(chain.thisObject) as? View)?.let { refresh(it) }
                    result
                })
            for (name in listOf("onAttachedToWindow", "onLayout")) {
                val method = round.declaredMethods.single { it.name == name }
                module.hook(method).setId("solidVideo_$name").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        if (active()) (chain.thisObject as? View)?.let(::applyRound)
                        result
                    })
            }
            for (name in listOf("setBackgroundColor", "setBackgroundDrawable")) {
                val parameter = if (name == "setBackgroundColor") Integer.TYPE else Drawable::class.java
                val method = View::class.java.getDeclaredMethod(name, parameter)
                module.hook(method).setId("solidVideo_$name").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        if (internal.get() == true || Looper.myLooper() != Looper.getMainLooper() || saved.isEmpty())
                            return@Hooker chain.proceed()
                        val state = saved[chain.thisObject] ?: return@Hooker chain.proceed()
                        if (!active()) return@Hooker chain.proceed()
                        val request = chain.getArg(0)
                        if (name == "setBackgroundColor") {
                            state.native = ColorDrawable(request as Int)
                            val args = chain.args.toTypedArray()
                            args[0] = color()
                            internal.set(true)
                            try { chain.proceed(args) } finally { internal.remove() }
                        } else {
                            if (request !== state.applied) state.native = request as? Drawable
                            state.applied.color = color()
                            val args = chain.args.toTypedArray()
                            args[0] = state.applied
                            chain.proceed(args)
                        }
                    })
            }
            LogUtil.info("视频留白纯色背景已安装 | 仅原生播放器背景层 | bind=${bind.name}")
        }.onFailure { LogUtil.error("视频留白纯色背景未安装", it) }
    }
}
