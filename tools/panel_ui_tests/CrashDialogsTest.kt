package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.nio.file.Files
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import xyz.kejiyu.hongguo.HostCrashStore
import xyz.kejiyu.hongguo.SmoothDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CrashDialogsTest {
    private lateinit var controller: org.robolectric.android.controller.ActivityController<Activity>
    private lateinit var activity: Activity
    private lateinit var directory: File
    private val dialogs = ArrayList<SmoothDialog>()
    private lateinit var original: Configuration

    @Before fun setup() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        activity = controller.get()
        directory = Files.createTempDirectory("crash-dialog-ui").toFile()
        original = Configuration(activity.resources.configuration)
    }

    @After fun cleanup() {
        dialogs.forEach { it.dismiss() }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        activity.resources.updateConfiguration(original, activity.resources.displayMetrics)
        controller.pause().stop().destroy()
        directory.deleteRecursively()
    }

    private fun track(dialog: SmoothDialog) = dialog.also { dialogs.add(it) }
    private fun views(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()
    private fun root(dialog: SmoothDialog, notice: Boolean = false): LinearLayout =
        dialog.window!!.decorView.findViewWithTag(if (notice) "KEJIYU_CRASH_NOTICE" else "KEJIYU_CRASH_CONFIRM")
    private fun texts(dialog: SmoothDialog) = views(dialog.window!!.decorView).filterIsInstance<TextView>()
    private fun measure(view: View, width: Int, maxHeight: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }
    private fun reports(count: Int = 1): List<HostCrashStore.Report> = (1..count).map { index ->
        HostCrashStore.Report(File(directory, "$index.pending"), File(directory,
            "crash_1796450345_非常长的文件名称_abcdefghijklmnopqrstuvwxyz_abcdefghijklmnopqrstuvwxyz_$index.txt"),
            "java.lang.IllegalStateException: 测试摘要 $index\n完整说明仍然保留")
    }

    @Test fun confirmationUsesSharedThemeAndExplicitSeparateActions() {
        var confirmed = 0
        var dismissed = 0
        val dialog = track(CrashDialogs.confirmation(activity, { dismissed++ }, { confirmed++ }))
        val root = root(dialog)
        assertNotNull(root.background)
        assertTrue(root.clipToOutline)
        assertEquals("确认测试闪退？", dialog.findViewById<TextView>(android.R.id.title).text.toString())
        assertTrue(dialog.findViewById<TextView>(android.R.id.title).isAccessibilityHeading)
        assertEquals("取消", dialog.findViewById<Button>(android.R.id.button2).text.toString())
        assertEquals("确认闪退一次", dialog.findViewById<Button>(android.R.id.button1).text.toString())
        val text = texts(dialog).joinToString("\n") { it.text }
        for (required in listOf("没事不要开启", "1.5 秒", "自动关闭", "不会循环闪退", "不代表自然故障", "关闭测试开关")) {
            assertTrue(required, text.contains(required))
        }
        assertEquals(0, confirmed)
        assertEquals(0, dismissed)
    }

    @Test fun cancelAndBackDismissDoNotConfirmTest() {
        var confirmed = 0
        var dismissed = 0
        val cancel = track(CrashDialogs.confirmation(activity, { dismissed++ }, { confirmed++ }))
        cancel.findViewById<Button>(android.R.id.button2).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertFalse(cancel.isShowing)
        val back = track(CrashDialogs.confirmation(activity, { dismissed++ }, { confirmed++ }))
        back.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertFalse(back.isShowing)
        assertEquals(0, confirmed)
        assertEquals(2, dismissed)
    }

    @Test fun confirmIsSingleUseDuringDismissAnimation() {
        var confirmed = 0
        val dialog = track(CrashDialogs.confirmation(activity, {}, { confirmed++ }))
        val button = dialog.findViewById<Button>(android.R.id.button1)
        button.performClick()
        button.performClick()
        assertEquals(1, confirmed)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertFalse(dialog.isShowing)
    }

    @Test fun reportCardsPreserveEverySummaryAndSelectablePathWithoutTruncation() {
        val reports = reports(4)
        val dialog = track(CrashDialogs.reports(activity, reports, { true }, {}))
        val texts = texts(dialog)
        val paths = texts.filter { it.tag == "KEJIYU_CRASH_PATH" }
        assertEquals(reports.map { it.file.absolutePath }, paths.map { it.text.toString() })
        assertTrue(paths.all { it.isTextSelectable && it.ellipsize == null && it.typeface == Typeface.MONOSPACE })
        assertEquals(reports.map { it.summary }, texts.filter { it.tag == "KEJIYU_CRASH_SUMMARY" }.map { it.text.toString() })
        assertTrue(texts.any { it.text.toString() == "已保存 4 份完整堆栈" })
        assertTrue(texts.any { it.text.contains("不删除堆栈文件") })
    }

    @Test fun copySuccessAcknowledgesOnlyAfterCopyAndDismisses() {
        val calls = ArrayList<String>()
        val dialog = track(CrashDialogs.reports(activity, reports(), { calls.add("copy"); true }, { calls.add("ack") }))
        dialog.findViewById<Button>(android.R.id.button1).performClick()
        assertEquals(listOf("copy", "ack"), calls)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertFalse(dialog.isShowing)
    }

    @Test fun copyFailureKeepsDialogAndDoesNotAcknowledge() {
        var acknowledged = 0
        var copied = 0
        val dialog = track(CrashDialogs.reports(activity, reports(), { copied++; false }, { acknowledged++ }))
        dialog.findViewById<Button>(android.R.id.button1).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertTrue(dialog.isShowing)
        assertEquals(1, copied)
        assertEquals(0, acknowledged)
        dialog.findViewById<Button>(android.R.id.button2).performClick()
        assertEquals(1, acknowledged)
    }

    @Test fun returningFromReportDoesNotAcknowledgeOrCopy() {
        var actions = 0
        val dialog = track(CrashDialogs.reports(activity, reports(), { actions++; true }, { actions++ }))
        dialog.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        assertEquals(0, actions)
        assertFalse(dialog.isShowing)
    }

    @Test fun privateStorageWarningAppearsOnlyForPrivateFiles() {
        val external = track(CrashDialogs.reports(activity, reports(), { true }, {}))
        assertFalse(texts(external).any { it.text.contains("root 权限") })
        val entry = HostCrashStore.Report(File(directory, "private.pending"),
            File("/data/user/0/com.phoenix.read/files/K_红果logs/crash/private.txt"), "private report")
        val privateDialog = track(CrashDialogs.reports(activity, listOf(entry), { true }, {}))
        assertTrue(texts(privateDialog).any { it.text.contains("root 权限") })
        assertTrue(texts(privateDialog).any { it.text.contains("外部目录不可写") })
    }

    @Test fun compactScreenAndLargeFontStackButtonsAndKeepBodyScrollable() {
        val config = Configuration(activity.resources.configuration).apply { fontScale = 1.6f }
        activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
        val dialog = track(CrashDialogs.reports(activity, reports(8), { true }, {}))
        val root = root(dialog, true)
        measure(root, 320, 568)
        val primary = dialog.findViewById<Button>(android.R.id.button1)
        val secondary = dialog.findViewById<Button>(android.R.id.button2)
        assertEquals(LinearLayout.VERTICAL, (primary.parent as LinearLayout).orientation)
        assertTrue(primary.height >= 48)
        assertTrue(secondary.height >= 48)
        val scroll = root.findViewWithTag<ScrollView>("KEJIYU_CRASH_SCROLL")
        assertTrue(scroll.height > 0)
        assertTrue(scroll.bottom <= (primary.parent as View).top)
        scroll.scrollTo(0, Int.MAX_VALUE)
        assertTrue("scrollable content=${scroll.getChildAt(0).height}, viewport=${scroll.height}, scroll=${scroll.scrollY}", scroll.scrollY > 0)
        assertEquals(8, texts(dialog).count { it.tag == "KEJIYU_CRASH_PATH" })
    }

    @Test fun landscapeSmallAndTabletHeightsKeepActionsOutsideScroll() {
        for ((width, height) in listOf(320 to 568, 480 to 280, 480 to 960)) {
            val dialog = track(CrashDialogs.reports(activity, reports(6), { true }, {}))
            val root = root(dialog, true)
            measure(root, width, height)
            val scroll = root.findViewWithTag<ScrollView>("KEJIYU_CRASH_SCROLL")
            val primary = dialog.findViewById<Button>(android.R.id.button1)
            assertTrue(scroll.height > 0)
            assertTrue(root.height <= height)
            assertTrue(scroll.bottom <= (primary.parent as View).top)
            assertTrue(primary.height >= 48)
            scroll.scrollTo(0, Int.MAX_VALUE)
            assertTrue("scrollable content=${scroll.getChildAt(0).height}, viewport=${scroll.height}, scroll=${scroll.scrollY}", scroll.scrollY > 0)
        }
    }

    @Test fun lightAndDarkDialogsHaveReadableActionContrastAndRenderIcons() {
        fun luminance(color: Int): Double {
            fun channel(value: Int): Double {
                val c = value / 255.0
                return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color)) + 0.0722 * channel(Color.blue(color))
        }
        for (mode in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val config = Configuration(activity.resources.configuration).apply { uiMode = uiMode and 0x30.inv() or mode }
            activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
            for (notice in listOf(false, true)) {
                val dialog = track(if (notice) CrashDialogs.reports(activity, reports(), { true }, {})
                    else CrashDialogs.confirmation(activity, {}, {}))
                val root = root(dialog, notice)
                measure(root, 360, 640)
                val bitmap = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(bitmap))
                val button = dialog.findViewById<Button>(android.R.id.button1)
                val background = button.background as android.graphics.drawable.RippleDrawable
                val solid = background.getDrawable(0) as android.graphics.drawable.GradientDrawable
                val a = luminance(button.currentTextColor)
                val b = luminance(solid.color!!.defaultColor)
                assertTrue("contrast must be at least 4.5", (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05) >= 4.5)
                assertTrue(button.isFocusable)
                bitmap.recycle()
            }
        }
    }
}
