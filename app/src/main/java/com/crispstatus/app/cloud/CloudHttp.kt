package com.crispstatus.app.cloud

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The app's only HTTP client. It can reach https://graph.facebook.com and nothing else (CLAUDE.md 13.2). */
object CloudHttp {
    private const val CONNECT_TIMEOUT_SECONDS = 30L

    // CLAUDE.md 13.4: 120 s for uploads. Applied per read/write, so a slow upload that keeps
    // moving is never cut off halfway; a stalled one fails after 120 s.
    private const val TRANSFER_TIMEOUT_SECONDS = 120L

    fun isAllowed(url: HttpUrl): Boolean = url.isHttps && url.host == CloudRequests.GRAPH_HOST

    fun newClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TRANSFER_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TRANSFER_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // A redirect could lead to another host; the Graph API never redirects.
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val url = chain.request().url
            if (!isAllowed(url)) throw IOException("Blocked a request to ${url.host}: only ${CloudRequests.GRAPH_HOST} is allowed")
            chain.proceed(chain.request())
        }
        .build()
}
