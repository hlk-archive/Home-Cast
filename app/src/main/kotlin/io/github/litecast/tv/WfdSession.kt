/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */

package io.github.litecast.tv

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.*
import java.net.*

/** Foreground WFD primary sink. Unprotected H.264/AAC over RTP/UDP only. */
internal class WfdSession(private val peer: InetAddress, private val port: Int) : Closeable {
    private val control = Socket()
    private val media = generateSequence { DatagramSocket() }.first {
        (it.localPort % 2 == 0).also { even -> if (!even) it.close() }
    }
    override fun close() {
        media.close()
        control.close()
    }

    fun run(start: (RtpStream)->Unit) {
        media.receiveBufferSize = 2*1024*1024
        media.soTimeout = 15000
        control.connect(InetSocketAddress(peer,port), 8000)
        control.soTimeout = 65000
        WfdRtsp(peer,media.localPort).run(control) { start(RtpStream(media,peer)) }
    }
}

internal class RtpStream(private val socket: DatagramSocket, private val peer: InetAddress) : BaseDataSource(true) {
    private val bytes = ByteArray(65536)
    private val packet = DatagramPacket(bytes,bytes.size)
    private var pos=0
    private var end=0
    private var source:Uri?=null
    override fun getUri()=source
    override fun open(dataSpec:DataSpec):Long {
        transferInitializing(dataSpec)
        source=dataSpec.uri
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
        if (length==0) return 0
        while (pos>=end) {
            packet.length=bytes.size
            socket.receive(packet)
            if(packet.address!=peer)continue
            val payload=WfdRtp.payload(bytes,packet.length) ?: continue
            pos=payload.start
            end=payload.end
        }
        val n=minOf(length,end-pos)
        bytes.copyInto(buffer,offset,pos,pos+n)
        pos+=n
        bytesTransferred(n)
        return n
    }
    override fun close() {
        socket.close()
        if (source!=null) transferEnded()
        source=null
    }
}
