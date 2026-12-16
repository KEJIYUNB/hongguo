package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog
import java.lang.ref.WeakReference

internal class DexScanDialog(private val onClosed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var resumed: WeakReference<Activity>? = null
    private var state = DexScanSnapshot()
    private var dialog: SmoothDialog? = null
    private var title: TextView? = null
    private var detail: TextView? = null
    private var count: TextView? = null
    private var elapsed: TextView? = null
    private var spinner: ProgressBar? = null
    private var progress: ProgressBar? = null
    private var actions: LinearLayout? = null
    private var restart: TextView? = null
    private var later: TextView? = null
    private var acknowledged = false
    private var launching = false
    private var backgroundAllowed = false
    private var restartError = ""
    val pending: Boolean get() = state.promptRequired && !acknowledged
    private val tick = object : Runnable {
        override fun run() {
            if (dialog?.isShowing != true) return
            val seconds = ((System.nanoTime() - state.startedAt) / 1_000_000_000).coerceAtLeast(0)
            elapsed?.text = if (state.terminal) "进度按实际完成的适配任务统计" else "已用时 ${seconds} 秒 · 后台查询中"
            if (!state.terminal) main.postDelayed(this, 500L)
        }
    }

    private val retry = object : Runnable {
        override fun run() {
            if (!pending || acknowledged) return
            refresh()
        }
    }
    private fun activityForUi(): Activity? {
        val cached = resumed?.get()
        if (cached != null && !cached.isFinishing && !cached.isDestroyed) return cached
        val current = Hooks.gCurrentActivity ?: return null
        if (current.isFinishing || current.isDestroyed) return null
        resumed = WeakReference(current)
        return current
    }

    fun onResume(activity: Activity) {
        resumed = WeakReference(activity)
        main.post { if (resumed?.get() === activity) refresh() }
        val weak = WeakReference(activity)
        for (delay in longArrayOf(120L, 400L, 1000L)) {
            main.postDelayed({
                val current = weak.get()
                if (current != null && resumed?.get() === current) refresh()
            }, delay)
        }
    }

    fun onPause(activity: Activity, destroyed: Boolean = false) {
        if (resumed?.get() !== activity) return
        resumed?.clear()
        if (destroyed) closeWindow()
    }

    fun render(snapshot: DexScanSnapshot) {
        state = snapshot
        if (snapshot.phase == DexScanPhase.CACHE_HIT || snapshot.phase == DexScanPhase.SKIPPED) {
            dismissForBackground()
            return
        }
        if (snapshot.phase == DexScanPhase.IDLE) {
            closeWindow()
            return
        }
        refresh()
    }

    fun waiting(detail: String, allowClose: Boolean = false) {
        if (state.phase == DexScanPhase.IDLE && allowClose) {
            state = DexScanSnapshot(
                phase = DexScanPhase.SCANNING,
                title = "自动查询仍在后台准备",
                detail = detail,
                startedAt = System.nanoTime(),
            )
        } else if (state.phase == DexScanPhase.SCANNING) {
            state = state.copy(detail = detail)
        } else {
            return
        }
        backgroundAllowed = backgroundAllowed || allowClose
        refresh()
    }

    private fun refresh() {
        if (!pending || launching) return
        val activity = activityForUi()
        if (activity == null || activity.isFinishing || activity.isDestroyed || !activity.window.decorView.isAttachedToWindow) {
            main.removeCallbacks(retry)
            if (pending && !acknowledged) main.postDelayed(retry, 800L)
            return
        }
        main.removeCallbacks(retry)
        if (dialog == null) {
            try { create(activity) } catch (e: Throwable) {
                closeWindow()
                LogUtil.error("DEX查询进度弹窗创建失败", e)
                return
            }
        }
        val running = state.phase == DexScanPhase.SCANNING
        val success = state.phase == DexScanPhase.SUCCESS
        title?.text = state.title
        detail?.text = when {
            restartError.isNotBlank() -> restartError
            success -> "已保存命中的适配结果，建议重启红果。未命中的入口不代表功能已生效。\n${state.detail}"
            state.phase == DexScanPhase.FAILED -> "未保存新的完整适配表，下次启动将重新查询。\n${state.detail}"
            else -> state.detail.ifBlank { "正在查询适配入口，请稍候…" }
        }
        count?.text = when {
            state.total == 0 && running -> "正在统计本次适配任务…"
            state.total == 0 -> "未能完成任务统计"
            state.terminal && state.completed >= state.total -> "共 ${state.total} 项适配任务已处理完成"
            state.terminal -> "已处理 ${state.completed} / ${state.total} 项适配任务"
            else -> "第 ${(state.completed + 1).coerceAtMost(state.total)} / ${state.total} 项 · ${state.title}"
        }
        spinner?.visibility = if (running) View.VISIBLE else View.GONE
        progress?.apply {
            isIndeterminate = false
            max = state.total.coerceAtLeast(1)
            visibility = if (state.total == 0) View.GONE else View.VISIBLE
            setProgress(state.completed, true)
        }
        actions?.visibility = if (running && !backgroundAllowed) View.GONE else View.VISIBLE
        val failed = state.phase == DexScanPhase.FAILED
        restart?.visibility = if (success || failed) View.VISIBLE else View.GONE
        restart?.text = if (success) "重启" else "重启后重查"
        later?.text = when {
            success -> "稍后重启"
            running -> "后台运行"
            else -> "关闭"
        }
        dialog?.setCancelable(state.terminal || backgroundAllowed)
        main.removeCallbacks(tick)
        tick.run()
    }

    private fun create(activity: Activity) {
        val palette = Hooks.panelPalette(activity)
        val current = SmoothDialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Hooks.dp(activity, 22f), Hooks.dp(activity, 22f), Hooks.dp(activity, 22f), Hooks.dp(activity, 18f))
            background = Hooks.roundedBg(activity, palette.page, 26f, palette.divider, 1f)
        }
        fun label(size: Float, color: Int) = TextView(activity).apply {
            textSize = size
            setTextColor(color)
            includeFontPadding = false
        }
        title = label(20f, palette.text).apply { setTypeface(Typeface.DEFAULT, Typeface.BOLD) }
        root.addView(title)
        detail = label(14f, palette.textSecondary).apply { setPadding(0, Hooks.dp(activity, 12f), 0, Hooks.dp(activity, 14f)) }
        root.addView(detail)
        val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        spinner = ProgressBar(activity).apply { indeterminateTintList = ColorStateList.valueOf(palette.accent) }
        row.addView(spinner, LinearLayout.LayoutParams(Hooks.dp(activity, 26f), Hooks.dp(activity, 26f)))
        count = label(14f, palette.text).apply { setPadding(Hooks.dp(activity, 10f), 0, 0, 0) }
        row.addView(count, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row)
        progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(palette.accent)
            indeterminateTintList = ColorStateList.valueOf(palette.accent)
        }
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Hooks.dp(activity, 22f)).apply { topMargin = Hooks.dp(activity, 12f) })
        elapsed = label(12f, palette.textSecondary)
        root.addView(elapsed)
        actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, Hooks.dp(activity, 18f), 0, 0) }
        fun button(textValue: String, primary: Boolean) = label(14f, if (primary) Color.WHITE else palette.text).apply {
            text = textValue
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = Hooks.roundedBg(activity, if (primary) palette.accent else palette.surfaceAlt, 15f)
            isClickable = true
            isFocusable = true
        }
        later = button("稍后重启", false).apply { setOnClickListener { acknowledge() } }
        restart = button("重启", true).apply {
            setOnClickListener {
                if (launching || (state.phase != DexScanPhase.SUCCESS && state.phase != DexScanPhase.FAILED)) return@setOnClickListener
                launching = true
                DexRestart.request(activity, onReady = { acknowledge() }, onFailure = { error ->
                    launching = false
                    restartError = "$error\n可选择稍后重启，再手动强停红果后打开。"
                    refresh()
                })
            }
        }
        actions!!.addView(later, LinearLayout.LayoutParams(0, Hooks.dp(activity, 48f), 1f).apply { marginEnd = Hooks.dp(activity, 5f) })
        actions!!.addView(restart, LinearLayout.LayoutParams(0, Hooks.dp(activity, 48f), 1f).apply { marginStart = Hooks.dp(activity, 5f) })
        root.addView(actions)
        current.setContentView(root)
        current.setCanceledOnTouchOutside(false)
        current.setCancelable(false)
        current.setOnCancelListener { if (state.terminal || backgroundAllowed) acknowledge() }
        current.configureWindow(widthFraction = 0.90f, dimAmount = 0.56f)
        dialog = current
        current.show()
    }

    fun hideForBackground() {
        if (acknowledged) return
        closeWindow()
    }

    fun dismissForBackground() {
        if (acknowledged) return
        acknowledged = true
        closeWindow()
        onClosed()
    }

    private fun acknowledge() {
        dismissForBackground()
    }

    private fun closeWindow() {
        main.removeCallbacks(tick)
        val old = dialog
        dialog = null
        runCatching { old?.dismiss() }
        title = null; detail = null; count = null; elapsed = null
        spinner = null; progress = null; actions = null; restart = null; later = null
    }
}
