package dev.danielclements.puck

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import dev.atvremote.protocol.discovery.AppleTvDevice
import dev.atvremote.protocol.discovery.COMPANION_SERVICE_TYPE
import dev.atvremote.protocol.discovery.DeviceDiscovery
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Service discovery backed by Android's NsdManager.
 *
 * Services are resolved as soon as they are found so devices appear while the
 * scan is still running. `resolveService` calls are serialized through a shared
 * lock to avoid `FAILURE_ALREADY_ACTIVE` when scans overlap, and we stay on
 * `resolveService` rather than `registerServiceInfoCallback` because the latter
 * rejects the leading-dot `serviceType` from `onServiceFound` and delivers
 * incremental updates before TXT records (`rpMd`, `rpMRtID`) arrive.
 */
class NsdDiscovery(context: Context) : DeviceDiscovery {

    private val nsd = context.applicationContext
        .getSystemService(Context.NSD_SERVICE) as NsdManager

    private companion object {
        const val TAG = "atv"
        const val RESOLVE_TIMEOUT_MS = 3000L
        val resolving = Mutex()
    }

    override suspend fun scan(timeoutMs: Long): List<AppleTvDevice> = scan(timeoutMs) {}

    /**
     * Reports each device the moment it resolves, so the list fills in while
     * discovery is still running instead of arriving all at once at the end.
     */
    suspend fun scan(timeoutMs: Long, onResolved: (AppleTvDevice) -> Unit): List<AppleTvDevice> =
        withContext(Dispatchers.IO) {
            val discovered = Channel<NsdServiceInfo>(Channel.UNLIMITED)
            val seen = ConcurrentHashMap.newKeySet<String>()
            val results = Collections.synchronizedList(mutableListOf<AppleTvDevice>())
            val discoveryFailed = CompletableDeferred<Unit>()

            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    val name = serviceInfo.serviceName ?: return
                    if (seen.add(name)) {
                        discovered.trySend(serviceInfo)
                    }
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    Log.w(TAG, "NSD start discovery failed (code=$errorCode)")
                    discovered.close()
                    discoveryFailed.complete(Unit)
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }

            val resolver = launch {
                for (info in discovered) {
                    // The lock covers other scans too: a connection looking for
                    // its TV again can run while the device list is scanning.
                    val device = resolving.withLock {
                        withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolve(info) }
                    }
                    if (device != null) {
                        results.add(device)
                        onResolved(device)
                    } else {
                        // Allow a later announcement (e.g. another interface) to retry.
                        info.serviceName?.let(seen::remove)
                    }
                }
            }

            try {
                nsd.discoverServices(COMPANION_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
                withTimeoutOrNull(timeoutMs) { discoveryFailed.await() }
            } finally {
                runCatching { nsd.stopServiceDiscovery(listener) }
                discovered.close()
            }

            resolver.join()
            synchronized(results) { results.toList() }
        }

    @Suppress("DEPRECATION")
    private suspend fun resolve(info: NsdServiceInfo): AppleTvDevice? =
        suspendCancellableCoroutine { cont: CancellableContinuation<AppleTvDevice?> ->
            if (!cont.isActive) return@suspendCancellableCoroutine
            try {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        Log.w(TAG, "NSD resolve failed for ${serviceInfo.serviceName} (code=$errorCode)")
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        if (!cont.isActive) return
                        val host = bestAddress(serviceInfo)
                        cont.resume(
                            if (host == null) null else AppleTvDevice(
                                name = serviceInfo.serviceName,
                                address = host,
                                port = serviceInfo.port,
                                model = serviceInfo.txt("rpMd"),
                                identifier = serviceInfo.txt("rpMRtID"),
                            )
                        )
                    }
                })
            } catch (e: Exception) {
                Log.w(TAG, "NSD resolve threw for ${info.serviceName}", e)
                if (cont.isActive) cont.resume(null)
            }
        }

    /**
     * An Apple TV advertises IPv4 and IPv6 (including link-local fe80::
     * addresses that need a scope id to be reachable). Prefer a plain IPv4
     * address: it is what the user sees, what add-by-IP produces, and it
     * survives a network change without a stale interface scope.
     */
    @Suppress("DEPRECATION")
    private fun bestAddress(info: NsdServiceInfo): String? {
        val all = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            listOfNotNull(info.host)
        }
        val pick = all.firstOrNull { it is Inet4Address } ?: all.firstOrNull()
        return pick?.hostAddress
    }

    private fun NsdServiceInfo.txt(key: String): String? =
        attributes[key]?.toString(Charsets.UTF_8)
}
