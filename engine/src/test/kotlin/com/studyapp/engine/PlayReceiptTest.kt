package com.studyapp.engine

import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class PlayReceiptTest {
    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val key = Base64.getEncoder().encodeToString(keys.public.encoded)
    private fun json(state: Int = 0, packageName: String = "app.test", product: String = "pro", token: String = "receipt-token") =
        """{"packageName":"$packageName","productId":"$product","purchaseState":$state,"purchaseToken":"$token","acknowledged":false}"""
    private fun signed(value: String) = Base64.getEncoder().encodeToString(Signature.getInstance("SHA1withRSA").run { initSign(keys.private); update(value.toByteArray()); sign() })
    private fun verify(value: String) = PlayReceipt.verify(key, value, signed(value), "app.test", "pro")
    @Test fun onlyExplicitPurchasedAndPendingStatesAreAccepted() {
        assertEquals(StorePurchaseState.PURCHASED, verify(json())!!.state)
        assertEquals(StorePurchaseState.PENDING, verify(json(4))!!.state)
        listOf(-1,1,2,3,5,6,100).forEach { assertNull(verify(json(it))) }
    }
    @Test fun tokenAliasesQuantityAndProductsAreValidated() {
        val value = json().replace("purchaseToken", "token").replace("\"productId\":\"pro\"", "\"productIds\":[\"pro\"]")
        assertEquals("receipt-token", verify(value)!!.token)
        assertFalse(verify(value)!!.acknowledged)
        assertNull(verify(value.replace("[\"pro\"]", "[\"pro\",\"other\"]")))
        assertNull(verify(value.replace("\"acknowledged\":false", "\"quantity\":2")))
        assertNull(verify(json(token = "")))
    }
    @Test fun wrongAppProductSignatureAndMalformedPayloadCannotGrant() {
        assertNull(verify(json(packageName = "other.app")))
        assertNull(verify(json(product = "other")))
        assertNull(PlayReceipt.verify(key,json(4),signed(json()),"app.test","pro"))
        assertNull(PlayReceipt.verify("bad",json(),"bad","app.test","pro"))
        assertNull(verify("{}"))
        assertNull(verify(json().replace("\"purchaseState\":0,", "")))
    }
}
