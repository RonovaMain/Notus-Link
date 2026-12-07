package dev.ronova.notus.link.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/** [tls] / [fp] are what the server announced; they are only hints (anyone can answer a broadcast): the fingerprint must still be confirmed. */
data class Found(val url: String, val state: String, val model: String?, val name: String = "", val tls: Boolean = false, val fp: String = "")

/**
 * Finds Notus servers in the local network: first by a UDP broadcast ("NOTUS?" to port 47862), which needs no port
 * number; Notus 0.6.4+ answers. Older versions are found by asking /health on every address of the /24 subnet.
 */
object Discovery {
    private const val UDP_PORT = 47862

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

    private fun broadcastTargets(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        try {
            out.add(InetAddress.getByName("255.255.255.255"))
            val ifaces = NetworkInterface.getNetworkInterfaces()
            if (ifaces != null) {
                for (nif in ifaces) {
                    if (!nif.isUp || nif.isLoopback) continue
                    for (ia in nif.interfaceAddresses) {
                        val b = ia.broadcast
                        if (b != null) out.add(b)
                    }
                }
            }
        } catch (e: Exception) {
            // keep what we have
        }
        return out.toList()
    }

    /** UDP broadcast. Calls [onFound] for every Notus that answers within [waitMs]. */
    suspend fun udp(onFound: (Found) -> Unit, waitMs: Int = 1800) = withContext(Dispatchers.IO) {
        val socket = DatagramSocket()
        try {
            socket.broadcast = true
            socket.soTimeout = 250
            val payload = "NOTUS?".toByteArray(Charsets.UTF_8)
            val targets = broadcastTargets()
            val send = {
                for (t in targets) {
                    try {
                        socket.send(DatagramPacket(payload, payload.size, t, UDP_PORT))
                    } catch (e: Exception) {
                        // this interface cannot broadcast
                    }
                }
            }
            send()
            val start = System.currentTimeMillis()
            var resent = false
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() - start < waitMs) {
                if (!resent && System.currentTimeMillis() - start > waitMs / 2) {
                    send()                                        // UDP can be lost: ask once more
                    resent = true
                }
                try {
                    val p = DatagramPacket(buf, buf.size)
                    socket.receive(p)
                    val o = JSONObject(String(p.data, 0, p.length, Charsets.UTF_8))
                    if (o.optString("app") != "notus") continue
                    val ip = p.address.hostAddress ?: continue
                    val port = o.optInt("port", 8080)
                    onFound(
                        Found(
                            url = "http://$ip:$port",
                            state = "",
                            model = if (o.isNull("model")) null else o.optString("model"),
                            name = o.optString("name"),
                            tls = o.optBoolean("tls", false),
                            fp = o.optString("fp").lowercase(),
                        ),
                    )
                } catch (e: SocketTimeoutException) {
                    // nothing yet
                } catch (e: JSONException) {
                    // not ours
                }
            }
        } finally {
            socket.close()
        }
    }

    /** Fallback for Notus versions without UDP discovery: asks /health on every address of the subnet. */
    suspend fun scan(port: Int, onFound: (Found) -> Unit) = coroutineScope {
        val gate = Semaphore(48)
        val jobs = subnets().flatMap { prefix ->
            (1..254).map { n ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val url = "http://$prefix$n:$port"
                        try {
                            val h = NotusClient.health(url, "", connectMs = 500, readMs = 900)
                            onFound(Found(url, h.state, h.model, h.name, h.tls, h.fp))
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
