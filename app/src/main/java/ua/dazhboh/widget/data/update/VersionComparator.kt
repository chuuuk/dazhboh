package ua.dazhboh.widget.data.update

/**
 * Semantic version comparator supporting tags with or without a leading `v`
 * (e.g. `"v1.1.7"`, `"1.1.6"`, `"v1.2.0-beta.1"`).
 */
object VersionComparator {

    private data class ParsedVersion(
        val numbers: List<Int>,
        val preRelease: String?
    )

    /**
     * Returns `true` if [latestTag] represents a strictly newer version than [currentVersion].
     */
    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val latest = parse(latestTag) ?: return false
        val current = parse(currentVersion) ?: return false
        return compare(latest, current) > 0
    }

    /**
     * Strips leading `v`/`V` and surrounding whitespace from a release tag.
     */
    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    private fun parse(raw: String): ParsedVersion? {
        val normalized = normalizeVersion(raw)
        if (normalized.isBlank()) return null

        val withoutBuildMeta = normalized.substringBefore('+')
        val dashIdx = withoutBuildMeta.indexOf('-')
        val corePart = if (dashIdx >= 0) withoutBuildMeta.substring(0, dashIdx) else withoutBuildMeta
        val preRelease = if (dashIdx >= 0) {
            withoutBuildMeta.substring(dashIdx + 1).trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val segments = corePart.split('.')
        if (segments.isEmpty()) return null
        val numbers = segments.map { seg ->
            seg.trim().toIntOrNull() ?: return null
        }
        return ParsedVersion(numbers = numbers, preRelease = preRelease)
    }

    private fun compare(a: ParsedVersion, b: ParsedVersion): Int {
        val maxLen = maxOf(a.numbers.size, b.numbers.size)
        for (i in 0 until maxLen) {
            val av = a.numbers.getOrElse(i) { 0 }
            val bv = b.numbers.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }

        // Stable release (preRelease == null) is newer than a pre-release of the same core version
        return when {
            a.preRelease == null && b.preRelease == null -> 0
            a.preRelease == null && b.preRelease != null -> 1
            a.preRelease != null && b.preRelease == null -> -1
            else -> comparePreRelease(a.preRelease!!, b.preRelease!!)
        }
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val aParts = a.split('.')
        val bParts = b.split('.')
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val ap = aParts.getOrNull(i) ?: return -1
            val bp = bParts.getOrNull(i) ?: return 1
            val aInt = ap.toIntOrNull()
            val bInt = bp.toIntOrNull()
            val cmp = when {
                aInt != null && bInt != null -> aInt.compareTo(bInt)
                aInt != null && bInt == null -> -1
                aInt == null && bInt != null -> 1
                else -> ap.compareTo(bp, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }
}
