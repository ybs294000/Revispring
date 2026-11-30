package com.studyapp.android

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.data.*
import com.studyapp.engine.ProAccess
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class PurchaseCacheTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private lateinit var context: Context
    @Before fun setup() {
        root = File(app.cacheDir,"purchase-cache-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        context = object : ContextWrapper(app) { override fun getNoBackupFilesDir() = root }
    }
    @After fun cleanup() { root.deleteRecursively() }
    @Test fun encryptedReceiptSurvivesReopenAndTamperingCannotRestore() {
        val expected = PurchaseCacheRecord("private-receipt-content", "signature", false)
        PurchaseCache(context).write(expected)
        val file = File(root,"play-purchase.bin")
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(expected.json))
        assertEquals(expected, PurchaseCache(context).read())
        val bytes = file.readBytes(); bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte(); file.writeBytes(bytes)
        assertNull(PurchaseCache(context).read())
        file.writeBytes(ByteArray(65537)); assertNull(PurchaseCache(context).read())
        PurchaseCache(context).write(expected); PurchaseCache(context).clear(); assertNull(PurchaseCache(context).read())
    }
    @Test fun privateBetaDoesNotCreateBillingClientReceiptOrCharge() = runBlocking {
        assertTrue(BuildConfig.PRIVATE_BETA); assertFalse(BuildConfig.BILLING_ENABLED)
        val billing = PlayBilling(context)
        assertTrue(billing.refresh())
        assertEquals(ProAccess.PRIVATE_BETA,billing.state.value.access)
        assertTrue(billing.state.value.unlocked)
        billing.requireTools()
        assertNull(billing.state.value.price)
        assertFalse(File(root,"play-purchase.bin").exists())
        if (!BuildConfig.PLAY_SDK_INCLUDED) {
            try { Class.forName("com.android.billingclient.api.BillingClient"); fail("Play SDK must be absent from the beta") } catch (_: ClassNotFoundException) { }
            // Optional BYOK requires Internet independently of the excluded Billing SDK.
            assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,app.checkSelfPermission(android.Manifest.permission.INTERNET))
            assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,app.checkSelfPermission("com.android.vending.BILLING"))
        }
    }
}
