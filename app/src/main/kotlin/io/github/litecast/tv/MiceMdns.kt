/* Home Cast MS-MICE mDNS responder (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.tv

import java.io.Closeable
import java.net.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Publishes the receiver's actual host address and DNS-SD service without relying on a native cast app. */
internal class MiceMdns(private val identity:MiceIdentity):Closeable {
    private val group=InetAddress.getByName(MiceDns.GROUP)
    private val iface=NetworkInterface.getByInetAddress(identity.ip) ?: error("No LAN interface")
    private val dns=MiceDns(identity)
    private val socket=MulticastSocket(null)
    private val closed=AtomicBoolean(false)
    init {
        try {
            socket.reuseAddress=true
            socket.bind(InetSocketAddress(MiceDns.PORT))
            socket.networkInterface=iface
            socket.timeToLive=255
            socket.soTimeout=1000
            socket.joinGroup(InetSocketAddress(group,MiceDns.PORT),iface)
            send(dns.announcement(),group,MiceDns.PORT)
        } catch(e:Exception) { socket.close();throw e }
        thread(name="HomeCast-mDNS",isDaemon=true) { loop() }
    }
    @Synchronized private fun send(bytes:ByteArray,dest:InetAddress,port:Int) {
        if(!socket.isClosed)socket.send(DatagramPacket(bytes,bytes.size,dest,port))
    }
    private fun loop() {
        val buffer=ByteArray(9000);val incoming=DatagramPacket(buffer,buffer.size)
        var announce=System.nanoTime()+1_000_000_000
        while(!closed.get()) {
            try {
                incoming.length=buffer.size;socket.receive(incoming)
                val source=incoming.address
                if(source is Inet4Address&&!source.isMulticastAddress&&!source.isAnyLocalAddress) {
                    // Only respond to queries originating on the selected local subnet.
                    val sameSubnet=iface.interfaceAddresses.any { i ->
                        val addr=i.address as? Inet4Address ?: return@any false
                        val prefix=i.networkPrefixLength.toInt()
                        if(prefix !in 1..32)return@any false
                        val a=addr.address;val b=source.address
                        (0 until prefix).all { bit ->
                            ((a[bit/8].toInt() xor b[bit/8].toInt()) and (128 shr (bit%8)))==0
                        }
                    }
                    if(sameSubnet) dns.answer(buffer,incoming.length,incoming.port!=MiceDns.PORT)?.let {
                        if(it.unicast)send(it.packet,source,incoming.port) else send(it.packet,group,MiceDns.PORT)
                    }
                }
            } catch (_:SocketTimeoutException) { }
            catch (_:Exception) { if(closed.get())return }
            if(System.nanoTime()>=announce) {
                runCatching { send(dns.announcement(),group,MiceDns.PORT) }
                announce=System.nanoTime()+60_000_000_000
            }
        }
    }
    override fun close() {
        if(!closed.compareAndSet(false,true))return
        runCatching { send(dns.announcement(0),group,MiceDns.PORT) }
        runCatching { socket.leaveGroup(InetSocketAddress(group,MiceDns.PORT),iface) }
        socket.close()
    }
}
