package dev.jahir.frames.data.viewmodels

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.consumePurchase
import com.android.billingclient.api.queryPurchasesAsync
import dev.jahir.frames.data.listeners.BillingProcessesListener
import dev.jahir.frames.data.models.BillingError
import dev.jahir.frames.data.models.DetailedPurchaseRecord
import dev.jahir.frames.extensions.utils.asDetailedPurchase
import dev.jahir.frames.extensions.utils.context
import dev.jahir.frames.extensions.utils.lazyMutableLiveData
import dev.jahir.frames.extensions.utils.priceAmountMicros
import dev.jahir.frames.extensions.utils.tryToObserve
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Suppress("MemberVisibilityCanBePrivate", "unused")
class BillingViewModel(application: Application) : AndroidViewModel(application),
    BillingClientStateListener, PurchasesUpdatedListener {

    var billingProcessesListener: BillingProcessesListener? = null

    private var billingClient: BillingClient? = null

    private val subscriptionsPurchasesHistoryData: MutableLiveData<List<DetailedPurchaseRecord>> by lazyMutableLiveData()
    val subscriptionsPurchasesHistory: List<DetailedPurchaseRecord>
        get() = subscriptionsPurchasesHistoryData.value.orEmpty()

    private val inAppPurchasesHistoryData: MutableLiveData<List<DetailedPurchaseRecord>> by lazyMutableLiveData()
    val inAppPurchasesHistory: List<DetailedPurchaseRecord>
        get() = inAppPurchasesHistoryData.value.orEmpty()

    private val inAppProductDetailsData: MutableLiveData<List<ProductDetails>> by lazyMutableLiveData()
    val inAppProductDetails: List<ProductDetails>
        get() = inAppProductDetailsData.value.orEmpty()

    private val subscriptionsProductDetailsData: MutableLiveData<List<ProductDetails>> by lazyMutableLiveData()
    val subscriptionsProductDetails: List<ProductDetails>
        get() = subscriptionsProductDetailsData.value.orEmpty()

    private val billingClientReadyData: MutableLiveData<Boolean> by lazyMutableLiveData()
    val isBillingClientReady: Boolean
        get() = billingClientReadyData.value == true && billingClient != null

    // Play can report a purchase again while it is being finished, and consuming it twice fails.
    // Only used from the main thread
    private val handledPurchaseTokens: MutableSet<String> = mutableSetOf()

    fun initialize() {
        billingClient = BillingClient
            .newBuilder(context)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts().build()
            )
            .enableAutoServiceReconnection()
            .build()
        billingClient?.startConnection(this)
    }

    private fun buildQueryProductDetailsParams(
        productItemsIds: List<String>,
        @BillingClient.ProductType productType: String
    ): QueryProductDetailsParams =
        QueryProductDetailsParams.newBuilder()
            .setProductList(productItemsIds.map { productId ->
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(productId)
                    .setProductType(productType)
                    .build()
            })
            .build()


    private suspend fun internalQueryProductDetailsList(
        productItemsIds: List<String>,
        @BillingClient.ProductType productType: String
    ) {
        if (!isBillingClientReady || productItemsIds.isEmpty()) return
        withContext(IO) {
            billingClient?.queryProductDetailsAsync(
                buildQueryProductDetailsParams(productItemsIds, productType)
            ) { billingResult, details ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    val details = details.productDetailsList.sortedBy { it.priceAmountMicros }
                    when (productType) {
                        BillingClient.ProductType.INAPP -> {
                            inAppProductDetailsData.postValue(details)
                        }

                        BillingClient.ProductType.SUBS -> {
                            subscriptionsProductDetailsData.postValue(details)
                        }
                    }
                }
            }
        }
    }

    fun queryInAppProductDetailsList(productItemsIds: List<String>) {
        viewModelScope.launch {
            internalQueryProductDetailsList(productItemsIds, BillingClient.ProductType.INAPP)
        }
    }

    fun querySubscriptionsProductDetailsList(productItemsIds: List<String>) {
        viewModelScope.launch {
            internalQueryProductDetailsList(productItemsIds, BillingClient.ProductType.SUBS)
        }
    }

    fun launchBillingFlow(activity: FragmentActivity?, productDetails: ProductDetails?) {
        activity ?: return
        productDetails ?: return
        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
        // Same offer the displayed price comes from (see ProductDetails.price)
        productDetails.subscriptionOfferDetails?.firstOrNull()?.offerToken?.let {
            productDetailsParams.setOfferToken(it)
        }
        val billingResult = billingClient?.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParams.build()))
                .build()
        )
        if (billingResult?.responseCode != BillingClient.BillingResponseCode.OK) {
            billingProcessesListener?.onProductPurchaseError(
                billingResult?.let { BillingError.from(it) } ?: BillingError.Unavailable
            )
        }
    }

    private fun postPurchasesHistory(
        @BillingClient.ProductType productType: String,
        purchases: List<DetailedPurchaseRecord>
    ) {
        val sortedPurchases = purchases.sortedByDescending { it.purchaseTime }
        when (productType) {
            BillingClient.ProductType.INAPP -> inAppPurchasesHistoryData.postValue(sortedPurchases)
            BillingClient.ProductType.SUBS -> subscriptionsPurchasesHistoryData.postValue(sortedPurchases)
        }
    }

    private suspend fun queryPurchases(@BillingClient.ProductType productType: String) {
        if (!isBillingClientReady) return
        val params = QueryPurchasesParams.newBuilder().setProductType(productType).build()
        withContext(IO) {
            billingClient?.queryPurchasesAsync(params) { billingResult, purchasesList ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    postPurchasesHistory(productType,
                        purchasesList.mapNotNull { purchase -> purchase.asDetailedPurchase() })
                    // Purchases left unfinished, by a crash or by a pending payment that went
                    // through later, are finished here, or Play refunds them after 3 days
                    viewModelScope.launch {
                        purchasesList
                            .filter {
                                it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                                        !it.isAcknowledged
                            }
                            .forEach {
                                handlePurchase(it, productType == BillingClient.ProductType.SUBS)
                            }
                    }
                }
            }
        }
    }

    fun loadPastPurchases() {
        if (!isBillingClientReady) return
        viewModelScope.launch {
            queryPurchases(BillingClient.ProductType.SUBS)
            queryPurchases(BillingClient.ProductType.INAPP)
        }
    }

    /**
     * Subscriptions are acknowledged, everything else is consumed so it can be bought again.
     * A pending purchase is only reported; Play sends it again once the payment goes through.
     */
    private suspend fun handlePurchase(purchase: Purchase, isSubscription: Boolean) {
        if (!isBillingClientReady) return
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING ->
                billingProcessesListener?.onProductPurchasePending(purchase.asDetailedPurchase())

            Purchase.PurchaseState.PURCHASED -> finishPurchase(purchase, isSubscription)
        }
    }

    private suspend fun finishPurchase(purchase: Purchase, isSubscription: Boolean) {
        if (isSubscription && purchase.isAcknowledged) return
        if (!handledPurchaseTokens.add(purchase.purchaseToken)) return
        val detailedPurchase = purchase.asDetailedPurchase()
        val result = try {
            withContext(IO) {
                if (isSubscription) {
                    billingClient?.acknowledgePurchase(
                        AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken)
                            .build()
                    )
                } else {
                    billingClient?.consumePurchase(
                        ConsumeParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken)
                            .build()
                    )?.billingResult
                }
            }
        } catch (e: Exception) {
            handledPurchaseTokens.remove(purchase.purchaseToken)
            billingProcessesListener?.onProductPurchaseError(
                BillingError.Unknown(BillingClient.BillingResponseCode.ERROR), detailedPurchase
            )
            return
        }
        // Forgotten after a failure, so the next time purchases load it is tried again
        if (result?.responseCode != BillingClient.BillingResponseCode.OK)
            handledPurchaseTokens.remove(purchase.purchaseToken)
        when {
            result == null ->
                billingProcessesListener?.onProductPurchaseError(
                    BillingError.Unavailable, detailedPurchase
                )

            result.responseCode == BillingClient.BillingResponseCode.OK ->
                billingProcessesListener?.onProductPurchaseSuccess(detailedPurchase)

            else ->
                billingProcessesListener?.onProductPurchaseError(
                    BillingError.from(result), detailedPurchase
                )
        }
    }

    private fun isSubscription(purchase: Purchase): Boolean =
        purchase.productsList.any { product ->
            subscriptionsProductDetails.any { it.productId == product.productId }
        }

    override fun onBillingSetupFinished(billingResult: BillingResult) {
        billingClientReadyData.postValue(billingResult.responseCode == BillingClient.BillingResponseCode.OK)
    }

    override fun onBillingServiceDisconnected() {
        // No-op: enableAutoServiceReconnection() reconnects on the next API call, so the
        // client stays usable and the loaded products and purchases stay valid.
        // https://developer.android.com/google/play/billing/integrate#automatic-service-reconnection
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases.isNullOrEmpty()) return
                viewModelScope.launch {
                    purchases.forEach {
                        handlePurchase(it, isSubscription(it))
                    }
                }
                loadPastPurchases()
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            else -> billingProcessesListener?.onProductPurchaseError(BillingError.from(billingResult))
        }
    }

    fun observe(owner: LifecycleOwner?) {
        owner ?: return
        destroy(owner, false)
        try {
            billingClientReadyData.tryToObserve(owner) { ready ->
                if (ready) {
                    loadPastPurchases()
                    billingProcessesListener?.onBillingClientReady()
                } else billingProcessesListener?.onBillingClientDisconnected()
            }
            inAppProductDetailsData.tryToObserve(owner) {
                billingProcessesListener?.onInAppProductDetailsListUpdated(it)
            }
            inAppPurchasesHistoryData.tryToObserve(owner) {
                billingProcessesListener?.onInAppPurchasesHistoryUpdated(it)
            }
            subscriptionsProductDetailsData.tryToObserve(owner) {
                billingProcessesListener?.onSubscriptionsProductDetailsListUpdated(it)
            }
            subscriptionsPurchasesHistoryData.tryToObserve(owner) {
                billingProcessesListener?.onSubscriptionsPurchasesHistoryUpdated(it)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun destroy(owner: LifecycleOwner?, shouldDestroyBillingClient: Boolean = true) {
        owner?.let {
            inAppProductDetailsData.removeObservers(owner)
            inAppPurchasesHistoryData.removeObservers(owner)
            subscriptionsProductDetailsData.removeObservers(owner)
            subscriptionsPurchasesHistoryData.removeObservers(owner)
            billingClientReadyData.removeObservers(owner)
        }
        if (shouldDestroyBillingClient) {
            billingClient?.endConnection()
            billingClient = null
            billingProcessesListener = null
        }
    }
}
