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
        val input = control.getInputStream().buffered()
        val output = control.getOutputStream()
        fun line():String {
            val b = StringBuilder()
            while (b.length < 8192) {
                val v = input.read()
                if (v < 0) throw EOFException()
                if (v == 10) return b.toString().trimEnd()
                b.append(v.toChar())
            }
            throw IOException("Header too long")
        }
        fun send(first:String, seq:String, extra:String="", body:String="") {
            val payload = body.toByteArray()
            val type = if (body.isEmpty()) "" else "Content-Type: text/parameters\r\nContent-Length: ${payload.size}\r\n"
            output.write(("$first\r\nCSeq: $seq\r\n$extra$type\r\n").toByteArray())
            output.write(payload)
            output.flush()
        }
        val caps = mapOf(
            "wfd_video_formats" to "00 00 02 02 00000021 00000000 00000000 00 0000 0000 00 none none",
            "wfd_audio_codecs" to "AAC 00000001 00",
            "wfd_client_rtp_ports" to "RTP/AVP/UDP;unicast ${media.localPort} 0 mode=play",
            "wfd_content_protection" to "none", "wfd_display_edid" to "none",
            "wfd_coupled_sink" to "none", "wfd_uibc_capability" to "none",
            "wfd_connector_type" to "05", "wfd_3d_video_formats" to "none"
        )
        var uri = "rtsp://${peer.hostAddress}/wfd1.0/streamid=0"
        var session = ""
        var playing = false
        var count = 3
        while (!control.isClosed) {
            val first = line()
            if (first.isEmpty()) continue
            val headers = mutableMapOf<String,String>()
            while (true) {
                val h = line()
                if (h.isEmpty()) break
                require(headers.size < 64)
                headers[h.substringBefore(':').lowercase()] = h.substringAfter(':').trim()
            }
            val seq = headers.getValue("cseq").toInt().toString()
            val size = headers["content-length"]?.toInt() ?: 0
            require(size in 0..65536)
            val data = ByteArray(size)
            DataInputStream(input).readFully(data)
            val fields = String(data,Charsets.US_ASCII).lines().associate {
                it.substringBefore(':').trim() to it.substringAfter(':',"").trim()
            }
            val ok = "RTSP/1.0 200 OK"
            when(first.substringBefore(' ')) {
                "RTSP/1.0" -> {
                    require(first.startsWith(ok))
                    if (seq=="2") {
                        session = headers.getValue("session").substringBefore(';')
                        send("PLAY $uri RTSP/1.0","3","Session: $session\r\n")
                    } else if (seq=="3" && !playing) {
                        playing=true
                        start(RtpStream(media,peer))
                    }
                }
                "OPTIONS" -> {
                    send(ok,seq,"Public: org.wfa.wfd1.0, GET_PARAMETER, SET_PARAMETER\r\n")
                    send("OPTIONS * RTSP/1.0","1","Require: org.wfa.wfd1.0\r\n")
                }
                "GET_PARAMETER" -> send(ok,seq,body=fields.keys.mapNotNull { key ->
                    caps[key]?.let { "$key: $it\r\n" }
                }.joinToString(""))
                "SET_PARAMETER" -> {
                    fields["wfd_presentation_URL"]?.substringBefore(' ')?.takeIf { it.startsWith("rtsp://") }?.let { uri=it }
                    send(ok,seq)
                    when(val method=fields["wfd_trigger_method"]) {
                        "SETUP" -> send("SETUP $uri RTSP/1.0","2","Transport: RTP/AVP/UDP;unicast;client_port=${media.localPort}\r\n")
                        "PLAY","PAUSE","TEARDOWN" -> {
                            send("$method $uri RTSP/1.0",(++count).toString(),"Session: $session\r\n")
                            if (method=="TEARDOWN") return
                        }
                    }
                }
                "TEARDOWN" -> { send(ok,seq); return }
                else -> send("RTSP/1.0 501 Not Implemented",seq)
            }
        }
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
        fun num(i:Int)=bytes[i].toInt() and 255
        while (pos>=end) {
            packet.length=bytes.size
            socket.receive(packet)
            if (packet.address!=peer || packet.length<12 || num(0) shr 6 != 2 || (num(1) and 127)!=33) continue
            var i=12+4*(num(0) and 15)
            if ((num(0) and 16)!=0) {
                if (i+4>packet.length) continue
                i+=4+4*(256*num(i+2)+num(i+3))
            }
            val limit=packet.length - if ((num(0) and 32)!=0) num(packet.length-1) else 0
            if (i>=limit || (limit-i)%188!=0 || num(i)!=0x47) continue
            pos=i
            end=limit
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
