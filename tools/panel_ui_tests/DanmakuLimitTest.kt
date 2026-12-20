package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Method
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config
import xyz.kejiyu.hongguo.MainHook
import com.dragon.community.kmp_video_danmaku.publish.a as Model

@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
class DanmakuLimitTest {
    private lateinit var module: MainHook
    private val getter = gx2.d1::class.java.getDeclaredMethod("k")
    private val constructor = Model::class.java.declaredConstructors.single()
    private val factory = rp2.a::class.java.getDeclaredMethod("a")

    @Before fun setup() {
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gMasterOn = true
        DanmakuLimit.enabled = true
        module = MainHook()
    }

    @After fun reset() { DanmakuLimit.enabled = true; Hooks.gMasterOn = false }

    private fun install(loader: ClassLoader = javaClass.classLoader) {
        DanmakuLimit.install(module, loader, Hooks.gPkg)
    }

    private fun call(member: Executable, original: () -> Any?): Any? {
        val hook = if (member is Method) module.hooks[member] else module.constructors[member as Constructor<*>]
        if (hook == null) return original()
        return hook.intercept(object : XposedInterface.Chain {
            override val thisObject: Any = Unit
            override val args: List<Any?> = emptyList()
            override fun proceed() = original()
            override fun proceed(args: Array<Any?>) = original()
        })
    }

    private fun maximum(native: Int = 30) = call(getter) { native } as Int
    private fun model() = call(constructor) { Model(maximum()) } as Model

    @Test fun cnPublisherAndInputFilterShareRaisedLimit() {
        install()
        val viewModel = model()
        assertEquals(10000, viewModel.g())
        assertEquals(10000, viewModel.b)
        val filter = android.text.InputFilter.LengthFilter(viewModel.b)
        val text = "中".repeat(80)
        assertNull(filter.filter(text, 0, text.length, android.text.SpannableString(""), 0, 0))
        assertEquals(30, maximum())
    }

    @Test fun masterAndFeatureOffKeepNativeLimitAndReopenRestoresIt() {
        install()
        assertEquals(10000, model().b)
        DanmakuLimit.enabled = false
        assertEquals(30, model().b)
        DanmakuLimit.enabled = true; Hooks.gMasterOn = false
        assertEquals(30, model().b)
    }

    @Test fun unrelatedReadersMinLengthAndLazyConfigurationRemainUntouched() {
        install()
        assertEquals(30, maximum())
        assertEquals(1, gx2.d1.l())
        assertEquals(30, gx2.d1.F.value)
        assertEquals(30, com.dragon.community.kmp.publish.ui.l3().b)
    }

    @Test fun exceptionAndNestedScopesAlwaysRestoreTheOuterState() {
        install()
        call(constructor) {
            assertEquals(10000, maximum())
            try { call(factory) { throw IllegalArgumentException("native failure") } }
            catch (_: IllegalArgumentException) {}
            assertEquals(10000, maximum())
            null
        }
        assertEquals(30, maximum())
        try { call(constructor) { throw IllegalStateException("native failure") } }
        catch (_: IllegalStateException) {}
        assertEquals(30, maximum())
    }

    @Test fun scopeDoesNotLeakIntoOtherThreads() {
        install()
        var other = 0
        call(constructor) {
            assertEquals(10000, maximum())
            Thread { other = maximum() }.also { it.start(); it.join() }
            null
        }
        assertEquals(30, other)
        assertEquals(30, maximum())
    }

    @Test fun largerNativeLimitIsNeverReducedAndErrorMessageUsesSameMaximum() {
        install()
        val text = call(factory) { com.dragon.community.kmp_video_danmaku.publish.k(maximum()) }
        assertEquals(10000, (text as com.dragon.community.kmp_video_danmaku.publish.k).maximum)
        call(constructor) { assertEquals(20000, maximum(20000)); null }
    }

    @Test fun inlineCallersAreDeoptimized() {
        install()
        assertTrue(module.deoptimized.contains(constructor))
        assertTrue(module.deoptimized.contains(factory))
    }

    @Test fun unknownVersionNeverHooksNewKmpGetter() {
        Hooks.gTargetVersionCode = 75118L
        install()
        assertFalse(module.hooks.containsKey(getter))
        assertTrue(module.constructors.isEmpty())
    }

    @Test fun overseas74332StillUsesItsOriginalGetter() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE; Hooks.gTargetVersionCode = 74332L
        install()
        assertFalse(module.hooks.containsKey(getter))
        val method = qo6.a::class.java.getDeclaredMethod("d")
        assertEquals(10000, call(method) { 30 })
        DanmakuLimit.enabled = false
        assertEquals(30, call(method) { 30 })
    }

    @Test fun partialRegistrationNeverRaisesTheLimit() {
        for (name in listOf("k", "a", Model::class.java.name)) {
            module = MainHook().apply { rejected.add(name) }
            install()
            assertEquals(30, model().b)
            assertEquals(30, maximum())
        }
    }

    @Test fun missingKmpContractAndRejectedRegistrationStayNative() {
        val loader = object : ClassLoader(javaClass.classLoader) {
            override fun loadClass(name: String, resolve: Boolean): Class<*> {
                if (name == "gx2.d1") throw ClassNotFoundException(name)
                return super.loadClass(name, resolve)
            }
        }
        install(loader)
        assertFalse(module.hooks.containsKey(getter))
        module.rejected.add("k"); install()
        assertEquals(30, model().b)
        assertEquals(30, maximum())
    }
}
