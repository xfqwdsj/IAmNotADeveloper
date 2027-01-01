package top.ltfan.notdeveloper.xposed.hook

internal data class SettingsKey(val packageName: String, val uid: Int, val method: String)

/** One bounded cache per live Binder. Never hold the cache lock across an IPC. */
internal class SettingsCache(private val generation: () -> Int) {
    private val values = LinkedHashMap<SettingsKey, Boolean>(64, 0.75f, true)
    private var version = 0

    @Synchronized
    fun get(key: SettingsKey): Boolean? {
        val current = generation()
        if (current != version || current % 2 != 0) return null
        return values[key]
    }

    fun resolve(key: SettingsKey, read: () -> Boolean): Boolean {
        get(key)?.let {
            return it
        }
        val before = generation()
        val result = read()
        synchronized(this) {
            if (before % 2 == 0 && generation() == before) {
                if (before != version) {
                    values.clear()
                    version = before
                }
                values[key] = result
                if (values.size > 512) values.remove(values.keys.first())
            }
        }
        return result
    }
}
