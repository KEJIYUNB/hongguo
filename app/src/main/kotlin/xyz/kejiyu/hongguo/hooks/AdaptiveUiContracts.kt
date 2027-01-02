package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object AdaptiveUiContracts {
    private const val ENGINE = "com.ss.ttvideoengine.TTVideoEngine"
    private const val RESOLUTION = "com.ss.ttvideoengine.Resolution"

    fun isVideoEngine(type: Class<*>): Boolean {
        val methods = type.methods.toList()
        return methods.any { it.parameterCount == 0 && it.returnType.name == ENGINE } &&
            methods.any { it.parameterCount == 0 && it.returnType.name == RESOLUTION } &&
            methods.any { it.parameterCount == 0 && it.returnType.isArray && it.returnType.componentType.name == RESOLUTION }
    }

    fun matchesState(method: Method, name: String): Boolean = method.name == name &&
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
        !method.isBridge && !method.isSynthetic && method.returnType == Void.TYPE &&
        method.parameterCount == 2 && method.parameterTypes[1] == Integer.TYPE &&
        method.parameterTypes[0].isInterface && isVideoEngine(method.parameterTypes[0])

    fun stateMethod(holder: Class<*>): Method? = holder.declaredMethods.filter { method ->
        matchesState(method, method.name) && generateSequence(holder.superclass) { it.superclass }
            .takeWhile { it != Any::class.java }.any { parent -> parent.declaredMethods.any {
                it.name == method.name && it.returnType == Void.TYPE &&
                    it.parameterTypes.contentEquals(method.parameterTypes)
            } }
    }.singleOrNull()

    fun clearMethod(type: Class<*>, name: String? = null): Method? = type.declaredMethods.filter {
        (name == null || it.name == name) && !Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
            !it.isSynthetic && it.returnType == Void.TYPE && (it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE)) ||
                it.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE)))
    }.singleOrNull()

    fun preference(method: Method, mode: String): Boolean = !Modifier.isAbstract(method.modifiers) &&
        method.returnType.name == RESOLUTION && method.parameterTypes.contentEquals(arrayOf(String::class.java)) &&
        when (mode) {
            "instance" -> !Modifier.isStatic(method.modifiers)
            "static", "" -> Modifier.isStatic(method.modifiers)
            else -> false
        }

    fun qualityFinish(type: Class<*>, name: String): Method? = type.declaredMethods.filter {
        it.name == name && !Modifier.isAbstract(it.modifiers) && !it.isSynthetic &&
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(
                String::class.java, String::class.java, Integer.TYPE, Integer.TYPE,
            ))
    }.singleOrNull()

    fun qualityCreate(type: Class<*>, finish: Method?): Method? {
        if (finish == null || finish.declaringClass != type) return null
        return type.declaredMethods.filter {
            !Modifier.isAbstract(it.modifiers) && !it.isSynthetic && it.returnType == Void.TYPE &&
                Modifier.isStatic(it.modifiers) == Modifier.isStatic(finish.modifiers) &&
                it.parameterTypes.contentEquals(arrayOf(Integer.TYPE))
        }.singleOrNull()
    }

    fun progressBase(candidates: List<Class<*>>, fieldTypes: List<Class<*>>): Class<*>? {
        val used = candidates.distinct().filter { candidate -> fieldTypes.any { candidate.isAssignableFrom(it) } }
        val mostSpecific = used.filter { candidate -> used.none { other -> candidate != other && candidate.isAssignableFrom(other) } }
        return mostSpecific.singleOrNull()
    }

    fun mayReusePartial(savedProblems: List<String>, currentProblems: List<String>): Boolean =
        savedProblems.isNotEmpty() && savedProblems.toSet().containsAll(currentProblems)
}
