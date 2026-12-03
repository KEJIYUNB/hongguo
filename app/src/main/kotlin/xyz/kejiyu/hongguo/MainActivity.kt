package xyz.kejiyu.hongguo

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.TextView
import android.widget.Toast
import xyz.kejiyu.hongguo.hooks.TargetNames

class MainActivity : Activity() {

    private lateinit var tvVersion: TextView
    private lateinit var tvTargetVersions: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnLauncherIcon: TextView
    private var currentVersion: String = ""
    private var launcherStateChanging = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applySystemBars()

        tvVersion = findViewById(R.id.tv_version)
        tvTargetVersions = findViewById(R.id.tv_target_versions)
        tvStatus = findViewById(R.id.tv_update_status)
        btnLauncherIcon = findViewById(R.id.btn_launcher_icon)

        currentVersion = BuildConfig.VERSION_NAME.substringBefore(' ').substringBefore('(')
        tvVersion.text = "模块 ${BuildConfig.VERSION_NAME.substringBefore(' ').substringBefore('(')}  ·  ${BuildConfig.VERSION_CODE}"
        updateTargetVersionText()

        findViewById<View>(R.id.btn_check_update).setOnClickListener { manualCheck() }
        findViewById<View>(R.id.btn_github).setOnClickListener {
            UpdateChecker.openUrl(this, UpdateChecker.REPO_URL)
        }
        findViewById<View>(R.id.btn_telegram).setOnClickListener {
            UpdateChecker.openUrl(this, UpdateChecker.TG_CHANNEL_URL)
        }
        findViewById<View>(R.id.btn_qq).setOnClickListener {
            UpdateChecker.openUrl(this, UpdateChecker.QQ_GROUP_URL)
        }
        findViewById<View>(R.id.btn_qq_channel).setOnClickListener {
            UpdateChecker.openUrl(this, UpdateChecker.QQ_CHANNEL_URL)
        }
        findViewById<View>(R.id.btn_tribute).setOnClickListener {
            startActivity(Intent(this, TributeActivity::class.java))
        }
        btnLauncherIcon.setOnClickListener { onLauncherIconClick() }
        updateLauncherIconButton()

        startStatusDotPulse()

    }

    override fun onResume() {
        super.onResume()
        updateTargetVersionText()
        if (::btnLauncherIcon.isInitialized) updateLauncherIconButton()
    }

    private fun launcherAlias(): ComponentName =
        ComponentName(this, "$packageName.LauncherAlias")

    private fun isLauncherIconEnabled(): Boolean {
        return packageManager.getComponentEnabledSetting(launcherAlias()) !=
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    @Suppress("DEPRECATION")
    private fun isLauncherEntryVisible(): Boolean = try {
        val query = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(packageName)
        }
        packageManager.queryIntentActivities(query, 0).any { info ->
            ComponentName(info.activityInfo.packageName, info.activityInfo.name) == launcherAlias()
        }
    } catch (_: Throwable) {
        isLauncherIconEnabled()
    }

    private fun updateLauncherIconButton() {
        val enabled = isLauncherIconEnabled()
        btnLauncherIcon.text = if (enabled) "隐藏桌面图标   ›" else "恢复桌面图标   ›"
        btnLauncherIcon.isEnabled = !launcherStateChanging
        btnLauncherIcon.alpha = if (launcherStateChanging) 0.62f else 1f
    }

    private fun onLauncherIconClick() {
        if (!isLauncherIconEnabled()) {
            setLauncherIconEnabled(true)
            return
        }

        ModernDialog.showConfirm(
            activity = this,
            title = "隐藏桌面图标",
            message = "只关闭桌面上的模块入口，不会停用应用本体。隐藏后仍可从 LSPosed 的模块详情直接打开。",
            positiveText = "确认隐藏",
        ) {
            setLauncherIconEnabled(false)
        }
    }

    private fun setLauncherIconEnabled(enabled: Boolean) {
        if (launcherStateChanging) return
        launcherStateChanging = true
        updateLauncherIconButton()

        try {
            val flags = PackageManager.DONT_KILL_APP or
                if (Build.VERSION.SDK_INT >= 33) PackageManager.SYNCHRONOUS else 0
            packageManager.setComponentEnabledSetting(
                launcherAlias(),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                flags,
            )
        } catch (_: Throwable) {
            launcherStateChanging = false
            updateLauncherIconButton()
            Toast.makeText(this, "桌面入口切换失败，请重新安装模块后再试", Toast.LENGTH_LONG).show()
            return
        }

        btnLauncherIcon.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            val applied = isLauncherIconEnabled() == enabled && isLauncherEntryVisible() == enabled
            launcherStateChanging = false
            updateLauncherIconButton()
            Toast.makeText(
                this,
                when {
                    !applied -> "桌面入口状态未生效，请重启桌面或重新安装模块"
                    enabled -> "桌面图标已恢复"
                    else -> "桌面图标已隐藏，可从 LSPosed 继续打开"
                },
                if (applied && enabled) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
            ).show()
        }, 220L)
    }

    @Suppress("DEPRECATION")
    private fun packageInfo(pkg: String): PackageInfo? = try {
        packageManager.getPackageInfo(pkg, 0)
    } catch (_: Throwable) {
        null
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(pi: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()

    private fun installedLine(label: String, pkg: String, supported: List<String>): String {
        val pi = packageInfo(pkg) ?: return "$label  未安装\n$pkg"
        val versionName = pi.versionName ?: "未知"
        val code = versionCodeOf(pi)
        val status = if (versionName in supported) "✓ 已适配" else "! 待验证"
        return "$label  $versionName  ·  $status\nversionCode $code  ·  $pkg"
    }

    private fun updateTargetVersionText() {
        if (!::tvTargetVersions.isInitialized) return
        tvTargetVersions.text = buildString {
            append("已适配版本\n")
            append("国版  ${TargetNames.SUPPORTED_CN_VERSIONS.joinToString("  ·  ")}\n")
            append("国际版  ${TargetNames.SUPPORTED_OVERSEA_VERSIONS.joinToString("  ·  ")}\n\n")
            append("当前设备\n")
            append(installedLine("国版", TargetNames.CN_PACKAGE, TargetNames.SUPPORTED_CN_VERSIONS))
            append("\n\n")
            append(installedLine("国际版", TargetNames.OVERSEA_PACKAGE, TargetNames.SUPPORTED_OVERSEA_VERSIONS))
        }
    }

    private fun manualCheck() {
        tvStatus.visibility = View.VISIBLE
        tvStatus.text = "正在检查更新…"
        UpdateChecker.checkUpdate(currentVersion) { latest ->
            tvStatus.visibility = View.VISIBLE
            tvStatus.text = when {
                latest != null -> {
                    UpdateChecker.showUpdateDialogIfNeeded(this)
                    "发现新版本：$latest"
                }
                UpdateChecker.lastError != null -> "检查更新失败：${UpdateChecker.lastError}"
                else -> "已是最新版本"
            }
        }
    }

    private fun startStatusDotPulse() {
        val dot = findViewById<View>(R.id.status_dot) ?: return
        android.animation.ValueAnimator.ofFloat(1f, 0.3f).apply {
            duration = 1300L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { anim -> dot.alpha = anim.animatedValue as Float }
            start()
        }
    }

    private fun applySystemBars() {
        val root = findViewById<View>(R.id.root)
        val bg = getColor(R.color.app_bg)
        val night = (resources.configuration.uiMode and 0x30) == 0x20
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = bg
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
            val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(
                if (night) 0 else lightBars,
                lightBars,
            )
        } else {
            @Suppress("DEPRECATION")
            run {
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    if (night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                root.setOnApplyWindowInsetsListener { view, insets ->
                    view.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                    insets
                }
            }
        }
        root.requestApplyInsets()
    }
}
