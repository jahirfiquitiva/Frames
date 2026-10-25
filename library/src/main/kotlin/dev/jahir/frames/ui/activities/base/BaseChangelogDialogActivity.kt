package dev.jahir.frames.ui.activities.base

import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.app.AlertDialog
import dev.jahir.frames.R
import dev.jahir.frames.data.Preferences
import dev.jahir.frames.extensions.context.currentVersionCode
import dev.jahir.frames.ui.fragments.buildChangelogDialog

abstract class BaseChangelogDialogActivity<out P : Preferences> : BaseSearchableActivity<P>() {

    private val changelogDialog: AlertDialog? by lazy { buildChangelogDialog() }

    /**
     * Whether this launch is the first one after an update. It is worked out once, because the
     * current version is saved right after, and the license check and the changelog both read it.
     */
    internal var isUpdate: Boolean = false
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isUpdate = currentVersionCode > preferences.lastVersion
        preferences.lastVersion = currentVersionCode
    }

    fun showChangelog(force: Boolean = false) {
        if (isUpdate || force) changelogDialog?.show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.changelog) showChangelog(true)
        return super.onOptionsItemSelected(item)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            changelogDialog?.dismiss()
        } catch (e: Exception) {
        }
    }
}