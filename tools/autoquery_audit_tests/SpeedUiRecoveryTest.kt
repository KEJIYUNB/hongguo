package xyz.kejiyu.hongguo.hooks

fun main() {
    var checks = 0
    fun verify(value: Boolean) { check(value); checks++ }
    val recovery = SpeedUiRecovery<Any>()
    val holder = Any()
    val other = Any()
    val key = CommentVideoIdentity("s", "v", "")
    val node = Any()
    val parent = Any()
    val generation = recovery.generation
    verify(recovery.begin(holder, key))
    verify(recovery.generation != generation)
    verify(recovery.owns(holder) && !recovery.owns(other))
    verify(recovery.matches(holder, key.copy()))
    recovery.remember(node, 0, 1f)
    recovery.remember(parent, 0, 0.8f)
    recovery.remember(node, 8, 0f)
    verify(recovery.snapshot(holder, key).single { it.first === node }.second == SpeedUiState(0, 1f))
    verify(recovery.snapshot(holder, key).single { it.first === parent }.second == SpeedUiState(0, 0.8f))
    verify(recovery.snapshot(other, key).isEmpty())
    verify(recovery.snapshot(holder, key.copy(vid = "new")).isEmpty())
    val stable = recovery.generation
    verify(!recovery.begin(holder, key))
    verify(recovery.generation == stable)
    verify(recovery.snapshot(holder, key).size == 2)
    verify(recovery.begin(holder, key.copy(vid = "new")))
    verify(recovery.generation != stable)
    verify(recovery.snapshot(holder, key).isEmpty())
    verify(recovery.snapshot(holder, key.copy(vid = "new")).isEmpty())
    recovery.remember(node, 8, 0f)
    verify(recovery.snapshot(holder, key.copy(vid = "new")).single().second == SpeedUiState(8, 0f))
    recovery.clear()
    verify(!recovery.owns(holder))
    verify(!recovery.matches(holder, key.copy(vid = "new")))
    verify(recovery.snapshot(holder, key.copy(vid = "new")).isEmpty())
    recovery.remember(node, 0, 1f)
    verify(recovery.snapshot(holder, key).isEmpty())
    verify(recovery.begin(other, key))
    verify(!recovery.owns(holder) && recovery.owns(other))
    println("ALL $checks SPEED UI SNAPSHOT OWNERSHIP TESTS PASSED")
}
