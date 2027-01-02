package xyz.kejiyu.hongguo.hooks

import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object ProfileInspector {
    fun criticalProblems(names: TargetNames.Names, loader: ClassLoader): List<String> {
        val problems = ArrayList<String>()
        val holder = load(names.shortHolder, loader)
        val base = load(names.holderBaseS1, loader)
        if (holder == null || base == null || !base.isAssignableFrom(holder)) problems += "holder"
        val controls = base?.let(::allMethods).orEmpty().any { m ->
            m.name == names.shortControlsMethod && m.returnType == Void.TYPE &&
                m.parameterTypes.contentEquals(arrayOf(java.lang.Boolean.TYPE, java.lang.Boolean.TYPE))
        }
        if (names.shortControlsMethod.isNotBlank() && !controls) problems += "shortControlsMethod"
        val controller = load(names.resolutionController, loader)
        val engine = controller?.let(::fields).orEmpty().any {
            it.name == names.resolutionEngineField && it.type.name == "com.ss.ttvideoengine.TTVideoEngine"
        }
        if (names.resolutionController.isNotBlank() && !engine) problems += "resolutionEngineField"
        val modelEntries = controller?.let(::declaredMethods).orEmpty().filter { m ->
            m.name in names.resolutionModelMethods && m.returnType == Void.TYPE &&
                m.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.model.VideoModel"
        }
        if (names.resolutionController.isNotBlank() && (modelEntries.isEmpty() || names.resolutionModelMethods.any { name -> modelEntries.none { it.name == name } })) {
            problems += "resolutionModelMethods"
        }
        if (names.resolutionApplyMethod.isNotBlank() && controller?.let(::declaredMethods).orEmpty().none { m ->
            m.name == names.resolutionApplyMethod && m.returnType == Void.TYPE &&
                m.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.Resolution"
        }) problems += "resolutionApplyMethod"
        if (names.resolutionPreferenceClass.isNotBlank() || names.resolutionPreferenceMethod.isNotBlank()) {
            val preference = load(names.resolutionPreferenceClass, loader)
            if (preference == null) problems += "resolutionPreferenceClass"
            if (preference?.let(::declaredMethods).orEmpty().none { m ->
                m.name == names.resolutionPreferenceMethod &&
                    AdaptiveUiContracts.preference(m, names.resolutionPreferenceMode)
            }) problems += "resolutionPreferenceMethod"
        }
        if (names.packageName == TargetNames.CN_PACKAGE && names.qualityCapsule.isNotBlank()) {
            val capsule = load(names.qualityCapsule, loader)
            val toast = load(names.qualityToast, loader)
            val capsuleFields = capsule?.declaredFields.orEmpty().filter { Modifier.isStatic(it.modifiers) }
            if (capsule == null || toast == null || !Toast::class.java.isAssignableFrom(toast) ||
                capsuleFields.none { it.name == names.qualityToastField && it.type == toast } ||
                capsuleFields.none { it.name == names.qualitySpinnerField && it.type == View::class.java } ||
                capsuleFields.none { it.name == names.qualityTextField && it.type == TextView::class.java }
            ) problems += "qualityCapsule"
            val helper = load(names.qualityHelperClass, loader)
            val finish = helper?.let { AdaptiveUiContracts.qualityFinish(it, names.qualityCapsuleFinishMethod) }
            if (finish == null) problems += "qualityCapsuleFinishMethod"
            if (helper == null || AdaptiveUiContracts.qualityCreate(helper, finish) == null)
                problems += "qualityCapsuleCreateMethod"
            if (toast?.let(::declaredMethods).orEmpty().none {
                it.name == "show" && it.parameterCount == 0 && it.returnType == Void.TYPE
            }) problems += "qualityToast"
        }
        return problems
    }

    fun score(names: TargetNames.Names, classLoader: ClassLoader): Int {
        var score = 0
        val holder = load(names.shortHolder, classLoader)
        if (holder != null) {
            score += 24
            if (hasMethod(holder, names.shortControlsMethod, booleanArrayOf(true, true))) score += 10
            if (hasMethod(holder, names.shortMaskMethod, booleanArrayOf(true))) score += 7
            if (holder.declaredMethods.any { it.name == names.shortConfigMethod }) score += 3
            if (holder.declaredMethods.any { it.name == names.shortLayoutResetMethod }) score += 3
            if (holder.declaredMethods.any { it.name == names.shortLandscapeMethod }) score += 3
            if (fieldExists(holder, names.shortMaskField)) score += 3
        }
        val base = load(names.holderBaseS1, classLoader)
        if (base != null) {
            score += 8
            if (base.declaredMethods.any { it.name == names.shortStateMethod }) score += 5
        }
        val controller = load(names.speedController, classLoader)
        if (controller != null) {
            score += 6
            if (hasMethod(controller, names.speedControllerSetMethod, booleanArrayOf(true, false, true))) score += 4
            if (controller.declaredMethods.any { it.name == names.speedControllerCacheMethod }) score += 3
        }
        val resolution = load(names.resolutionController, classLoader)
        if (resolution != null) {
            score += 10
            if (fields(resolution).any { it.name == names.resolutionEngineField &&
                it.type.name == "com.ss.ttvideoengine.TTVideoEngine" }) score += 4
            if (names.resolutionApplyMethod.isNotBlank() && resolution.declaredMethods.any { it.name == names.resolutionApplyMethod }) score += 4
            if (names.resolutionModelMethods.any { name -> resolution.declaredMethods.any {
                it.name == name && it.returnType == Void.TYPE &&
                    it.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.model.VideoModel"
            } }) score += 4
        }
        if (names.doubleTapHandlers.any { load(it, classLoader) != null }) score += 4
        if (load(names.rightViewAgency, classLoader) != null) score += 3
        if (load(names.toolbarBase, classLoader) != null) score += 3
        if (load(names.topZoneTouch, classLoader) != null) score += 2
        if (load(names.playbackState, classLoader) != null) score += 2
        return score.coerceAtMost(100)
    }

    fun load(name: String?, classLoader: ClassLoader): Class<*>? {
        if (name.isNullOrBlank()) return null
        return runCatching { Class.forName(name, false, classLoader) }.getOrNull()
    }

    fun declaredMethods(clazz: Class<*>): List<Method> {
        return runCatching { clazz.declaredMethods.toList() }.getOrDefault(emptyList())
    }

    fun allMethods(clazz: Class<*>): List<Method> {
        val out = LinkedHashMap<String, Method>()
        var current: Class<*>? = clazz
        repeat(5) {
            val c = current ?: return@repeat
            declaredMethods(c).forEach { m -> out.putIfAbsent(signature(m), m) }
            current = c.superclass
        }
        return out.values.toList()
    }

    fun fields(clazz: Class<*>): List<Field> {
        val out = ArrayList<Field>()
        var current: Class<*>? = clazz
        repeat(4) {
            val c = current ?: return@repeat
            runCatching { out += c.declaredFields }.getOrNull()
            current = c.superclass
        }
        return out
    }

    fun boolBoolMethods(clazz: Class<*>): List<Method> {
        return declaredMethods(clazz).filter {
            it.returnType == Void.TYPE && it.parameterTypes.size >= 2 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                it.parameterTypes[1] == Boolean::class.javaPrimitiveType
        }
    }

    fun boolMethods(clazz: Class<*>): List<Method> {
        return declaredMethods(clazz).filter {
            it.returnType == Void.TYPE && it.parameterTypes.size >= 1 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType
        }
    }

    fun methodNameSet(clazz: Class<*>?): Set<String> {
        if (clazz == null) return emptySet()
        return declaredMethods(clazz).map { it.name }.toHashSet()
    }

    fun motionBooleanMethods(clazz: Class<*>): List<Method> {
        return declaredMethods(clazz).filter {
            it.returnType == Boolean::class.javaPrimitiveType && it.parameterTypes.size == 1 && it.parameterTypes[0] == MotionEvent::class.java
        }
    }

    fun viewFieldCount(clazz: Class<*>): Int {
        return fields(clazz).count { field -> runCatching { View::class.java.isAssignableFrom(field.type) }.getOrDefault(false) }
    }

    fun likelyEngineField(clazz: Class<*>, preferred: String): String? {
        if (fieldExists(clazz, preferred)) return preferred
        return fields(clazz).firstOrNull {
            val n = it.type.name
            n.contains("TTVideoEngine", true) || n.contains("VideoEngine", true)
        }?.name
    }

    fun namedOrUnique(methods: List<Method>, preferred: String): String? {
        methods.firstOrNull { it.name == preferred }?.let { return it.name }
        return methods.map { it.name }.distinct().singleOrNull()
    }

    fun fieldExists(clazz: Class<*>, name: String): Boolean {
        if (name.isBlank()) return false
        return fields(clazz).any { it.name == name }
    }

    fun hasMethod(clazz: Class<*>, name: String, signature: BooleanArray): Boolean {
        if (name.isBlank()) return false
        return declaredMethods(clazz).any { m ->
            if (m.name != name || m.returnType != Void.TYPE || m.parameterTypes.size < signature.size) return@any false
            signature.indices.all { m.parameterTypes[it] == Boolean::class.javaPrimitiveType }
        }
    }

    fun classAffinity(candidate: Class<*>, oldName: String): Int {
        var score = 0
        val oldSimple = oldName.substringAfterLast('.')
        if (candidate.simpleName == oldSimple) score += 7
        val oldPkg = oldName.substringBeforeLast('.', "")
        val newPkg = candidate.name.substringBeforeLast('.', "")
        if (oldPkg.isNotBlank() && newPkg.isNotBlank()) {
            if (oldPkg == newPkg) score += 15
            val oldTail = oldPkg.substringAfterLast('.')
            val newTail = newPkg.substringAfterLast('.')
            if (oldTail.length == newTail.length) score += 2
            if (oldTail.takeLastWhile { it.isDigit() } == newTail.takeLastWhile { it.isDigit() }) score += 1
        }
        return score
    }

    fun validRecordModel(model: Class<*>): Boolean {
        if (model.isInterface || Modifier.isAbstract(model.modifiers)) return false
        if (runCatching { model.getDeclaredConstructor() }.isFailure) return false
        val declared = model.declaredFields
        return listOf("q", "n", "o").all { name ->
            declared.any { it.name == name && it.type == String::class.java && !Modifier.isStatic(it.modifiers) }
        }
    }

    fun uploadRecordModel(method: Method): Class<*>? {
        if (Modifier.isStatic(method.modifiers)) return null
        if (method.parameterCount != 1 || method.parameterTypes[0] != java.util.List::class.java) return null
        val declared = runCatching { method.genericParameterTypes.single().typeName }.getOrNull() ?: return null
        val inner = declared.substringAfter('<', "").substringBefore('>', "").trim()
        if (inner.isEmpty()) return null
        val name = inner.substringAfterLast(' ').trim().removePrefix("?").substringBefore('<').trim()
        if (name.isEmpty() || '?' in name) return null
        val model = runCatching { Class.forName(name, false, method.declaringClass.classLoader) }.getOrNull() ?: return null
        return model.takeIf { validRecordModel(it) }
    }

    fun isConcrete(clazz: Class<*>): Boolean {
        val m = clazz.modifiers
        return !clazz.isInterface && !Modifier.isAbstract(m) && !clazz.isAnnotation && !clazz.isEnum
    }

    private fun signature(method: Method): String {
        return method.name + method.parameterTypes.joinToString(prefix = "(", postfix = ")") { it.name }
    }
}
