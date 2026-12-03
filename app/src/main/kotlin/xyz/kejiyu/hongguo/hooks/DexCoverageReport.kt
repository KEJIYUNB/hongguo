package xyz.kejiyu.hongguo.hooks

internal data class DexCoverageReport(
    val hits: Int,
    val unresolved: Set<String>,
    val nativePaths: Map<String, String>,
) {
    fun summary(): String = buildString {
        append("命中 $hits 项 · 未命中 ${unresolved.size} 项")
        if (nativePaths.isNotEmpty()) append(" · 原生路径 ${nativePaths.size} 项")
        append(" · 已保存")
        if (unresolved.isNotEmpty()) append("\n未命中：${unresolved.sorted().joinToString()}")
    }
}

internal fun nativeFullscreenWatchPath(pkg: String, versionCode: Long): Boolean =
    pkg == "com.phoenix.read" && versionCode == 74767L

internal fun TargetOverride.coverageReport(pkg: String, versionCode: Long): DexCoverageReport {
    val active = values().filterKeys { it !in UNUSED_TARGET_FIELDS }
    val absent = active.filterValues { it == null }.keys
    val native = if (nativeFullscreenWatchPath(pkg, versionCode) && "fullscreenWatchClass" in absent) {
        mapOf("fullscreenWatchClass" to "当前国版使用原生全屏文字及父容器识别，无国际版独立按钮布局")
    } else emptyMap()
    return DexCoverageReport(active.count { it.value != null }, absent - native.keys, native)
}
