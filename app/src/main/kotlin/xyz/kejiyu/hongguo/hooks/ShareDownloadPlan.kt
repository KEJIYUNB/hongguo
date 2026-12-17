package xyz.kejiyu.hongguo.hooks

internal object ShareDownloadPlan {
    private val forbidden = Regex("[\\p{Cntrl}\\\\/:*?\"<>|\\u202a-\\u202e\\u2066-\\u2069]")

    fun safeTitle(raw: String): String {
        val result = raw.replace(forbidden, "_").trim { it.isWhitespace() || it == '.' }
        require(result.isNotBlank() && result.length <= 48) { "请填写 1 至 48 字的剧名" }
        return result
    }

    fun episodes(raw: String, available: Set<Int>): Set<Int> {
        val selected = sortedSetOf<Int>()
        for (token in raw.replace('，', ',').replace('～','-').replace('~','-').split(',')) {
            val parts = token.split('-').map { it.trim().toIntOrNull() ?: 0 }
            require(parts.size in 1..2 && parts.first() in 1..9999 && parts.last() in parts.first()..9999) { "范围示例：1-3,5,8" }
            for (n in parts.first()..parts.last()) {
                require(n in available) { "没有第 $n 集，请核对范围" }
                selected.add(n)
            }
        }
        return selected
    }
}
