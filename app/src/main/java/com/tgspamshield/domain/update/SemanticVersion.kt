package com.tgspamshield.domain.update

import java.math.BigInteger

data class SemanticVersion(
    val segments: List<Int>,
    val preRelease: List<String> = emptyList(),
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
        return comparePreRelease(preRelease, other.preRelease)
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

            val withoutBuild = withoutPrefix
                .substringBefore('+')
                .trim()
            if (withoutBuild.isEmpty()) return null

            val hyphenIndex = withoutBuild.indexOf('-')
            val core = if (hyphenIndex >= 0) {
                withoutBuild.substring(0, hyphenIndex).trim()
            } else {
                withoutBuild
            }
            if (core.isEmpty()) return null

            val parts = core.split('.')
            if (parts.isEmpty() || parts.any { it.isEmpty() }) return null

            val parsedSegments = ArrayList<Int>(parts.size)
            for (part in parts) {
                if (!part.all { it.isDigit() }) return null
                val number = part.toIntOrNull() ?: return null
                parsedSegments.add(number)
            }

            val preRelease = if (hyphenIndex >= 0) {
                val rawPre = withoutBuild.substring(hyphenIndex + 1).trim()
                if (rawPre.isEmpty()) return null
                val preParts = rawPre.split('.')
                if (preParts.any { id ->
                        id.isEmpty() || !id.all { ch -> ch in '0'..'9' || ch in 'A'..'Z' || ch in 'a'..'z' || ch == '-' }
                    }
                ) {
                    return null
                }
                preParts
            } else {
                emptyList()
            }

            return SemanticVersion(parsedSegments, preRelease)
        }

        private fun comparePreRelease(left: List<String>, right: List<String>): Int {
            if (left.isEmpty() && right.isEmpty()) return 0
            if (left.isEmpty()) return 1
            if (right.isEmpty()) return -1

            val minLen = minOf(left.size, right.size)
            for (i in 0 until minLen) {
                val a = left[i]
                val b = right[i]
                if (a == b) continue

                val aIsNum = a.all { it in '0'..'9' }
                val bIsNum = b.all { it in '0'..'9' }
                return when {
                    aIsNum && bIsNum -> {
                        val aLong = a.toLongOrNull()
                        val bLong = b.toLongOrNull()
                        if (aLong != null && bLong != null) {
                            aLong.compareTo(bLong)
                        } else {
                            BigInteger(a).compareTo(BigInteger(b))
                        }
                    }
                    aIsNum -> -1
                    bIsNum -> 1
                    else -> a.compareTo(b)
                }
            }
            return left.size.compareTo(right.size)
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
