package dev.nkanf.picostore.core.state

import android.content.Context
import org.json.JSONArray

/** Seed data identifies installed packages only. It cannot establish current price or availability. */
internal object CatalogSeedLoader {
    fun knownPackages(context: Context): Set<String> = runCatching {
        val entries = JSONArray(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
        buildSet {
            for (i in 0 until entries.length()) {
                entries.optJSONObject(i)?.optString("packageName")?.takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }.getOrDefault(emptySet())
}
