package xyz.kejiyu.hongguo.hooks

fun main() {
    var tests = 0
    fun verify(value: Boolean) { check(value); tests++ }
    val scope = NativeContentLoadScope()
    val owner = Any()
    val child = Any()
    var finalized = -1
    val value = scope.run(owner, 0, {
        verify(scope.root() === owner)
        scope.requested(child, 8)
        scope.run(child, 0, {
            verify(scope.root() === child)
            scope.requested(child, 4)
        }, { visibility ->
            verify(visibility == 4)
            verify(scope.root() === owner)
        })
        scope.requested(owner, 8)
        "native result"
    }, { visibility -> finalized = visibility; verify(scope.root() == null) })
    verify(value == "native result" && finalized == 8)
    verify(scope.root() == null)
    verify(runCatching { scope.run(owner, 0, { error("request failed") }, { finalized = it }) }.isFailure)
    verify(scope.root() == null && finalized == 0)
    for (master in listOf(false, true)) for (enabled in listOf(false, true)) for (pause in listOf(false, true)) {
        verify(CatalogVisibilityPolicy.hideEntry(master, enabled, pause) == (master && enabled && !pause))
    }
    println("ALL $tests NATIVE LOAD SCOPE/CATALOG SWITCH TESTS PASSED")
}
