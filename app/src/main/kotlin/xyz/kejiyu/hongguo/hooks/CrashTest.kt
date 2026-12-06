package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.HostCrashReporter
import xyz.kejiyu.hongguo.SmoothDialog

internal object CrashTest {
    private const val DELAY_MS = 1500L
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val toggles = WeakHashMap<Switch, Unit>()
    private var pending: Runnable? = null
    private var confirmation: WeakReference<SmoothDialog>? = null
    private var syncing = false

    fun row(activity: Activity, palette: PanelPalette, onChanged: () -> Unit): Pair<LinearLayout, Switch> {
        val (row, toggle) = PanelUi.row(activity, "测试闪退（仅一次）",
            "没事不要开启！确认后约 1.5 秒闪退一次；触发前自动关闭，重新打开不会再次闪退。", pending != null, palette, false, false)
        row.tag = "KEJIYU_CRASH_TEST_ONCE"
        toggle.tag = "KEJIYU_CRASH_TEST_ONCE_SWITCH"
        toggles[toggle] = Unit
        toggle.setOnCheckedChangeListener { _, enabled ->
            if (!syncing) {
                if (enabled) {
                    sync()
                    confirm(activity)
                } else cancel()
            }
            onChanged()
        }
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        return row to toggle
    }

    private fun sync() {
        if (syncing) return
        syncing = true
        try {
            toggles.keys.toList().forEach { it.isChecked = pending != null }
        } finally {
            syncing = false
        }
    }

    private fun cancel() {
        pending?.let { main.removeCallbacks(it) }
        pending = null
        sync()
    }

    private fun confirm(activity: Activity) {
        if (pending != null || confirmation?.get()?.isShowing == true) return
        if (!HostCrashReporter.prepareTest(activity)) {
            Toast.makeText(activity, "异常捕获未就绪或不在宿主主进程，已阻止测试闪退", Toast.LENGTH_LONG).show()
            return
        }
        val dialog = CrashDialogs.confirmation(activity, onDismiss = {
            confirmation = null
            sync()
        }, onConfirm = { schedule(activity) })
        confirmation = WeakReference(dialog)
    }

    private fun schedule(activity: Activity) {
        if (pending != null) return
        if (!HostCrashReporter.prepareTest(activity)) {
            sync()
            Toast.makeText(activity, "异常捕获未就绪，测试已取消", Toast.LENGTH_LONG).show()
            return
        }
        val owner = WeakReference(activity)
        lateinit var task: Runnable
        task = Runnable {
            if (pending !== task) return@Runnable
            pending = null
            sync()
            val current = owner.get() ?: return@Runnable
            if (!HostCrashReporter.prepareTest(current)) return@Runnable
            throw IllegalStateException("KEJIYU_TEST_CRASH_ONCE | 用户主动确认的单次闪退测试 | id=${UUID.randomUUID()}",
                IllegalArgumentException("测试原因链：非自然故障，开关已在抛出异常前自动关闭")).apply {
                addSuppressed(UnsupportedOperationException("测试附加异常：用于核对完整堆栈保存"))
            }
        }
        pending = task
        if (!main.postDelayed(task, DELAY_MS)) pending = null
        sync()
        Toast.makeText(activity, if (pending != null) "约 1.5 秒后测试闪退一次，关闭开关可取消" else "无法安排测试，开关已关闭",
            Toast.LENGTH_LONG).show()
    }
}
