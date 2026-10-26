package dev.jahir.frames.ui.activities.base

import android.os.Bundle
import android.view.Menu
import androidx.appcompat.app.AlertDialog
import com.android.billingclient.api.ProductDetails
import dev.jahir.frames.R
import dev.jahir.frames.data.Preferences
import dev.jahir.frames.data.listeners.BillingProcessesListener
import dev.jahir.frames.data.models.BillingError
import dev.jahir.frames.data.models.CleanProductDetails
import dev.jahir.frames.data.models.DetailedPurchaseRecord
import dev.jahir.frames.data.viewmodels.BillingViewModel
import dev.jahir.frames.extensions.context.firstInstallTime
import dev.jahir.frames.extensions.context.getAppName
import dev.jahir.frames.extensions.context.string
import dev.jahir.frames.extensions.context.stringArray
import dev.jahir.frames.extensions.fragments.mdDialog
import dev.jahir.frames.extensions.fragments.message
import dev.jahir.frames.extensions.fragments.negativeButton
import dev.jahir.frames.extensions.fragments.positiveButton
import dev.jahir.frames.extensions.fragments.singleChoiceItems
import dev.jahir.frames.extensions.fragments.title
import dev.jahir.frames.extensions.resources.hasContent
import dev.jahir.frames.extensions.utils.lazyViewModel
import dev.jahir.frames.ui.fragments.viewer.IndeterminateProgressDialog

@Suppress("MemberVisibilityCanBePrivate")
abstract class BaseBillingActivity<out P : Preferences> : BaseLicenseCheckerActivity<P>(),
    BillingProcessesListener {

    val billingViewModel: BillingViewModel by lazyViewModel()
    val isBillingClientReady: Boolean
        get() = billingEnabled && billingViewModel.isBillingClientReady

    private val billingLoadingDialog: IndeterminateProgressDialog by lazy { IndeterminateProgressDialog.create() }
    private var purchasesDialog: AlertDialog? = null

    open val billingEnabled: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (billingEnabled) {
            billingViewModel.billingProcessesListener = this
            billingViewModel.observe(this)
            billingViewModel.initialize()
        }
    }

    override fun onResume() {
        super.onResume()
        if (preferences.isFirstRun && firstInstallTime > 10000) {
            preferences.isFirstRun = false
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val created = super.onCreateOptionsMenu(menu)
        menu.findItem(R.id.donate)?.isVisible =
            isBillingClientReady && getDonationItemsIds().isNotEmpty()
        return created
    }

    private fun dismissDialogs() {
        try {
            billingLoadingDialog.dismiss()
        } catch (e: Exception) {
        }
        try {
            purchasesDialog?.dismiss()
        } catch (e: Exception) {
        }
        purchasesDialog = null
    }

    override fun onDestroy() {
        super.onDestroy()
        dismissDialogs()
        billingViewModel.destroy(this)
    }

    fun showDonationsDialog() {
        if (!isBillingClientReady) {
            onProductPurchaseError(BillingError.Unavailable)
            return
        }
        val productDetailsList =
            billingViewModel.inAppProductDetails.map { CleanProductDetails(it) }
                .filter { getDonationItemsIds().contains(it.originalDetails.productId) }
        if (productDetailsList.isEmpty()) {
            onProductPurchaseError(BillingError.ItemUnavailable)
            return
        }
        dismissDialogs()
        purchasesDialog = mdDialog {
            title(R.string.donate)
            singleChoiceItems(productDetailsList, 0)
            negativeButton(android.R.string.cancel)
            positiveButton(R.string.donate) { dialog ->
                val listView = (dialog as? AlertDialog)?.listView
                if ((listView?.checkedItemCount ?: 0) > 0) {
                    val checkedItemPosition = listView?.checkedItemPosition ?: -1
                    billingViewModel.launchBillingFlow(
                        this@BaseBillingActivity,
                        productDetailsList[checkedItemPosition].originalDetails
                    )
                }
                dialog.dismiss()
            }
        }
        purchasesDialog?.show()
    }

    override fun onProductPurchaseSuccess(purchase: DetailedPurchaseRecord?) {
        dismissDialogs()
        purchasesDialog = mdDialog {
            title(R.string.donate_success_title)
            message(string(R.string.donate_success_content, getAppName()))
            positiveButton(android.R.string.ok)
        }
        purchasesDialog?.show()
    }

    override fun onProductPurchasePending(purchase: DetailedPurchaseRecord?) {
        dismissDialogs()
        purchasesDialog = mdDialog {
            title(R.string.donate_pending_title)
            message(R.string.donate_pending_content)
            positiveButton(android.R.string.ok)
        }
        purchasesDialog?.show()
    }

    override fun onProductPurchaseError(error: BillingError, purchase: DetailedPurchaseRecord?) {
        dismissDialogs()
        purchasesDialog = mdDialog {
            title(R.string.error)
            message(getBillingErrorMessage(error))
        }
        purchasesDialog?.show()
    }

    private fun getBillingErrorMessage(error: BillingError): String = when (error) {
        BillingError.Unavailable -> string(R.string.billing_error_unavailable)
        BillingError.Network -> string(R.string.billing_error_network)
        BillingError.ItemUnavailable -> string(R.string.billing_error_item_unavailable)
        BillingError.AlreadyOwned -> string(R.string.billing_error_already_owned)
        BillingError.PaymentDeclined -> string(R.string.billing_error_payment_declined)
        BillingError.NotEligible -> string(R.string.billing_error_not_eligible)
        is BillingError.Unknown -> string(R.string.donate_error, error.responseCode)
    }

    override fun onBillingClientReady() {
        super.onBillingClientReady()
        invalidateOptionsMenu()
        val inAppItems =
            ArrayList(getDonationItemsIds()).apply { addAll(getInAppPurchasesItemsIds()) }
        billingViewModel.queryInAppProductDetailsList(inAppItems)
        billingViewModel.querySubscriptionsProductDetailsList(getSubscriptionsItemsIds())
    }

    override fun onInAppProductDetailsListUpdated(productDetailsList: List<ProductDetails>) {
        super.onInAppProductDetailsListUpdated(productDetailsList)
        invalidateOptionsMenu()
    }

    override fun onSubscriptionsProductDetailsListUpdated(productDetailsList: List<ProductDetails>) {
        super.onSubscriptionsProductDetailsListUpdated(productDetailsList)
        invalidateOptionsMenu()
    }

    override fun onBillingClientDisconnected() {
        super.onBillingClientDisconnected()
        invalidateOptionsMenu()
    }

    open fun getDonationItemsIds(): List<String> = try {
        stringArray(R.array.donation_items).filter { it.hasContent() }
    } catch (e: Exception) {
        listOf()
    }

    open fun getInAppPurchasesItemsIds(): List<String> = listOf()
    open fun getSubscriptionsItemsIds(): List<String> = listOf()
}
