package dev.atvremote.protocol

import dev.atvremote.protocol.opack.Opack
import dev.atvremote.protocol.plist.BinaryPlist
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Anything on the network can send these, so each has to fail cleanly. */
class DecoderLimitsTest {

    @Test
    fun `OPACK nested without end is refused rather than overflowing`() {
        // A one-element list inside a one-element list, and so on.
        val bomb = ByteArray(100_000) { 0xD1.toByte() }
        assertFailsWith<IllegalArgumentException> { Opack.unpack(bomb) }
    }

    @Test
    fun `OPACK still decodes ordinary nesting`() {
        val value = mapOf("a" to listOf(mapOf("b" to listOf("c"))))
        assertEquals(value, Opack.unpack(Opack.pack(value)))
    }

    @Test
    fun `OPACK refuses a length longer than the frame`() {
        val huge = byteArrayOf(0x64, -1, -1, -1, 0x7F)
        assertFailsWith<IllegalArgumentException> { Opack.unpack(huge) }
    }

    @Test
    fun `plist refuses an object count the file cannot hold`() {
        val data = BinaryPlist.write(listOf("a", "b"))
        ByteBuffer.wrap(data).putLong(data.size - 24, Int.MAX_VALUE.toLong())
        assertFailsWith<IllegalArgumentException> { BinaryPlist.read(data) }
    }

    @Test
    fun `plist refuses a small file that expands enormously`() {
        // Twelve arrays, each holding the next one sixteen times: 16^12 values.
        val levels = 12
        val out = ByteArrayOutputStream()
        out.write("bplist00".toByteArray())
        val offsets = mutableListOf<Int>()
        for (level in 0 until levels) {
            offsets += out.size()
            out.write(0xAF); out.write(0x10); out.write(16)
            repeat(16) { out.write(level + 1) }
        }
        offsets += out.size()
        out.write(0x09) // true
        val table = out.size()
        offsets.forEach { out.write(it shr 8); out.write(it and 0xFF) }
        val trailer = ByteBuffer.allocate(32)
        trailer.put(6, 2).put(7, 1)
        trailer.putLong(8, offsets.size.toLong()).putLong(16, 0).putLong(24, table.toLong())
        out.write(trailer.array())

        assertFailsWith<IllegalArgumentException> { BinaryPlist.read(out.toByteArray()) }
    }
}
