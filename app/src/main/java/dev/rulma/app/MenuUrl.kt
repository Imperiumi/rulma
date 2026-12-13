package dev.rulma.app

import java.net.URI

/**
 * Normalises an optional school-menu URL.
 *
 * Cleartext `http://` addresses are upgraded to HTTPS so they match the app's
 * network security policy. Blank values, non-HTTP schemes and addresses
 * without a host are rejected (null).
 */
fun normalizeMenuUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    val candidate = when {
        trimmed.startsWith("https://", ignoreCase = true) ->
            "https://" + trimmed.substring(8)
        trimmed.startsWith("http://", ignoreCase = true) ->
            "https://" + trimmed.substring(7)
        trimmed.contains("://") -> return null
        else -> "https://$trimmed"
    }

    return runCatching {
        val uri = URI(candidate)
        candidate.takeIf {
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }
    }.getOrNull()
}
