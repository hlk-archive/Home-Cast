/* Home Cast WFD MPEG-TS RTP packet parser (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.tv

internal object WfdRtp {
    data class Payload(val start:Int,val end:Int,val sequence:Int)
    fun payload(packet:ByteArray,length:Int):Payload? {
        if(length !in 12..packet.size)return null
        fun u(i:Int)=packet[i].toInt() and 255
        // RFC 3550 RTP version 2; MPEG-2 transport stream static payload type 33.
        if(u(0) shr 6 != 2 || u(1) and 127 != 33)return null
        var at=12+4*(u(0) and 15)
        if(at>length)return null
        if(u(0) and 16!=0) {
            if(at+4>length)return null
            at+=4+4*(u(at+2)*256+u(at+3))
            if(at>length)return null
        }
        val padding=if(u(0) and 32!=0)u(length-1) else 0
        if(u(0) and 32!=0 && padding==0)return null
        val end=length-padding
        if(at>=end || (end-at)%188!=0)return null
        // Verify all transport-packet sync bytes, not only the first.
        var p=at
        while(p<end) { if(u(p)!=0x47)return null;p+=188 }
        return Payload(at,end,u(2)*256+u(3))
    }
}
