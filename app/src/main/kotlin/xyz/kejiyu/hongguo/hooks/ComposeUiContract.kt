package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object ComposeUiContract {
    private const val RUNTIME = "androidx.compose.runtime."

    fun isState(type: Class<*>): Boolean = type.name == RUNTIME + "State" ||
        type.isInterface && type.name.startsWith(RUNTIME) && type.methods.singleOrNull()?.let {
            it.name == "getValue" && it.parameterCount == 0 && it.returnType == Any::class.java
        } == true

    fun isMutableState(type: Class<*>): Boolean {
        if (!type.name.startsWith(RUNTIME)) return false
        return type.methods.any { it.name == "getValue" && it.parameterCount == 0 && it.returnType == Any::class.java } &&
            type.methods.any { it.name == "setValue" && it.parameterTypes.singleOrNull() == Any::class.java && it.returnType == Void.TYPE }
    }

    fun scopeGetter(type: Class<*>): Method? {
        if (!type.isInterface || !type.name.startsWith(RUNTIME)) return null
        return type.methods.singleOrNull { getter ->
            getter.parameterCount == 0 && !Modifier.isStatic(getter.modifiers) && getter.returnType.name.startsWith(RUNTIME) &&
                getter.returnType.methods.any { it.name == "invalidate" && it.parameterCount == 0 && it.returnType == Void.TYPE }
        }
    }
}
