/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.kde.kdeconnect_tp.BuildConfig
import org.kde.kdeconnect_tp.R

internal class UpdateController(private val activity: AppCompatActivity) : DefaultLifecycleObserver {
    private val preferences by lazy { PreferenceManager.getDefaultSharedPreferences(activity) }
    private val offers by lazy { UpdateOfferStore(preferences) }
    private var work: Job? = null
    private var notice: Snackbar? = null
    private var dialog: AlertDialog? = null
    private var flow = UpdateFlow()

    private val installPermission = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val allowed = canInstall()
        if (flow.permissionReturned(allowed)) {
            if (!allowed) toast(R.string.updater_permission_denied)
            if (isResumed()) resumeForeground()
        }
    }

    fun attach() {
        flow = restoreUpdateFlow(activity.savedStateRegistry.consumeRestoredStateForKey(STATE_KEY), BuildConfig.VERSION_NAME)
        if (flow.available == null) flow.available = offers.read(BuildConfig.VERSION_NAME)
        activity.savedStateRegistry.registerSavedStateProvider(STATE_KEY) { flow.toSavedState() }
        activity.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) = resumeForeground()

    private fun resumeForeground() {
        if (work?.isActive == true || dialog?.isShowing == true ||
            flow.consent == InstallConsent.WAITING_FOR_PERMISSION
        ) return

        flow.takeApprovedDownload()?.let {
            // The grant may have changed again before resuming.
            if (canInstall()) download(it) else toast(R.string.updater_permission_denied)
            return
        }
        if (!automaticEnabled()) return
        val release = flow.available
        if (release != null) {
            showNotice(release)
        } else if (timing().due(System.currentTimeMillis())) {
            check(manual = false)
        }
    }

    override fun onPause(owner: LifecycleOwner) {
        work?.cancel()
        work = null
        hideNotice()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        dialog?.dismiss()
    }

    fun checkNow() {
        if (work?.isActive == true || flow.consent != InstallConsent.NONE) {
            toast(R.string.updater_busy)
            return
        }
        hideNotice()
        flow.available?.let {
            offer(it)
            return
        }
        toast(R.string.updater_checking)
        check(manual = true)
    }

    private fun check(manual: Boolean) {
        work = activity.lifecycleScope.launch {
            val result = try {
                Result.success(GitHubUpdates.check(BuildConfig.VERSION_NAME))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (!isResumed()) return@launch
            val now = System.currentTimeMillis()
            val release = result.getOrElse {
                recordTiming(timing().failed(now))
                Log.w(TAG, "Update check failed (${it.javaClass.simpleName})")
                if (manual) toast(R.string.updater_check_failed)
                return@launch
            }
            if (release == null) {
                flow.clear()
                offers.write(null)
                recordTiming(timing().upToDateOrDeferred(now))
                if (manual) toast(R.string.updater_current)
            } else {
                flow.found(release)
                offers.write(release)
                if (manual) offer(release) else if (automaticEnabled()) showNotice(release)
            }
        }
    }

    private fun automaticEnabled() = preferences.getBoolean(AUTO_CHECK_KEY, false)

    private fun timing() = UpdateCheckTiming(preferences.getLong(LAST_CHECK_KEY, 0), preferences.getLong(FAILED_CHECK_KEY, 0))

    private fun recordTiming(timing: UpdateCheckTiming) = preferences.edit {
        putLong(LAST_CHECK_KEY, timing.dailyCheck)
        putLong(FAILED_CHECK_KEY, timing.failedCheck)
    }

    private fun showNotice(release: UpdateRelease) {
        if (notice?.isShownOrQueued == true) return
        notice = Snackbar.make(
            activity.findViewById(android.R.id.content),
            activity.getString(R.string.updater_available, release.version),
            Snackbar.LENGTH_INDEFINITE,
        ).setAction(R.string.updater_details) { offer(release) }.also { it.show() }
    }

    private fun hideNotice() {
        notice?.dismiss()
        notice = null
    }

    private fun offer(release: UpdateRelease) {
        if (!isResumed() || dialog?.isShowing == true) return
        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.updater_available, release.version))
            .setMessage(R.string.updater_confirmation)
            .setNegativeButton(R.string.updater_later) { _, _ ->
                flow.clear()
                offers.write(null)
                recordTiming(timing().upToDateOrDeferred(System.currentTimeMillis()))
            }
            .setPositiveButton(R.string.updater_download) { _, _ -> requestInstall(release) }
            .show()
    }

    private fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activity.packageManager.canRequestPackageInstalls()

    private fun requestInstall(release: UpdateRelease) {
        if (canInstall()) {
            download(release)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                flow.waitForPermission()
                installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", activity.packageName, null)))
            } catch (_: ActivityNotFoundException) {
                flow.permissionReturned(false)
                toast(R.string.updater_installer_unavailable)
            }
        }
    }

    private fun download(release: UpdateRelease) {
        if (work?.isActive == true) return
        hideNotice()
        work = activity.lifecycleScope.launch {
            toast(R.string.updater_downloading)
            try {
                UpdateInstaller.withVerifiedApk(activity.applicationContext, release) { apk ->
                    if (!isResumed()) false else {
                        activity.startActivity(UpdateInstaller.installIntent(activity, apk))
                        true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateRejectedException) {
                Log.w(TAG, "Update rejected: ${e.reason}")
                toast(R.string.updater_verification_failed)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "No Android package installer available")
                toast(R.string.updater_installer_unavailable)
            } catch (e: Exception) {
                Log.w(TAG, "Update handoff failed (${e.javaClass.simpleName})")
                toast(R.string.updater_install_failed)
            }
        }
    }

    private fun isResumed() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun toast(message: Int) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    companion object {
        const val AUTO_CHECK_KEY = "github_auto_update_check"
        private const val LAST_CHECK_KEY = "github_last_update_check"
        private const val FAILED_CHECK_KEY = "github_last_update_failure"
        private const val STATE_KEY = "github_updater_state"
        private const val TAG = "GitHubUpdater"
    }
}
