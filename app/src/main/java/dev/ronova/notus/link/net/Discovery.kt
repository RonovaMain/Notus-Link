package dev.ronova.notus.link.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface

data class Found(val url: String, val state: String, val model: String?)

/** Finds Notus servers in the local network by asking /health on every address of the phone's /24 subnet. */
object Discovery {

    /** First three octets of every private IPv4 network the phone is in ("192.168.1."), usually just one. */
    fun subnets(): List<String> {
        val out = LinkedHashSet<String>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (nif in ifaces) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        val parts = addr.hostAddress?.split(".") ?: continue
                        if (parts.size == 4) out.add(parts[0] + "." + parts[1] + "." + parts[2] + ".")
                    }
                }
            }
        } catch (e: Exception) {
            // no network interfaces available
        }
        return out.toList()
    }

    suspend fun scan(port: Int, onFound: (Found) -> Unit) = coroutineScope {
        val gate = Semaphore(48)
        val jobs = subnets().flatMap { prefix ->
            (1..254).map { n ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val url = "http://$prefix$n:$port"
                        try {
                            val h = NotusClient.health(url, connectMs = 500, readMs = 900)
                            onFound(Found(url, h.state, h.model))
                        } catch (e: LinkException) {
                            // nobody here
                        }
                    }
                }
            }
        }
        jobs.awaitAll()
        Unit
    }
}
