package xyz.kejiyu.hongguo.hooks

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.LogUtil

internal object WebDavAutoBackup {
    private const val TICK_MS = 60_000L
    private const val CHANGE_DELAY_MS = 4_000L
    private const val SUPPRESS_MS = 15_000L

    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    @Volatile private var bound: SharedPreferences? = null
    @Volatile private var installed = false
    @Volatile private var lastAttemptAt = 0L
    @Volatile private var suppressUntil = 0L

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null && key.startsWith(WebDavBackupStore.KEY_PREFIX)) return@OnSharedPreferenceChangeListener
        if (WebDavBackupStore.autoMode != WebDavBackupStore.AUTO_CHANGE) return@OnSharedPreferenceChangeListener
        if (System.currentTimeMillis() < suppressUntil) return@OnSharedPreferenceChangeListener
        scheduleChange()
    }

    private val changeTask = Runnable { upload("修改后") }

    private val tick: Runnable = Runnable {
        evaluate()
        if (installed && WebDavBackupStore.autoMode == WebDavBackupStore.AUTO_TIMED) main.postDelayed(tick, TICK_MS)
    }

    fun install(ctx: Context) {
        if (!mainProcess()) return
        val prefs = Hooks.gPrefs ?: ctx.getSharedPreferences("kejiyu", 0)
        if (bound !== prefs) {
            bound?.unregisterOnSharedPreferenceChangeListener(listener)
            prefs.registerOnSharedPreferenceChangeListener(listener)
            bound = prefs
        }
        installed = true
        refresh()
    }

    fun refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { refresh() }
            return
        }
        main.removeCallbacks(tick)
        if (!installed || !mainProcess()) return
        if (WebDavBackupStore.autoMode != WebDavBackupStore.AUTO_TIMED) return
        evaluate()
        main.postDelayed(tick, TICK_MS)
    }

    fun suppressChange() {
        suppressUntil = System.currentTimeMillis() + SUPPRESS_MS
        main.removeCallbacks(changeTask)
    }

    private fun scheduleChange() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { scheduleChange() }
            return
        }
        if (!installed || !mainProcess()) return
        main.removeCallbacks(changeTask)
        main.postDelayed(changeTask, CHANGE_DELAY_MS)
    }

    private fun evaluate() {
        if (WebDavBackupStore.autoMode != WebDavBackupStore.AUTO_TIMED) return
        val interval = WebDavBackupStore.autoMinutes * 60_000L
        val last = maxOf(WebDavBackupStore.lastBackupAt, lastAttemptAt)
        val now = System.currentTimeMillis()
        if (last > 0L && now - last < interval) return
        upload("定时")
    }

    private fun upload(reason: String) {
        if (WebDavBackupStore.autoMode == WebDavBackupStore.AUTO_OFF) return
        if (!WebDavBackupStore.validUrl(WebDavBackupStore.url)) return
        val prefs = bound ?: Hooks.gPrefs ?: return
        if (!busy.compareAndSet(false, true)) return
        lastAttemptAt = System.currentTimeMillis()
        try {
            WebDavBackup.upload(prefs, BuildConfig.VERSION_NAME) { ok, message ->
                busy.set(false)
                if (ok) {
                    LogUtil.info("自动备份成功 | 方式=$reason | $message")
                } else {
                    LogUtil.warn("自动备份失败 | 方式=$reason | $message")
                }
            }
        } catch (e: Throwable) {
            busy.set(false)
            LogUtil.warn("自动备份失败 | 方式=$reason | ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun mainProcess(): Boolean {
        val expected = Hooks.gPkg
        val process = try {
            Application.getProcessName()
        } catch (_: Throwable) {
            ""
        }
        return process.isEmpty() || process == expected
    }
}
