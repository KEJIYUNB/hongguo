package xyz.kejiyu.hongguo

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArrayList

object XposedStatus {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Volatile private var initialized = false
    @Volatile private var service: XposedService? = null

    val isActive: Boolean get() = service != null

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        try {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(boundService: XposedService) {
                    service = boundService
                    notifyChanged()
                }

                override fun onServiceDied(deadService: XposedService) {
                    if (service === deadService) {
                        service = null
                        notifyChanged()
                    }
                }
            })
        } catch (t: Throwable) {
            LogUtil.warn("Xposed 状态监听未接入: ${t.javaClass.simpleName}")
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
        mainHandler.post { listener.invoke() }
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        mainHandler.post { listeners.forEach { it.invoke() } }
    }
}
