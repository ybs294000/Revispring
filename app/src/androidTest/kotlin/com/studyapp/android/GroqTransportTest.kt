package com.studyapp.android

import com.studyapp.android.features.ai.*
import com.studyapp.engine.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.URL
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

internal class AiFakeConnection(url:URL,var status:Int=200,var body:ByteArray="{}".toByteArray(),val gate:java.util.concurrent.CountDownLatch?=null):HttpsURLConnection(url){
    val sent=ByteArrayOutputStream();@Volatile var disconnected=false;var reads=0
    override fun connect(){}
    override fun disconnect(){disconnected=true;gate?.countDown()}
    override fun usingProxy()=false
    override fun getCipherSuite()="TEST_ONLY"
    override fun getLocalCertificates():Array<Certificate>?=null
    override fun getServerCertificates():Array<Certificate> = emptyArray()
    override fun getOutputStream()=sent
    override fun getResponseCode():Int {gate?.await();return status}
    override fun getInputStream():ByteArrayInputStream {reads++;return ByteArrayInputStream(body)}
    override fun getContentLengthLong()=body.size.toLong()
}
@RunWith(AndroidJUnit4::class) class GroqTransportTest {
    private fun request()=AiRequest("request",AiTask.NOTE,"Explain ATP",emptyList(),"subject",createdAt=100)
    private val key="test-only-key-not-valid"
    @Test fun fixedHttpsRequestHasBoundedTimeoutsAndNoRedirectCacheOrKeyInBody():Unit=runBlocking {
        val transport=GroqTransport();lateinit var connection:AiFakeConnection
        transport.connectionFactory={url->assertEquals("https://api.groq.com/openai/v1/chat/completions",url.toString());AiFakeConnection(url,body="{\"ok\":true}".toByteArray()).also {connection=it}}
        assertEquals("{\"ok\":true}",transport.complete(request(),key));assertEquals("POST",connection.requestMethod);assertEquals(15000,connection.connectTimeout);assertEquals(60000,connection.readTimeout)
        assertFalse(connection.instanceFollowRedirects);assertFalse(connection.useCaches);assertEquals("Bearer $key",connection.getRequestProperty("Authorization"));assertFalse(connection.sent.toString("UTF-8").contains(key));assertTrue(connection.disconnected)
    }
    @Test fun errorsDoNotReadEchoedCredentialsOrFollowRedirects():Unit=runBlocking {
        for(code in listOf(302,401,403,429,503)){
            val transport=GroqTransport();var calls=0;lateinit var connection:AiFakeConnection
            transport.connectionFactory={url->calls++;AiFakeConnection(url,code,body="provider error: $key".toByteArray()).also {connection=it}}
            try{transport.complete(request(),key);fail()}catch(error:AiServiceException){assertFalse(error.message.orEmpty().contains(key))}
            assertEquals(1,calls);assertEquals(0,connection.reads);assertTrue(connection.disconnected)
        }
    }
    @Test fun oversizedOrMalformedUtf8ResponsesRejectBeforeTheyCanBecomeStudyContent():Unit=runBlocking {
        for(bytes in listOf(ByteArray(AiAuthoring.MAX_RESPONSE_BYTES+1),byteArrayOf(0xc3.toByte(),0x28))){
            val transport=GroqTransport();transport.connectionFactory={AiFakeConnection(it,body=bytes)}
            try{transport.complete(request(),key);fail()}catch(_:AiServiceException){}
        }
    }
    @Test fun cancellationDisconnectsTheActualPendingConnection():Unit=runBlocking {
        val transport=GroqTransport();val entered=CompletableDeferred<Unit>();val gate=java.util.concurrent.CountDownLatch(1);lateinit var connection:AiFakeConnection
        transport.connectionFactory={url->AiFakeConnection(url,gate=gate).also {connection=it;entered.complete(Unit)}}
        val job=launch {transport.complete(request(),key)};withTimeout(5000){entered.await()};job.cancelAndJoin();withTimeout(5000){while(!connection.disconnected)delay(10)};assertTrue(connection.disconnected)
    }
}
