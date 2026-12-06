/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import java.io.IOException
import java.net.URI
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

internal const val RELEASE_REPO = "Adiker/kdeconnect-android-shizuku-independent"
internal const val APK_NAME = "kdeconnect-shizuku.apk"
internal const val MAX_APK_BYTES = 64L * 1024 * 1024

internal data class UpdateRelease(val version: String, val url: URI, val size: Long, val sha256: String)

internal object ReleasePolicy {
    private val versionPattern = Regex("""(?:0|[1-9][0-9]{0,8})\.(?:0|[1-9][0-9]{0,8})\.(?:0|[1-9][0-9]{0,8})(?:\.[1-9][0-9]{0,8})?""")
    private val tagPattern = Regex("v(${versionPattern.pattern})-shizuku-clipboard")
    private val digestPattern = Regex("sha256:([a-f0-9]{64})")
    private val json = Json { ignoreUnknownKeys = true }

    // Only the stable release stream of this fork is supported. A newer stable
    // release that can't be verified is an error, not "you're up to date".
    fun select(body: String, currentVersion: String): UpdateRelease? {
        val release = json.decodeFromString<Release>(body)
        if (release.draft || release.prerelease) return null
        val version = tagPattern.matchEntire(release.tag)?.groupValues?.get(1)
            ?: throw IOException("Unexpected release tag")
        if (!isNewer(version, currentVersion)) return null

        val apk = release.assets.singleOrNull { it.name == APK_NAME }
            ?: throw IOException("Expected exactly one release APK")
        val expectedUrl = "https://github.com/$RELEASE_REPO/releases/download/${release.tag}/$APK_NAME"
        if (apk.url != expectedUrl || apk.state != "uploaded" || apk.size !in 1..MAX_APK_BYTES) {
            throw IOException("Unexpected release APK metadata")
        }
        val digest = digestPattern.matchEntire(apk.digest.orEmpty())?.groupValues?.get(1)
            ?: throw IOException("Missing or invalid release APK digest")
        return UpdateRelease(version, URI(expectedUrl), apk.size, digest)
    }

    fun fromSavedState(version: String, currentVersion: String, size: Long, digest: String?): UpdateRelease? {
        val tag = "v$version-shizuku-clipboard"
        if (!tagPattern.matches(tag) || !isNewer(version, currentVersion) || size !in 1..MAX_APK_BYTES ||
            digest == null || !digestPattern.matches("sha256:$digest")
        ) return null
        return UpdateRelease(version, URI("https://github.com/$RELEASE_REPO/releases/download/$tag/$APK_NAME"), size, digest)
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        if (!versionPattern.matches(current)) throw IOException("Unsupported installed version")
        fun parts(value: String) = value.split('.').map(String::toInt).let { if (it.size == 3) it + 0 else it }
        return parts(candidate).zip(parts(current)).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
    }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val draft: Boolean,
        val prerelease: Boolean,
        val assets: List<Asset>,
    )

    @Serializable
    private data class Asset(
        val name: String,
        val state: String,
        val size: Long,
        @SerialName("browser_download_url") val url: String,
        val digest: String? = null,
    )
}
