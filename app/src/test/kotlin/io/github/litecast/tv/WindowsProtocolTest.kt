package io.github.litecast.tv

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class WindowsProtocolTest {
    private val source=ByteArray(16){it.toByte()}
    private val loop=InetAddress.getByName("127.0.0.1") as Inet4Address

    private fun message(command:Int,vararg fields:Pair<Int,ByteArray>):ByteArray {
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeShort(4+fields.sumOf { 3+it.second.size });out.writeByte(1);out.writeByte(command)
            for((k,v) in fields){out.writeByte(k);out.writeShort(v.size);out.write(v)}
        }
        return bytes.toByteArray()
    }
    private fun ready()=message(1,0 to "Windows PC".toByteArray(Charsets.UTF_16LE),2 to byteArrayOf(0x1c,0x44),3 to source)

    @Test fun sourceReadySessionAndStop() {
        val first=message(4,0 to "Windows PC".toByteArray(Charsets.UTF_16LE),3 to source,5 to byteArrayOf(0))
        val peer=Mice.ready(DataInputStream((first+ready()).inputStream()))
        assertEquals("Windows PC",peer.name);assertEquals(7236,peer.port)
        val stop=Mice.read(DataInputStream(Mice.stop(peer).inputStream()))
        assertEquals(2,stop.command);assertArrayEquals(source,stop.source)
        val secure=message(4,3 to source,5 to byteArrayOf(1))
        assertTrue(runCatching { Mice.ready(DataInputStream(secure.inputStream())) }.exceptionOrNull() is Mice.UnsupportedSecurity)
    }

    @Test fun realTcp7250ProtocolLifecycle() {
        val accepted=CountDownLatch(1);val closed=CountDownLatch(1);val ended=CountDownLatch(1)
        val error=AtomicReference<Throwable?>()
        LanWindows(loop,0).use { receiver ->
            val worker=thread(isDaemon=true) {
                try {
                    receiver.listen({ name,_ -> assertEquals("Windows PC",name);true },
                        { _,port ->
                            assertEquals(7236,port)
                            object:LanWindows.Projection {
                                override fun run(){ accepted.countDown();closed.await(5,TimeUnit.SECONDS) }
                                override fun close(){ closed.countDown() }
                            }
                        },{ if(it=="ended")ended.countDown() })
                } catch(t:Throwable){error.set(t)}
            }
            Socket(loop,receiver.port).use { pc ->
                pc.getOutputStream().write(ready());pc.getOutputStream().flush()
                assertTrue(accepted.await(3,TimeUnit.SECONDS))
                pc.getOutputStream().write(message(2,3 to source));pc.getOutputStream().flush()
                assertTrue(closed.await(3,TimeUnit.SECONDS))
                assertTrue(ended.await(3,TimeUnit.SECONDS))
            }
            receiver.close();worker.join(3000)
            assertNull(error.get())
        }
    }

    @Test fun rtspNegotiatesAndTearsDown() {
        val playing=CountDownLatch(1);val error=AtomicReference<Throwable?>()
        ServerSocket(0,1,loop).use { pc ->
            val worker=thread(isDaemon=true) {
                try { Socket(loop,pc.localPort).use { s -> s.soTimeout=5000;WfdRtsp(loop,19000).run(s){playing.countDown()} } }
                catch(t:Throwable){error.set(t)}
            }
            pc.accept().use { sock ->
                sock.soTimeout=5000
                val input=BufferedInputStream(sock.getInputStream());val out=sock.getOutputStream()
                fun emit(message:String,body:String="") {
                    out.write((message+"\r\n"+(if(body.isEmpty())"" else "Content-Length: ${body.toByteArray().size}\r\n")+"\r\n"+body).toByteArray());out.flush()
                }
                fun receive():Pair<String,Map<String,String>> {
                    fun line():String { val b=ByteArrayOutputStream();while(true){val v=input.read();if(v<0)throw EOFException();if(v==10)return String(b.toByteArray()).trimEnd('\r');b.write(v)} }
                    val first=line();val h=mutableMapOf<String,String>()
                    while(true){val l=line();if(l.isEmpty())break;h[l.substringBefore(':')]=l.substringAfter(':').trim()}
                    val n=h["Content-Length"]?.toInt() ?: 0
                    val b=ByteArray(n);DataInputStream(input).readFully(b)
                    h["body"]=String(b)
                    return first to h
                }
                emit("OPTIONS * RTSP/1.0\r\nCSeq: 22")
                assertTrue(receive().first.startsWith("RTSP/1.0 200"))
                val opt=receive();assertTrue(opt.first.startsWith("OPTIONS "))
                emit("RTSP/1.0 200 OK\r\nCSeq: "+opt.second["CSeq"])
                emit("GET_PARAMETER * RTSP/1.0\r\nCSeq: 23","wfd_video_formats\r\nwfd_audio_codecs\r\nwfd_client_rtp_ports\r\nwfd_content_protection\r\n")
                val caps=receive().second.getValue("body")
                assertTrue(caps.contains("19000"));assertTrue(caps.contains("wfd_content_protection: none"))
                emit("SET_PARAMETER * RTSP/1.0\r\nCSeq: 24","wfd_presentation_URL: rtsp://127.0.0.1/wfd1.0/streamid=0 none\r\n")
                assertTrue(receive().first.startsWith("RTSP/1.0 200"))
                emit("SET_PARAMETER * RTSP/1.0\r\nCSeq: 25","wfd_trigger_method: SETUP\r\n")
                assertTrue(receive().first.startsWith("RTSP/1.0 200"))
                val setup=receive();assertTrue(setup.first.startsWith("SETUP "));assertTrue(setup.second.getValue("Transport").contains("19000"))
                emit("RTSP/1.0 200 OK\r\nCSeq: "+setup.second["CSeq"]+"\r\nSession: test-session;timeout=30\r\nTransport: RTP/AVP/UDP;unicast")
                val play=receive();assertTrue(play.first.startsWith("PLAY "));assertEquals("test-session",play.second["Session"])
                emit("RTSP/1.0 200 OK\r\nCSeq: "+play.second["CSeq"])
                assertTrue(playing.await(3,TimeUnit.SECONDS))
                emit("GET_PARAMETER * RTSP/1.0\r\nCSeq: 26\r\nSession: test-session")
                assertTrue(receive().first.startsWith("RTSP/1.0 200"))
                emit("SET_PARAMETER * RTSP/1.0\r\nCSeq: 27","wfd_trigger_method: TEARDOWN\r\n")
                assertTrue(receive().first.startsWith("RTSP/1.0 200"))
                val tear=receive();assertTrue(tear.first.startsWith("TEARDOWN "))
                emit("RTSP/1.0 200 OK\r\nCSeq: "+tear.second["CSeq"])
            }
            worker.join(3000);assertFalse(worker.isAlive);assertNull(error.get())
        }
    }

    @Test fun validatesRtpTransportStreamPayload() {
        val packet=ByteArray(12+188*2)
        packet[0]=0x80.toByte();packet[1]=33;packet[2]=0x12;packet[3]=0x34
        packet[12]=0x47;packet[12+188]=0x47
        val payload=WfdRtp.payload(packet,packet.size)!!
        assertEquals(12,payload.start);assertEquals(packet.size,payload.end);assertEquals(0x1234,payload.sequence)
        val extended=ByteArray(12+4+4+4+188+4)
        extended[0]=0xb1.toByte();extended[1]=33;extended[16+3]=1
        extended[24]=0x47;extended[extended.lastIndex]=4
        assertEquals(24,WfdRtp.payload(extended,extended.size)!!.start)
        assertEquals(extended.size-4,WfdRtp.payload(extended,extended.size)!!.end)
        packet[200]=0
        assertNull(WfdRtp.payload(packet,packet.size))
        assertNull(WfdRtp.payload(extended,15))
    }
}
