package xyz.kejiyu.hongguo.hooks

import android.content.Context
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CouponPopupBlockTest {
    interface Completion { fun onFailed(reason: String) }
    class Receiver {
        fun accepts(name: String): Boolean = true
        fun receive(name: String, payload: String, completion: Completion) {}
        fun manualWallet(): Boolean = true
    }
    class InvalidReceiver {
        fun accepts(name: String): Boolean = true
    }
    private lateinit var module: MainHook
    private lateinit var receiver: Receiver

    @Before fun setup() {
        Hooks.gPrefs = RuntimeEnvironment.getApplication().getSharedPreferences("coupon-test", Context.MODE_PRIVATE)
        Hooks.gPrefs!!.edit().clear().commit()
        module = MainHook()
        receiver = Receiver()
        CouponPopupBlock.installReceiver(module, Receiver::class.java)
    }

    @After fun cleanup() {
        Hooks.gPrefs?.edit()?.clear()?.commit()
        Hooks.gPrefs = null
    }

    private fun invoke(method: Method, args: List<Any?>, original: () -> Any?): Any? =
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject: Any = receiver
            override val args: List<Any?> = args
            override fun proceed(): Any? = original()
            override fun proceed(args: Array<Any?>): Any? = original()
        })

    @Test fun defaultOffAndIndependentOfOtherAdPreferences() {
        assertFalse(CouponPopupBlock.value())
        assertFalse(CouponPopupBlock.active())
        Hooks.gPrefs!!.edit().putBoolean("ad_block", true).commit()
        assertFalse(CouponPopupBlock.active())
        Hooks.gPrefs!!.edit().putBoolean(CouponPopupBlock.PREF, true).putBoolean("ad_block", false).commit()
        assertTrue(CouponPopupBlock.active())
        Hooks.gPrefs!!.edit().putBoolean("master_on", false).commit()
        assertFalse(CouponPopupBlock.active())
    }

    @Test fun liveToggleRejectsAutomaticReceiverWithoutBlockingManualWallet() {
        val method = Receiver::class.java.getDeclaredMethod("accepts", String::class.java)
        var calls = 0
        fun run() = invoke(method, listOf("coupon")) { calls++; true }
        assertEquals(true, run())
        Hooks.gPrefs!!.edit().putBoolean(CouponPopupBlock.PREF, true).commit()
        assertEquals(false, run())
        assertEquals(1, calls)
        assertFalse(module.hooks.containsKey(Receiver::class.java.getDeclaredMethod("manualWallet")))
        Hooks.gPrefs!!.edit().putBoolean(CouponPopupBlock.PREF, false).commit()
        assertEquals(true, run())
        assertEquals(2, calls)
    }

    @Test fun queuedPopupCompletesFailureOnceInsteadOfStallingQueue() {
        Hooks.gPrefs!!.edit().putBoolean(CouponPopupBlock.PREF, true).commit()
        val failures = ArrayList<String>()
        val callback = object : Completion { override fun onFailed(reason: String) { failures.add(reason) } }
        val method = Receiver::class.java.getDeclaredMethod("receive", String::class.java, String::class.java, Completion::class.java)
        var original = 0
        val result = invoke(method, listOf("coupon", "payload", callback)) { original++; null }
        assertNull(result)
        assertEquals(0, original)
        assertEquals(listOf("module_coupon_popup_blocked"), failures)
        Hooks.gPrefs!!.edit().putBoolean("master_on", false).commit()
        invoke(method, listOf("coupon", "payload", callback)) { original++; null }
        assertEquals(1, original)
        assertEquals(1, failures.size)
    }

    @Test fun malformedContractInstallsNothing() {
        val empty = MainHook()
        val error = runCatching { CouponPopupBlock.installReceiver(empty, InvalidReceiver::class.java) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(empty.hooks.isEmpty())
    }
}
