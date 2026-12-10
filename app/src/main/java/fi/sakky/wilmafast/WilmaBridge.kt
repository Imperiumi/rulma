package fi.sakky.wilmafast

object WilmaBridge {
@Volatile private var loaded = false

fun ensureLoaded() {
    if (!loaded) {
        synchronized(this) {
            if (!loaded) {
                System.loadLibrary("wilma_cache")
                loaded = true
            }
        }
    }
}

external fun getCachedOverview(cacheDir: String): String
external fun refreshOverview(cacheDir: String, baseUrl: String, user: String, pass: String): String
external fun getMessageBody(cacheDir: String, baseUrl: String, user: String, pass: String, msgId: String): String
external fun fetchWilmaServers(): String
}
