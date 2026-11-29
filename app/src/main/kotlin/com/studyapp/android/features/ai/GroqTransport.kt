package com.studyapp.android.features.ai

import com.studyapp.engine.*
import kotlinx.coroutines.*
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface AiTransport {suspend fun complete(request:AiRequest,key:String):String}
class AiServiceException(message:String):Exception(message)
/** Fixed provider endpoint, ordinary platform TLS, no redirects/cookies/cache/retries or tools. */
class GroqTransport @Inject constructor():AiTransport {
    internal var connectionFactory:(URL)->HttpsURLConnection={it.openConnection() as HttpsURLConnection}
    override suspend fun complete(request:AiRequest,key:String):String=suspendCancellableCoroutine {continuation->
        val active=AtomicReference<HttpsURLConnection?>()
        val worker=CoroutineScope(Dispatchers.IO).launch {
            try {
                require(key.length in 10..500 && key.all {it.code in 33..126})
                val body=AiAuthoring.wire(request).toByteArray(Charsets.UTF_8);require(body.size<=256*1024)
                ensureActive();val connection=connectionFactory(URL("https://api.groq.com/openai/v1/chat/completions"));active.set(connection);ensureActive()
                connection.apply {
                    requestMethod="POST";instanceFollowRedirects=false;useCaches=false;connectTimeout=15000;readTimeout=60000;doOutput=true
                    setRequestProperty("Content-Type","application/json; charset=utf-8");setRequestProperty("Accept","application/json");setRequestProperty("Authorization","Bearer $key")
                    setFixedLengthStreamingMode(body.size)
                }
                connection.outputStream.use {it.write(body)};ensureActive()
                val code=connection.responseCode
                if(code!=200)throw AiServiceException(when(code){
                    401->"The provider rejected this key. Check or replace it in AI settings."
                    403->"The provider does not allow this request or account. Review its access settings."
                    404->"This model is unavailable. Choose a supported model in AI settings."
                    429->"Provider quota or rate limit reached. Wait or review your provider limits; no model was switched."
                    in 300..399->"The provider attempted a redirect. Your key was not forwarded."
                    in 500..599->"The AI provider is temporarily unavailable. Try again later."
                    else->"The AI provider could not complete this request (HTTP $code)."
                })
                require(connection.contentLengthLong<=AiAuthoring.MAX_RESPONSE_BYTES || connection.contentLengthLong<0){"AI response exceeds its size limit"}
                val bytes=connection.inputStream.use {it.readBytesBounded(AiAuthoring.MAX_RESPONSE_BYTES)}
                val result=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                ensureActive();active.getAndSet(null)?.disconnect();continuation.resume(result)
            }catch(cancelled:CancellationException){continuation.cancel(cancelled)}catch(error:Exception){active.getAndSet(null)?.disconnect();continuation.resumeWithException(if(error is AiServiceException)error else AiServiceException("Could not complete the AI request. Check connectivity and try again. No content was saved."))}
            finally {active.getAndSet(null)?.disconnect()}
        }
        continuation.invokeOnCancellation {active.getAndSet(null)?.disconnect();worker.cancel()}
    }
}
