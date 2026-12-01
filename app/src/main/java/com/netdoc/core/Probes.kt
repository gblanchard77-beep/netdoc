package com.netdoc.core

import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.random.Random

/** Network probes. Pure JVM, no Android classes. All blocking: call from a worker thread. */
object Probes {

    // ---- latency ------------------------------------------------------------------------

    /** TCP connect time in ms. A refused connection still proves the host answered. */
    fun tcpRtt(host: String, port: Int, timeoutMs: Int = 1000): Double? {
        val t0 = System.nanoTime()
        return try {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
            (System.nanoTime() - t0) / 1e6
        } catch (e: ConnectException) {
            if (e.message?.contains("refused", ignoreCase = true) == true) (System.nanoTime() - t0) / 1e6 else null
        } catch (e: Exception) {
            null
        }
    }

    private fun dnsQuery(name: String, id: Int): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(id shr 8); o.write(id and 0xFF)
        o.write(0x01); o.write(0x00)           // flags: recursion desired
        o.write(0); o.write(1)                 // one question
        repeat(6) { o.write(0) }               // no answer/authority/additional
        for (label in name.split('.')) {
            o.write(label.length); o.write(label.toByteArray())
        }
        o.write(0)
        o.write(0); o.write(1)                 // type A
        o.write(0); o.write(1)                 // class IN
        return o.toByteArray()
    }

    /** UDP DNS lookup time against one specific server, in ms. */
    fun dnsRtt(server: String, name: String = "example.com", timeoutMs: Int = 1500): Double? {
        return try {
            DatagramSocket().use { sock ->
                sock.soTimeout = timeoutMs
                val id = Random.nextInt(0, 0xFFFF)
                val q = dnsQuery(name, id)
                val addr = InetAddress.getByName(server)
                val t0 = System.nanoTime()
                sock.send(DatagramPacket(q, q.size, addr, 53))
                val buf = ByteArray(512)
                val resp = DatagramPacket(buf, buf.size)
                sock.receive(resp)
                val ms = (System.nanoTime() - t0) / 1e6
                val rid = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
                val isResponse = (buf[2].toInt() and 0x80) != 0
                if (rid == id && isResponse) ms else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Run a probe repeatedly and summarize average, jitter and loss. */
    fun measure(count: Int = 12, gapMs: Long = 120, probe: () -> Double?): Latency {
        val rtts = ArrayList<Double>()
        repeat(count) {
            probe()?.let { rtts.add(it) }
            Thread.sleep(gapMs)
        }
        val loss = (count - rtts.size) * 100.0 / count
        if (rtts.isEmpty()) return Latency(null, null, loss, count)
        val avg = rtts.average()
        val jitter = if (rtts.size < 2) 0.0 else rtts.zipWithNext { a, b -> abs(a - b) }.average()
        return Latency(avg, jitter, loss, count)
    }

    /** Phone -> router. Tries TCP on common ports, falls back to a DNS query (most routers answer DNS). */
    fun gatewayLatency(gateway: String): Latency? {
        for (port in intArrayOf(443, 80, 53)) {
            if (tcpRtt(gateway, port, 600) != null) {
                return measure { tcpRtt(gateway, port, 800) }
            }
        }
        dnsRtt(gateway, timeoutMs = 800) // warm-up so the router caches the name
        if (dnsRtt(gateway, timeoutMs = 800) != null) {
            return measure { dnsRtt(gateway, timeoutMs = 800) }
        }
        return null
    }

    /** Phone -> internet, via two well-known anycast hosts. */
    fun internetLatency(): Latency {
        val first = measure { tcpRtt("1.1.1.1", 443, 1000) }
        if (first.lossPct < 100.0) return first
        return measure { tcpRtt("8.8.8.8", 443, 1000) }
    }

    // ---- throughput ----------------------------------------------------------------------

    /**
     * Watches a shared byte counter for [seconds]. Every 250 ms it reports the speed over the last second
     * through [onProgress] (for a live meter). The returned final figure ignores the first second (TCP ramp-up).
     */
    private fun sample(counter: AtomicLong, seconds: Int, onProgress: ((Double) -> Unit)?): Double? {
        val start = System.nanoTime()
        var warmBytes = -1L
        var warmTime = 0L
        val window = ArrayDeque<Pair<Long, Long>>()
        window.addLast(start to counter.get())
        while (true) {
            Thread.sleep(250)
            val now = System.nanoTime()
            val bytes = counter.get()
            window.addLast(now to bytes)
            while (window.size > 1 && now - window.first().first > 1_000_000_000L) window.removeFirst()
            val oldest = window.first()
            val dt = (now - oldest.first) / 1e9
            if (dt > 0 && onProgress != null) onProgress((bytes - oldest.second) * 8 / dt / 1e6)
            val elapsed = (now - start) / 1e9
            if (warmBytes < 0 && elapsed >= 1.0) {
                warmBytes = bytes
                warmTime = now
            }
            if (elapsed >= seconds) {
                if (warmBytes < 0 || bytes - warmBytes <= 0) return null
                return (bytes - warmBytes) * 8 / ((now - warmTime) / 1e9) / 1e6
            }
        }
    }

    private const val DOWN_URL = "https://speed.cloudflare.com/__down?bytes=50000000"
    private const val UP_URL = "https://speed.cloudflare.com/__up"

    /** Parallel download for [seconds]; the first second is ignored to skip TCP ramp-up. */
    fun downloadMbps(seconds: Int = 8, streams: Int = 4, onProgress: ((Double) -> Unit)? = null): Double? {
        val counter = AtomicLong(0)
        val stop = AtomicBoolean(false)
        val conns = java.util.Collections.synchronizedList(ArrayList<HttpURLConnection>())
        val threads = List(streams) {
            Thread {
                val buf = ByteArray(64 * 1024)
                while (!stop.get()) {
                    try {
                        val c = URL(DOWN_URL + "&r=" + Random.nextInt()).openConnection() as HttpURLConnection
                        c.connectTimeout = 4000
                        c.readTimeout = 5000
                        conns.add(c)
                        c.inputStream.use { ins ->
                            while (!stop.get()) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                counter.addAndGet(n.toLong())
                            }
                        }
                    } catch (e: Exception) {
                        if (stop.get()) break
                        Thread.sleep(200)
                    }
                }
            }.apply { isDaemon = true; start() }
        }
        return try {
            sample(counter, seconds, onProgress)
        } finally {
            stop.set(true)
            synchronized(conns) { conns.forEach { runCatching { it.disconnect() } } }
            threads.forEach { runCatching { it.join(1500) } }
        }
    }

    /** Parallel upload for [seconds]; the first second is ignored. */
    fun uploadMbps(seconds: Int = 6, streams: Int = 3, onProgress: ((Double) -> Unit)? = null): Double? {
        val counter = AtomicLong(0)
        val stop = AtomicBoolean(false)
        val conns = java.util.Collections.synchronizedList(ArrayList<HttpURLConnection>())
        val chunk = ByteArray(64 * 1024).also { Random.nextBytes(it) }
        val perRequest = 10_000_000
        val threads = List(streams) {
            Thread {
                while (!stop.get()) {
                    try {
                        val c = URL(UP_URL).openConnection() as HttpURLConnection
                        c.requestMethod = "POST"
                        c.doOutput = true
                        c.connectTimeout = 4000
                        c.readTimeout = 8000
                        c.setFixedLengthStreamingMode(perRequest)
                        conns.add(c)
                        c.outputStream.use { os ->
                            var sent = 0
                            while (sent < perRequest && !stop.get()) {
                                val n = minOf(chunk.size, perRequest - sent)
                                os.write(chunk, 0, n)
                                sent += n
                                counter.addAndGet(n.toLong())
                            }
                        }
                        if (!stop.get()) c.inputStream.use { it.readBytes() }
                    } catch (e: Exception) {
                        if (stop.get()) break
                        Thread.sleep(200)
                    }
                }
            }.apply { isDaemon = true; start() }
        }
        return try {
            sample(counter, seconds, onProgress)
        } finally {
            stop.set(true)
            synchronized(conns) { conns.forEach { runCatching { it.disconnect() } } }
            threads.forEach { runCatching { it.join(1500) } }
        }
    }
}
