package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Parcel
import android.os.Parcelable
import android.os.SystemClock
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.util.zip.ZipInputStream

internal object OfficialIdentity {
    const val PREF = "official_signature_identity"
    private val ORIGIN_ASSETS = arrayOf("npatch/origin.apk", "lspatch/origin.apk")
    private val CONFIG_ASSETS = arrayOf("npatch/config.json", "lspatch/config.json")
    private val SIGNING_NAMES = arrayOf("getApkContentsSigners", "getSigningCertificateHistory", "getSigners")

    @Volatile var enabled = true
    @Volatile private var official: Signature? = null
    @Volatile private var application: Context? = null
    @Volatile private var pmArmed = false
    @Volatile private var creatorArmed = false
    @Volatile private var signingArmed = false
    @Volatile private var loading = false
    @Volatile private var lastArmAt = 0L
    @Volatile private var lastNote = ""

    fun install(module: MainHook) {
        runCatching { hookSigningInfo(module) }
            .onFailure { LogUtil.warn("官方签名查询接口接管失败 | ${it.javaClass.simpleName}") }
    }

    fun onContextReady(context: Context) {
        application = context.applicationContext ?: context
        arm()
    }

    fun onActivityResumed(activity: Activity) {
        application = activity.applicationContext
        arm()
    }

    @Synchronized
    private fun arm() {
        if (!enabled) return
        val now = SystemClock.elapsedRealtime()
        if (pmArmed && creatorArmed && now - lastArmAt < 3000L) return
        lastArmAt = now
        val context = application ?: return
        if (official == null) {
            startLoad(context)
            return
        }
        if (!pmArmed) pmArmed = runCatching { hookPackageManager(context) }.getOrDefault(false)
        if (!creatorArmed) creatorArmed = runCatching { hookCreator() }.getOrDefault(false)
        if (pmArmed || creatorArmed) {
            val sig = official ?: return
            note("官方签名已接入 | pm=$pmArmed | creator=$creatorArmed | len=${sig.toByteArray().size} | md5=${digest(sig.toByteArray())}")
        }
    }

    private fun note(text: String) {
        if (text == lastNote) return
        lastNote = text
        LogUtil.info(text)
    }

    private fun startLoad(context: Context) {
        if (loading) return
        loading = true
        val appContext = context.applicationContext ?: context
        Thread {
            val der = runCatching { readConfigSignature(appContext) ?: readOriginSignature(appContext) }
                .onFailure { LogUtil.warn("官方签名读取失败 | ${it.javaClass.simpleName}") }
                .getOrNull()
            loading = false
            if (der == null || der.isEmpty()) {
                note("官方签名未找到，保留原生行为 | assets=${CONFIG_ASSETS.joinToString()},${ORIGIN_ASSETS.joinToString()}")
                return@Thread
            }
            official = Signature(der)
            note("官方签名已读取 | len=${der.size} | md5=${digest(der)}")
            arm()
        }.apply {
            name = "kejiyu-official-signature"
            isDaemon = true
            start()
        }
    }

    private fun hexFromConfigText(text: String?): ByteArray? {
        if (text == null) return null
        val hex = Regex("\"originalSignature\"\\s*:\\s*\"([0-9a-fA-F]+)\"").find(text)?.groupValues?.get(1) ?: return null
        return if (hex.length >= 512 && hex.length % 2 == 0) hexToBytes(hex) else null
    }

    private fun readConfigSignature(context: Context): ByteArray? {
        for (path in CONFIG_ASSETS) {
            val text = runCatching { context.assets.open(path).use { String(it.readBytes(), Charsets.UTF_8) } }
                .onFailure { LogUtil.warn("官方签名 assets 读取失败 | $path | ${it.javaClass.simpleName}: ${it.message}") }
                .getOrNull() ?: continue
            hexFromConfigText(text)?.let { return it }
        }
        runCatching {
            val info = context.packageManager.getApplicationInfo(context.packageName, android.content.pm.PackageManager.GET_META_DATA)
            info.metaData?.getString("lspatch") ?: info.metaData?.getString("npatch")
        }.onFailure { LogUtil.warn("官方签名 meta-data 读取失败 | ${it.javaClass.simpleName}") }
            .getOrNull()?.let { raw ->
                val text = runCatching { String(android.util.Base64.decode(raw, android.util.Base64.DEFAULT), Charsets.UTF_8) }.getOrNull()
                hexFromConfigText(text)?.let { LogUtil.info("官方签名来源=meta-data"); return it }
            }
        runCatching {
            java.util.zip.ZipFile(context.applicationInfo.sourceDir).use { zip ->
                val entry = zip.getEntry("assets/lspatch/config.json") ?: zip.getEntry("assets/npatch/config.json")
                if (entry == null) null else String(zip.getInputStream(entry).use { it.readBytes() }, Charsets.UTF_8)
            }
        }.onFailure { LogUtil.warn("官方签名 sourceDir 读取失败 | ${it.javaClass.simpleName}") }
            .getOrNull()?.let { hexFromConfigText(it)?.let { bytes -> LogUtil.info("官方签名来源=sourceDir"); return bytes } }
        return null
    }

    private fun readOriginSignature(context: Context): ByteArray? {
        for (path in ORIGIN_ASSETS) {
            val der = runCatching { scanOrigin(context, path) }.getOrNull()
            if (der != null && der.isNotEmpty()) return der
        }
        return null
    }

    private fun scanOrigin(context: Context, path: String): ByteArray? {
        val factory = CertificateFactory.getInstance("X.509")
        context.assets.open(path).use { raw ->
            ZipInputStream(raw).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (entry.isDirectory || !name.startsWith("META-INF/")) continue
                    if (!(name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC"))) continue
                    val cert = factory.generateCertificate(zip) as? java.security.cert.X509Certificate ?: continue
                    val der = cert.encoded
                    if (der != null && der.isNotEmpty()) return der
                }
            }
        }
        return null
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (index in out.indices) {
            val high = Character.digit(hex[index * 2], 16)
            val low = Character.digit(hex[index * 2 + 1], 16)
            out[index] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private fun digest(bytes: ByteArray): String {
        val md5 = MessageDigest.getInstance("MD5").digest(bytes)
        val text = StringBuilder()
        for (item in md5) text.append(String.format("%02x", item))
        return text.toString()
    }

    private fun hookPackageManager(context: Context): Boolean {
        val app = context.applicationContext ?: context
        val manager = app.packageManager ?: return false
        val clazz = Class.forName("android.app.ApplicationPackageManager")
        if (!clazz.isInstance(manager)) {
            note("包管理实现异常，跳过 | ${manager.javaClass.name}")
            return false
        }
        val field = field(clazz, "mPM") ?: return false
        val real = runCatching { field.get(manager) }.getOrNull() ?: return false
        if (Proxy.isProxyClass(real.javaClass)) return true
        val api = Class.forName("android.content.pm.IPackageManager")
        val proxy = Proxy.newProxyInstance(api.classLoader, arrayOf(api)) { _, method, args ->
            try {
                val value = if (args == null) method.invoke(real) else method.invoke(real, *args)
                rewrite(value)
            } catch (e: InvocationTargetException) {
                throw e.targetException ?: e
            }
        }
        if (!setValue(manager, field, proxy)) return false
        return runCatching { field.get(manager) === proxy }.getOrDefault(false)
    }

    private fun hookCreator(): Boolean {
        val contract = Parcelable.Creator::class.java
        val infoField = runCatching { PackageInfo::class.java.getDeclaredField("CREATOR") }.getOrNull() ?: return false
        infoField.isAccessible = true
        val real = runCatching { infoField.get(null) }.getOrNull() ?: return false
        val proxy = Proxy.newProxyInstance(contract.classLoader, arrayOf(contract)) { _, method, args ->
            val value = if (args == null) method.invoke(real) else method.invoke(real, *args)
            if (method.name == "createFromParcel" && value is PackageInfo) patchInfo(value)
            value
        }
        var done = setValue(null, infoField, proxy)
        for (candidate in Parcel::class.java.declaredFields) {
            if (!Modifier.isStatic(candidate.modifiers)) continue
            if (!candidate.name.lowercase().contains("creator")) continue
            candidate.isAccessible = true
            val map = runCatching { candidate.get(null) }.getOrNull() as? MutableMap<Any?, Any?> ?: continue
            for (key in map.keys.toList()) {
                if (key == PackageInfo::class.java || key == PackageInfo::class.java.name) {
                    map[key] = proxy
                    done = true
                }
            }
        }
        return done
    }

    private fun hookSigningInfo(module: MainHook) {
        if (signingArmed) return
        var count = 0
        for (name in SIGNING_NAMES) {
            val method = runCatching { SigningInfo::class.java.getDeclaredMethod(name) }.getOrNull() ?: continue
            runCatching {
                module.hook(method).setId("officialIdentity_$name")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val sig = official
                        if (!enabled || sig == null) chain.proceed()
                        else if (name == "getSigners") java.util.Collections.singletonList(sig)
                        else arrayOf(sig)
                    })
                count++
            }.onFailure { LogUtil.warn("官方签名查询未接管 | $name | ${it.javaClass.simpleName}") }
        }
        signingArmed = count > 0
        if (count > 0) note("官方签名查询接口已接管 | count=$count")
    }

    private fun rewrite(value: Any?): Any? {
        when (value) {
            null -> return null
            is PackageInfo -> patchInfo(value)
            is Array<*> -> for (item in value) if (item is PackageInfo) patchInfo(item)
        }
        return value
    }

    private fun patchInfo(info: PackageInfo) {
        val sig = official ?: return
        val current = info.signatures
        if (current != null && current.isNotEmpty()) current[0] = sig else info.signatures = arrayOf(sig)
    }

    private fun field(clazz: Class<*>, name: String): Field? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val found = runCatching { current.getDeclaredField(name) }.getOrNull()
            if (found != null) {
                found.isAccessible = true
                return found
            }
            current = current.superclass
        }
        return null
    }

    private fun setValue(target: Any?, field: Field, value: Any): Boolean {
        val applied = runCatching {
            field.isAccessible = true
            if (Modifier.isFinal(field.modifiers)) clearFinal(field)
            if (Modifier.isStatic(field.modifiers)) field.set(null, value) else field.set(target, value)
        }.isSuccess
        if (applied) {
            val current = runCatching { field.get(target) }.getOrNull()
            if (current === value) return true
        }
        return if (Modifier.isStatic(field.modifiers)) unsafeSetStatic(field, value) else false
    }

    private fun clearFinal(field: Field) {
        runCatching {
            val modifiers = Field::class.java.getDeclaredField("modifiers")
            modifiers.isAccessible = true
            modifiers.setInt(field, field.modifiers and Modifier.FINAL.inv())
        }
    }

    private fun unsafeSetStatic(field: Field, value: Any): Boolean {
        return runCatching {
            val clazz = Class.forName("sun.misc.Unsafe")
            val instance = clazz.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            val base = clazz.getMethod("staticFieldBase", Field::class.java).invoke(instance, field)
            val offset = clazz.getMethod("staticFieldOffset", Field::class.java).invoke(instance, field) as Long
            clazz.getMethod("putObject", Any::class.java, java.lang.Long.TYPE, Any::class.java)
                .invoke(instance, base, offset, value)
            field.get(null) === value
        }.getOrDefault(false)
    }
}
