package io.github.litecast.tv

import java.io.DataInputStream

/** MS-MICE v1, unprotected infrastructure sessions. Fail closed on security negotiation. */
internal object Mice {
    data class Message(val command:Int, val source:ByteArray, val port:Int)
    fun read(input:DataInputStream):Message {
        var remaining=input.readUnsignedShort()-4
        require(remaining in 3..8192 && input.readUnsignedByte()==1)
        val command=input.readUnsignedByte()
        require(command in listOf(1,2,4))
        val fields=mutableMapOf<Int,ByteArray>()
        while (remaining>0) {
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
        if (command==4) require(fields[5]?.singleOrNull()?.toInt()==0)
        val port=if (command==1) {
            val bytes=fields.getValue(2)
            require(bytes.size==2)
            ((bytes[0].toInt() and 255)*256+(bytes[1].toInt() and 255)).also { require(it>=1024) }
        } else 0
        return Message(command,source,port)
    }
}
