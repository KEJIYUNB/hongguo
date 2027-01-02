package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class MineBannerHideTest {
    private fun method(): Method = Class.forName("com.dragon.read.kmp.mine.page.ui.KmpMineLargeBannerKt")
        .declaredMethods.single { it.name == "a" }

    private fun state(visible: Boolean = true): qc6.c = qc6.c(2.toShort(), listOf("周末追剧社"), visible)

    private fun run(module: MainHook, method: Method, source: Any, composer: Any?): Any? {
        val args = arrayOfNulls<Any?>(9)
        args[0] = source
        args[6] = composer
        var seen: Array<Any?>? = null
        val chain = object : XposedInterface.Chain {
            override val thisObject: Any = source
            override val args: List<Any?> = args.toList()
            override fun proceed(): Any? { seen = args; return "proceed" }
            override fun proceed(args: Array<Any?>): Any? { seen = args; return "proceed" }
        }
        module.hooks.getValue(method).intercept(chain)
        return seen!![0]
    }

    @Test fun enabledReplacesOnlyTheVisibleFlagAndRestoresWhenOff() {
        val module = MainHook()
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, false)
        MineBannerHide.install(module, javaClass.classLoader)
        val method = method()
        assertTrue(module.hooks.containsKey(method))
        val source = state()
        assertSame(source, run(module, method, source, null))
        MineBannerHide.setEnabled(null, true)
        val replaced = run(module, method, source, null)
        assertNotSame(source, replaced)
        val copy = replaced as qc6.c
        assertFalse(copy.c)
        assertEquals(source.a, copy.a)
        assertEquals(source.b, copy.b)
        assertFalse(source.c == false)
        MineBannerHide.setEnabled(null, false)
        assertSame(source, run(module, method, source, null))
        Hooks.gMasterOn = false
        MineBannerHide.setEnabled(null, true)
        assertSame(source, run(module, method, source, null))
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, false)
    }

    @Test fun alreadyHiddenBannerIsPassedThroughUntouched() {
        val module = MainHook()
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, true)
        MineBannerHide.install(module, javaClass.classLoader)
        val source = state(visible = false)
        assertSame(source, run(module, method(), source, null))
        MineBannerHide.setEnabled(null, false)
    }

    private class BlockingLoader(parent: ClassLoader) : ClassLoader(parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name == "com.dragon.read.kmp.mine.page.ui.KmpMineLargeBannerKt") throw ClassNotFoundException(name)
            return super.loadClass(name, resolve)
        }
    }

    private fun itemMethod(): Method = Class.forName("com.dragon.read.kmp.mine.page.ui.KmpMineBannerItemKt")
        .declaredMethods.single { it.name == "a" }

    private fun runItem(module: MainHook, method: Method, items: List<Any>, composer: Any?): Array<Any?> {
        val args = arrayOfNulls<Any?>(10)
        args[0] = items
        args[2] = 0f
        args[3] = false
        args[7] = composer
        args[8] = 0
        args[9] = 0
        var seen: Array<Any?>? = null
        val chain = object : XposedInterface.Chain {
            override val thisObject: Any = Unit
            override val args: List<Any?> = args.toList()
            override fun proceed(): Any? { seen = args; return "proceed" }
            override fun proceed(args: Array<Any?>): Any? { seen = args; return "proceed" }
        }
        module.hooks.getValue(method).intercept(chain)
        return seen!!
    }

    @Test fun missingLargeBannerFallsBackToBannerItemComposable() {
        val module = MainHook()
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, false)
        MineBannerHide.install(module, BlockingLoader(javaClass.classLoader))
        val method = itemMethod()
        assertTrue(module.hooks.containsKey(method))
        val items = listOf<Any>("年度报告")
        val offArgs = runItem(module, method, items, null)
        assertSame(items, offArgs[0])
        assertEquals(0, offArgs[8])
        MineBannerHide.setEnabled(null, true)
        val onArgs = runItem(module, method, items, null)
        assertEquals(0, (onArgs[0] as List<*>).size)
        assertEquals(1, (onArgs[8] as Int) and 1)
        MineBannerHide.setEnabled(null, false)
        assertSame(items, runItem(module, method, items, null)[0])
        Hooks.gMasterOn = false
        MineBannerHide.setEnabled(null, true)
        assertSame(items, runItem(module, method, items, null)[0])
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, false)
    }

    @Test fun bannerItemComposerScopeInvalidatesOnRefresh() {
        val module = MainHook()
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, true)
        MineBannerHide.install(module, BlockingLoader(javaClass.classLoader))
        val scope = object : androidx.compose.runtime.d1 { var hits = 0; override fun invalidate() { hits++ } }
        val composer = object : androidx.compose.runtime.l { override fun scope(): androidx.compose.runtime.d1 = scope }
        runItem(module, itemMethod(), listOf<Any>("年度报告"), composer)
        MineBannerHide.refresh()
        assertEquals(1, scope.hits)
        MineBannerHide.setEnabled(null, false)
    }

    @Test fun rememberedComposerScopeInvalidatesOnRefresh() {
        val module = MainHook()
        Hooks.gMasterOn = true
        MineBannerHide.setEnabled(null, true)
        MineBannerHide.install(module, javaClass.classLoader)
        val scope = object : androidx.compose.runtime.d1 { var hits = 0; override fun invalidate() { hits++ } }
        val composer = object : androidx.compose.runtime.l { override fun scope(): androidx.compose.runtime.d1 = scope }
        run(module, method(), state(), composer)
        MineBannerHide.refresh()
        assertEquals(1, scope.hits)
        MineBannerHide.setEnabled(null, false)
    }
}
