package com.example.cast

import java.net.*
import kotlin.concurrent.thread

private const val PORT = 8082
private const val ASK = "OLDCAST?"
private const val REPLY = "OLDCAST|"

// 播放端：收到局域网询问就回复自己的型号（不发送配对码）
fun answerDiscovery(name: String): DatagramSocket {
    val socket = DatagramSocket(null)
    thread {
        try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(PORT))
            val buf = ByteArray(256)
            while (true) {
                val p = DatagramPacket(buf, buf.size)
                socket.receive(p)
                if (String(p.data, 0, p.length) != ASK) continue
                val out = (REPLY + name).toByteArray()
                socket.send(DatagramPacket(out, out.size, p.socketAddress))
            }
        } catch (e: Exception) { }
    }
    return socket
}

// 控制端：广播询问，返回 IP -> 型号。需在后台线程调用
fun findPlayers(): Map<String, String> {
    val found = linkedMapOf<String, String>()
    try {
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 500
            val targets = NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast } +
                InetAddress.getByName("255.255.255.255")
            val ask = ASK.toByteArray()
            targets.forEach { try { s.send(DatagramPacket(ask, ask.size, it, PORT)) } catch (e: Exception) { } }
            val end = System.currentTimeMillis() + 2000
            val buf = ByteArray(256)
            while (System.currentTimeMillis() < end) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    val text = String(p.data, 0, p.length)
                    val host = p.address.hostAddress
                    if (host != null && text.startsWith(REPLY)) found[host] = text.removePrefix(REPLY)
                } catch (e: SocketTimeoutException) { }
            }
        }
    } catch (e: Exception) { }
    return found
}
