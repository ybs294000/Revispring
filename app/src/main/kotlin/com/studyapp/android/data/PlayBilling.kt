package com.studyapp.android.data

import android.app.Activity
import android.content.Context
import androidx.work.*
import com.android.billingclient.api.*
import com.studyapp.android.BuildConfig
import com.studyapp.engine.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import java.util.concurrent.TimeUnit

data class BillingState(
    val access: ProAccess = if (BuildConfig.PRIVATE_BETA) ProAccess.PRIVATE_BETA else ProAccess.FREE,
    val price: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
) {
    val unlocked: Boolean get() = !BuildConfig.BILLING_ENABLED || access.toolsAvailable
}
/** One non-consumable. No BillingClient is even constructed in beta or the public free fallback. */
@Singleton class PlayBilling @Inject constructor(@ApplicationContext private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private val cache = PurchaseCache(context)
    private var loaded = false
    private var details: ProductDetails? = null
    private var offer: String? = null
    private val mutable = MutableStateFlow(BillingState())
    val state: StateFlow<BillingState> = mutable.asStateFlow()
    private val client: BillingClient by lazy {
        check(BuildConfig.BILLING_ENABLED && !BuildConfig.PRIVATE_BETA)
        BillingClient.newBuilder(context).setListener { result, purchases ->
            scope.launch { try { mutex.withLock {
                loadCache()
                when (result.responseCode) {
                    BillingClient.BillingResponseCode.OK -> applyPurchases(purchases.orEmpty(), false)
                    BillingClient.BillingResponseCode.USER_CANCELED -> update("Purchase cancelled. No change to your access.")
                    BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> update("Already owned. Restoring from Google Play…")
                    else -> update("Google Play could not finish the purchase. Try Restore purchases.")
                }
            }
                if (result.responseCode in setOf(BillingClient.BillingResponseCode.OK, BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED)) refresh()
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { update("Purchase verification could not finish. Use Restore purchases to retry.") }
            }
        }.enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection().build()
    }
    private fun update(message: String?) { mutable.value = mutable.value.copy(message = message) }
    private suspend fun loadCache() {
        if (loaded) return
        val saved = withContext(Dispatchers.IO) { cache.read() }
        val verified = saved?.let { PlayReceipt.verify(BuildConfig.PLAY_PUBLIC_KEY, it.json, it.signature, context.packageName, BuildConfig.PRO_PRODUCT) }
        if (verified?.state == StorePurchaseState.PURCHASED) mutable.value = mutable.value.copy(access = ProAccess.OWNED)
        loaded = true
    }
    private suspend fun connect() {
        if (client.isReady) return
        val result = withTimeout(20_000) { suspendCancellableCoroutine<BillingResult> { continuation ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) { if (continuation.isActive) continuation.resume(result) }
                override fun onBillingServiceDisconnected() { }
            })
        } }
        check(result.responseCode == BillingClient.BillingResponseCode.OK) { "Google Play is unavailable" }
    }
    /** Errors retain verified offline ownership; only a successful full query may revoke it. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.Main.immediate) {
        if (!BuildConfig.BILLING_ENABLED) return@withContext true
        mutex.withLock {
            loadCache()
            mutable.value = mutable.value.copy(busy = true)
            try {
                connect()
                val (result, purchases) = withTimeout(20_000) { suspendCancellableCoroutine<Pair<BillingResult,List<Purchase>>> { continuation ->
                    client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { r, p ->
                        if (continuation.isActive) continuation.resume(r to p)
                    }
                } }
                check(result.responseCode == BillingClient.BillingResponseCode.OK)
                val acknowledged = applyPurchases(purchases, true)
                // Price failure must not undo a successfully restored entitlement.
                runCatching { queryPrice() }.onFailure { if (it is CancellationException) throw it }
                acknowledged
            } catch (_: TimeoutCancellationException) { update("Google Play took too long. Previously verified access is retained."); false }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { update("Google Play is unavailable. Previously verified offline access is retained."); false }
            finally { mutable.value = mutable.value.copy(busy = false) }
        }
    }
    fun refreshAsync() { scope.launch { refresh() } }
    private suspend fun applyPurchases(purchases: List<Purchase>, authoritative: Boolean): Boolean {
        val verified = purchases.mapNotNull { p -> PlayReceipt.verify(BuildConfig.PLAY_PUBLIC_KEY, p.originalJson, p.signature, context.packageName, BuildConfig.PRO_PRODUCT)?.let { p to it } }
        val owned = verified.firstOrNull { it.second.state == StorePurchaseState.PURCHASED }
        if (owned != null) {
            val (purchase, receipt) = owned
            // Durable before entitlement/ack: a process interruption is recovered by refresh + worker.
            withContext(Dispatchers.IO) { cache.write(PurchaseCacheRecord(purchase.originalJson, purchase.signature, purchase.isAcknowledged)) }
            mutable.value = mutable.value.copy(access = ProAccess.OWNED, message = "Pro is available on this device.")
            if (!purchase.isAcknowledged) {
                scheduleRetry()
                val result = withTimeout(20_000) { suspendCancellableCoroutine<BillingResult> { continuation ->
                    client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(receipt.token).build()) { r -> if (continuation.isActive) continuation.resume(r) }
                } }
                if (result.responseCode != BillingClient.BillingResponseCode.OK) { update("Pro is available. Purchase confirmation will retry automatically."); return false }
                withContext(Dispatchers.IO) { cache.write(PurchaseCacheRecord(purchase.originalJson, purchase.signature, true)) }
            }
            return true
        }
        val pending = verified.any { it.second.state == StorePurchaseState.PENDING }
        if (authoritative) {
            withContext(Dispatchers.IO) { cache.clear() }
            mutable.value = mutable.value.copy(access = if (pending) ProAccess.PENDING else ProAccess.FREE,
                message = if (pending) "Payment is pending. Pro unlocks after Google Play confirms it." else "No Pro purchase found for this Google Play account.")
        } else if (pending && mutable.value.access != ProAccess.OWNED) {
            mutable.value = mutable.value.copy(access = ProAccess.PENDING, message = "Payment is pending. You can keep studying while it completes.")
        }
        return true
    }
    private suspend fun queryPrice() {
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(QueryProductDetailsParams.Product.newBuilder()
            .setProductId(BuildConfig.PRO_PRODUCT).setProductType(BillingClient.ProductType.INAPP).build())).build()
        val (result, products) = withTimeout(20_000) { suspendCancellableCoroutine<Pair<BillingResult,QueryProductDetailsResult>> { continuation ->
            client.queryProductDetailsAsync(params) { r, p -> if (continuation.isActive) continuation.resume(r to p) }
        } }
        check(result.responseCode == BillingClient.BillingResponseCode.OK)
        val product = products.productDetailsList.singleOrNull { it.productId == BuildConfig.PRO_PRODUCT }
        val options = product?.oneTimePurchaseOfferDetailsList.orEmpty().filter { it.rentalDetails == null && it.preorderDetails == null && it.offerId == null }
        // Fail closed on ambiguous pricing; configure exactly one ordinary perpetual purchase option.
        val selected = options.singleOrNull()
        details = if (selected != null) product else null
        offer = selected?.offerToken
        mutable.value = mutable.value.copy(price = selected?.formattedPrice)
    }
    fun purchase(activity: Activity) {
        if (!BuildConfig.BILLING_ENABLED || BuildConfig.PRIVATE_BETA) return
        scope.launch { mutex.withLock {
            if (mutable.value.access in setOf(ProAccess.OWNED, ProAccess.PENDING)) return@withLock
            mutable.value = mutable.value.copy(busy = true)
            try {
                connect(); queryPrice()
                val product = requireNotNull(details); val token = requireNotNull(offer)
                val params = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).setOfferToken(token).build()
                val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build())
                if (result.responseCode != BillingClient.BillingResponseCode.OK) update("Purchase could not start. Check Google Play and try Restore purchases.")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { update("The one-time upgrade is unavailable. Your saved content and core study tools remain accessible.") }
            finally { mutable.value = mutable.value.copy(busy = false) }
        } }
    }
    suspend fun restoreOfflineAccess() = withContext(Dispatchers.Main.immediate) { if (BuildConfig.BILLING_ENABLED) mutex.withLock { loadCache() } }
    fun requireTools() { check(state.value.unlocked) { "This convenience needs Pro. Core study tools and manual backup remain free." } }
    private fun scheduleRetry() {
        WorkManager.getInstance(context).enqueueUniqueWork("play-purchase-confirmation", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<com.studyapp.android.core.PurchaseConfirmationWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build())
    }
}
