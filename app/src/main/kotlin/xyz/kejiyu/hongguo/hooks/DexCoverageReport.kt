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
        append("\n以上统计仅含 DEX；界面控件在打开对应页面时识别。")
        if (unresolved.isNotEmpty()) append("\n未命中：${unresolved.sorted().joinToString()}")
        if (nativePaths.isNotEmpty()) append("\n原生路径：${nativePaths.entries.sortedBy { it.key }.joinToString { "${it.key}（${it.value}）" }}")
    }
}

internal fun nativeFullscreenWatchPath(pkg: String, versionCode: Long): Boolean =
    pkg == "com.phoenix.read" && versionCode == CnHost.CODE

internal fun TargetOverride.coverageReport(pkg: String, versionCode: Long): DexCoverageReport {
    val active = values().filterKeys { it !in UNUSED_TARGET_FIELDS }
    val absent = active.filterValues { it == null }.keys
    val native = buildMap {
        if (nativeFullscreenWatchPath(pkg, versionCode) && "fullscreenWatchClass" in absent)
            put("fullscreenWatchClass", "当前国版使用原生全屏文字及父容器识别，无国际版独立按钮布局")
        if (pkg == "com.phoenix.read.oversea.gp" && versionCode == 74332L && "rightBindingMethods" in absent)
            put("rightBindingMethods", "当前国际版保留原生右侧绑定，不安装国版专用文字恢复 Hook")
    }
    return DexCoverageReport(active.count { it.value != null }, absent - native.keys, native)
}
