package y1.advanced.app.data

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.text.Collator

internal fun normalizeTag(raw: String): String =
    raw.trim().replace(Regex("\\s+"), " ").take(24).replaceFirstChar { it.titlecase() }

internal fun sortedTags(tags: Collection<String>): List<String> {
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
    return tags.sortedWith { a, b -> collator.compare(a, b).takeIf { it != 0 } ?: a.compareTo(b) }
}

internal fun cleanTags(tags: Collection<String>): List<String> {
    val seen = mutableSetOf<String>()
    return sortedTags(tags.mapNotNull { raw ->
        val clean = normalizeTag(raw)
        if (clean.isEmpty() || !seen.add(clean.lowercase())) null else clean
    })
}

internal fun renamedTags(tags: List<String>, from: String, to: String): List<String> =
    if (tags.none { it.equals(from, ignoreCase = true) }) tags
    else cleanTags(tags.mapNotNull { if (it.equals(from, ignoreCase = true)) to.ifEmpty { null } else it })

interface TagLibrary {
    val tags: List<String>
    fun uses(tag: String): Int
    fun rename(from: String, to: String)
    fun delete(tag: String)

    companion object {
        fun of(tags: List<String>): TagLibrary = object : TagLibrary {
            override val tags = cleanTags(tags)
            override fun uses(tag: String) = 0
            override fun rename(from: String, to: String) {}
            override fun delete(tag: String) {}
        }
        val None = of(emptyList())
    }
}
