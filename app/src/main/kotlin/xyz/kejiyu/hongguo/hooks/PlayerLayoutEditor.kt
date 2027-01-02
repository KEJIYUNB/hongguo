package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.Rect
import android.os.Looper
import android.os.Handler
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.AdapterView
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs

internal object PlayerLayoutEditor {
    private const val PREF = "player_layout_transforms_v1"
    private const val TAG = "KEJIYU_LIVE_LAYOUT_EDITOR"
    internal data class Transform(val x: Float = 0f, val y: Float = 0f, val sx: Float = 1f, val sy: Float = 1f,
        val cx: Float? = null, val cy: Float? = null, val vw: Float? = null, val vh: Float? = null)
    private data class Applied(var bx: Float, var by: Float, var bsx: Float, var bsy: Float,
                               var lx: Float, var ly: Float, var lsx: Float, var lsy: Float,
        var rx: Float = bx, var ry: Float = by, var rsx: Float = bsx, var rsy: Float = bsy)
    private data class NativePose(val x: Float, val y: Float, val sx: Float, val sy: Float)
    private val originals = WeakHashMap<View, NativePose>()
    private val applied = WeakHashMap<View, Applied>()
    private val keyCache = WeakHashMap<View, String>()
    private val bound = WeakHashMap<View, String>()
    private var discoverAfter = 0L
    private var gestureGuardUntil = 0L
    private var gestureGuardFrom = 0L
    private var gestureWindow = WeakReference<View>(null)
    internal var bindingScans = 0
        private set

    fun blocksPlaybackGestures(): Boolean = isOpen ||
        (gestureWindow.get() === Hooks.gCurrentActivity?.window?.decorView &&
            SystemClock.uptimeMillis() in gestureGuardFrom until gestureGuardUntil)

    internal fun onFrame() {
        val root = owner.get() ?: return
        if (!Hooks.gMasterOn) return
        val now = SystemClock.uptimeMillis()
        if (!isOpen && values.isNotEmpty() && now >= discoverAfter) {
            discoverAfter = now + 500L
            bindingScans++
            walk(root) { view ->
                val id = key(view)
                if (id != null && values.containsKey(id)) bound[view] = id
            }
        }
        for (view in (applied.keys.toList() + bound.keys.toList() + listOfNotNull(selected.get())).distinct()) {
            if (view.isAttachedToWindow && view.rootView === root) applyView(view)
            else { applied.remove(view); bound.remove(view) }
        }
        picker?.refreshOutline()
    }
    private var values = HashMap<String, Transform>()
    private var cachedRaw: String? = null
    private var observer: ViewTreeObserver? = null
    private var owner = WeakReference<View>(null)
    private var overlay: FrameLayout? = null
    private val main = Handler(Looper.getMainLooper())
    private var picker: Picker? = null
    private var selected = WeakReference<View>(null)
    private var before: Map<String, Transform> = emptyMap()
    private var status: TextView? = null
    private var widthSeek: SeekBar? = null
    private var heightSeek: SeekBar? = null
    private var updating = false
    var isOpen = false
        private set
    private val listener = ViewTreeObserver.OnPreDrawListener {
        onFrame()
        true
    }

    internal fun normalized(t: Transform): Transform = Transform(
        if (t.x.isFinite()) t.x.coerceIn(-800f, 800f) else 0f,
        if (t.y.isFinite()) t.y.coerceIn(-1600f, 1600f) else 0f,
        if (t.sx.isFinite()) t.sx.coerceIn(0.5f, 1.8f) else 1f,
        if (t.sy.isFinite()) t.sy.coerceIn(0.5f, 1.8f) else 1f,
        t.cx?.takeIf { it.isFinite() }, t.cy?.takeIf { it.isFinite() },
        t.vw?.takeIf { it.isFinite() && it > 0f }, t.vh?.takeIf { it.isFinite() && it > 0f })

    internal fun encode(input: Map<String, Transform>): String {
        val json = JSONObject()
        input.forEach { (key, raw) ->
            val t = normalized(raw)
            val item = JSONObject().put("x", t.x).put("y", t.y).put("sx", t.sx).put("sy", t.sy)
            if (t.cx != null && t.cy != null && t.vw != null && t.vh != null) {
                item.put("cx", t.cx).put("cy", t.cy).put("vw", t.vw).put("vh", t.vh)
            }
            json.put(key, item)
        }
        return json.toString()
    }

    internal fun decode(raw: String): HashMap<String, Transform> = runCatching {
        val result = HashMap<String, Transform>()
        val json = JSONObject(raw)
        json.keys().forEach { key ->
            val o = json.optJSONObject(key) ?: return@forEach
            val nativeKey = if (key.startsWith("glass.") && key.contains(":control:") &&
                key.substringAfterLast(":") in setOf("点赞", "收藏", "评论", "分享", "关注", "搜索", "菜单", "介绍", "全屏观看"))
                key.removePrefix("glass.") else key
            val value = normalized(Transform(o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(),
                o.optDouble("sx", 1.0).toFloat(), o.optDouble("sy", 1.0).toFloat(),
                if (o.has("cx")) o.optDouble("cx").toFloat() else null,
                if (o.has("cy")) o.optDouble("cy").toFloat() else null,
                if (o.has("vw")) o.optDouble("vw").toFloat() else null,
                if (o.has("vh")) o.optDouble("vh").toFloat() else null))
            if (nativeKey == key || !json.has(nativeKey)) result[nativeKey] = value
        }
        result
    }.getOrDefault(HashMap())

    private fun load() {
        if (isOpen) return
        val raw = runCatching { Hooks.gPrefs?.getString(PREF, "{}") ?: "{}" }.getOrDefault("{}")
        if (raw != cachedRaw) { cachedRaw = raw; values = decode(raw) }
    }

    fun hasSaved(): Boolean { load(); return values.isNotEmpty() }

    private fun walk(view: View, action: (View) -> Unit) {
        if (view.tag == TAG || view.tag == "KEJIYU_PANEL_ROOT" || view.tag == "KEJIYU_BTN_TAG") return
        action(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i), action)
    }

    internal fun targetName(view: View): String? {
        if (view.tag == "KEJIYU_LIQUID_GLASS_BAR") return "底部导航"
        val source = LiquidGlassButtons.sourceFor(view)
        if (source != null) return if (LiquidGlassButtons.isSeriesEntry(source)) "观看全集" else targetName(source)
        if (LiquidGlassButtons.isSeriesEntry(view)) return "观看全集"
        val right = Hooks.rightKindForView(view)
        return when (right) {
            RightControlKind.LIKE -> "点赞"
            RightControlKind.FAVORITE -> "收藏"
            RightControlKind.COMMENT -> "评论"
            RightControlKind.SHARE -> "分享"
            RightControlKind.AUTHOR -> "关注"
            RightControlKind.RELATED -> "相关作品"
            null -> when {
                Hooks.isHomeSearchButton(view) -> "搜索"
                Hooks.isHomeMenuButton(view) -> "菜单"
                Hooks.isVideoInfoBlock(view) -> "介绍"
                view is TextView && view.text.toString().trim() == "全屏观看" -> "全屏观看"
                generateSequence<Class<*>>(view.javaClass) { it.superclass }.any {
                    it.name == Hooks.gNames.progressBar || it.name == Hooks.gNames.progressBarAlt
                } -> "进度条"
                else -> null
            }
        }
    }

    internal fun key(view: View): String? {
        keyCache[view]?.let { return it }
        return resolveKey(view)?.also { keyCache[view] = it }
    }

    private fun resolveKey(view: View): String? {
        if (view.tag == "KEJIYU_LIQUID_GLASS_BAR") return "glass.navigation"
        val source = LiquidGlassButtons.sourceFor(view)
        if (source != null) return key(source)?.let { "glass.$it" }
        val semantic = targetName(view)
        if (semantic != null) return "${Hooks.gPkg}.${Hooks.gTargetVersionCode}:control:$semantic"
        if (view.tag?.toString()?.startsWith("KEJIYU_") == true) return null
        val parts = ArrayList<String>()
        var node: View? = view
        repeat(12) {
            val v = node ?: return@repeat
            val parent = v.parent as? ViewGroup
            val id = if (v.id > 0) runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull() else null
            parts.add(id ?: "${v.javaClass.simpleName}[${parent?.indexOfChild(v) ?: 0}]")
            node = parent
        }
        return "${Hooks.gPkg}.${Hooks.gTargetVersionCode}:${parts.joinToString("/")}"
    }

    private fun available(view: View): Boolean = view.isShown && view.alpha > 0f &&
        view.width > 0 && view.height > 0 && view.getGlobalVisibleRect(Rect())

    internal fun targets(root: View): List<Pair<String, View>> {
        val result = ArrayList<Pair<String, View>>()
        fun visit(view: View) {
            if (!available(view) || view.tag == TAG || view.tag == "KEJIYU_PANEL_ROOT") return
            val name = targetName(view)
            if (name != null && !LiquidGlassButtons.suppressesNative(view)) result.add(name to view)
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(root)
        return result.distinctBy { key(it.second) }
    }

    internal fun hitTarget(root: View, screenX: Int, screenY: Int): View? {
        fun hit(view: View): View? {
            if (!available(view) || view.tag == TAG || view.tag == "KEJIYU_PANEL_ROOT" ||
                view.tag == "KEJIYU_BTN_TAG") return null
            val bounds = Rect()
            if (!view.getGlobalVisibleRect(bounds) || !bounds.contains(screenX, screenY)) return null
            if (LiquidGlassButtons.suppressesNative(view)) return null
            if (view.tag == "KEJIYU_GLASS_REPLACEMENT" || targetName(view) != null) return view
            if (view is ViewGroup) for (i in view.childCount - 1 downTo 0) hit(view.getChildAt(i))?.let { return it }
            if (view is SurfaceView || view is TextureView || view === root ||
                view.tag?.toString()?.startsWith("KEJIYU_") == true) return null
            if (view is ViewGroup && !view.isClickable && !view.isLongClickable) return null
            if (key(view) == null) return null
            return view
        }
        return hit(root)
    }

    internal fun selectedView(): View? = selected.get()

    fun attach(root: View, force: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper() || !LiquidGlassBar.supported()) return
        load()
        if (!force && !isOpen && values.isEmpty()) return
        if (owner.get() === root && observer?.isAlive == true) return
        if (isOpen) close(false)
        observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
        applied.clear()
        bound.clear()
        keyCache.clear()
        discoverAfter = 0L
        owner = WeakReference(root)
        observer = root.viewTreeObserver.also { it.addOnPreDrawListener(listener) }
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                if (owner.get() !== v) return
                if (isOpen) close(false)
                observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
                observer = null
                applied.clear()
                owner.clear()
                v.removeOnAttachStateChangeListener(this)
            }
        })
    }

    private fun anchor(view: View): View = generateSequence(view.parent as? View) { it.parent as? View }
        .firstOrNull { it.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout") } ?: view.rootView

    private fun mappedCenter(view: View, reference: View): FloatArray? {
        if (view.width <= 0 || view.height <= 0 || reference.width <= 0 || reference.height <= 0) return null
        val point = floatArrayOf(view.width / 2f, view.height / 2f)
        val matrix = Matrix(); view.transformMatrixToGlobal(matrix); matrix.mapPoints(point)
        val global = Matrix(); reference.transformMatrixToGlobal(global)
        val inverse = Matrix(); if (!global.invert(inverse)) return null
        inverse.mapPoints(point)
        return point
    }

    internal fun snapshotTransform(view: View, value: Transform): Transform {
        val reference = anchor(view)
        val center = mappedCenter(view, reference) ?: return value
        val matrix = Matrix(); view.transformMatrixToGlobal(matrix)
        val global = Matrix(); reference.transformMatrixToGlobal(global)
        val inverse = Matrix(); if (!global.invert(inverse)) return value
        val vectors = floatArrayOf(view.width.toFloat(), 0f, 0f, view.height.toFloat())
        matrix.mapVectors(vectors); inverse.mapVectors(vectors)
        val density = view.resources.displayMetrics.density
        return normalized(value.copy(cx = center[0] / reference.width, cy = center[1] / reference.height,
            vw = kotlin.math.hypot(vectors[0], vectors[1]) / density,
            vh = kotlin.math.hypot(vectors[2], vectors[3]) / density))
    }

    private fun replayAnchor(view: View, t: Transform): Boolean {
        if (t.cx == null || t.cy == null || t.vw == null || t.vh == null) return false
        val reference = anchor(view)
        val parent = view.parent as? View ?: return false
        if (view.width <= 0 || view.height <= 0 || reference.width <= 0 || reference.height <= 0) return false
        val global = Matrix(); reference.transformMatrixToGlobal(global)
        val inverse = Matrix(); if (!global.invert(inverse)) return false
        val parentGlobal = Matrix(); parent.transformMatrixToGlobal(parentGlobal)
        val parentInverse = Matrix(); if (!parentGlobal.invert(parentInverse)) return false
        val axes = floatArrayOf(1f, 0f, 0f, 1f)
        parentGlobal.mapVectors(axes); inverse.mapVectors(axes)
        val density = view.resources.displayMetrics.density
        view.scaleX = t.vw * density / (view.width * kotlin.math.hypot(axes[0], axes[1]).coerceAtLeast(0.001f))
        view.scaleY = t.vh * density / (view.height * kotlin.math.hypot(axes[2], axes[3]).coerceAtLeast(0.001f))
        val center = mappedCenter(view, reference) ?: return false
        val delta = floatArrayOf(t.cx * reference.width - center[0], t.cy * reference.height - center[1])
        global.mapVectors(delta); parentInverse.mapVectors(delta)
        view.translationX += delta[0]; view.translationY += delta[1]
        return true
    }

    fun applyView(view: View) {
        if (values.isEmpty() && !applied.containsKey(view)) return
        val id = key(view) ?: return
        val transform = values[id]
        var state = applied[view]
        if (transform == null) {
            if (state != null || originals.containsKey(view)) restoreOriginal(view)
            return
        }
        if (state == null) {
            val native = originals.getOrPut(view) { NativePose(view.translationX, view.translationY, view.scaleX, view.scaleY) }
            state = Applied(native.x, native.y, native.sx, native.sy,
                view.translationX, view.translationY, view.scaleX, view.scaleY,
                native.x, native.y, native.sx, native.sy)
            applied[view] = state
        } else {
            if (abs(view.translationX - state.lx) > 0.1f) { state.bx = view.translationX; state.rx = view.translationX }
            if (abs(view.translationY - state.ly) > 0.1f) { state.by = view.translationY; state.ry = view.translationY }
            if (abs(view.scaleX - state.lsx) > 0.001f) { state.bsx = view.scaleX; state.rsx = view.scaleX }
            if (abs(view.scaleY - state.lsy) > 0.001f) { state.bsy = view.scaleY; state.rsy = view.scaleY }
        }
        originals[view] = NativePose(state.rx, state.ry, state.rsx, state.rsy)
        if (replayAnchor(view, transform)) {
            state.lx = view.translationX; state.ly = view.translationY
            state.lsx = view.scaleX; state.lsy = view.scaleY
            return
        }
        val density = view.resources.displayMetrics.density
        state.lx = state.bx + transform.x * density
        state.ly = state.by + transform.y * density
        state.lsx = state.bsx * transform.sx
        state.lsy = state.bsy * transform.sy
        view.translationX = state.lx; view.translationY = state.ly
        view.scaleX = state.lsx; view.scaleY = state.lsy
    }

    internal fun setTransform(view: View, transform: Transform?) {
        val id = key(view) ?: return
        val previous = values[id]
        if (transform != null && previous?.cx != null) {
            applyView(view)
            val density = view.resources.displayMetrics.density
            val native = applied[view]
            applied[view] = Applied(view.translationX - previous.x * density, view.translationY - previous.y * density,
                view.scaleX / previous.sx, view.scaleY / previous.sy, view.translationX, view.translationY, view.scaleX, view.scaleY,
                native?.rx ?: view.translationX, native?.ry ?: view.translationY,
                native?.rsx ?: view.scaleX, native?.rsy ?: view.scaleY)
        }
        if (transform == null) { values.remove(id); bound.remove(view) }
        else { values[id] = normalized(transform.copy(cx = null, cy = null, vw = null, vh = null)); bound[view] = id }
        applyView(view)
        view.rootView.postInvalidateOnAnimation()
    }

    private fun restoreOriginal(view: View): Boolean {
        val state = applied.remove(view)
        val native = originals.remove(view) ?: state?.let { NativePose(it.rx, it.ry, it.rsx, it.rsy) } ?: return false
        view.translationX = native.x
        view.translationY = native.y
        view.scaleX = native.sx
        view.scaleY = native.sy
        view.invalidate()
        return abs(view.translationX - native.x) < 0.1f && abs(view.translationY - native.y) < 0.1f &&
            abs(view.scaleX - native.sx) < 0.001f && abs(view.scaleY - native.sy) < 0.001f
    }

    private fun canonical(id: String): String = if (id.startsWith("glass.") && id.contains(":control:"))
        id.removePrefix("glass.") else id

    private fun removePersisted(id: String?): Boolean {
        val prefs = Hooks.gPrefs ?: return false
        return runCatching {
            val stored = decode(prefs.getString(PREF, "{}") ?: "{}")
            if (id == null) stored.clear()
            else stored.keys.removeAll { canonical(it) == canonical(id) }
            val raw = encode(stored)
            if (!prefs.edit().putString(PREF, raw).commit()) return@runCatching false
            cachedRaw = raw
            true
        }.getOrDefault(false)
    }

    internal fun resetControl(view: View): Boolean {
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event("layout-editor-reset")
        val id = key(view) ?: return false
        val matches: (String) -> Boolean = { canonical(it) == canonical(id) }
        values.keys.removeAll(matches)
        before = before.filterKeys { !matches(it) }
        val affected = (applied.keys.toList() + originals.keys.toList() + bound.keys.toList() + view).distinct().filter {
            key(it)?.let(matches) == true
        }
        var restored = true
        for (target in affected) {
            bound.remove(target)
            if (applied.containsKey(target) || originals.containsKey(target)) restored = restoreOriginal(target) && restored
        }
        val saved = removePersisted(id)
        view.rootView.postInvalidateOnAnimation()
        return saved && restored
    }

    internal fun clearLayouts(): Boolean {
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event("layout-editor-clear-all")
        val affected = (applied.keys.toList() + originals.keys.toList() + bound.keys.toList()).distinct()
        values.clear()
        before = emptyMap()
        bound.clear()
        var restored = true
        for (view in affected) {
            if (applied.containsKey(view) || originals.containsKey(view)) restored = restoreOriginal(view) && restored
        }
        discoverAfter = 0L
        val saved = removePersisted(null)
        owner.get()?.postInvalidateOnAnimation()
        return saved && restored
    }

    private fun update(t: Transform) {
        val view = selected.get() ?: return
        setTransform(view, t)
        showSelection()
    }

    private fun current(): Transform = selected.get()?.let { key(it) }?.let { values[it] } ?: Transform()

    private fun showSelection() {
        updating = true
        val view = selected.get()
        val t = current()
        status?.text = if (view == null) "点“选取”，再点播放页上的控件" else
            "${targetName(view) ?: key(view)?.substringAfterLast(':')?.take(46)}\nx=${t.x.toInt()}dp y=${t.y.toInt()}dp 宽=${(t.sx * 100).toInt()}% 高=${(t.sy * 100).toInt()}%"
        widthSeek?.progress = (t.sx * 100).toInt() - 50
        heightSeek?.progress = (t.sy * 100).toInt() - 50
        updating = false
        picker?.invalidate()
    }

    fun open(activity: Activity) {
        if (isOpen || !LiquidGlassBar.supported()) return
        load()
        val root = activity.window.decorView as? FrameLayout ?: return
        attach(root, force = true)
        if (owner.get() !== root) {
            owner = WeakReference(root)
            observer = root.viewTreeObserver.also { it.addOnPreDrawListener(listener) }
        }
        before = HashMap(values)
        isOpen = true
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event("layout-editor-open")
        Hooks.gLastManualTapAt = 0L
        selected.clear()
        val density = root.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val layer = FrameLayout(activity).apply { tag = TAG }
        overlay = layer
        val pick = Picker(activity, root)
        picker = pick
        layer.addView(pick, FrameLayout.LayoutParams(-1, -1))
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(0xE6222933.toInt())
        }
        status = TextView(activity).apply { setTextColor(Color.WHITE); textSize = 12f }
        panel.addView(status)
        val targetPicker = Spinner(activity).apply { contentDescription = "选择要调整的控件" }
        var choices: List<Pair<String, View>> = emptyList()
        var refreshingChoices = false
        fun refreshTargets() {
            choices = targets(root)
            refreshingChoices = true
            targetPicker.adapter = object : ArrayAdapter<String>(activity, android.R.layout.simple_spinner_dropdown_item,
                listOf("直接选择控件（${choices.size}）") + choices.map { it.first }) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getView(position, convertView, parent).also { (it as? TextView)?.setTextColor(Color.WHITE) }
            }
            targetPicker.setSelection(0)
            refreshingChoices = false
        }
        targetPicker.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (!refreshingChoices && position > 0) choices.getOrNull(position - 1)?.let {
                    selected = WeakReference(it.second)
                    pick.selecting = false
                    showSelection()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        panel.addView(targetPicker, LinearLayout.LayoutParams(-1, dp(42)))
        refreshTargets()
        fun row(items: List<Pair<String, () -> Unit>>) {
            val line = LinearLayout(activity)
            items.forEach { (label, action) ->
                line.addView(Button(activity).apply { text = label; textSize = 11f
                    minWidth = 0; minimumWidth = 0; setPadding(0, 0, 0, 0)
                    setOnClickListener { action() }
                }, LinearLayout.LayoutParams(0, dp(42), 1f))
            }
            panel.addView(line)
        }
        row(listOf("选取" to { pick.selecting = true; refreshTargets(); status?.text = "请点目标；也可从上方列表选择" }, "父层" to {
            val parent = selected.get()?.parent as? View
            if (parent != null && parent !== root && parent.tag?.toString()?.startsWith("KEJIYU_") != true && key(parent) != null) { selected = WeakReference(parent); showSelection() }
        }, "复位" to {
            val saved = selected.get()?.let { resetControl(it) }
            showSelection()
            if (saved == false) status?.text = "复位未全部完成，请退出编辑后重新进入检查"
        },
            "保存" to { close(true) }, "取消" to { close(false) }))
        row(listOf("←4" to { update(current().let { it.copy(x = it.x - 4) }) },
            "→4" to { update(current().let { it.copy(x = it.x + 4) }) },
            "↑4" to { update(current().let { it.copy(y = it.y - 4) }) },
            "↓4" to { update(current().let { it.copy(y = it.y + 4) }) },
            "清全部" to {
                val saved = clearLayouts()
                showSelection()
                status?.text = if (saved) "已清除布局记录并执行原始位置恢复，请核对画面" else "清除或位置恢复未完成，请重新进入检查"
            }))
        fun slider(label: String, horizontal: Boolean): SeekBar {
            val line = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(TextView(activity).apply { text = label; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(dp(30), dp(28)))
            val seek = SeekBar(activity).apply { max = 130; progress = 50 }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser && !updating) {
                        val factor = (value + 50) / 100f
                        update(current().let { if (horizontal) it.copy(sx = factor) else it.copy(sy = factor) })
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
            line.addView(seek, LinearLayout.LayoutParams(0, dp(30), 1f)); panel.addView(line)
            return seek
        }
        widthSeek = slider("宽", true); heightSeek = slider("高", false)
        layer.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(64) })
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        showSelection()
    }

    fun close(save: Boolean) {
        if (!isOpen) return
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event(if (save) "layout-editor-save" else "layout-editor-cancel")
        if (save) {
            for ((view, id) in bound.entries.toList()) {
                val value = values[id] ?: continue
                if (view.isShown) values[id] = snapshotTransform(view, value)
            }
            val raw = encode(values)
            val stored = runCatching { Hooks.gPrefs?.edit()?.putString(PREF, raw)?.commit() == true }.getOrDefault(false)
            if (!stored) {
                status?.text = "保存失败，当前预览保留，请重试保存或取消"
                return
            }
            cachedRaw = raw
        } else values = HashMap(before)
        val closingLayer = overlay
        val root = owner.get()
        val affected = (applied.keys.toList() + bound.keys.toList()).distinct()
        overlay = null; picker = null; selected.clear(); status = null; widthSeek = null; heightSeek = null
        before = emptyMap()
        isOpen = false
        for (view in affected) applyView(view)
        root?.postInvalidateOnAnimation()
        if (closingLayer != null) main.post {
            val parent = closingLayer.parent as? ViewGroup ?: return@post
            parent.removeView(closingLayer)
        }
        Hooks.gLastManualTapAt = 0L
        gestureGuardFrom = SystemClock.uptimeMillis()
        gestureGuardUntil = gestureGuardFrom + 350L
        gestureWindow = WeakReference(owner.get())
        discoverAfter = 0L
    }

    private class Picker(context: android.content.Context, private val root: FrameLayout) : View(context) {
        var selecting = true
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF64D8FF.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f }
        private var dragging = false
        private var startX = 0f
        private var startY = 0f
        private var initial = Transform()
        private fun box(view: View): Rect {
            val rect = Rect()
            view.getGlobalVisibleRect(rect)
            val xy = IntArray(2); getLocationOnScreen(xy); rect.offset(-xy[0], -xy[1])
            return rect
        }
        private var outline = Rect()
        fun refreshOutline() {
            val next = selected.get()?.let(::box) ?: Rect()
            if (outline != next) { outline = next; invalidate() }
        }
        override fun onDraw(canvas: Canvas) {
            selected.get()?.let { canvas.drawRect(box(it), paint) }
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (selecting) {
                        selected = WeakReference(hitTarget(root, event.rawX.toInt(), event.rawY.toInt()))
                        selecting = selected.get() == null
                        showSelection()
                        if (selecting) status?.text = "这里未找到控件，请重选或使用控件列表"
                    }
                    val view = selected.get()
                    dragging = view != null && box(view).contains(event.x.toInt(), event.y.toInt())
                    startX = event.x; startY = event.y; initial = current()
                    return true
                }
                MotionEvent.ACTION_MOVE -> if (dragging) {
                    val d = resources.displayMetrics.density
                    update(initial.copy(x = initial.x + (event.x - startX) / d, y = initial.y + (event.y - startY) / d))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return true
        }
    }
}
