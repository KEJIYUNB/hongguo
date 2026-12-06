package xyz.kejiyu.hongguo.hooks

import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

internal object PlaybackReflectionCache {
    private class EngineAccess(val field: Field?)

    private val methods = ConcurrentHashMap<Class<*>, ConcurrentHashMap<String, Method>>()
    private val engines = ConcurrentHashMap<Class<*>, EngineAccess>()
    private val weakFields = ConcurrentHashMap<Class<*>, List<Field>>()

    fun call(owner: Any, name: String): Any? {
        val type = owner.javaClass
        val access = methods[type] ?: methods.computeIfAbsent(type) { ConcurrentHashMap() }
        val method = access[name] ?: access.computeIfAbsent(name) {
            type.getMethod(it).apply { isAccessible = true }
        }
        return method.invoke(owner)
    }

    fun engine(player: Any): Any? {
        val access = engines.computeIfAbsent(player.javaClass) { type ->
            EngineAccess(ProfileInspector.fields(type).singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.type.name == "com.ss.ttvideoengine.TTVideoEngine"
            }?.apply { isAccessible = true })
        }
        return access.field?.get(player)
    }

    fun weakReferenceFields(type: Class<*>): List<Field> = weakFields.computeIfAbsent(type) { owner ->
        owner.declaredFields.filter { WeakReference::class.java.isAssignableFrom(it.type) }
    }
}
