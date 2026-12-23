package io.github.litecast.tv

import org.junit.Assert.*
import org.junit.Test
import java.io.DataInputStream

class MiceTest {
    private val source = ByteArray(16) { it.toByte() }
    private fun decode(data:ByteArray)=Mice.read(DataInputStream(data.inputStream()))
    @Test fun sourceReady() {
        val frame=byteArrayOf(0,28,1,1,2,0,2,28,68,3,0,16)+source
        val parsed=decode(frame)
        assertEquals(7236,parsed.port)
        assertArrayEquals(source,parsed.source)
        assertTrue(runCatching { decode(frame.copyOf(25)) }.isFailure)
        assertTrue(runCatching { decode(frame.apply { this[3]=3 }) }.isFailure)
    }
    @Test fun stop() {
        val stop=decode(byteArrayOf(0,23,1,2,3,0,16)+source)
        assertEquals(2,stop.command)
        assertArrayEquals(source,stop.source)
    }
}
