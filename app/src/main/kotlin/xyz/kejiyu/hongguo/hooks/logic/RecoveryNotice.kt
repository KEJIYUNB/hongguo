package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.lang.reflect.Field
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal fun Hooks.stopQualityNoticeView(view: View?, textField: java.lang.reflect.Field? = null) {
    if (view == null) return
    try {
        view.javaClass.declaredFields.filter { android.animation.Animator::class.java.isAssignableFrom(it.type) }.forEach { field ->
            try {
                field.isAccessible = true
                (field.get(view) as? android.animation.Animator)?.cancel()
            } catch (_: Throwable) {}
        }
    } catch (_: Throwable) {}
    synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[view] = true }
    rememberViewState(view)
    setModuleVisibility(view, View.GONE)
    try {
        val textView = textField?.get(view) as? View
        if (textView != null) {
            synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews[textView] = true }
            rememberViewState(textView)
            setModuleVisibility(textView, View.GONE)
        }
    } catch (_: Throwable) {}
}

internal fun Hooks.recoverySafetyRiskActive(): Boolean {
    val hiddenRightControls = listOf(
        gRightAuthorOn,
        gRightLikeOn,
        gRightCommentOn,
        gRightFavoriteOn,
        gRightShareOn,
        gRightRelatedOn,
    ).count { it }
    val bottomChoices = BottomTabControls.choices()
    val allBottomBlocked = gBottomTabsIndividual && bottomChoices.isNotEmpty() &&
        bottomChoices.all { it.key in gHiddenBottomTabs }
    val controlsHidden = gControlOn || gPlayerOn || gBottomTabsOn || allBottomBlocked || hiddenRightControls >= 4
    return gMasterOn && controlsHidden && !gRestoreControlsOnPause && !gNotificationMenuOn
}

internal fun Hooks.onRecoverySafetyActivityStarted(act: Activity?) {
    val wasBackgrounded = gRecoverySafetyAppBackgrounded
    gRecoverySafetyStartedActivityCount++
    gRecoverySafetyAppBackgrounded = false
    if (wasBackgrounded) {
        gRecoverySafetyWarningIgnored = false
        gRecoverySafetyStartupCheckDone = false
        gRecoverySafetyStartupCheckScheduled = false
    }
    scheduleRecoverySafetyStartupCheck(act)
}

internal fun Hooks.onRecoverySafetyActivityStopped() {
    gRecoverySafetyStartedActivityCount = (gRecoverySafetyStartedActivityCount - 1).coerceAtLeast(0)
    if (gRecoverySafetyStartedActivityCount != 0) return
    mainHandler.postDelayed({
        if (gRecoverySafetyStartedActivityCount == 0) gRecoverySafetyAppBackgrounded = true
    }, 800L)
}

internal fun Hooks.scheduleRecoverySafetyStartupCheck(act: Activity?) {
    if (gRecoverySafetyStartupCheckDone || gRecoverySafetyStartupCheckScheduled || act == null) return
    gRecoverySafetyStartupCheckScheduled = true
    mainHandler.postDelayed({
        gRecoverySafetyStartupCheckScheduled = false
        if (gRecoverySafetyStartupCheckDone) return@postDelayed
        val current = gCurrentActivity ?: act
        if (current.isFinishing || (Build.VERSION.SDK_INT >= 17 && current.isDestroyed)) return@postDelayed
        gRecoverySafetyStartupCheckDone = true
        showRecoverySafetyWarning(current)
    }, 1200L)
}

internal fun Hooks.showRecoverySafetyWarning(act: Activity?) {
    if (DexBootstrap.scanPromptPending()) return
    if (!recoverySafetyRiskActive() || gRecoverySafetyDialogShowing || gRecoverySafetyWarningIgnored ||
        act == null || act.isFinishing || (Build.VERSION.SDK_INT >= 17 && act.isDestroyed)) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { showRecoverySafetyWarning(act) }
        return
    }
    gRecoverySafetyDialogShowing = true
    try {
        val p = panelPalette(act)
        val dialog = SmoothDialog(act)
        var enablingRecovery = false
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 22f), dp(act, 22f), dp(act, 22f), dp(act, 18f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "安全提醒"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "你没有开启可以恢复控件的功能，会导致无法切换界面。"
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
            text = "朕不听"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(p.text)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = roundedBg(act, p.surfaceAlt, 15f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                gRecoverySafetyWarningIgnored = true
                dialog.dismiss()
            }
        }
        val enable = TextView(act).apply {
            text = "开启"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            background = roundedBg(act, p.accent, 15f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                enablingRecovery = true
                dialog.dismissAfter {
                    gRecoverySafetyWarningIgnored = false
                    gRestoreControlsOnPause = true
                    savePref("restore_controls_pause", true)
                    refreshVideoPauseState("safety-warning-enabled", gVideoPaused)
                    applyToCurrent()
                    LogUtil.info("保底提醒：已自动开启暂停恢复控件")
                }
            }
        }
        buttons.addView(ignore, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply {
            marginEnd = dp(act, 6f)
        })
        buttons.addView(enable, LinearLayout.LayoutParams(0, dp(act, 48f), 1f).apply {
            marginStart = dp(act, 6f)
        })
        root.addView(buttons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener {
            gRecoverySafetyDialogShowing = false
            if (!enablingRecovery && recoverySafetyRiskActive()) gRecoverySafetyWarningIgnored = true
        }
        dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.56f)
        dialog.show()
    } catch (e: Throwable) {
        gRecoverySafetyDialogShowing = false
        LogUtil.error("保底提醒", e)
    }
}

internal fun Hooks.notificationMenuTitle(packageName: String): String =
    if (packageName == TargetNames.OVERSEA_PACKAGE) "国际版菜单" else "国版菜单"

internal fun Hooks.createNotification(ctx: Context) {
    try {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!gNotificationMenuOn) {
            nm.cancel(9999)
            return
        }
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("lspilot_toggle", notificationMenuTitle(ctx.packageName), NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
        val flag = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE else PendingIntent.FLAG_UPDATE_CURRENT
        fun pi(code: Int, action: String) = PendingIntent.getBroadcast(ctx, code, Intent(action).apply { setPackage(gPkg); addFlags(Intent.FLAG_RECEIVER_FOREGROUND) }, flag)
        val n = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(ctx, "lspilot_toggle") else @Suppress("DEPRECATION") android.app.Notification.Builder(ctx)
        n.setContentTitle(notificationMenuTitle(ctx.packageName)); n.setContentText(if (gMasterOn) "已启用" else "已停用"); n.setSmallIcon(android.R.drawable.ic_menu_view); n.setOngoing(true)
        n.setContentIntent(pi(9999, "$gPkg.LSPilot.TOGGLE"))
        n.addAction(android.R.drawable.ic_menu_view, if (gMasterOn) "隐藏" else "显示", pi(10001, "$gPkg.LSPilot.TOGGLE"))
        n.addAction(android.R.drawable.ic_menu_edit, "面板", pi(10002, "$gPkg.LSPilot.OPEN_PANEL"))
        n.addAction(android.R.drawable.ic_menu_close_clear_cancel, "重启", pi(10003, "$gPkg.LSPilot.RESTART"))
        nm.notify(9999, n.build())
    } catch (e: Exception) { LogUtil.error("通知", e) }
}
internal fun Hooks.ensureReceiver(ctx: Context) {
    if (gReceiverRegistered) return
    try {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                try { when (intent.action) { "$gPkg.LSPilot.TOGGLE" -> doToggle(ctx); "$gPkg.LSPilot.OPEN_PANEL" -> openPanel(); "$gPkg.LSPilot.RESTART" -> restartApp(ctx) } } catch (e: Exception) { LogUtil.error("receiver", e) }
            }
        }
        val filter = IntentFilter("$gPkg.LSPilot.TOGGLE").apply { addAction("$gPkg.LSPilot.OPEN_PANEL"); addAction("$gPkg.LSPilot.RESTART") }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else ctx.registerReceiver(receiver, filter)
        gReceiverRegistered = true
    } catch (e: Exception) { LogUtil.error("receiver", e) }
}
