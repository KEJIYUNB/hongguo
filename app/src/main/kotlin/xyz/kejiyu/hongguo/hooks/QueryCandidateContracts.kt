package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object QueryCandidateContracts {
    fun speedController(types: List<Class<*>>): Class<*>? = types.distinct().filter { type ->
        type.declaredFields.any { !Modifier.isStatic(it.modifiers) && it.type.name == DexMethodContracts.SOURCE_CLASS } &&
            type.declaredMethods.any { DexMethodContracts.matches("speedControllerScopeMethod", it) } &&
            type.declaredMethods.any { DexMethodContracts.matches("speedControllerCommitMethod", it) }
    }.singleOrNull()

    fun pairAction(type: Class<*>): Method? = type.declaredMethods.filter {
        !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
            it.returnType == Void.TYPE && it.parameterTypes.map { p -> p.name } == listOf("kotlin.Pair")
    }.singleOrNull()

    fun qualityTextField(type: Class<*>, isTextView: (Class<*>) -> Boolean): Field? = type.declaredFields.filter {
        !Modifier.isStatic(it.modifiers) && isTextView(it.type)
    }.singleOrNull()

    fun homeMaskMethod(methods: List<Method>, anchored: (Method) -> Boolean, setsVisibility: (Method) -> Boolean): Method? {
        val candidates = methods.filter {
            !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) && it.returnType == Void.TYPE &&
                it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) && setsVisibility(it)
        }
        val anchors = candidates.filter(anchored)
        return (if (anchors.isNotEmpty()) anchors else candidates).singleOrNull()
    }

    fun seriesRefreshMethod(owner: Class<*>, methods: List<Method>, anchored: (Method) -> Boolean,
        setsVisibility: (Method) -> Boolean, updatesSystemUi: (Method) -> Boolean): Method? {
        val candidates = methods.filter {
            it.declaringClass == owner && !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE))
        }
        val masks = candidates.filter { anchored(it) && setsVisibility(it) }
        return if (masks.isNotEmpty()) masks.singleOrNull() else candidates.filter(updatesSystemUi).singleOrNull()
    }

    fun homeMaskField(type: Class<*>, used: Set<String>, isView: (Class<*>) -> Boolean): Field? =
        generateSequence(type) { it.superclass }.takeWhile { it != Any::class.java }.flatMap { it.declaredFields.asSequence() }
            .filter { !Modifier.isStatic(it.modifiers) && it.name in used && isView(it.type) }.toList().singleOrNull()

    fun directGetter(method: Method, adapter: Class<*>, readsAdapterField: Boolean, createsAdapter: Boolean): Boolean =
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
            method.parameterCount == 0 && adapter.isAssignableFrom(method.returnType) &&
            readsAdapterField && !createsAdapter
}
