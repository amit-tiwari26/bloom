package app.bloom.walls

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Bloom Pro: one payment through Google Play that opens the Pro wallpapers for good.
 * Google Play handles the payment; Bloom only learns whether Pro is owned. The price is set in Play Console.
 */
object Shop {
    private const val PRO = "bloom_pro"
    private val ui = Handler(Looper.getMainLooper())
    private var client: BillingClient? = null
    private var offer: ProductDetails? = null
    /** Who is waiting for the payment screen to close. */
    private var waiting: ((Boolean, String?) -> Unit)? = null

    /** The price in the user's own money, once Google Play has told it. */
    fun price(): String? = offer?.oneTimePurchaseOfferDetails?.formattedPrice

    /** Asked each time the app opens, so a new phone gets Pro back and a refund takes it away. */
    fun start(c: Context) { link(c) { if (it == null) { owned { _, _ -> }; details { } } } }

    fun restore(c: Context, done: (Boolean, String?) -> Unit) { link(c) { bad -> if (bad != null) done(false, bad) else owned(done) } }

    fun buy(a: Activity, done: (Boolean, String?) -> Unit) {
        link(a) { bad ->
            if (bad != null) { done(false, bad); return@link }
            details { d ->
                if (d == null) { done(false, "Bloom Pro is not available on Google Play right now"); return@details }
                if (a.isFinishing || a.isDestroyed) return@details
                waiting = done
                val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()
                val r = client!!.launchBillingFlow(a, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build())
                if (r.responseCode != BillingResponseCode.OK) finish(r)
            }
        }
    }

    // ---------------------------------------------------------------- Google Play

    /** Answers with null when Google Play is there, otherwise with what to tell the user. */
    private fun link(c: Context, then: (String?) -> Unit) {
        val b = client ?: BillingClient.newBuilder(c.applicationContext)
            .setListener { r, l -> ui.post { if (r.responseCode == BillingResponseCode.OK && l != null) take(l, waiting.also { waiting = null }) else finish(r) } }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection().build().also { client = it }
        if (b.isReady) { then(null); return }
        var told = false
        b.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) { ui.post { if (!told) { told = true; then(if (r.responseCode == BillingResponseCode.OK) null else "Google Play could not be reached") } } }
            override fun onBillingServiceDisconnected() { }
        })
    }

    private fun details(then: (ProductDetails?) -> Unit) {
        offer?.let { then(it); return }
        val q = QueryProductDetailsParams.Product.newBuilder().setProductId(PRO).setProductType(BillingClient.ProductType.INAPP).build()
        client!!.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(q)).build()) { _, x -> ui.post { offer = x.productDetailsList.firstOrNull(); then(offer) } }
    }

    private fun owned(done: (Boolean, String?) -> Unit) {
        client!!.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { r, l -> ui.post {
            // No clear answer leaves everything as it was: nobody loses Pro for being offline.
            if (r.responseCode != BillingResponseCode.OK) done(false, "Google Play could not be reached") else take(l, done)
        } }
    }

    private fun take(l: List<Purchase>, done: ((Boolean, String?) -> Unit)?) {
        val mine = l.filter { PRO in it.products }
        val p = mine.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        P.set(P.PRO, p != null)
        // Google gives the money back after three days if an app never confirms.
        if (p != null && !p.isAcknowledged) client!!.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { }
        done?.invoke(p != null, if (p != null) null else if (mine.isNotEmpty()) "Your payment is still being processed. Pro opens as soon as it is done." else "No earlier purchase found")
    }

    private fun finish(r: BillingResult) {
        val w = waiting ?: return
        waiting = null
        when (r.responseCode) {
            BillingResponseCode.USER_CANCELED -> w(false, null)
            BillingResponseCode.ITEM_ALREADY_OWNED -> owned(w)
            else -> w(false, "The payment did not go through")
        }
    }
}
