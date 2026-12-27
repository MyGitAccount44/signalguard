package com.tgspamshield.domain.update

data class SemanticVersion(
    val segments: List<Int>,
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        val maxLen = maxOf(segments.size, other.segments.size)
        for (i in 0 until maxLen) {
            val left = segments.getOrElse(i) { 0 }
            val right = other.segments.getOrElse(i) { 0 }
            if (left != right) {
                return left.compareTo(right)
            }
        }
        return 0
    }

    companion object {
        fun parse(raw: String): SemanticVersion? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val withoutPrefix = if (trimmed.startsWith("v", ignoreCase = true)) {
                trimmed.substring(1).trim()
            } else {
                trimmed
            }

            val core = withoutPrefix
                .substringBefore('-')
                .substringBefore('+')
                .trim()
            if (core.isEmpty()) return null

            val parts = core.split('.')
            if (parts.isEmpty() || parts.any { it.isEmpty() }) return null

            val parsedSegments = ArrayList<Int>(parts.size)
            for (part in parts) {
                if (!part.all { it.isDigit() }) return null
                val number = part.toIntOrNull() ?: return null
                parsedSegments.add(number)
            }
            return SemanticVersion(parsedSegments)
        }
    }
}

fun compareVersions(current: String, candidate: String): Int {
    val currentVersion = SemanticVersion.parse(current) ?: return 0
    val candidateVersion = SemanticVersion.parse(candidate) ?: return 0
    return currentVersion.compareTo(candidateVersion)
}

fun isNewerVersion(current: String, candidate: String): Boolean {
    val currentVersion = SemanticVersion.parse(current) ?: return false
    val candidateVersion = SemanticVersion.parse(candidate) ?: return false
    return candidateVersion > currentVersion
}
