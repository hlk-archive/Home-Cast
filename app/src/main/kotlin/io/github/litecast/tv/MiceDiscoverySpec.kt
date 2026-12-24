/* Home Cast MS-MICE discovery (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.tv

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.util.Locale
import java.util.UUID

/** Microsoft MS-MICE 2.2.8 and the DNS-SD records required by the Windows receiver guide. */
internal class MiceIdentity(name: String, val id: UUID, val ip: Inet4Address) {
    val friendlyName = dnsLabel(name.trim().ifBlank { "Home Cast" })
    val hostname = "homecast-" + id.toString().replace("-", "").take(16)
    val host = listOf(hostname, "local")
    val instance = listOf(friendlyName, "_display", "_tcp", "local")
    val service = listOf("_display", "_tcp", "local")
    val container = id.toString().uppercase(Locale.ROOT)

    /** Body of vendor-specific WSC IE (element 221); no security features falsely advertised. */
    fun microsoftIe(): ByteArray {
        val value = ByteArrayOutputStream()
        DataOutputStream(value).use { out ->
            out.write(byteArrayOf(0x00, 0x01, 0x37))
            fun attribute(type: Int, data: ByteArray) {
                out.writeShort(type); out.writeShort(data.size); out.write(data)
            }
            // Capability: infrastructure supported, version 1; no DTLS/PIN.
            attribute(0x2001, byteArrayOf(0x05))
            attribute(0x2002, hostname.toByteArray(Charsets.US_ASCII))
            attribute(0x2005, ip.hostAddress!!.toByteArray(Charsets.US_ASCII))
        }
        return ByteArrayOutputStream().also { buf ->
            DataOutputStream(buf).use { out ->
                out.write(byteArrayOf(0x00, 0x50, 0xf2.toByte(), 0x04))
                out.writeShort(0x1049)
                out.writeShort(value.size())
                out.write(value.toByteArray())
            }
        }.toByteArray()
    }

    /** Wi-Fi Alliance WFD Device Information: primary sink, available, port 7236. */
    fun wfdIe(available: Boolean = true) = byteArrayOf(
        0x50,0x6f,0x9a.toByte(),0x0a, 0x00,0x00,0x06,
        0x00, if (available) 0x11 else 0x01, 0x1c,0x44,0x00,0x32
    )

    companion object {
        private fun dnsLabel(input: String): String {
            val clean = input.filterNot { it.isISOControl() }.ifBlank { "Home Cast" }
            val b=StringBuilder(); var n=0; var i=0
            while(i<clean.length) {
                val cp=clean.codePointAt(i)
                val part=String(Character.toChars(cp))
                val len=part.toByteArray(Charsets.UTF_8).size
                if(n+len>63) break
                b.append(part); n+=len; i+=Character.charCount(cp)
            }
            return b.toString().ifBlank { "Home Cast" }
        }
    }
}

/** Bounded mDNS/DNS-SD codec for _display._tcp, including compressed question names. */
internal class MiceDns(private val identity: MiceIdentity) {
    companion object {
        const val PORT=5353
        const val GROUP="224.0.0.251"
        private const val A=1
        private const val PTR=12
        private const val TXT=16
        private const val SRV=33
        private const val ANY=255
        private val enumeration=listOf("_services","_dns-sd","_udp","local")
    }
    private data class Question(val name:List<String>,val type:Int,val clazz:Int)
    data class Result(val packet:ByteArray, val unicast:Boolean)
    private data class Record(val name:List<String>,val type:Int,val data:ByteArray,val unique:Boolean)

    private fun labelBytes(name:List<String>)=ByteArrayOutputStream().also { buf ->
        for (label in name) {
            val b=label.toByteArray(Charsets.UTF_8); require(b.size in 1..63)
            buf.write(b.size);buf.write(b)
        }
        buf.write(0)
    }.toByteArray()

    private val ptr=Record(identity.service,PTR,labelBytes(identity.instance),false)
    private val enumerate=Record(enumeration,PTR,labelBytes(identity.service),false)
    private val srv=Record(identity.instance,SRV,ByteArrayOutputStream().also { b ->
        DataOutputStream(b).use { d -> d.writeShort(0);d.writeShort(0);d.writeShort(7250);d.write(labelBytes(identity.host)) }
    }.toByteArray(),true)
    private val txt=Record(identity.instance,TXT,("container_id="+identity.container).toByteArray(Charsets.US_ASCII).let {
        byteArrayOf(it.size.toByte())+it
    },true)
    private val address=Record(identity.host,A,identity.ip.address,true)
    private val records=listOf(ptr,srv,txt,address,enumerate)

    fun announcement(ttl:Int=120)=encode(0,emptyList(),listOf(ptr,srv,txt,address),emptyList(),ttl,false)

    fun answer(data:ByteArray,length:Int,legacy:Boolean=false):Result?=try {
        parseAndAnswer(data,length,legacy)
    } catch (_: Exception) { null }

    private fun parseAndAnswer(data:ByteArray,length:Int,legacy:Boolean):Result? {
        require(length in 12..minOf(data.size,9000))
        fun u8(i:Int):Int { require(i in 0 until length);return data[i].toInt() and 255 }
        fun u16(i:Int)=u8(i)*256+u8(i+1)
        val flags=u16(2)
        if(flags and 0x8000!=0 || flags and 0x7800!=0) return null
        val count=u16(4);if(count !in 1..32)return null
        var cursor=12
        fun readName():List<String> {
            val labels=mutableListOf<String>();var at=cursor;var jumped=false;val visited=HashSet<Int>();var total=0
            while(true) {
                require(visited.add(at));require(visited.size<128)
                val n=u8(at)
                when {
                    n==0 -> { if(!jumped)cursor=at+1;return labels }
                    n and 0xc0==0xc0 -> {
                        val pointer=(n and 0x3f)*256+u8(at+1)
                        if(!jumped)cursor=at+2
                        require(pointer<length);at=pointer;jumped=true
                    }
                    n in 1..63 -> {
                        require(at+n<length);total+=n+1;require(total<=255)
                        labels+=String(data,at+1,n,Charsets.UTF_8)
                        at+=n+1
                        if(!jumped)cursor=at
                    }
                    else -> throw IllegalArgumentException("Invalid label")
                }
            }
        }
        val questions=ArrayList<Question>()
        repeat(count) {
            val name=readName();val type=u16(cursor);val clazz=u16(cursor+2);cursor+=4
            questions+=Question(name,type,clazz)
        }
        fun same(a:List<String>,b:List<String>)=a.size==b.size&&a.indices.all { a[it].equals(b[it],true) }
        val answers=linkedSetOf<Record>();val extra=linkedSetOf<Record>()
        for(q in questions) {
            if((q.clazz and 0x7fff) !in listOf(1,255))continue
            for(record in records) {
                if(same(q.name,record.name)&&(q.type==ANY||q.type==record.type)) answers+=record
            }
        }
        if(answers.isEmpty())return null
        if(ptr in answers)extra+=listOf(srv,txt,address)
        if(srv in answers)extra+=address
        if(enumerate in answers)extra+=listOf(ptr,srv,txt,address)
        extra.removeAll(answers)
        val unicast=legacy||questions.any { it.clazz and 0x8000!=0 }
        // Normal multicast DNS transaction ID is zero. Legacy unicast echoes ID and questions.
        return Result(encode(if(legacy)u16(0) else 0,if(legacy)questions else emptyList(),answers.toList(),extra.toList(),if(legacy)10 else 120,legacy),unicast)
    }

    private fun encode(id:Int,questions:List<Question>,answers:List<Record>,extra:List<Record>,ttl:Int,legacy:Boolean):ByteArray =
        ByteArrayOutputStream().also { b ->
            DataOutputStream(b).use { d ->
                d.writeShort(id);d.writeShort(0x8400);d.writeShort(questions.size);d.writeShort(answers.size);d.writeShort(0);d.writeShort(extra.size)
                for(q in questions) { d.write(labelBytes(q.name));d.writeShort(q.type);d.writeShort(q.clazz and 0x7fff) }
                for(record in answers+extra) {
                    d.write(labelBytes(record.name));d.writeShort(record.type)
                    d.writeShort(if(record.unique&&!legacy)0x8001 else 1)
                    d.writeInt(ttl);d.writeShort(record.data.size);d.write(record.data)
                }
            }
        }.toByteArray()
}
