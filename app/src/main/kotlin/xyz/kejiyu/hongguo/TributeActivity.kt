package xyz.kejiyu.hongguo

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class TributeActivity : Activity() {
    private data class Entry(
        val title: Int,
        val author: Int,
        val description: Int,
        val url: String,
        val avatar: Boolean = false,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tribute)
        applySystemBars()
        findViewById<View>(R.id.tribute_back).setOnClickListener { finish() }
        addEntry(
            findViewById(R.id.tribute_developer_container),
            Entry(
                R.string.tribute_developer_name,
                R.string.tribute_developer_label,
                R.string.tribute_developer_description,
                "https://github.com/KEJIYUNB",
                avatar = true,
            ),
        )
        val projects = findViewById<LinearLayout>(R.id.tribute_projects_container)
        val entries = listOf(
            Entry(R.string.tribute_api_title, R.string.tribute_api_author,
                R.string.tribute_api_description, "https://github.com/libxposed/api"),
            Entry(R.string.tribute_service_title, R.string.tribute_api_author,
                R.string.tribute_service_description, "https://github.com/libxposed/service"),
            Entry(R.string.tribute_dexkit_title, R.string.tribute_dexkit_author,
                R.string.tribute_dexkit_description, "https://github.com/LuckyPray/DexKit"),
            Entry(R.string.tribute_imgui_title, R.string.tribute_imgui_author,
                R.string.tribute_imgui_description, "https://github.com/ocornut/imgui"),
            Entry(R.string.tribute_glass_title, R.string.tribute_glass_author,
                R.string.tribute_glass_description, "https://github.com/Kyant0/AndroidLiquidGlass"),
        )
        entries.forEachIndexed { index, entry ->
            if (index > 0) {
                projects.addView(View(this).apply {
                    setBackgroundResource(R.drawable.bg_section_rule)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1),
                    ).apply { marginStart = dp(68); marginEnd = dp(12) }
                })
            }
            addEntry(projects, entry)
        }
    }

    private fun addEntry(parent: LinearLayout, entry: Entry) {
        parent.clipToOutline = true
        val row = layoutInflater.inflate(R.layout.item_tribute, parent, false)
        val title = getString(entry.title)
        val author = getString(entry.author)
        val description = getString(entry.description)
        row.findViewById<TextView>(R.id.tribute_item_title).text = title
        row.findViewById<TextView>(R.id.tribute_item_author).text = author
        row.findViewById<TextView>(R.id.tribute_item_description).text = description
        if (entry.avatar) {
            row.findViewById<ImageView>(R.id.tribute_item_icon).apply {
                setImageResource(R.drawable.tribute_developer_avatar)
                background = null
                setPadding(0, 0, 0, 0)
            }
        }
        row.contentDescription = getString(
            R.string.tribute_open_link, "$title，$author，$description",
        )
        row.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
        row.setOnClickListener { openBrowser(entry.url) }
        parent.addView(row)
    }

    @Suppress("DEPRECATION")
    private fun openBrowser(url: String) {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val browsers = packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .filter { it != packageName }
            .distinct()
        val target = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            val preferred = packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.takeIf { it in browsers }
            when {
                preferred != null -> startActivity(Intent(target).setPackage(preferred))
                browsers.size == 1 -> startActivity(Intent(target).setPackage(browsers.single()))
                browsers.isNotEmpty() -> {
                    val choices = browsers.map { Intent(target).setPackage(it) }
                    val chooser = Intent.createChooser(choices.first(), getString(R.string.tribute_browser_chooser))
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, choices.drop(1).toTypedArray())
                    startActivity(chooser)
                }
                else -> showBrowserUnavailable()
            }
        } catch (_: Exception) {
            showBrowserUnavailable()
        }
    }

    private fun showBrowserUnavailable() {
        Toast.makeText(this, R.string.tribute_browser_unavailable, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun applySystemBars() {
        val root = findViewById<View>(R.id.tribute_root)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = getColor(R.color.app_bg)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
            window.insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        } else {
            @Suppress("DEPRECATION")
            run {
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                root.setOnApplyWindowInsetsListener { view, insets ->
                    view.setPadding(
                        insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
                    )
                    insets
                }
            }
        }
        root.requestApplyInsets()
    }
}
