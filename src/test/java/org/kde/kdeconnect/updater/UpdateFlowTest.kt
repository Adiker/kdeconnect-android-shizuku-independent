/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateFlowTest {
    @get:Rule val folder = TemporaryFolder()

    private val release = checkNotNull(ReleasePolicy.fromSavedState("1.37.10", "1.37.6", 3, "a".repeat(64)))

    @Test
    fun failedCheckRetriesBeforeDailyInterval() {
        val now = 1_000_000L
        val timing = UpdateCheckTiming().failed(now)
        assertEquals(0L, timing.dailyCheck)
        assertFalse(timing.due(now + UpdateCheckTiming.RETRY_INTERVAL_MS - 1))
        assertTrue(timing.due(now + UpdateCheckTiming.RETRY_INTERVAL_MS))
        assertFalse(timing.upToDateOrDeferred(now).due(now + UpdateCheckTiming.RETRY_INTERVAL_MS))
    }

    @Test
    fun offersAreRetainedAndPermissionAllowsOnlyOneDownload() {
        val flow = UpdateFlow().apply { found(release) }
        assertFalse(flow.permissionReturned(true)) // no permission was requested
        assertEquals(release, flow.available)
        flow.waitForPermission()
        assertNull(flow.takeApprovedDownload())
        assertTrue(flow.permissionReturned(false))
        assertEquals(release, flow.available)
        assertNull(flow.takeApprovedDownload())
        flow.waitForPermission()
        assertTrue(flow.permissionReturned(true))
        assertEquals(release, flow.takeApprovedDownload())
        assertNull(flow.takeApprovedDownload())
        assertEquals(release, flow.available) // cancel/retry still possible
        flow.clear()
        assertNull(flow.available)
    }

    @Test
    fun cancellationDuringPreparationDoesNotInvokeInstallerAndRemovesPartialFile() {
        val apk = folder.newFile()
        var handoffs = 0
        assertThrows(CancellationException::class.java) {
            runBlocking {
                deliverVerifiedApk(apk, Dispatchers.Unconfined, { throw CancellationException() }) { handoffs++; true }
            }
        }
        assertEquals(0, handoffs)
        assertFalse(apk.exists())
    }

    @Test
    fun failedVerificationOrUnavailableForegroundNeverRetainsApk() {
        val invalid = folder.newFile()
        assertThrows(IOException::class.java) {
            runBlocking {
                deliverVerifiedApk(invalid, Dispatchers.Unconfined, { throw IOException() }) { error("Unexpected handoff") }
            }
        }
        assertFalse(invalid.exists())

        val noForeground = folder.newFile()
        runBlocking { deliverVerifiedApk(noForeground, Dispatchers.Unconfined, {}) { false } }
        assertFalse(noForeground.exists())
    }

    @Test
    fun cancellationAfterInstallerHandoffDoesNotRemoveItsFile() {
        val apk = folder.newFile()
        runBlocking {
            launch {
                val job = coroutineContext[Job]!!
                deliverVerifiedApk(apk, Dispatchers.Default, {}, {
                    job.cancel()
                    true
                })
            }.join()
        }
        assertTrue(apk.exists())
    }
}
