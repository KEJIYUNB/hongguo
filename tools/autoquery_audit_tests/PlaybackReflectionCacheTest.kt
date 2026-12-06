package xyz.kejiyu.hongguo.hooks

import com.ss.ttvideoengine.TTVideoEngine
import java.lang.ref.WeakReference
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.Callable
import java.util.concurrent.Executors

private open class CachedEngineBase(private var engine: TTVideoEngine?) {
    fun replace(value: TTVideoEngine?) { engine = value }
}
private class CachedEngineOwner(engine: TTVideoEngine?) : CachedEngineBase(engine)
private class AmbiguousEngineOwner(val first: TTVideoEngine, val second: TTVideoEngine)
private class MissingEngineOwner
private class StaticEngineOwner(val current: TTVideoEngine) {
    companion object { @JvmField val ignored = TTVideoEngine("static") }
}
private open class WindowFieldsBase(val inherited: WeakReference<Any>)
private class WindowFields(value: Any) : WindowFieldsBase(WeakReference(value)) {
    var current = WeakReference(value)
    val unrelated = value
}
private open class MethodBase {
    open fun value(): String = "base"
}
private class MethodChild : MethodBase() {
    var text = "first"
    var calls = 0
    override fun value(): String { calls++; return text }
    fun fail(): String = throw IllegalStateException("native failure")
}
internal class LoaderMethodFixture {
    @JvmField var text = "loader-first"
    fun value(): String = text
}

fun main() {
    var checks = 0
    fun verify(value: Boolean) { check(value); checks++ }
    val first = TTVideoEngine("one")
    val second = TTVideoEngine("two")
    val owner = CachedEngineOwner(first)
    verify(PlaybackReflectionCache.engine(owner) === first)
    owner.replace(second)
    verify(PlaybackReflectionCache.engine(owner) === second)
    owner.replace(null)
    verify(PlaybackReflectionCache.engine(owner) == null)
    owner.replace(first)
    verify(PlaybackReflectionCache.engine(owner) === first)
    verify(PlaybackReflectionCache.engine(CachedEngineOwner(second)) === second)
    repeat(3) { verify(PlaybackReflectionCache.engine(AmbiguousEngineOwner(first, second)) == null) }
    verify(PlaybackReflectionCache.engine(MissingEngineOwner()) == null)
    verify(PlaybackReflectionCache.engine(StaticEngineOwner(second)) === second)
    val fieldsOwner = WindowFields(first)
    val fields = PlaybackReflectionCache.weakReferenceFields(fieldsOwner.javaClass)
    verify(fields.size == 1 && fields.single().name == "current")
    verify(fields === PlaybackReflectionCache.weakReferenceFields(fieldsOwner.javaClass))
    val field = fields.single().apply { isAccessible = true }
    verify((field.get(fieldsOwner) as WeakReference<*>).get() === first)
    fieldsOwner.current = WeakReference(second)
    verify((field.get(fieldsOwner) as WeakReference<*>).get() === second)
    verify(PlaybackReflectionCache.weakReferenceFields(MissingEngineOwner::class.java).isEmpty())
    val child = MethodChild()
    verify(PlaybackReflectionCache.call(child, "value") == "first")
    child.text = "second"
    verify(PlaybackReflectionCache.call(child, "value") == "second" && child.calls == 2)
    verify(PlaybackReflectionCache.call(MethodBase(), "value") == "base")
    repeat(2) {
        val error = runCatching { PlaybackReflectionCache.call(child, "fail") }.exceptionOrNull()
        verify(error is InvocationTargetException && error.cause is IllegalStateException)
        verify(runCatching { PlaybackReflectionCache.call(child, "missing") }.exceptionOrNull() is NoSuchMethodException)
    }
    val fixture = LoaderMethodFixture()
    val type = fixture.javaClass
    val bytes = checkNotNull(type.getResourceAsStream("/" + type.name.replace('.', '/') + ".class")).use { it.readBytes() }
    val loader = object : ClassLoader(type.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name != type.name) return super.loadClass(name, resolve)
            synchronized(getClassLoadingLock(name)) {
                val loaded = findLoadedClass(name) ?: defineClass(name, bytes, 0, bytes.size)
                if (resolve) resolveClass(loaded)
                return loaded
            }
        }
    }
    val otherType = loader.loadClass(type.name)
    val other = otherType.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
    otherType.getField("text").set(other, "loader-second")
    verify(type !== otherType && type.name == otherType.name)
    verify(PlaybackReflectionCache.call(fixture, "value") == "loader-first")
    verify(PlaybackReflectionCache.call(other, "value") == "loader-second")
    val pool = Executors.newFixedThreadPool(4)
    try {
        val tasks = (0 until 64).map { index -> Callable {
            val player = CachedEngineOwner(if (index % 2 == 0) first else second)
            val value = PlaybackReflectionCache.engine(player)
            value === if (index % 2 == 0) first else second
        } }
        verify(pool.invokeAll(tasks).all { it.get() })
    } finally { pool.shutdownNow() }
    val methodsField = PlaybackReflectionCache.javaClass.getDeclaredField("methods").apply { isAccessible = true }
    val methods = methodsField.get(PlaybackReflectionCache) as Map<*, *>
    verify(methods.containsKey(type) && methods.containsKey(otherType))
    val cachedMethods = methods[child.javaClass] as Map<*, *>
    verify(cachedMethods.keys == setOf("value", "fail"))
    verify((cachedMethods["value"] as java.lang.reflect.Method).declaringClass == child.javaClass)
    val stable = cachedMethods["value"]
    repeat(1000) { PlaybackReflectionCache.call(child, "value") }
    verify((methods[child.javaClass] as Map<*, *>)["value"] === stable)
    println("ALL $checks PLAYBACK REFLECTION CACHE TESTS PASSED")
}
