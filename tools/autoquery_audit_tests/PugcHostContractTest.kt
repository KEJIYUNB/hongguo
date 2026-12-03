package xyz.kejiyu.hongguo.hooks

import java.net.URLClassLoader
import java.nio.file.Files
import javax.tools.ToolProvider

fun main() {
    val directory = Files.createTempDirectory("pugc-host-contract-")
    try {
        val source = mapOf(
            "kotlin/jvm/functions/Function0.java" to "package kotlin.jvm.functions; public interface Function0 { Object invoke(); }",
            "com/dragon/read/component/shortvideo/data/saas/rpcmodel/SaasClientReqType.java" to
                "package com.dragon.read.component.shortvideo.data.saas.rpcmodel; public class SaasClientReqType {}",
            "fixture/Host.java" to """
                package fixture;
                import java.util.List;
                import com.dragon.read.component.shortvideo.data.saas.rpcmodel.SaasClientReqType;
                public class Host {
                    public void update(List data, SaasClientReqType type, int refresh, kotlin.jvm.functions.Function0 callback) {}
                    public void wrong(List data, SaasClientReqType type, int refresh, Object callback) {}
                    public static void staticUpdate(List data, SaasClientReqType type, int refresh, kotlin.jvm.functions.Function0 callback) {}
                }
            """.trimIndent(),
            "fixture/Callback.java" to """
                package fixture;
                public class Callback implements kotlin.jvm.functions.Function0 {
                    public int calls;
                    public Object invoke() { calls++; return null; }
                }
            """.trimIndent(),
            "fixture/Ambiguous.java" to """
                package fixture;
                import java.util.List;
                import com.dragon.read.component.shortvideo.data.saas.rpcmodel.SaasClientReqType;
                public class Ambiguous {
                    public void first(List data, SaasClientReqType type, int refresh, kotlin.jvm.functions.Function0 callback) {}
                    public void second(List data, SaasClientReqType type, int refresh, kotlin.jvm.functions.Function0 callback) {}
                }
            """.trimIndent(),
            "fixture/Missing.java" to "package fixture; public class Missing {}",
        )
        val paths = source.map { (name, content) ->
            directory.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, content) }
        }
        val compiler = checkNotNull(ToolProvider.getSystemJavaCompiler()) { "回归需要完整 JDK" }
        check(compiler.run(null, null, null, "-d", directory.toString(), *paths.map { it.toString() }.toTypedArray()) == 0)
        URLClassLoader(arrayOf(directory.toUri().toURL()), ClassLoader.getPlatformClassLoader()).use { loader ->
            val host = loader.loadClass("fixture.Host")
            val refresh = PugcHostContract.refreshMethod(host)
            check(refresh.name == "update")
            val externalCallback = refresh.parameterTypes.last()
            check(externalCallback.name == "kotlin.jvm.functions.Function0")
            check(externalCallback !== kotlin.jvm.functions.Function0::class.java)
            val invoke = PugcHostContract.refreshCallback(refresh)
            check(invoke.declaringClass === externalCallback)
            val callback = loader.loadClass("fixture.Callback").getConstructor().newInstance()
            invoke.invoke(callback)
            check(callback.javaClass.getField("calls").get(callback) == 1)
            val ambiguous = runCatching { PugcHostContract.refreshMethod(loader.loadClass("fixture.Ambiguous")) }.exceptionOrNull()
            check(ambiguous is IllegalStateException && ambiguous.message.orEmpty().contains("candidates="))
            check(runCatching { PugcHostContract.refreshMethod(loader.loadClass("fixture.Missing")) }.isFailure)
            val invalid = host.declaredMethods.single { it.name == "wrong" }
            check(runCatching { PugcHostContract.refreshCallback(invalid) }.isFailure)
        }
        println("PASS PUGC host contract: isolated host callback identity, interface invocation, wrong type, static candidate, missing and ambiguous entry")
    } finally {
        directory.toFile().deleteRecursively()
    }
}
