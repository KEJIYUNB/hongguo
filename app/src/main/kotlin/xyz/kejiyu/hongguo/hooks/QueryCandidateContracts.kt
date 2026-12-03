package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object QueryCandidateContracts {
    fun pairAction(type: Class<*>): Method? = type.declaredMethods.filter {
        !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
            it.returnType == Void.TYPE && it.parameterTypes.map { p -> p.name } == listOf("kotlin.Pair")
    }.singleOrNull()

    fun qualityTextField(type: Class<*>, isTextView: (Class<*>) -> Boolean): Field? = type.declaredFields.filter {
        !Modifier.isStatic(it.modifiers) && isTextView(it.type)
    }.singleOrNull()

    fun directGetter(method: Method, adapter: Class<*>, readsAdapterField: Boolean, createsAdapter: Boolean): Boolean =
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
            method.parameterCount == 0 && adapter.isAssignableFrom(method.returnType) &&
            readsAdapterField && !createsAdapter
}
