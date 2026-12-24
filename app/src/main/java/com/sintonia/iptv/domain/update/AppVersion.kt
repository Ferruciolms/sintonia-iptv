package com.sintonia.iptv.domain.update

/**
 * Semantic version parser & comparator supporting tags like "v1.0", "1.0.1", "v2.1.0-beta.1",
 * plus optional build-number tie-breaking from APK names like "Sintonia-v1.0-b2-release.apk".
 */
data class AppVersion(
    val parts: List<Int>,
    val preRelease: String? = null
) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        val maxLen = maxOf(parts.size, other.parts.size)
        for (i in 0 until maxLen) {
            val a = parts.getOrElse(i) { 0 }
            val b = other.parts.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        // Stable release (preRelease == null) is always newer than a pre-release of the same core version
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> comparePreRelease(preRelease, other.preRelease)
        }
    }

    companion object {
        private val BUILD_CODE_REGEX = Regex("""-b(\d+)(?:-|\.)""", RegexOption.IGNORE_CASE)

        fun parse(raw: String): AppVersion? {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            if (cleaned.isEmpty()) return null

            val withoutBuildMeta = cleaned.substringBefore('+')
            val dashIndex = withoutBuildMeta.indexOf('-')
            val corePart = if (dashIndex >= 0) withoutBuildMeta.substring(0, dashIndex) else withoutBuildMeta
            val prePart = if (dashIndex >= 0) {
                withoutBuildMeta.substring(dashIndex + 1).takeIf { it.isNotBlank() }
            } else {
                null
            }

            if (corePart.isBlank()) return null
            val numericParts = corePart.split('.').map { segment ->
                segment.toIntOrNull() ?: return null
            }
            if (numericParts.isEmpty() || numericParts.any { it < 0 }) return null

            return AppVersion(parts = numericParts, preRelease = prePart)
        }

        fun extractBuildCode(apkFileName: String): Int? =
            BUILD_CODE_REGEX.find(apkFileName)?.groupValues?.getOrNull(1)?.toIntOrNull()

        /**
         * Returns true if [remoteTagOrVersion] (with optional [remoteApkName] build tie-breaker)
         * is strictly newer than [currentVersionName] / [currentVersionCode].
         */
        fun isRemoteNewer(
            remoteTagOrVersion: String,
            currentVersionName: String,
            currentVersionCode: Int,
            remoteApkName: String? = null
        ): Boolean {
            val remote = parse(remoteTagOrVersion) ?: return false
            val current = parse(currentVersionName) ?: return false
            val cmp = remote.compareTo(current)
            if (cmp != 0) return cmp > 0

            val remoteBuild = remoteApkName?.let(::extractBuildCode) ?: return false
            return remoteBuild > currentVersionCode
        }

        private fun comparePreRelease(a: String, b: String): Int {
            val aTokens = a.split('.')
            val bTokens = b.split('.')
            val max = maxOf(aTokens.size, bTokens.size)
            for (i in 0 until max) {
                val at = aTokens.getOrNull(i) ?: return -1
                val bt = bTokens.getOrNull(i) ?: return 1
                val ai = at.toIntOrNull()
                val bi = bt.toIntOrNull()
                val cmp = when {
                    ai != null && bi != null -> ai.compareTo(bi)
                    ai != null -> -1 // numeric identifiers have lower precedence than non-numeric
                    bi != null -> 1
                    else -> at.compareTo(bt, ignoreCase = true)
                }
                if (cmp != 0) return cmp
            }
            return 0
        }
    }
}
