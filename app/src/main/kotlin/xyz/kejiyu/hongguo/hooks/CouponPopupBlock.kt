package xyz.kejiyu.hongguo.hooks

import android.content.Context
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object CouponPopupBlock {
    const val PREF = "coupon_popup_block"
    private const val RECEIVER = "com.dragon.read.component.biz.impl.ui.CouponPopReceiver"

    private fun preferences() = Hooks.gPrefs ?: runCatching {
        val context = Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication")
            .invoke(null) as? Context
        context?.getSharedPreferences("kejiyu", Context.MODE_PRIVATE)
    }.getOrNull()

    fun value(): Boolean = preferences()?.getBoolean(PREF, false) ?: false

    internal fun active(): Boolean {
        val prefs = preferences() ?: return false
        return prefs.getBoolean("master_on", true) && prefs.getBoolean(PREF, false)
    }

    internal fun installReceiver(module: MainHook, owner: Class<*>) {
        val accepts = owner.declaredMethods.single {
            !Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(arrayOf(String::class.java))
        }
        val receive = owner.declaredMethods.single {
            val p = it.parameterTypes
            !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE && p.size == 3 &&
                p[0] == String::class.java && p[1] == String::class.java && p[2].isInterface
        }
        val failure = receive.parameterTypes[2].getMethod("onFailed", String::class.java).apply { isAccessible = true }
        require(failure.returnType == Void.TYPE)
        module.hook(accepts).setId("couponPopupAccept")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                if (!active()) chain.proceed() else {
                    LogUtil.incr("couponPopupRejected")
                    false
                }
            })
        module.hook(receive).setId("couponPopupReceive")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                if (!active()) chain.proceed() else {
                    failure.invoke(chain.getArg(2), "module_coupon_popup_blocked")
                    LogUtil.incr("couponPopupQueuedRejected")
                    null
                }
            })
    }

    fun install(module: MainHook, loader: ClassLoader, pkg: String, process: String) {
        if (pkg != TargetNames.CN_PACKAGE || process != pkg) return
        runCatching {
            installReceiver(module, Class.forName(RECEIVER, false, loader))
            LogUtil.info("自动领券弹窗拦截已安装 | receiver=$RECEIVER | 默认关闭")
        }.onFailure { LogUtil.warn("自动领券弹窗拦截未安装 | ${it.javaClass.simpleName}: ${it.message}") }
    }
}
