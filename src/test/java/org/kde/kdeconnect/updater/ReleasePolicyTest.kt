/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ReleasePolicyTest {
    private val digest = "a".repeat(64)

    @Test
    fun selectsOnlyAnUploadedAndVerifiableNewerApk() {
        val update = ReleasePolicy.select(release(), "1.37.9")!!
        assertEquals("1.37.10", update.version)
        assertEquals(apkUrl(), update.url.toString())
        assertEquals(123L, update.size)
        assertEquals(digest, update.sha256)
    }

    @Test
    fun skipsCurrentOlderDraftAndPrerelease() {
        assertNull(ReleasePolicy.select(release(), "1.37.10"))
        assertNull(ReleasePolicy.select(release(), "1.38.0"))
        assertNull(ReleasePolicy.select(release(draft = true), "1.37.9"))
        assertNull(ReleasePolicy.select(release(prerelease = true), "1.37.9"))
    }

    @Test
    fun acceptsForkRevisionAndOrdersTheNextUpstreamReleaseAboveIt() {
        val tag = "v1.37.6.1-shizuku-clipboard"
        val revision = release(tag = tag, assets = asset(apkUrl(tag)))
        assertEquals("1.37.6.1", ReleasePolicy.select(revision, "1.37.6")?.version)
        assertNull(ReleasePolicy.select(revision, "1.37.6.1"))
        assertNull(ReleasePolicy.select(revision, "1.37.6.2"))
        val next = "v1.37.7-shizuku-clipboard"
        assertEquals("1.37.7", ReleasePolicy.select(release(tag = next, assets = asset(apkUrl(next))), "1.37.6.1")?.version)
        assertEquals("1.37.6.1", ReleasePolicy.fromSavedState("1.37.6.1", "1.37.6", 123, digest)?.version)
        reject(release(tag = "v1.37.6.0-shizuku-clipboard"))
    }

    @Test
    fun rejectsForeignChannelMissingAndDuplicateAssets() {
        reject(release(tag = "v1.37.10"))
        reject(release(assets = ""))
        reject(release(assets = "${asset()},${asset()}"))
        reject(release(assets = asset(url = "https://github.com/KDE/kdeconnect-android/releases/download/v1.37.10/$APK_NAME")))
    }

    @Test
    fun rejectsMissingDigestAndUnexpectedSizesOrStates() {
        reject(release(assets = asset().replace("\"sha256:$digest\"", "null")))
        reject(release(assets = asset().replace(digest, "1234")))
        reject(release(assets = asset(size = 0)))
        reject(release(assets = asset(size = MAX_APK_BYTES + 1)))
        reject(release(assets = asset().replace("uploaded", "open")))
    }

    private fun reject(body: String) {
        assertThrows(IOException::class.java) { ReleasePolicy.select(body, "1.37.9") }
    }

    private fun release(
        tag: String = "v1.37.10-shizuku-clipboard",
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: String = asset(),
    ) = """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"assets":[$assets],"id":123}"""

    private fun asset(url: String = apkUrl(), size: Long = 123) =
        """{"name":"$APK_NAME","state":"uploaded","size":$size,"browser_download_url":"$url","digest":"sha256:$digest"}"""

    private fun apkUrl(tag: String = "v1.37.10-shizuku-clipboard") =
        "https://github.com/$RELEASE_REPO/releases/download/$tag/$APK_NAME"
}
