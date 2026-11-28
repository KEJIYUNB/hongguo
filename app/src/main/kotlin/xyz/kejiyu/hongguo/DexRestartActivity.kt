package xyz.kejiyu.hongguo

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.os.ResultReceiver
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

class DexRestartActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var launch: PendingIntent? = null
    private var ack: ResultReceiver? = null
    private var life: IBinder? = null
    private var accepted = false
    private var resumed = false
    private var oldProcessEnded = false
    private var sending = false
    private lateinit var status: TextView
    private lateinit var retry: Button
    private lateinit var spinner: ProgressBar
    private var deadline = 0L
    private val reopen = Runnable { if (resumed && oldProcessEnded) openTarget() }
    private val death = IBinder.DeathRecipient {
        main.post {
            oldProcessEnded = true
            main.removeCallbacks(waitTimeout)
            main.post(reopen)
        }
    }
    private val waitTimeout = Runnable {
        if (!oldProcessEnded && !isFinishing) {
            status.text = "旧进程尚未退出，未重复启动红果。可返回红果，或手动强停后重新打开。"
            spinner.visibility = View.GONE
            retry.visibility = View.VISIBLE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val target = intent.getStringExtra("target")
            if (target != "com.phoenix.read" && target != "com.phoenix.read.oversea.gp") {
                finish()
                return
            }
            launch = intent.getParcelableExtra("launch")
            ack = intent.getParcelableExtra("ack")
            life = intent.getBundleExtra("control")?.getBinder("life")
            deadline = intent.getLongExtra("deadline", 0L)
            if (launch?.creatorPackage != target || launch?.isActivity != true || ack == null || life == null) {
                finish()
                return
            }
        } catch (_: RuntimeException) {
            finish()
            return
        }
        accepted = savedInstanceState?.getBoolean("accepted", false) ?: false
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        spinner = ProgressBar(this)
        root.addView(spinner)
        status = TextView(this).apply { text = "正在重启红果…"; textSize = 17f; gravity = Gravity.CENTER }
        root.addView(status)
        retry = Button(this).apply {
            text = "打开红果"
            visibility = View.GONE
            setOnClickListener { openTarget() }
        }
        root.addView(retry)
        setContentView(root)
        try {
            life!!.linkToDeath(death, 0)
            oldProcessEnded = !life!!.isBinderAlive
        } catch (_: RemoteException) {
            oldProcessEnded = true
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        if (launch == null || isFinishing) return
        if (!accepted) {
            if (deadline <= 0 || SystemClock.elapsedRealtime() > deadline) {
                status.text = "重启请求已过期，未要求红果结束进程。"
                spinner.visibility = View.GONE
                retry.visibility = View.VISIBLE
                return
            }
            accepted = true
            ack?.send(1, null)
        }
        main.removeCallbacks(reopen)
        main.removeCallbacks(waitTimeout)
        if (oldProcessEnded) main.post(reopen) else main.postDelayed(waitTimeout, 6000L)
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    private fun openTarget() {
        if (isFinishing || isDestroyed || sending) return
        sending = true
        try {
            val pendingIntent = launch ?: throw IllegalStateException("红果启动凭据已失效")
            val options = if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                ).toBundle()
            } else null
            pendingIntent.send(this, 0, null, null, null, null, options)
            finishAndRemoveTask()
        } catch (_: Exception) {
            sending = false
            status.text = "系统未能重新打开红果，请点击下方按钮或手动打开。"
            spinner.visibility = View.GONE
            retry.visibility = View.VISIBLE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("accepted", accepted)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        runCatching { life?.unlinkToDeath(death, 0) }
        super.onDestroy()
    }
}
