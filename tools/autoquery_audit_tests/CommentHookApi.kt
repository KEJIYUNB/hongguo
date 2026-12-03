package io.github.libxposed.api

interface XposedInterface {
    enum class ExceptionMode { PROTECTIVE }
    fun interface Hooker { fun intercept(chain: Chain): Any? }
    interface Chain {
        val args: List<Any?>
        fun getArg(index: Int): Any? = args[index]
        fun proceed(): Any?
        fun proceed(args: Array<Any?>): Any?
    }
}
