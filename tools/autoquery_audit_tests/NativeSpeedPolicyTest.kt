package xyz.kejiyu.hongguo.hooks

fun main() {
    var checks = 0
    fun expect(value: Boolean, title: String) { check(value) { title }; checks++ }
    val first = Any()
    val second = Any()
    NativeSpeedPolicy.reset()
    expect(!NativeSpeedPolicy.active(first, "one"), "new playback uses module default")
    NativeSpeedPolicy.observe(first, "one", false)
    expect(!NativeSpeedPolicy.active(first, "one"), "priority off cannot create manual override")
    NativeSpeedPolicy.apply { NativeSpeedPolicy.observe(first, "one", true) }
    expect(!NativeSpeedPolicy.active(first, "one"), "module initiated speed is not treated as manual")
    NativeSpeedPolicy.observe(first, "one", true)
    expect(NativeSpeedPolicy.active(first, "one"), "native manual speed wins on the same item")
    expect(!NativeSpeedPolicy.active(second, "one"), "preloaded player cannot inherit manual state")
    expect(!NativeSpeedPolicy.active(first, "two"), "changing item resets manual priority")
    expect(!NativeSpeedPolicy.active(first, "one"), "returning item does not revive stale manual state")
    NativeSpeedPolicy.observe(first, "one", true)
    NativeSpeedPolicy.clear(first)
    expect(!NativeSpeedPolicy.active(first, "one"), "new native preparation resets the reused engine")
    NativeSpeedPolicy.observe(first, "one", true)
    NativeSpeedPolicy.reset()
    expect(!NativeSpeedPolicy.active(first, "one"), "changing default value resets overrides")
    NativeSpeedPolicy.observe(first, "", true)
    expect(!NativeSpeedPolicy.active(first, ""), "missing media identity is never saved")
    runCatching { NativeSpeedPolicy.apply { error("fixture") } }
    NativeSpeedPolicy.observe(first, "one", true)
    expect(NativeSpeedPolicy.active(first, "one"), "exception clears module scope")
    NativeSpeedPolicy.reset()
    NativeSpeedPolicy.apply { NativeSpeedPolicy.apply { NativeSpeedPolicy.observe(first, "one", true) } }
    expect(!NativeSpeedPolicy.active(first, "one"), "nested module scopes remain isolated")
    println("ALL $checks NATIVE SPEED POLICY TESTS PASSED")
}
