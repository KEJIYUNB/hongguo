package xyz.kejiyu.hongguo

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Method

class MainHook {
    val handlers=LinkedHashMap<Constructor<*>,XposedInterface.Hooker>()
    val methodHandlers=LinkedHashMap<Method,XposedInterface.Hooker>()
    fun hook(method:Method)=MethodBuilder(method)
    fun hook(ctor:Constructor<*>)=Builder(ctor)
    inner class MethodBuilder(private val method:Method) {
        fun setId(value:String)=this
        fun setExceptionMode(value:XposedInterface.ExceptionMode)=this
        fun intercept(hooker:XposedInterface.Hooker) { methodHandlers[method]=hooker }
    }
    inner class Builder(private val ctor:Constructor<*>) {
        fun setId(value:String)=this
        fun setExceptionMode(value:XposedInterface.ExceptionMode)=this
        fun intercept(hooker:XposedInterface.Hooker) { handlers[ctor]=hooker }
    }
}
