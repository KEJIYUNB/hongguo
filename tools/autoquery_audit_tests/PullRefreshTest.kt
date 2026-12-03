package xyz.kejiyu.hongguo.hooks

import android.view.MotionEvent
import android.view.View

open class RefreshTouchFixture {
    fun onInterceptTouchEvent(event: MotionEvent): Boolean = true
    fun onInterceptTouchEvent(event: String): Boolean = true
    fun onTouchEvent(event: MotionEvent): Boolean = true
    fun onTouchEvent(event: Int): Boolean = true
    fun onStartNestedScroll(child: View, target: View, axes: Int): Boolean = true
    fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean = true
    fun onTouchEvent(): Boolean = true
}

class InheritedRefreshFixture : RefreshTouchFixture()
class WrongRefreshFixture {
    fun onInterceptTouchEvent(event: MotionEvent): Int = 1
}
class StaticRefreshFixture {
    companion object {
        @JvmStatic fun onInterceptTouchEvent(event: MotionEvent): Boolean = true
    }
}

fun main() {
    var count = 0
    fun verify(value: Boolean, name: String) {
        check(value) { name }
        count++
    }
    val type = RefreshTouchFixture::class.java
    val swipe = PullRefreshPolicy.methods(type, includeTouch = true, includeNested = true)
    verify(swipe.map { it.name } == listOf("onInterceptTouchEvent", "onTouchEvent", "onStartNestedScroll"),
        "domestic swipe must block touch and nested scroll")
    verify(swipe[2].parameterTypes.map { it.name } == listOf("android.view.View", "android.view.View", "int"),
        "nested scrolling contract must match current native version")
    val native = PullRefreshPolicy.methods(type, includeTouch = true, includeNested = false)
    verify(native.map { it.name } == listOf("onInterceptTouchEvent", "onTouchEvent"),
        "domestic custom feed refresh needs both touch paths")
    val oversea = PullRefreshPolicy.methods(type, includeTouch = false, includeNested = false)
    verify(oversea.map { it.name } == listOf("onInterceptTouchEvent"), "international entry must remain unchanged")
    verify(native.all { it.parameterTypes.single() == MotionEvent::class.java }, "wrong overload must not be selected")
    for (invalid in listOf(InheritedRefreshFixture::class.java, WrongRefreshFixture::class.java, StaticRefreshFixture::class.java)) {
        verify(runCatching { PullRefreshPolicy.methods(invalid, false, false) }.isFailure,
            "invalid refresh contract accepted: ${invalid.name}")
    }
    for (master in listOf(false, true)) {
        for (disabled in listOf(false, true)) {
            verify(PullRefreshPolicy.blocks(master, disabled) == (master && disabled),
                "refresh gate mismatch: $master/$disabled")
        }
    }
    for (disabled in listOf(false, true, false, true, false)) {
        verify(PullRefreshPolicy.blocks(true, disabled) == disabled, "runtime toggle ignored: $disabled")
    }
    println("ALL $count PULL REFRESH POLICY TESTS PASSED")
}
