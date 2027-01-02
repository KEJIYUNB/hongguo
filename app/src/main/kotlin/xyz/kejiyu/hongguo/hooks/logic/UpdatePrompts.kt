package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog
import xyz.kejiyu.hongguo.UpdateChecker

internal fun Hooks.pollUpdatePrompt(a: Activity, attempt: Int) {
    if (a.isFinishing || attempt > 10) return
    mainHandler.postDelayed({
        if (!a.isFinishing) pollUpdatePrompt(a, attempt + 1)
    }, 1000)
}

internal fun Hooks.showTargetUpdatePrompt(act: Activity, latest: String) {
    if (DexBootstrap.scanPromptPending()) return
    if (act.isFinishing || act.isDestroyed || latest.isBlank()) return
    if (!gTargetUpdatePromptedVersions.add(latest)) return
    if (gTargetUpdatePromptShowing && gTargetUpdatePromptVersion == latest) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { showTargetUpdatePrompt(act, latest) }
        return
    }
    gTargetUpdatePromptShowing = true
    gTargetUpdatePromptVersion = latest
    LogUtil.info("目标更新弹窗触发 | package=${Hooks.gPkg} | 最新=$latest")
    try {
        val p = panelPalette(act)
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 22f), dp(act, 22f), dp(act, 22f), dp(act, 18f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "检测到新版本"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "是否更新"
            textSize = 14f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setLineSpacing(0f, 1.12f)
            setPadding(0, dp(act, 10f), 0, dp(act, 20f))
        })
        val buttons = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val ignore = TextView(act).apply {
            text = "忽略此版本"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(p.text)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = roundedBg(act, p.surfaceAlt, 15f)
            isClickable = true
            isFocusable = true
        }
        val update = TextView(act).apply {
            text = "更新"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = roundedBg(act, p.accent, 15f)
            isClickable = true
            isFocusable = true
        }
        buttons.addView(ignore, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginEnd = dp(act, 6f) })
        buttons.addView(update, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginStart = dp(act, 6f) })
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        ignore.setOnClickListener {
            dialog.dismissAfter { showTargetUpdateIgnoreConfirm(act, latest) }
        }
        update.setOnClickListener {
            dialog.dismissAfter {
                gTargetUpdatePromptShowing = false
                UpdateChecker.openUrl(act, UpdateChecker.REPO_URL + "/releases")
            }
        }
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.56f)
        dialog.show()
    } catch (e: Throwable) {
        gTargetUpdatePromptShowing = false
        gTargetUpdatePromptVersion = ""
        LogUtil.error("目标更新弹窗", e)
    }
}

internal fun Hooks.showTargetUpdateIgnoreConfirm(act: Activity, latest: String) {
    if (act.isFinishing || act.isDestroyed) return
    try {
        val p = panelPalette(act)
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 22f), dp(act, 22f), dp(act, 22f), dp(act, 18f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "确认忽略此版本"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "确认忽略 $latest 吗？确认后，在检测到比 $latest 更高的版本之前不会再次提示。"
            textSize = 14f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setLineSpacing(0f, 1.12f)
            setPadding(0, dp(act, 10f), 0, dp(act, 20f))
        })
        val buttons = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val cancel = TextView(act).apply {
            text = "再看看"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(p.text)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = roundedBg(act, p.surfaceAlt, 15f)
            isClickable = true
            isFocusable = true
        }
        val confirm = TextView(act).apply {
            text = "确认忽略"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = roundedBg(act, p.accent, 15f)
            isClickable = true
            isFocusable = true
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginEnd = dp(act, 6f) })
        buttons.addView(confirm, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply { marginStart = dp(act, 6f) })
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        cancel.setOnClickListener { dialog.dismiss() }
        confirm.setOnClickListener {
            dialog.dismissAfter {
                gTargetUpdatePromptShowing = false
                UpdateChecker.ignoreTargetVersion(act, gPkg, latest)
            }
        }
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.56f)
        dialog.show()
    } catch (e: Throwable) {
        gTargetUpdatePromptShowing = false
        gTargetUpdatePromptVersion = ""
        LogUtil.error("忽略目标更新确认弹窗", e)
    }
}

internal fun Hooks.detectTargetPackageVersion(pkg: String): Pair<String?, Long> {
    try {
        val app = try {
            Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
        } catch (_: Throwable) {
            try { Class.forName("android.app.AppGlobals").getDeclaredMethod("getInitialApplication").invoke(null) as? Context } catch (_: Throwable) { null }
        }
        if (app != null) {
            @Suppress("DEPRECATION")
            val pi = app.packageManager.getPackageInfo(pkg, 0)
            @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
            return pi.versionName to code
        }
    } catch (e: Throwable) {
        LogUtil.warn("读取目标版本失败，改用类指纹: $e")
    }
    return null to -1L
}
