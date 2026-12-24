/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */
package io.github.litecast.tv

import java.io.*

/** Microsoft MS-MICE v1 baseline. No claim to support DTLS, PIN, UIBC or HDCP. */
internal object Mice {
    const val SOURCE_READY=1
    const val STOP_PROJECTION=2
    const val SECURITY_HANDSHAKE=3
    const val SESSION_REQUEST=4
    const val PIN_CHALLENGE=5
    const val PIN_RESPONSE=6
    class UnsupportedSecurity:IOException("Encrypted/PIN session is not supported")
    data class Message(val command:Int,val source:ByteArray,val port:Int,val name:String?)

    fun read(input:DataInputStream):Message {
        var remaining=input.readUnsignedShort()-4
        require(remaining in 3..8192 && input.readUnsignedByte()==1)
        val command=input.readUnsignedByte()
        if(command in listOf(SECURITY_HANDSHAKE,PIN_CHALLENGE,PIN_RESPONSE)) throw UnsupportedSecurity()
        require(command in listOf(SOURCE_READY,STOP_PROJECTION,SESSION_REQUEST))
        val fields=mutableMapOf<Int,ByteArray>()
        while(remaining>0) {
            require(remaining>=3)
            val type=input.readUnsignedByte()
            val n=input.readUnsignedShort()
            remaining-=3
            require(n<=remaining && type !in fields)
            fields[type]=ByteArray(n).also { input.readFully(it) }
            remaining-=n
        }
        val source=fields.getValue(3)
        require(source.size==16)
        if(command==SESSION_REQUEST) {
            val options=fields[5]?.singleOrNull()?.toInt() ?: throw IOException("Missing session options")
            if(options and 3!=0) throw UnsupportedSecurity()
        }
        val port=if(command==SOURCE_READY) {
            val bytes=fields.getValue(2)
            require(bytes.size==2)
            ((bytes[0].toInt() and 255)*256+(bytes[1].toInt() and 255)).also { require(it>=1024) }
        } else 0
        val name=fields[0]?.let(::friendlyName)
        return Message(command,source,port,name)
    }

    private fun friendlyName(raw:ByteArray):String {
        require(raw.size<=520 && raw.size%2==0)
        val bom=raw.size>=2 && ((raw[0]==0xff.toByte()&&raw[1]==0xfe.toByte())||(raw[0]==0xfe.toByte()&&raw[1]==0xff.toByte()))
        val decoded=if(bom) String(raw,Charsets.UTF_16) else {
            // UTF-16 without BOM is normally big-endian; accept little-endian senders too.
            val evenZeros=raw.indices.count { it%2==0 && raw[it]==0.toByte() }
            val oddZeros=raw.indices.count { it%2==1 && raw[it]==0.toByte() }
            String(raw,if(oddZeros>evenZeros) Charsets.UTF_16LE else Charsets.UTF_16BE)
        }
        return decoded.filterNot { it.isISOControl() }.trim().take(80)
    }

    fun ready(input:DataInputStream):Message {
        val first=read(input)
        if(first.command==SOURCE_READY)return first
        require(first.command==SESSION_REQUEST)
        val next=read(input)
        require(next.command==SOURCE_READY && first.source.contentEquals(next.source))
        return next.copy(name=next.name ?: first.name)
    }

    fun stop(message:Message):ByteArray {
        val name=(message.name ?: "").toByteArray(Charsets.UTF_16BE)
        val buffer=ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeShort(4+3+name.size+3+message.source.size)
            out.writeByte(1);out.writeByte(STOP_PROJECTION)
            out.writeByte(0);out.writeShort(name.size);out.write(name)
            out.writeByte(3);out.writeShort(message.source.size);out.write(message.source)
        }
        return buffer.toByteArray()
    }
}
