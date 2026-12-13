package dev.rulma.app

object WilmaBridge {
    @Volatile
    private var loaded = false

    /**
     * Loads the Rust library on demand. Cold start never calls this unless the
     * formatted overview cache is missing but a raw cache exists (upgrade
     * path). Failures propagate to the caller, which reports them as a normal
     * sync error instead of crashing.
     */
    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            System.loadLibrary("wilma_cache")
            loaded = true
        }
    }

    external fun getCachedOverview(cacheDir: String): String?
    external fun refreshOverview(
        cacheDir: String,
        baseUrl: String,
        user: String,
        pass: String,
        menuUrl: String
    ): String?
    external fun getMessageBody(cacheDir: String, baseUrl: String, user: String, pass: String, msgId: String): String?
    external fun fetchWilmaServers(): String?
}
