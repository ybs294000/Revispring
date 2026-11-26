package com.studyapp.engine

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.serialization.json.*

data class VerifiedPlayReceipt(val token: String, val state: StorePurchaseState, val acknowledged: Boolean)
/** Local signature verification is a client-only compromise, not server-side order validation. */
object PlayReceipt {
    fun verify(publicKey: String, json: String, signature: String, packageName: String, product: String): VerifiedPlayReceipt? = runCatching {
        require(publicKey.length in 64..8192 && json.length in 1..60000 && signature.length in 1..8192)
        val decoder = Base64.getDecoder()
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(decoder.decode(publicKey)))
        require(Signature.getInstance("SHA1withRSA").run { initVerify(key); update(json.toByteArray(Charsets.UTF_8)); verify(decoder.decode(signature)) })
        val value = Portability.json.parseToJsonElement(json).jsonObject
        require(value["packageName"]?.jsonPrimitive?.content == packageName)
        val products = value["productIds"]?.jsonArray?.map { it.jsonPrimitive.content }
            ?: listOfNotNull(value["productId"]?.jsonPrimitive?.content)
        require(products == listOf(product)) { "Unexpected product or quantity" }
        require((value["quantity"]?.jsonPrimitive?.int ?: 1) == 1)
        // SDK getPurchaseState treats several raw states as purchased. Explicitly allow only 0/4.
        val state = when (value["purchaseState"]?.jsonPrimitive?.int) {
            0 -> StorePurchaseState.PURCHASED
            4 -> StorePurchaseState.PENDING
            else -> error("Not a purchased or pending order")
        }
        val token = value["token"]?.jsonPrimitive?.content ?: value["purchaseToken"]?.jsonPrimitive?.content ?: error("Missing token")
        require(token.isNotBlank() && token.length <= 8192 && token.none { it.code < 32 })
        VerifiedPlayReceipt(token, state, value["acknowledged"]?.jsonPrimitive?.boolean ?: true)
    }.getOrNull()
}
