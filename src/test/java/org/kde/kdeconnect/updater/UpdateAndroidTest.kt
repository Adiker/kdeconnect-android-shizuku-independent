/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
import android.os.Parcel
import io.mockk.every
import io.mockk.mockk
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class UpdateAndroidTest {
    @get:Rule val folder = TemporaryFolder()

    private val release = checkNotNull(ReleasePolicy.fromSavedState("1.37.10", "1.37.6", 3, "a".repeat(64)))

    @Test
    fun restoresPendingPermissionAfterParcelRoundTripAndIgnoresAlreadyInstalledVersion() {
        val before = UpdateFlow().apply { found(release); waitForPermission() }
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(before.toSavedState())
            parcel.setDataPosition(0)
            val snapshot = parcel.readBundle()
            val recreated = restoreUpdateFlow(snapshot, "1.37.6")
            assertEquals(InstallConsent.WAITING_FOR_PERMISSION, recreated.consent)
            assertTrue(recreated.permissionReturned(true))
            assertEquals(release, recreated.takeApprovedDownload())
            assertNull(recreated.takeApprovedDownload())
            assertNull(restoreUpdateFlow(snapshot, "1.37.10").available)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun coldStartRecoversTheOfferButNotPermissionConsent() {
        val app: Application = RuntimeEnvironment.getApplication()
        val preferences = app.getSharedPreferences("updater-test-offers", Context.MODE_PRIVATE)
        val store = UpdateOfferStore(preferences)
        store.write(release)
        val fresh = restoreUpdateFlow(null, "1.37.6").apply { available = store.read("1.37.6") }
        assertEquals(release, fresh.available)
        assertEquals(InstallConsent.NONE, fresh.consent)
        assertNull(fresh.takeApprovedDownload())
        assertNull(store.read("1.37.10"))
        store.write(null)
        assertNull(store.read("1.37.6"))
    }

    @Test
    @Config(sdk = [27, 28])
    fun archiveGateReadsPlatformCertificatesAndRejectsMismatches() {
        val manager = mockk<PackageManager>()
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val file = folder.newFile("candidate.apk")
        val own = Signature("0102")
        val other = Signature("0304")
        val installed = apkInfo("1.37.6", 13706, own)
        val newer = apkInfo("1.37.10", 13710, own)
        every { manager.getPackageInfo(installed.packageName, flags) } returns installed
        every { manager.getPackageArchiveInfo(file.absolutePath, flags) } returns newer
        UpdateInstaller.verifyArchive(manager, installed.packageName, file, "1.37.10")

        for ((invalid, reason) in listOf(
            apkInfo("1.37.10", 13710, other) to UpdateRejection.APK_SIGNER,
            apkInfo("1.37.10", 13706, own) to UpdateRejection.APK_VERSION_CODE,
        )) {
            every { manager.getPackageArchiveInfo(file.absolutePath, flags) } returns invalid
            val error = assertThrows(UpdateRejectedException::class.java) {
                UpdateInstaller.verifyArchive(manager, installed.packageName, file, "1.37.10")
            }
            assertEquals(reason, error.reason)
        }
        every { manager.getPackageArchiveInfo(file.absolutePath, flags) } returns null
        assertEquals(UpdateRejection.INVALID_ARCHIVE, assertThrows(UpdateRejectedException::class.java) {
            UpdateInstaller.verifyArchive(manager, installed.packageName, file, "1.37.10")
        }.reason)
    }

    @Test
    fun installerGetsOnlyReadAccessToThePrivateCacheFile() {
        val app: Application = RuntimeEnvironment.getApplication()
        val path = File(app.cacheDir, "app-updates").apply { mkdirs() }
        val apk = File.createTempFile("update-", ".apk", path)
        try {
            val intent = UpdateInstaller.installIntent(app, apk)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("application/vnd.android.package-archive", intent.type)
            assertEquals("content", intent.data?.scheme)
            assertEquals("${app.packageName}.fileprovider", intent.data?.authority)
            assertEquals("/app_updates/${apk.name}", intent.data?.path)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        } finally {
            apk.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun apkInfo(name: String, code: Int, signer: Signature) = PackageInfo().apply {
        packageName = "org.kde.kdeconnect_tp"
        versionName = name
        versionCode = code
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signingInfo = mockk<SigningInfo>().also { every { it.apkContentsSigners } returns arrayOf(signer) }
        } else {
            signatures = arrayOf(signer)
        }
    }
}
