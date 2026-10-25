package dev.jahir.frames.ui.activities.base

import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import com.github.javiersantos.piracychecker.PiracyChecker
import com.github.javiersantos.piracychecker.allow
import com.github.javiersantos.piracychecker.callback
import com.github.javiersantos.piracychecker.doNotAllow
import com.github.javiersantos.piracychecker.enums.InstallerID
import com.github.javiersantos.piracychecker.enums.PirateApp
import com.github.javiersantos.piracychecker.onError
import com.github.javiersantos.piracychecker.piracyChecker
import dev.jahir.frames.R
import dev.jahir.frames.data.Preferences
import dev.jahir.frames.extensions.context.getAppName
import dev.jahir.frames.extensions.context.openLink
import dev.jahir.frames.extensions.context.string
import dev.jahir.frames.extensions.fragments.mdDialog
import dev.jahir.frames.extensions.fragments.message
import dev.jahir.frames.extensions.fragments.negativeButton
import dev.jahir.frames.extensions.fragments.positiveButton
import dev.jahir.frames.extensions.fragments.title
import dev.jahir.frames.extensions.resources.hasContent
import dev.jahir.frames.extensions.views.snackbar

abstract class BaseLicenseCheckerActivity<out P : Preferences> : BaseChangelogDialogActivity<P>() {

    var licenseCheckEnabled: Boolean = false
        private set

    private var checker: PiracyChecker? = null

    private var licenseCheckDialog: AlertDialog? = null
    private var licenseCheckCover: View? = null

    open fun amazonInstallsEnabled(): Boolean = false
    open fun checkLPF(): Boolean = true
    open fun checkStores(): Boolean = true
    abstract fun getLicKey(): String?

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        startLicenseCheck()
    }

    override fun onDestroy() {
        super.onDestroy()
        destroyChecker()
        try {
            licenseCheckDialog?.dismiss()
        } catch (_: Exception) {
        }
        licenseCheckDialog = null
    }

    fun destroyChecker() {
        checker?.destroy()
        checker = null
    }

    private fun startLicenseCheck(force: Boolean = false) {
        destroyChecker()
        val newChecker = getLicenseChecker() ?: run {
            licenseCheckEnabled = false
            preferences.functionalDashboard = true
            if (isUpdate) showChangelog()
            return
        }
        checker = newChecker
        licenseCheckEnabled = true
        if (!isUpdate && preferences.functionalDashboard && !force) return
        // Users who passed a check before keep using the app while it runs again after an update
        if (!preferences.functionalDashboard) showLicenseCheckCover()
        with(newChecker) {
            callback {
                allow { showLicensedSnack(isUpdate, force) }
                doNotAllow { _, app -> showNotLicensedDialog(app) }
                onError { showLicenseErrorDialog() }
            }
        }
        // Started once the layout is attached, so the snackbar and dialogs it shows have a window
        window.decorView.post {
            if (checker === newChecker && !isFinishing && !isDestroyed) newChecker.start()
        }
    }

    private fun showLicenseCheckCover() {
        if (licenseCheckCover != null) return
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        licenseCheckCover = layoutInflater.inflate(R.layout.view_license_check, content, false)
            .also {
                content.addView(it)
                it.requestFocus()
            }
    }

    private fun hideLicenseCheckCover() {
        licenseCheckCover?.let { (it.parent as? ViewGroup)?.removeView(it) }
        licenseCheckCover = null
    }

    // Not really needed to override
    open fun getLicenseChecker(): PiracyChecker? {
        destroyChecker()
        val licKey = getLicKey().orEmpty()
        return piracyChecker {
            if (licKey.hasContent() && licKey.length > 50) enableGooglePlayLicensing(licKey)
            enableInstallerId(InstallerID.GOOGLE_PLAY)
            if (amazonInstallsEnabled()) enableInstallerId(InstallerID.AMAZON_APP_STORE)
            if (checkLPF()) enableUnauthorizedAppsCheck()
            if (checkStores()) enableStoresCheck()
            enableDebugCheck()
        }
    }

    private fun showLicensedSnack(update: Boolean, force: Boolean = false) {
        licenseCheckDialog?.dismiss()
        hideLicenseCheckCover()
        preferences.functionalDashboard = true
        if (!update || force) {
            currentSnackbar =
                snackbar(
                    string(R.string.license_valid_snack, getAppName()),
                    anchorViewId = snackbarAnchorId
                )
        } else {
            showChangelog()
        }
    }

    private fun showNotLicensedDialog(pirateApp: PirateApp?) {
        licenseCheckDialog?.dismiss()
        preferences.functionalDashboard = false
        val pirateAppName = pirateApp?.name ?: ""
        val content = if (pirateAppName.hasContent()) {
            string(
                R.string.license_invalid_content_patching_app, pirateAppName
            )
        } else {
            string(R.string.license_invalid_content_ungenuine_installation, getAppName())
        }
        showLicenseCheckCover()
        licenseCheckDialog = mdDialog {
            title(R.string.license_invalid_title)
            message(content)
            positiveButton(R.string.close) { finish() }
            negativeButton(R.string.get) {
                openLink(PLAY_STORE_LINK_PREFIX + packageName)
                finish()
            }
        }
        // The app is not usable without a license, so the only ways out are the buttons
        licenseCheckDialog?.setCancelable(false)
        licenseCheckDialog?.show()
    }

    private fun showLicenseErrorDialog() {
        licenseCheckDialog?.dismiss()
        preferences.functionalDashboard = false
        showLicenseCheckCover()
        licenseCheckDialog = mdDialog {
            title(R.string.error)
            message(R.string.license_error_content)
            positiveButton(R.string.close) { finish() }
            negativeButton(R.string.try_now) { startLicenseCheck(true) }
        }
        licenseCheckDialog?.setCancelable(false)
        licenseCheckDialog?.show()
    }

    companion object {
        const val PLAY_STORE_LINK_PREFIX = "https://play.google.com/store/apps/details?id="
    }
}
