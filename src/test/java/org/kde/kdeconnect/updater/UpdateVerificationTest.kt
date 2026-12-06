/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVerificationTest {
    private val url = URI("https://github.com/$RELEASE_REPO/releases/download/v1.37.10-shizuku-clipboard/$APK_NAME")
    private val data = "abc".toByteArray()
    private val release = UpdateRelease("1.37.10", url, 3, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")

    @Test
    fun acceptsExactLengthAndDigest() {
        val out = ByteArrayOutputStream()
        runBlocking { copyVerifiedApk(release, data.inputStream(), out) }
        assertArrayEquals(data, out.toByteArray())
    }

    @Test
    fun rejectsTruncatedOversizeAndTamperedDownloads() {
        for (contents in listOf("ab", "abcd", "xyz")) {
            assertThrows(IOException::class.java) {
                runBlocking { copyVerifiedApk(release, contents.byteInputStream(), ByteArrayOutputStream()) }
            }
        }
    }

    @Test
    fun allowsOnlyHttpsAssetCdnRedirects() {
        val expected = "https://release-assets.githubusercontent.com/file?signature=valid"
        assertEquals(expected, assetRedirect(url, expected).toString())
        for (target in listOf(
            null,
            "http://release-assets.githubusercontent.com/file",
            "https://release-assets.githubusercontent.com.evil.example/file",
            "https://evil.example@release-assets.githubusercontent.com/file",
            "https://release-assets.githubusercontent.com:8080/file",
            "/other/file",
        )) {
            assertThrows(IOException::class.java) { assetRedirect(url, target) }
        }
    }

    @Test
    fun requiresExactPackageAndSignersAndStrictlyIncreasingVersionCode() {
        val installed = ApkIdentity("org.kde.kdeconnect_tp", "1.37.6", 13706, setOf("fork"))
        val candidate = installed.copy(versionName = "1.37.10", versionCode = 13710)
        fun accepts(apk: ApkIdentity<String>) = apkIdentityRejection(installed, apk, release.version) == null
        assertTrue(accepts(candidate))
        assertFalse(accepts(candidate.copy(packageName = "org.kde.kdeconnect_tp.debug")))
        assertFalse(accepts(candidate.copy(versionName = "1.37.11")))
        assertFalse(accepts(candidate.copy(versionCode = installed.versionCode)))
        assertFalse(accepts(candidate.copy(versionCode = installed.versionCode - 1)))
        assertFalse(accepts(candidate.copy(signers = setOf("foreign"))))
        assertFalse(accepts(candidate.copy(signers = setOf("fork", "foreign"))))
        assertEquals(UpdateRejection.APK_SIGNER, apkIdentityRejection(installed.copy(signers = emptySet()), candidate.copy(signers = emptySet()), release.version))
    }

    @Test
    fun checksAtMostDailyAndRecoversFromClockRollback() {
        val day = 86_400_000L
        assertTrue(isAutomaticCheckDue(2 * day, 0))
        assertTrue(isAutomaticCheckDue(2 * day, day))
        assertTrue(isAutomaticCheckDue(day, 2 * day))
        assertFalse(isAutomaticCheckDue(2 * day - 1, day))
    }
}
