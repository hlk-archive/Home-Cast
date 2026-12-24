/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */
package io.github.litecast.tv

import java.io.*
import java.net.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** App-owned MS-MICE port 7250; bounded control messages and explicit session approval. */
internal class LanWindows(ip:Inet4Address,port:Int=7250):Closeable {
    interface Projection:Closeable {
        fun run()
    }
    private val listener=ServerSocket().apply {
        reuseAddress=true
        bind(InetSocketAddress(ip,port),5)
    }
    val port get()=listener.localPort
    private val closed=AtomicBoolean(false)
    @Volatile private var socket:Socket?=null
    @Volatile private var current:Projection?=null
    @Volatile private var ready:Mice.Message?=null

    fun listen(approve:(String,InetAddress)->Boolean,project:(InetAddress,Int)->Projection,status:(String)->Unit) {
        while(!closed.get()) {
            val accepted=try { listener.accept() } catch(_:IOException) { return }
            socket=accepted
            if(closed.get()) { accepted.close();return }
            try {
                accepted.use { remote ->
                    val address=remote.inetAddress
                    require(address.isSiteLocalAddress || address.isLoopbackAddress)
                    remote.soTimeout=12_000
                    remote.tcpNoDelay=true
                    val input=DataInputStream(BufferedInputStream(remote.getInputStream()))
                    val item=Mice.ready(input)
                    ready=item
                    if(!approve(item.name.orEmpty(),address)) {
                        runCatching { sendStop(remote,item) }
                        status("denied")
                        return@use
                    }
                    if(closed.get())return@use
                    val stream=project(address,item.port)
                    current=stream
                    if(closed.get()) { stream.close();return@use }
                    remote.soTimeout=0
                    val stopReceived=AtomicBoolean(false)
                    val monitor=thread(name="HomeCast-MS-MICE-control",isDaemon=true) {
                        try {
                            while(!closed.get()&&!remote.isClosed) {
                                val stop=Mice.read(input)
                                require(stop.command==Mice.STOP_PROJECTION && stop.source.contentEquals(item.source))
                                stopReceived.set(true)
                                stream.close()
                                return@thread
                            }
                        } catch(_:Exception) { runCatching { stream.close() } }
                    }
                    status("negotiating")
                    try { stream.use { it.run() } }
                    finally {
                        if(!stopReceived.get() && !closed.get()) runCatching { sendStop(remote,item) }
                        runCatching { remote.close() }
                        runCatching { monitor.join(300) }
                    }
                    status("ended")
                }
            } catch(_:Mice.UnsupportedSecurity) { if(!closed.get())status("security") }
            catch(_:Exception) { if(!closed.get())status("failed") }
            finally { current=null;ready=null;socket=null }
        }
    }

    @Synchronized private fun sendStop(remote:Socket,item:Mice.Message) {
        remote.getOutputStream().apply { write(Mice.stop(item));flush() }
    }

    override fun close() {
        if(!closed.compareAndSet(false,true))return
        val remote=socket;val item=ready
        if(remote!=null&&item!=null)runCatching { sendStop(remote,item) }
        runCatching { listener.close() }
        runCatching { remote?.close() }
        runCatching { current?.close() }
    }
}
