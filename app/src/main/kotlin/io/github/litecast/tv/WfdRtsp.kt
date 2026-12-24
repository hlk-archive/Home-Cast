/* Home Cast application-side WFD RTSP sink (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.tv

import java.io.*
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.util.Locale

/** Wi-Fi Display RTSP M1–M7 negotiation, playback controls, keep-alives and teardown. */
internal class WfdRtsp(private val peer:InetAddress,private val rtpPort:Int) {
    private enum class Stage { OPTIONS, CAPABILITIES, SETUP, READY, PLAYING, PAUSED, TEARDOWN }
    private data class Request(val first:String,val headers:Map<String,String>,val body:String)

    fun run(control:Socket,onPlay:()->Unit) {
        val input=BufferedInputStream(control.getInputStream())
        val output=control.getOutputStream()
        var state=Stage.OPTIONS;var next=1
        val pending=mutableMapOf<Int,String>()
        var menuOptionsSent=false;var started=false
        var uri="rtsp://${peer.hostAddress}/wfd1.0/streamid=0"
        var session=""
        val caps=linkedMapOf(
            "wfd_video_formats" to "00 00 03 04 00000021 00000000 00000000 00 0000 0000 00 none none",
            "wfd_audio_codecs" to "AAC 00000001 00",
            "wfd_client_rtp_ports" to "RTP/AVP/UDP;unicast $rtpPort 0 mode=play",
            "wfd_content_protection" to "none",
            "wfd_display_edid" to "none",
            "wfd_coupled_sink" to "none",
            "wfd_uibc_capability" to "none",
            "wfd_connector_type" to "05",
            "wfd_3d_video_formats" to "none",
            "wfd_standby_resume_capability" to "none"
        )
        fun send(first:String,seq:Int,extra:Map<String,String> = emptyMap(),body:String="") {
            val payload=body.toByteArray(Charsets.US_ASCII)
            val header=buildString {
                append(first).append("\r\nCSeq: ").append(seq).append("\r\n")
                for((k,v) in extra) {
                    require(!k.any { it=='\r'||it=='\n' }&&!v.any { it=='\r'||it=='\n' })
                    append(k).append(": ").append(v).append("\r\n")
                }
                if(payload.isNotEmpty())append("Content-Type: text/parameters\r\nContent-Length: ").append(payload.size).append("\r\n")
                append("\r\n")
            }
            output.write(header.toByteArray(Charsets.US_ASCII));output.write(payload);output.flush()
        }
        fun command(method:String,target:String=uri,headers:Map<String,String> = emptyMap()) {
            val seq=next++;pending[seq]=method
            send("$method $target RTSP/1.0",seq,headers)
        }
        fun respond(seq:Int,code:Int=200,reason:String="OK",headers:Map<String,String> = emptyMap(),body:String="") =
            send("RTSP/1.0 $code $reason",seq,headers,body)
        fun sessionHeader()=mapOf("Session" to session)
        while(!control.isClosed) {
            val message=read(input)
            val seq=message.headers["cseq"]?.toIntOrNull() ?: throw IOException("RTSP CSeq missing")
            if(message.first.startsWith("RTSP/1.0 ")) {
                val method=pending.remove(seq) ?: continue
                val code=message.first.split(' ').getOrNull(1)?.toIntOrNull()
                if(code!=200)throw IOException("RTSP $method rejected: $code")
                when(method) {
                    "OPTIONS" -> if(state==Stage.OPTIONS)state=Stage.CAPABILITIES
                    "SETUP" -> {
                        session=message.headers["session"]?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() } ?: throw IOException("RTSP Session missing")
                        val transport=message.headers["transport"].orEmpty()
                        if(transport.contains("TCP",true)||transport.contains("multicast",true))throw IOException("Unsupported RTP transport")
                        state=Stage.READY
                        command("PLAY",headers=sessionHeader())
                    }
                    "PLAY" -> {
                        state=Stage.PLAYING
                        if(!started){started=true;onPlay()}
                    }
                    "PAUSE" -> state=Stage.PAUSED
                    "TEARDOWN" -> return
                }
                continue
            }
            val method=message.first.substringBefore(' ')
            val fields=message.body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.associate {
                it.substringBefore(':').trim() to it.substringAfter(':',"").trim()
            }
            when(method) {
                "OPTIONS" -> {
                    respond(seq,headers=mapOf("Public" to "org.wfa.wfd1.0, OPTIONS, GET_PARAMETER, SET_PARAMETER"))
                    if(!menuOptionsSent) {
                        menuOptionsSent=true
                        command("OPTIONS","*",mapOf("Require" to "org.wfa.wfd1.0"))
                    }
                }
                "GET_PARAMETER" -> {
                    val reply=fields.keys.mapNotNull { k -> caps[k]?.let { "$k: $it\r\n" } }.joinToString("")
                    respond(seq,headers=if(session.isNotEmpty())sessionHeader() else emptyMap(),body=reply)
                }
                "SET_PARAMETER" -> {
                    val protection=fields["wfd_content_protection"]
                    if(protection!=null&&!protection.equals("none",true)) {
                        respond(seq,406,"Not Acceptable");throw IOException("HDCP is not supported")
                    }
                    val presentation=fields["wfd_presentation_URL"]?.substringBefore(' ')
                    if(presentation!=null&&presentation!="none") {
                        val parsed=runCatching { URI(presentation) }.getOrNull()
                        if(parsed?.scheme?.equals("rtsp",true)==true&&parsed.host!=null&&
                            presentation.none { it.isISOControl()||it.isWhitespace() }) uri=presentation
                        else { respond(seq,400,"Bad Request");throw IOException("Invalid presentation URI") }
                    }
                    respond(seq,headers=if(session.isNotEmpty())sessionHeader() else emptyMap())
                    when(fields["wfd_trigger_method"]) {
                        "SETUP" -> if(state==Stage.OPTIONS||state==Stage.CAPABILITIES) {
                            state=Stage.SETUP
                            command("SETUP",headers=mapOf("Transport" to "RTP/AVP/UDP;unicast;client_port=$rtpPort"))
                        }
                        "PLAY" -> if(session.isNotEmpty()&&state!=Stage.PLAYING)command("PLAY",headers=sessionHeader())
                        "PAUSE" -> if(session.isNotEmpty()&&state==Stage.PLAYING)command("PAUSE",headers=sessionHeader())
                        "TEARDOWN" -> if(session.isNotEmpty()) { state=Stage.TEARDOWN;command("TEARDOWN",headers=sessionHeader()) } else return
                    }
                }
                "TEARDOWN" -> { respond(seq,headers=if(session.isNotEmpty())sessionHeader() else emptyMap());return }
                else -> respond(seq,501,"Not Implemented")
            }
        }
    }

    private fun read(input:InputStream):Request {
        fun line():String {
            val b=ByteArrayOutputStream()
            repeat(8192) {
                val v=input.read();if(v<0)throw EOFException("RTSP disconnected")
                if(v==10)return String(b.toByteArray(),Charsets.US_ASCII).trimEnd('\r')
                b.write(v)
            }
            throw IOException("RTSP header too long")
        }
        var first=line();if(first.isEmpty())first=line()
        require(first.isNotEmpty())
        val headers=linkedMapOf<String,String>()
        repeat(64) {
            val h=line()
            if(h.isEmpty()) {
                val size=headers["content-length"]?.toIntOrNull() ?: if(headers.containsKey("content-length"))throw IOException("Invalid RTSP length") else 0
                require(size in 0..65536)
                val body=ByteArray(size);DataInputStream(input).readFully(body)
                return Request(first,headers,String(body,Charsets.US_ASCII))
            }
            val sep=h.indexOf(':');require(sep>0)
            val key=h.substring(0,sep).trim().lowercase(Locale.ROOT)
            require(key !in headers || key !in listOf("content-length","cseq"))
            headers[key]=h.substring(sep+1).trim()
        }
        throw IOException("Too many RTSP headers")
    }
}
