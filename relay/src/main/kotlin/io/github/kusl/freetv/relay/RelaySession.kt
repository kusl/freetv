package io.github.kusl.freetv.relay

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal class RelaySession(
    client: OkHttpClient,
    val token: String,
    val source: HttpUrl,
    val headers: Map<String, String>,
    origin: String,
) : Closeable {
    val urls = RelayUrls("$origin/$token")
    val entryUrl = urls.toRelay(source)

    val requests = AtomicLong()

    private val calls = ConcurrentHashMap.newKeySet<Call>()

    @Volatile
    private var closed = false

    private val privateSource by lazy {
        try {
            InetAddress.getAllByName(source.host).any { it.isPrivate() }
        } catch (_: UnknownHostException) {
            false
        }
    }

    private val client = client.newBuilder().addNetworkInterceptor(Interceptor(::guard)).build()

    fun <T> fetch(url: HttpUrl, method: String, range: String?, consume: (Response) -> T): T {
        val request = Request.Builder().url(url).method(method, null).apply {
            headers.forEach { (name, value) -> header(name, value) }
            range?.let { header("Range", it) }
        }.build()
        val call = client.newCall(request)
        calls += call
        if (closed) call.cancel()
        return try {
            call.execute().use(consume)
        } finally {
            calls -= call
        }
    }

    override fun close() {
        closed = true
        calls.forEach(Call::cancel)
    }

    private fun guard(chain: Interceptor.Chain): Response {
        val route = chain.connection()?.route()
        val address = route?.takeIf { it.proxy.type() == Proxy.Type.DIRECT }?.socketAddress?.address
        if (address != null && address.isPrivate() && !privateSource) {
            throw IOException("Blocked private address for a public stream")
        }
        return chain.proceed(chain.request())
    }
}
