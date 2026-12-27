package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

/** 命中资源 id 即整行移除的入口（如播放页“相关搜索”），由独立开关控制。 */
internal fun Hooks.scanTreeAlwaysHide(v: View?) {
    if (v == null || !gMasterOn || !gRelatedSearchHideOn || gAlwaysHideIdSet.isEmpty()) return
    try {
        val id = v.id
        if (id > 0 && gAlwaysHideIdSet.contains(id)) {
            if (v.visibility != View.GONE) {
                rememberViewState(v)
                setModuleVisibility(v, View.GONE)
                LogUtil.info("始终隐藏控件 | id=${viewEntryName(v)}")
            }
            return
        }
    } catch (_: Exception) {
    }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeAlwaysHide(v.getChildAt(i))
}

/** 关闭“隐藏相关搜索”时恢复已隐藏的整行，不影响其他隐藏功能。 */
internal fun Hooks.restoreAlwaysHiddenViews() {
    if (gAlwaysHideIdSet.isEmpty()) return
    val views = synchronized(gSavedViewStates) {
        gSavedViewStates.keys.filter { view ->
            try { view.id > 0 && gAlwaysHideIdSet.contains(view.id) } catch (_: Exception) { false }
        }.toList()
    }
    for (view in views) restoreView(view)
    if (views.isNotEmpty()) LogUtil.info("恢复始终隐藏控件: ${views.size}")
}
