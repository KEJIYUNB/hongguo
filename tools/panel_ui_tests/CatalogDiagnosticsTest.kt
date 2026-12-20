package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.View
import com.dragon.read.component.shortvideo.impl.bottombar.view.BottomRelateSeriesView
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
class CatalogDiagnosticsTest {
    @Before fun reset() {
        Hooks.gPkg = "com.phoenix.read"
        LogUtil.records.clear()
        Hooks.gUiHiddenTargets.clear()
        Hooks.gSavedViewStates.clear()
    }

    private fun call(module: MainHook, method: Method, owner: Any, args: List<Any?>, action: () -> Any?): Any? {
        return module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = args
            override fun proceed() = action()
        })
    }

    @Test fun bothEditionsKeepNativeBindResultAndVisibility() {
        for (oversea in listOf(false, true)) {
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            val view = BottomRelateSeriesView(activity)
            activity.setContentView(view)
            val module = MainHook()
            CatalogDiagnostics.install(module, javaClass.classLoader)
            val method = if (oversea) view.javaClass.getDeclaredMethod("d", aq4.b::class.java)
                else view.javaClass.getDeclaredMethod("d", y15.b::class.java)
            var calls = 0
            val token = Any()
            for (visibility in listOf(View.GONE, View.VISIBLE, View.INVISIBLE)) {
                val result = call(module, method, view, listOf(if (oversea) aq4.b() else y15.b())) {
                    calls++
                    view.visibility = visibility
                    token
                }
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertSame(token, result)
                assertEquals(visibility, view.visibility)
            }
            assertEquals(3, calls)
            assertTrue(LogUtil.records.any { it.startsWith("全集入口绑定诊断") })
            activity.finish()
        }
    }

    @Test fun nativeHideReasonKeepsOriginalCallAndVideoIdentity() {
        val module = MainHook()
        CatalogDiagnostics.install(module, javaClass.classLoader)
        val owner = com.dragon.read.component.shortvideo.impl.inject.view.w0()
        val method = owner.javaClass.getDeclaredMethod("W0", String::class.java)
        var calls = 0
        call(module, method, owner, listOf("ab_off")) { calls++; null }
        assertEquals(1, calls)
        assertFalse(LogUtil.records.any { it.contains("reason=ab_off") })
        calls = 0
        call(module, method, owner, listOf("hide:missing_detail_model")) { calls++; null }
        assertEquals(1, calls)
        assertTrue(LogUtil.records.any { it.contains("reason=hide:missing_detail_model") &&
            it.contains("series=catalog-series") && it.contains("vid=catalog-vid") })
    }

    @Test fun repeatedIdenticalBindDoesNotFloodLog() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = BottomRelateSeriesView(activity)
        activity.setContentView(view)
        val module = MainHook()
        CatalogDiagnostics.install(module, javaClass.classLoader)
        val method = view.javaClass.getDeclaredMethod("d", y15.b::class.java)
        repeat(5) {
            call(module, method, view, listOf(y15.b())) { null }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals(1, LogUtil.records.count { it.startsWith("全集入口绑定诊断") })
        activity.finish()
    }

    @Test fun reusedViewDoesNotReportOldVideoAsNewBinding() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = BottomRelateSeriesView(activity)
        activity.setContentView(view)
        val module = MainHook()
        CatalogDiagnostics.install(module, javaClass.classLoader)
        val method = view.javaClass.getDeclaredMethod("d", y15.b::class.java)
        view.snapshot = "vid=old"
        call(module, method, view, listOf(y15.b())) { null }
        view.snapshot = "vid=new"
        call(module, method, view, listOf(y15.b())) { null }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val lines = LogUtil.records.filter { it.startsWith("全集入口绑定诊断") }
        assertEquals(1, lines.size)
        assertTrue(lines.single().contains("vid=new"))
        activity.finish()
    }
}
