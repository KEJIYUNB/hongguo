package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object DexMethodContracts {
    const val SOURCE_CLASS = "com.dragon.read.component.shortvideo.api.controller.PlaybackSpeedChangeSource"

    private val parameters = mapOf(
        "speedControllerScopeMethod" to listOf(SOURCE_CLASS, "kotlin.jvm.functions.Function0"),
        "speedControllerCommitMethod" to listOf("int", SOURCE_CLASS),
        "feedTabLayoutMethod" to listOf("android.view.View"),
    )

    fun matches(key: String, method: Method): Boolean {
        val expected = parameters[key] ?: return false
        return !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
            method.returnType == Void.TYPE && method.parameterTypes.map { it.name } == expected
    }
}
