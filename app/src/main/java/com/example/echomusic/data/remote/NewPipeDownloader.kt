package com.example.echomusic.data.remote

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NewPipeDownloader @Inject constructor(
    private val okHttpClient: OkHttpClient
) : Downloader() {

    private val activeCalls = ConcurrentHashMap<Thread, Call>()

    fun cancelThreadCalls(thread: Thread) {
        activeCalls[thread]?.cancel()
    }

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val currentThread = Thread.currentThread()
        if (currentThread.isInterrupted) {
            throw InterruptedIOException("Request cancelled")
        }

        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBuilder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", StreamRequestHeaders.CHROME_USER_AGENT)

        headers.forEach { (key, values) ->
            requestBuilder.removeHeader(key)
            values.forEach { value -> requestBuilder.addHeader(key, value) }
        }

        val body = dataToSend?.toRequestBody()
        when (httpMethod.uppercase()) {
            "GET" -> requestBuilder.get()
            "HEAD" -> requestBuilder.head()
            "POST" -> requestBuilder.post(body ?: ByteArray(0).toRequestBody())
            "PUT" -> requestBuilder.put(body ?: ByteArray(0).toRequestBody())
            "DELETE" -> requestBuilder.delete(body)
            else -> requestBuilder.method(httpMethod, body)
        }

        val call = okHttpClient.newCall(requestBuilder.build())
        activeCalls[currentThread] = call
        try {
            call.execute().use { okResponse ->
                if (okResponse.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", url)
                }
                val responseBody = okResponse.body?.string().orEmpty()
                val latestUrl = okResponse.request.url.toString()
                return Response(
                    okResponse.code,
                    okResponse.message,
                    okResponse.headers.toMultimap(),
                    responseBody,
                    latestUrl
                )
            }
        } finally {
            activeCalls.remove(currentThread, call)
        }
    }
}
