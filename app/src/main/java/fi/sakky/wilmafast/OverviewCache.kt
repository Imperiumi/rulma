package fi.sakky.wilmafast

import java.io.File

/**
 * Reads the pre-formatted overview written by the Rust backend without loading
 * the native library. On a normal cold start this is the only cache work that
 * runs, and it happens on [kotlinx.coroutines.Dispatchers.IO] after the first
 * frame has already been presented.
 */
object OverviewCache {
    private const val OVERVIEW_FILE = "wilma_overview.json"
    private const val RAW_CACHE_FILE = "wilma_cache.json"
    private const val MAX_OVERVIEW_BYTES = 8L * 1024 * 1024

    fun hasRawCache(dir: String): Boolean = File(dir, RAW_CACHE_FILE).isFile

    /**
     * Returns the formatted overview if it exists, is valid JSON and is at
     * least as new as the raw cache. Returns null when the native formatter has
     * to run instead.
     */
    fun read(dir: String): String? {
        val overview = File(dir, OVERVIEW_FILE)
        if (!overview.isFile || overview.length() > MAX_OVERVIEW_BYTES) return null

        val raw = File(dir, RAW_CACHE_FILE)
        if (raw.isFile && raw.lastModified() > overview.lastModified()) return null

        return runCatching { overview.readText() }
            .getOrNull()
            ?.takeIf { it.trimStart().startsWith("{") }
    }
}
