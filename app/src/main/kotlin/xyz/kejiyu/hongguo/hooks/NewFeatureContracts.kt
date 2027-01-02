package xyz.kejiyu.hongguo.hooks

import android.view.ViewGroup
import android.widget.TextView
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType

internal object NewFeatureContracts {
    fun element(type: Type?): Class<*>? = when (type) {
        is ParameterizedType -> element(type.actualTypeArguments.singleOrNull())
        is WildcardType -> element(type.upperBounds.singleOrNull())
        is Class<*> -> type
        else -> null
    }

    fun listGetter(type: Class<*>): Method? = type.methods.filter {
        it.parameterCount == 0 && List::class.java.isAssignableFrom(it.returnType) &&
            element(it.genericReturnType)?.let { item -> typeGetter(item) != null && textGetter(item) != null } == true
    }.singleOrNull()

    fun typeGetter(item: Class<*>): Method? = item.methods.filter {
        !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType.isEnum
    }.singleOrNull()

    fun textGetter(item: Class<*>): Method? = item.methods.filter {
        !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && TextView::class.java.isAssignableFrom(it.returnType)
    }.singleOrNull()

    fun rightBinding(type: Class<*>): Method? {
        val contracts = LinkedHashSet<Class<*>>()
        fun visit(owner: Class<*>) {
            if (!contracts.add(owner)) return
            owner.interfaces.forEach(::visit)
        }
        generateSequence(type) { it.superclass }.forEach { it.interfaces.forEach(::visit) }
        val contract = contracts.filter { owner ->
            owner.declaredMethods.any { it.name == "getView" && it.parameterCount == 0 && it.returnType == android.view.View::class.java } &&
                owner.declaredMethods.any { it.name == "release" && it.parameterCount == 0 && it.returnType == Void.TYPE }
        }.singleOrNull() ?: return null
        val entry = contract.declaredMethods.singleOrNull { it.name == "h" && it.returnType == Void.TYPE &&
            it.parameterTypes.singleOrNull()?.let { arg -> arg.isInterface && arg.declaredMethods.isEmpty() } == true } ?: return null
        return type.declaredMethods.singleOrNull { !Modifier.isStatic(it.modifiers) && !it.isBridge &&
            it.name == entry.name && it.returnType == entry.returnType && it.parameterTypes.contentEquals(entry.parameterTypes) }
    }

    fun rightRole(type: Class<*>, shareRenderer: Class<*>?): String? = when {
        type.name.contains(".ssbiz.like.ui.") -> "LIKE"
        type.name.contains(".ssbiz.collect.ui.") -> "FAVORITE"
        type.methods.any { it.name == "getOnGuideFinished" && it.parameterCount == 0 } -> "COMMENT"
        type.methods.any { it.name == "getLongPressDetector" && it.parameterCount == 0 } -> "SHARE"
        shareRenderer?.interfaces?.any { contract ->
            contract.isAssignableFrom(type) && contract.interfaces.any { parent ->
                parent.declaredMethods.any { it.name == "getView" && it.returnType == android.view.View::class.java }
            }
        } == true -> "SHARE"
        else -> null
    }

    fun navigation(type: Class<*>, enum: Class<*>): List<Method> = type.declaredMethods.filter { method ->
        if (Modifier.isStatic(method.modifiers) || method.returnType != Void.TYPE) return@filter false
        val parameters = method.parameterTypes
        if (parameters.size != 5 && parameters.size != 6) return@filter false
        if (parameters[0] != enum || parameters[1] != Boolean::class.javaPrimitiveType ||
            parameters[2] != Boolean::class.javaPrimitiveType || parameters[3] != String::class.java) return@filter false
        (4 until parameters.size).all { parameters[it] == Boolean::class.javaPrimitiveType }
    }

    fun validGlass(fields: List<String>, loader: ClassLoader): Boolean = runCatching {
        val frame = Class.forName(fields[0], false, loader)
        val bar = Class.forName(fields[1], false, loader)
        val item = Class.forName(fields[3], false, loader)
        val activity = Class.forName(fields[6], false, loader)
        require(ViewGroup::class.java.isAssignableFrom(frame) && ViewGroup::class.java.isAssignableFrom(bar))
        require(listGetter(bar)?.name == fields[2])
        val type = typeGetter(item) ?: return false
        require(type.name == fields[4] && textGetter(item)?.name == fields[5])
        require(navigation(activity, type.returnType).any { it.name == fields[8] })
        require(activity.getDeclaredField(fields[7]).type == type.returnType)
        true
    }.getOrDefault(false)
}
