package app.tracksss.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

internal sealed interface SyncStatus {
    data object Off : SyncStatus
    data object Starting : SyncStatus
    data object NoWifi : SyncStatus
    data object Failed : SyncStatus
    data object TooManyAttempts : SyncStatus
    data class Ready(val address: String, val pin: String, val code: String, val lastSync: Long? = null) : SyncStatus
}

/** Started explicitly in Settings. Closing a session shuts down both the listener and the active connection. */
internal class LocalSync(
    context: Context,
    private val changes: Flow<Set<String>>,
    private val snapshot: suspend (Long) -> ByteArray
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun session() = Session()

    inner class Session : Closeable {
        val id = java.util.UUID.randomUUID()
        private val state = MutableStateFlow<SyncStatus>(SyncStatus.Starting)
        val status = state.asStateFlow()
        private val lock = Any()
        private var stopped = false
        private var server: SSLServerSocket? = null
        private var client: SSLSocket? = null

        override fun close() {
            synchronized(lock) {
                stopped = true
                runCatching { server?.close() }
                runCatching { client?.close() }
                server = null
                client = null
            }
        }

        suspend fun run() = withContext(Dispatchers.IO) {
            try {
                val binding = wifiBinding()
                if (binding == null) {
                    state.value = SyncStatus.NoWifi
                    return@withContext
                }
                val tls = phoneIdentity()
                val secret = SecureRandom().nextInt(1_000_000_000).toString().padStart(9, '0')
                val listener = tls.first.serverSocketFactory.createServerSocket() as SSLServerSocket
                listener.use {
                    synchronized(lock) {
                        if (stopped) return@withContext
                        server = listener
                        listener.bind(InetSocketAddress(binding.ip, 0), 4)
                        listener.soTimeout = 2_000
                    }
                    val ready = SyncStatus.Ready(
                        "${binding.ip.hostAddress}:${listener.localPort}",
                        tls.second,
                        secret
                    )
                    state.value = ready
                    serve(listener, binding, ready)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                synchronized(lock) { if (!stopped) state.value = SyncStatus.Failed }
            } finally {
                close()
            }
        }

        private suspend fun serve(listener: SSLServerSocket, binding: Wifi, ready: SyncStatus.Ready) = supervisorScope {
            val revision = java.util.concurrent.atomic.AtomicLong()
            val watch = launch { changes.collect { revision.incrementAndGet() } }
            var cache: CachedSnapshot? = null
            var attempts = 0
            try {
                while (!listener.isClosed) {
                    if (wifiBinding() != binding) {
                        state.value = SyncStatus.NoWifi
                        break
                    }
                    val socket = try {
                        listener.accept() as SSLSocket
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    socket.use {
                        synchronized(lock) {
                            if (stopped) return@supervisorScope
                            client = socket
                        }
                        if (!binding.contains(socket.inetAddress)) return@use
                        try {
                            socket.soTimeout = 2_500
                            val request = readSyncRequest(BufferedInputStream(socket.inputStream)) ?: return@use
                            if (request.path == "/identity") {
                                respond(socket, "204 No Content")
                                return@use
                            }
                            if (!request.authorized(ready.code)) {
                                attempts++
                                respond(socket, "401 Unauthorized")
                                if (attempts >= 5) {
                                    state.value = SyncStatus.TooManyAttempts
                                    listener.close()
                                }
                                return@use
                            }
                            val current = revision.get()
                            val existing = cache
                            val next = if (existing != null && existing.revision == current) {
                                existing
                            } else {
                                CachedSnapshot(current, snapshot(System.currentTimeMillis())).also { cache = it }
                            }
                            if (request.tag == next.tag) {
                                respond(socket, "304 Not Modified", tag = next.tag)
                            } else {
                                respond(socket, "200 OK", next.bytes, next.tag)
                            }
                            state.value = ready.copy(lastSync = System.currentTimeMillis())
                        } catch (_: IOException) {
                            // A disconnected or untrusted client cannot interrupt the session.
                        } finally {
                            synchronized(lock) { client = null }
                        }
                    }
                }
            } finally {
                watch.cancel()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun wifiBinding(): Wifi? = connectivity.allNetworks.firstNotNullOfOrNull { network ->
        val capability = connectivity.getNetworkCapabilities(network) ?: return@firstNotNullOfOrNull null
        if (!capability.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return@firstNotNullOfOrNull null
        connectivity.getLinkProperties(network)?.linkAddresses?.firstNotNullOfOrNull { link ->
            val ip = link.address as? Inet4Address ?: return@firstNotNullOfOrNull null
            if (ip.isSiteLocalAddress && link.prefixLength in 1..32) Wifi(ip, link.prefixLength) else null
        }
    }

    private data class Wifi(val ip: Inet4Address, val prefix: Int) {
        fun contains(peer: InetAddress): Boolean {
            if (peer !is Inet4Address || !peer.isSiteLocalAddress) return false
            val own = java.nio.ByteBuffer.wrap(ip.address).int
            val other = java.nio.ByteBuffer.wrap(peer.address).int
            return (own xor other) ushr (32 - prefix) == 0
        }
    }

    private class CachedSnapshot(val revision: Long, val bytes: ByteArray) {
        val tag = "\"$revision\""
    }
}

private const val KEY_ALIAS = "TracksssLocalSync.v1"

@Synchronized
private fun phoneIdentity(): Pair<SSLContext, String> {
    val provider = "AndroidKeyStore"
    val store = KeyStore.getInstance(provider).apply { load(null) }
    if (!store.containsAlias(KEY_ALIAS)) {
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, provider).apply {
            initialize(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                    // Conscrypt supplies the hashed TLS transcript to the key as a raw ECDSA input.
                    .setDigests(
                        KeyProperties.DIGEST_NONE,
                        KeyProperties.DIGEST_SHA256,
                        KeyProperties.DIGEST_SHA384,
                        KeyProperties.DIGEST_SHA512
                    )
                    .setCertificateSubject(javax.security.auth.x500.X500Principal("CN=Tracksss Local Sync"))
                    .build()
            )
        }.generateKeyPair()
    }
    val cert = checkNotNull(store.getCertificate(KEY_ALIAS))
    val pin = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        .take(16).joinToString("") { "%02X".format(Locale.ROOT, it.toInt() and 255) }.chunked(4).joinToString(" ")
    val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, null) }
    return SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) } to pin
}
