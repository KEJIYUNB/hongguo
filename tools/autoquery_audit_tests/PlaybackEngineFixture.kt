package com.ss.ttvideoengine

class TTVideoEngine(val token: String)

enum class Resolution { Standard, SuperHigh, ExtremelyHigh }
object QualityPreferenceFixture {
    @JvmStatic fun read(series: String?): Resolution = Resolution.Standard
    fun instance(series: String?): Resolution = Resolution.Standard
    @JvmStatic fun wrong(series: String?): String = "native"
}
