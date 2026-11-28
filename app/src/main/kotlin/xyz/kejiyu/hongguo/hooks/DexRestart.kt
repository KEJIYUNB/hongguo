package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.ResultReceiver
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.LogUtil

internal object DexRestart {
    private val main = Handler(Looper.getMainLooper())
    private var pending = false
    private var life: Binder? = null

    fun request(activity: Activity, onReady: () -> Unit, onFailure: (String) -> Unit) {
        if (pending) return
        pending = true
        val pkg = activity.packageName
        var expired = false
        var accepted = false
        val timeout = Runnable {
            if (!accepted) {
                expired = true
                pending = false
                life = null
                onFailure("重启助手未就绪，未结束当前红果进程")
            }
        }
        try {
            check(pkg == TargetNames.CN_PACKAGE || pkg == TargetNames.OVERSEA_PACKAGE)
            val launch = activity.packageManager.getLaunchIntentForPackage(pkg)
                ?: throw IllegalStateException("未找到红果启动入口")
            check(launch.component?.packageName == pkg)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val options = if (Build.VERSION.SDK_INT >= 35) {
                ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                ).toBundle()
            } else null
            val token = PendingIntent.getActivity(activity, 7317, launch,
                PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE, options)
            val receiver = object : ResultReceiver(main) {
                override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                    if (expired || accepted) return
                    main.removeCallbacks(timeout)
                    if (resultCode != 1) {
                        expired = true
                        pending = false
                        life = null
                        onFailure("重启助手拒绝请求，未结束当前红果进程")
                        return
                    }
                    accepted = true
                    LogUtil.info("DEX重启：独立进程助手已就绪，结束当前红果主进程 | package=$pkg")
                    runCatching { onReady() }
                    runCatching { activity.finishAffinity() }
                    runCatching { LogUtil.flush() }
                    main.postDelayed({ Process.killProcess(Process.myPid()) }, 120L)
                }
            }
            life = Binder()
            val control = Bundle().apply { putBinder("life", life) }
            val relay = Intent().setComponent(ComponentName(BuildConfig.APPLICATION_ID,
                "${BuildConfig.APPLICATION_ID}.DexRestartActivity"))
                .putExtra("target", pkg).putExtra("launch", token).putExtra("ack", receiver)
                .putExtra("control", control)
                .putExtra("deadline", android.os.SystemClock.elapsedRealtime() + 4500L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            main.postDelayed(timeout, 5000L)
            activity.startActivity(relay)
        } catch (e: Throwable) {
            main.removeCallbacks(timeout)
            expired = true
            pending = false
            life = null
            LogUtil.error("DEX重启：未能打开独立进程助手", e)
            onFailure("无法启动重启助手：${e.javaClass.simpleName}")
        }
    }
}
