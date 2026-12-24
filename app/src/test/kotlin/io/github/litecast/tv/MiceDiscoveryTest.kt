package io.github.litecast.tv

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.util.UUID

class MiceDiscoveryTest {
    private val ip=InetAddress.getByName("192.168.4.25") as Inet4Address
    private val id=UUID.fromString("12345678-1234-4abc-9abc-1234567890ab")
    private val identity=MiceIdentity("Living room",id,ip)
    private fun query(name:List<String>,type:Int,clazz:Int=1)=ByteArrayOutputStream().also { b ->
        DataOutputStream(b).use { out ->
            out.writeShort(41);out.writeShort(0);out.writeShort(1);out.writeShort(0);out.writeShort(0);out.writeShort(0)
            for(label in name){val bytes=label.toByteArray();out.writeByte(bytes.size);out.write(bytes)}
            out.writeByte(0);out.writeShort(type);out.writeShort(clazz)
        }
    }.toByteArray()
    @Test fun decodeVendorAttributesAndWfdPort() {
        val wsc=DataInputStream(identity.microsoftIe().inputStream())
        wsc.skipBytes(4);assertEquals(0x1049,wsc.readUnsignedShort())
        val length=wsc.readUnsignedShort();assertEquals(wsc.available(),length)
        assertArrayEquals(byteArrayOf(0,1,0x37),ByteArray(3).also { wsc.readFully(it) })
        val attributes=mutableMapOf<Int,ByteArray>()
        while(wsc.available()>0) {
            val type=wsc.readUnsignedShort()
            attributes[type]=ByteArray(wsc.readUnsignedShort()).also { wsc.readFully(it) }
        }
        assertArrayEquals(byteArrayOf(5),attributes[0x2001])
        assertEquals(identity.hostname,String(attributes.getValue(0x2002),Charsets.US_ASCII))
        assertEquals(ip.hostAddress,String(attributes.getValue(0x2005),Charsets.US_ASCII))
        val wfd=DataInputStream(identity.wfdIe().inputStream())
        assertArrayEquals(byteArrayOf(0x50,0x6f,0x9a.toByte(),0x0a),ByteArray(4).also { wfd.readFully(it) })
        assertEquals(0,wfd.readUnsignedByte());assertEquals(6,wfd.readUnsignedShort())
        assertEquals(0x11,wfd.readUnsignedShort());assertEquals(7236,wfd.readUnsignedShort())
    }

    @Test fun dnsServicePtrSrvTxtAndHostRecords() {
        val dns=MiceDns(identity)
        val q=query(identity.service,12)
        val response=dns.answer(q,q.size)!!
        assertFalse(response.unicast)
        val input=DataInputStream(response.packet.inputStream())
        assertEquals(0,input.readUnsignedShort());assertEquals(0x8400,input.readUnsignedShort())
        assertEquals(0,input.readUnsignedShort());assertEquals(1,input.readUnsignedShort())
        assertEquals(0,input.readUnsignedShort());assertEquals(3,input.readUnsignedShort())
        fun name(src:DataInputStream):List<String> {
            val labels=mutableListOf<String>()
            while(true){val n=src.readUnsignedByte();if(n==0)return labels;labels+=String(ByteArray(n).also { src.readFully(it) },Charsets.UTF_8)}
        }
        val decoded=mutableMapOf<Int,ByteArray>()
        repeat(4) {
            name(input);val type=input.readUnsignedShort();input.readUnsignedShort();input.readInt()
            decoded[type]=ByteArray(input.readUnsignedShort()).also { input.readFully(it) }
        }
        assertEquals(identity.instance,name(DataInputStream(decoded.getValue(12).inputStream())))
        val srv=DataInputStream(decoded.getValue(33).inputStream());assertEquals(0,srv.readUnsignedShort());assertEquals(0,srv.readUnsignedShort());assertEquals(7250,srv.readUnsignedShort())
        assertEquals(identity.host,name(srv))
        val txt=DataInputStream(decoded.getValue(16).inputStream())
        assertEquals("container_id="+identity.container,String(ByteArray(txt.readUnsignedByte()).also { txt.readFully(it) },Charsets.US_ASCII))
        assertArrayEquals(ip.address,decoded[1])
        val a=query(identity.host,1,0x8001)
        assertTrue(dns.answer(a,a.size)!!.unicast)
        val unknown=query(listOf("unknown","local"),1)
        assertNull(dns.answer(unknown,unknown.size))
        assertNull(dns.answer(byteArrayOf(0,0),2))
        val bad=byteArrayOf(0,0,0,0,0,1,0,0,0,0,0,0,0xc0.toByte(),12,0,1,0,1)
        assertNull(dns.answer(bad,bad.size))
    }
}
