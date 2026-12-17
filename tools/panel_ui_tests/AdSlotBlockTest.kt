package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import xyz.kejiyu.hongguo.MainHook
import com.dragon.read.ad.openingscreenad.OpeningScreenADActivity
import com.dragon.read.ad.dark.ui.AdLandingActivity
import com.dragon.read.ad.immersive.ImmersiveActivity

open class AdSlotFixtureActivity : Activity() {
    val events = ArrayList<String>()
    var receivedState: Bundle? = null
    var initialized = false
    var failFinish = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        events.add("create")
        receivedState = state
        initialized = true
    }

    override fun finish() {
        events.add("finish")
        if (failFinish) throw IllegalStateException("finish failed")
        super.finish()
    }

    override fun onDestroy() {
        check(initialized)
        events.add("destroy")
        super.onDestroy()
    }

    fun dispatchCreate(state: Bundle?, original: () -> Unit) {
        val method = javaClass.getDeclaredMethod("onCreate", Bundle::class.java)
        val hook = module.hooks[method]
        if (hook == null) {
            original()
            return
        }
        hook.intercept(object : XposedInterface.Chain {
            override val thisObject: Any = this@AdSlotFixtureActivity
            override val args: List<Any?> = listOf(state)
            override fun proceed(): Any? { original(); return null }
            override fun proceed(args: Array<Any?>): Any? = proceed()
        })
    }

    companion object {
        lateinit var module: MainHook
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AdSlotBlockTest {
    @Before fun setup() {
        val context = RuntimeEnvironment.getApplication() as Context
        Hooks.gMasterOn = true
        Hooks.gPrefs = context.getSharedPreferences("ad-slot-test", 0).apply { edit().clear().commit() }
        AdSlotFixtureActivity.module = MainHook().also { AdSlotBlock.install(it, javaClass.classLoader!!) }
    }

    @After fun cleanup() {
        Hooks.gPrefs = null
        Hooks.gMasterOn = false
    }

    private fun <T : AdSlotFixtureActivity> blocked(type: Class<T>) {
        val controller = Robolectric.buildActivity(type).create()
        val activity = controller.get()
        assertTrue(activity.isFinishing)
        assertEquals(listOf("create", "finish"), activity.events)
        controller.destroy()
        assertEquals(listOf("create", "finish", "destroy"), activity.events)
    }

    @Test fun splashCreatesBeforeFinishingAndDestroysSafely() = blocked(OpeningScreenADActivity::class.java)
    @Test fun landingCreatesBeforeFinishingAndDestroysSafely() = blocked(AdLandingActivity::class.java)
    @Test fun immersiveCreatesBeforeFinishingAndDestroysSafely() = blocked(ImmersiveActivity::class.java)

    @Test fun masterOffPreservesNormalLifecycle() {
        Hooks.gMasterOn = false
        val controller = Robolectric.buildActivity(OpeningScreenADActivity::class.java).create().start().resume()
        assertFalse(controller.get().isFinishing)
        assertEquals(listOf("create"), controller.get().events)
        controller.pause().stop().destroy()
    }

    @Test fun splashSwitchOffPreservesNormalLifecycle() {
        Hooks.gPrefs!!.edit().putBoolean(AdSlotBlock.pref(AdSlotBlock.SPLASH), false).commit()
        val controller = Robolectric.buildActivity(OpeningScreenADActivity::class.java).create().start().resume()
        assertFalse(controller.get().isFinishing)
        assertEquals(listOf("create"), controller.get().events)
        controller.pause().stop().destroy()
    }

    @Test fun restoredStateReachesOriginalCreate() {
        val state = Bundle().apply { putString("restored", "background") }
        val controller = Robolectric.buildActivity(OpeningScreenADActivity::class.java).create(state)
        assertSame(state, controller.get().receivedState)
        assertTrue(controller.get().isFinishing)
        controller.destroy()
    }

    @Test fun finishFailureStillCompletesCreateExactlyOnce() {
        val controller = Robolectric.buildActivity(OpeningScreenADActivity::class.java)
        controller.get().failFinish = true
        controller.create()
        assertTrue(controller.get().initialized)
        assertEquals(listOf("create", "finish"), controller.get().events)
        controller.destroy()
    }

    @Test fun reentryCreatesEachNewActivityBeforeFinishing() {
        repeat(3) { blocked(OpeningScreenADActivity::class.java) }
    }
}
