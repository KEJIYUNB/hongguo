package xyz.kejiyu.hongguo.hooks

import java.io.File

internal fun Hooks.saveDownloadLimitValues(episode: Int, series: Int, total: Int) {
    gDownloadOneDayEpisode = episode
    gDownloadOneDaySeries = series
    gDownloadTotalSeries = total
    gPrefs?.edit()
        ?.putInt(DOWNLOAD_LIMIT_EPISODE_PREF, episode)
        ?.putInt(DOWNLOAD_LIMIT_SERIES_PREF, series)
        ?.putInt(DOWNLOAD_LIMIT_TOTAL_PREF, total)
        ?.commit()
}

internal fun Hooks.readBooleanPrefFromDisk(key: String, defaultValue: Boolean = false): Boolean {
    try {
        val dataDir = try {
            appCtx?.applicationInfo?.dataDir
        } catch (_: Throwable) { null } ?: "/data/user/0/$gPkg"
        val file = java.io.File(dataDir, "shared_prefs/kejiyu.xml")
        if (!file.isFile) return defaultValue
        java.io.FileInputStream(file).use { input ->
            val parser = android.util.Xml.newPullParser()
            parser.setInput(input, "UTF-8")
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "boolean") {
                    if (parser.getAttributeValue(null, "name") == key) {
                        return parser.getAttributeValue(null, "value")?.toBooleanStrictOrNull() ?: defaultValue
                    }
                }
                event = parser.next()
            }
        }
    } catch (_: Throwable) {}
    return defaultValue
}

internal fun Hooks.readIntPrefFromDisk(key: String, defaultValue: Int): Int {
    try {
        val dataDir = try {
            appCtx?.applicationInfo?.dataDir
        } catch (_: Throwable) { null } ?: "/data/user/0/$gPkg"
        val file = java.io.File(dataDir, "shared_prefs/kejiyu.xml")
        if (!file.isFile) return defaultValue
        java.io.FileInputStream(file).use { input ->
            val parser = android.util.Xml.newPullParser()
            parser.setInput(input, "UTF-8")
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "int") {
                    if (parser.getAttributeValue(null, "name") == key) {
                        return parser.getAttributeValue(null, "value")?.toIntOrNull() ?: defaultValue
                    }
                }
                event = parser.next()
            }
        }
    } catch (_: Throwable) {}
    return defaultValue
}

internal fun Hooks.downloadUnlimitEnabledNow(): Boolean {
    val master = readBooleanPrefFromDisk("master_on", gMasterOn)
    val feature = readBooleanPrefFromDisk(DOWNLOAD_LIMIT_PREF, gDownloadLimitUnlimitOn)
    return master && feature
}

internal fun Hooks.currentDownloadLimitValues(): Triple<Int, Int, Int> {
    fun clean(v: Int): Int = v.coerceIn(1, 999_999_999)
    val episode = clean(readIntPrefFromDisk(DOWNLOAD_LIMIT_EPISODE_PREF, gDownloadOneDayEpisode))
    val series = clean(readIntPrefFromDisk(DOWNLOAD_LIMIT_SERIES_PREF, gDownloadOneDaySeries))
    val total = clean(readIntPrefFromDisk(DOWNLOAD_LIMIT_TOTAL_PREF, gDownloadTotalSeries))
    return Triple(episode, series, total)
}

internal fun Hooks.customDownloadLimitJson(): String {
    val (episode, series, total) = currentDownloadLimitValues()
    return "{\"one_day_max_episode_limit\":" + episode +
        ",\"one_day_max_series_limit\":" + series +
        ",\"total_max_series_limit\":" + total + "}"
}

internal fun Hooks.overwriteDownloadLimitObject(obj: Any?): Boolean {
    if (obj == null) return false
    val (episode, series, total) = currentDownloadLimitValues()
    val fields = gNames.downloadLimitFields
    if (fields.size != 3 || fields.distinct().size != 3) return false
    val values = fields.zip(listOf(episode, series, total))
    return try {
        var changed = false
        for ((name, value) in values) {
            try {
                val f = obj.javaClass.getDeclaredField(name)
                if (f.type == Int::class.javaPrimitiveType) {
                    f.isAccessible = true
                    f.setInt(obj, value)
                    changed = true
                }
            } catch (_: Throwable) {}
        }
        changed
    } catch (_: Throwable) { false }
}
