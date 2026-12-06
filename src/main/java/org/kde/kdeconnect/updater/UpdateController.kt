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
    private var work: Job? = null
    private var notice: Snackbar? = null
    private var dialog: AlertDialog? = null
    private var pendingPermission: UpdateRelease? = null

    private val installPermission = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val release = pendingPermission
        pendingPermission = null
        if (release != null && canInstall()) download(release)
    }

    override fun onResume(owner: LifecycleOwner) {
        if (!preferences.getBoolean(AUTO_CHECK_KEY, false) || work?.isActive == true || dialog?.isShowing == true ||
            pendingPermission != null
        ) return
        val now = System.currentTimeMillis()
        val lastCheck = preferences.getLong(LAST_CHECK_KEY, 0)
        if (isAutomaticCheckDue(now, lastCheck)) check(manual = false)
    }

    override fun onPause(owner: LifecycleOwner) {
        work?.cancel()
        notice?.dismiss()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        dialog?.dismiss()
    }

    fun checkNow() {
        if (work?.isActive == true) {
            toast(R.string.updater_busy)
            return
        }
        notice?.dismiss()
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
            preferences.edit { putLong(LAST_CHECK_KEY, System.currentTimeMillis()) }
            val release = result.getOrElse {
                Log.w(TAG, "Update check failed (${it.javaClass.simpleName})")
                if (manual) toast(R.string.updater_check_failed)
                return@launch
            }
            if (release == null) {
                if (manual) toast(R.string.updater_current)
                return@launch
            }
            if (manual) {
                offer(release)
            } else if (preferences.getBoolean(AUTO_CHECK_KEY, false)) {
                notice = Snackbar.make(
                    activity.findViewById(android.R.id.content),
                    activity.getString(R.string.updater_available, release.version),
                    Snackbar.LENGTH_LONG,
                ).setAction(R.string.updater_details) { offer(release) }.also { it.show() }
            }
        }
    }

    private fun offer(release: UpdateRelease) {
        if (!isResumed() || dialog?.isShowing == true) return
        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.updater_available, release.version))
            .setMessage(R.string.updater_confirmation)
            .setNegativeButton(android.R.string.cancel, null)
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
                pendingPermission = release
                installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", activity.packageName, null)))
            } catch (_: ActivityNotFoundException) {
                pendingPermission = null
                toast(R.string.updater_install_failed)
            }
        }
    }

    private fun download(release: UpdateRelease) {
        if (work?.isActive == true) return
        work = activity.lifecycleScope.launch {
            toast(R.string.updater_downloading)
            try {
                val apk = UpdateInstaller.prepare(activity.applicationContext, release)
                if (isResumed()) {
                    try {
                        activity.startActivity(UpdateInstaller.installIntent(activity, apk))
                    } catch (e: Exception) {
                        apk.delete()
                        throw e
                    }
                } else {
                    apk.delete()
                }
            } catch (e: CancellationException) {
                throw e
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
        private const val TAG = "GitHubUpdater"
    }
}
