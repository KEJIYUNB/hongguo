package xyz.kejiyu.hongguo.hooks

internal object CnHost {
    const val VERSION = "7.5.2.32"
    const val CODE = 75232L
    const val CONTROLS = "i5c"
    const val HEADER = "ja2"
    const val PAGER = "l23"
    const val TITLE = "j6p"
    const val AUTHOR_STATUS = "eyq"
    const val GRADIENT = "i_q"

    fun supportsFeedViewport(code: Long) = code == CODE || code == 75164L
}
