package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object PullRefreshPolicy {
    fun blocks(master: Boolean, disabled: Boolean): Boolean = master && disabled

    fun methods(type: Class<*>, includeTouch: Boolean, includeNested: Boolean): List<Method> {
        val signatures = linkedMapOf(
            "onInterceptTouchEvent" to listOf("android.view.MotionEvent"),
        )
        if (includeTouch) signatures["onTouchEvent"] = listOf("android.view.MotionEvent")
        if (includeNested) signatures["onStartNestedScroll"] = listOf("android.view.View", "android.view.View", "int")
        return signatures.map { (name, parameters) ->
            type.declaredMethods.single { method ->
                method.name == name && method.returnType == Boolean::class.javaPrimitiveType &&
                    !Modifier.isStatic(method.modifiers) && method.parameterTypes.map { it.name } == parameters
            }
        }
    }
}
