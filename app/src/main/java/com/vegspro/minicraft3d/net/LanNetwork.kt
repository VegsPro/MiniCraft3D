package com.vegspro.minicraft3d.net

import android.util.Log
import com.vegspro.minicraft3d.game.BlockType
import com.vegspro.minicraft3d.game.Entity
import com.vegspro.minicraft3d.game.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredHost(
    val name: String,
    val ip: String,
    val seed: Long,
    val lastSeen: Long = System.currentTimeMillis()
)

/**
 * LAN multiplayer with UDP discovery — no need to type IP/port.
 * Discovery port 25567, game TCP 25565, positions UDP 25566.
 */
class LanNetwork(
    private val scope: CoroutineScope,
    private val onPlayerUpdate: (String, Float, Float, Float, Float, Float) -> Unit,
    private val onBlockChange: (Int, Int, Int, BlockType) -> Unit,
    private val onPlayerJoin: (String) -> Unit,
    private val onPlayerLeave: (String) -> Unit,
    private val onChat: (String) -> Unit,
    private val worldSeed: Long = 42L,
    private val hostName: () -> String = { "MiniCraft" }
) {
    companion object {
        const val TCP_PORT = 25565
        const val UDP_PORT = 25566
        const val DISCOVERY_PORT = 25567
        const val TAG = "LanNetwork"
        private const val MAGIC = "MC3D"
    }

    private val running = AtomicBoolean(false)
    private var isHost = false
    private var localName = "Player"
    private var tcpServer: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private var clientSocket: Socket? = null
    private val clients = ConcurrentHashMap<String, Socket>()
    private var netJob: Job? = null

    val remotePlayers = ConcurrentHashMap<String, Entity>()
    val discoveredHosts = ConcurrentHashMap<String, DiscoveredHost>()

    fun startHost(name: String) {
        if (running.getAndSet(true)) return
        isHost = true
        localName = name
        netJob = scope.launch(Dispatchers.IO) {
            try {
                tcpServer = ServerSocket(TCP_PORT)
                udpSocket = DatagramSocket(UDP_PORT).also { it.broadcast = true }
                discoverySocket = DatagramSocket(DISCOVERY_PORT).also { it.broadcast = true }
                onChat("Хост запущен. Ищите мир в сети…")

                launch {
                    while (isActive && running.get()) {
                        try {
                            val sock = tcpServer?.accept() ?: break
                            val reader = sock.getInputStream().bufferedReader()
                            val line = reader.readLine() ?: continue
                            if (line.startsWith("JOIN:")) {
                                val pname = line.removePrefix("JOIN:")
                                clients[pname] = sock
                                onPlayerJoin(pname)
                                onChat("$pname присоединился")
                                sock.getOutputStream().write("OK:$worldSeed\n".toByteArray())
                                launch { handleClientTcp(pname, sock) }
                            }
                        } catch (e: Exception) {
                            if (running.get()) Log.w(TAG, "accept: ${e.message}")
                        }
                    }
                }

                launch { udpReceiveLoop() }
                launch { discoveryBroadcastLoop() }
            } catch (e: Exception) {
                Log.e(TAG, "Host error", e)
                onChat("Ошибка хоста: ${e.message}")
                stop()
            }
        }
    }

    fun startClient(name: String, hostIp: String) {
        if (running.getAndSet(true)) return
        isHost = false
        localName = name
        netJob = scope.launch(Dispatchers.IO) {
            try {
                clientSocket = Socket()
                clientSocket!!.connect(InetSocketAddress(hostIp, TCP_PORT), 4000)
                clientSocket!!.getOutputStream().write("JOIN:$name\n".toByteArray())
                val resp = clientSocket!!.getInputStream().bufferedReader().readLine()
                if (resp == null || !resp.startsWith("OK")) throw Exception("Join rejected")
                onChat("Подключено к $hostIp")
                udpSocket = DatagramSocket().also { it.broadcast = true }
                launch { handleClientTcp(name, clientSocket!!) }
                launch { udpReceiveLoop() }
            } catch (e: Exception) {
                Log.e(TAG, "Client error", e)
                onChat("Не удалось подключиться: ${e.message}")
                stop()
            }
        }
    }

    /** Scan LAN for hosts (call from menu). */
    fun startDiscovery(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            try {
                val sock = DatagramSocket().also { it.broadcast = true; it.soTimeout = 800 }
                // send probe
                val probe = "MC3D_PROBE".toByteArray()
                val broadcast = InetAddress.getByName("255.255.255.255")
                try {
                    sock.send(DatagramPacket(probe, probe.size, broadcast, DISCOVERY_PORT))
                } catch (_: Exception) {}

                val buf = ByteArray(256)
                val packet = DatagramPacket(buf, buf.size)
                val end = System.currentTimeMillis() + 2500
                while (System.currentTimeMillis() < end) {
                    try {
                        sock.receive(packet)
                        val msg = String(packet.data, 0, packet.length)
                        // MC3D|name|seed
                        if (msg.startsWith("$MAGIC|")) {
                            val parts = msg.split("|")
                            if (parts.size >= 3) {
                                val hname = parts[1]
                                val seed = parts[2].toLongOrNull() ?: 0L
                                val ip = packet.address.hostAddress ?: continue
                                discoveredHosts[ip] = DiscoveredHost(hname, ip, seed)
                            }
                        }
                    } catch (_: Exception) {
                        // timeout — send another probe
                        try {
                            sock.send(DatagramPacket(probe, probe.size, broadcast, DISCOVERY_PORT))
                        } catch (_: Exception) {}
                    }
                }
                sock.close()
            } catch (e: Exception) {
                Log.w(TAG, "discovery: ${e.message}")
            }
        }
    }

    private suspend fun discoveryBroadcastLoop() {
        val sock = discoverySocket ?: return
        val msg = "$MAGIC|${hostName()}|$worldSeed".toByteArray()
        val broadcast = InetAddress.getByName("255.255.255.255")
        val buf = ByteArray(64)
        val packet = DatagramPacket(buf, buf.size)
        // also listen for probes and reply
        sock.soTimeout = 500
        while (running.get()) {
            try {
                // announce
                sock.send(DatagramPacket(msg, msg.size, broadcast, DISCOVERY_PORT))
            } catch (_: Exception) {}
            try {
                sock.receive(packet)
                val got = String(packet.data, 0, packet.length)
                if (got == "MC3D_PROBE") {
                    sock.send(DatagramPacket(msg, msg.size, packet.address, packet.port))
                }
            } catch (_: Exception) {}
            delay(1000)
        }
    }

    private suspend fun handleClientTcp(name: String, sock: Socket) {
        try {
            val reader = sock.getInputStream().bufferedReader()
            while (running.get() && !sock.isClosed) {
                val line = reader.readLine() ?: break
                when {
                    line.startsWith("BLOCK:") -> {
                        val parts = line.removePrefix("BLOCK:").split(",")
                        if (parts.size == 4) {
                            val x = parts[0].toInt()
                            val y = parts[1].toInt()
                            val z = parts[2].toInt()
                            val id = parts[3].toByte()
                            onBlockChange(x, y, z, BlockType.fromId(id))
                            if (isHost) broadcastTcp(line, exclude = name)
                        }
                    }
                    line.startsWith("CHAT:") -> {
                        onChat(line.removePrefix("CHAT:"))
                        if (isHost) broadcastTcp(line, exclude = name)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TCP closed for $name: ${e.message}")
        } finally {
            clients.remove(name)
            onPlayerLeave(name)
            remotePlayers.remove(name)
            try { sock.close() } catch (_: Exception) {}
        }
    }

    private suspend fun udpReceiveLoop() {
        val buf = ByteArray(64)
        val packet = DatagramPacket(buf, buf.size)
        while (running.get()) {
            try {
                udpSocket?.receive(packet)
                val bb = ByteBuffer.wrap(packet.data, 0, packet.length)
                val nameLen = bb.get().toInt() and 0xFF
                if (nameLen <= 0 || nameLen > 32) continue
                val nameBytes = ByteArray(nameLen)
                bb.get(nameBytes)
                val name = String(nameBytes)
                if (name == localName) continue
                val x = bb.float
                val y = bb.float
                val z = bb.float
                val yaw = bb.float
                val pitch = bb.float
                onPlayerUpdate(name, x, y, z, yaw, pitch)
            } catch (e: Exception) {
                if (running.get()) delay(50)
            }
        }
    }

    fun sendPosition(player: Player) {
        if (!running.get()) return
        scope.launch(Dispatchers.IO) {
            try {
                val nameBytes = localName.toByteArray()
                val bb = ByteBuffer.allocate(1 + nameBytes.size + 20)
                bb.put(nameBytes.size.toByte())
                bb.put(nameBytes)
                bb.putFloat(player.x)
                bb.putFloat(player.y)
                bb.putFloat(player.z)
                bb.putFloat(player.yaw)
                bb.putFloat(player.pitch)
                val data = bb.array()
                val broadcast = InetAddress.getByName("255.255.255.255")
                udpSocket?.send(DatagramPacket(data, data.size, broadcast, UDP_PORT))
            } catch (e: Exception) {
                Log.w(TAG, "UDP send: ${e.message}")
            }
        }
    }

    fun sendBlockChange(x: Int, y: Int, z: Int, type: BlockType) {
        if (!running.get()) return
        val msg = "BLOCK:$x,$y,$z,${type.id}\n"
        scope.launch(Dispatchers.IO) {
            try {
                if (isHost) broadcastTcp(msg)
                else clientSocket?.getOutputStream()?.write(msg.toByteArray())
            } catch (e: Exception) {
                Log.w(TAG, "block send: ${e.message}")
            }
        }
    }

    private fun broadcastTcp(msg: String, exclude: String? = null) {
        for ((name, sock) in clients) {
            if (name == exclude) continue
            try { sock.getOutputStream().write(msg.toByteArray()) } catch (_: Exception) {}
        }
    }

    fun stop() {
        running.set(false)
        netJob?.cancel()
        try { tcpServer?.close() } catch (_: Exception) {}
        try { udpSocket?.close() } catch (_: Exception) {}
        try { discoverySocket?.close() } catch (_: Exception) {}
        try { clientSocket?.close() } catch (_: Exception) {}
        clients.values.forEach { try { it.close() } catch (_: Exception) {} }
        clients.clear()
        remotePlayers.clear()
    }

    fun isRunning() = running.get()
    fun isHosting() = isHost
}
