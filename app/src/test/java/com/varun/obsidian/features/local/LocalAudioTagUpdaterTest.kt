package com.varun.obsidian.features.local

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

class LocalAudioTagUpdaterTest {

    @Test
    fun mp3Id3v23PreservesOtherFramesAndAudioAndUpdatesId3v1() {
        val src = File.createTempFile("echo_test_src", ".mp3")
        val dst = File.createTempFile("echo_test_dst", ".mp3")
        try {
            val frames = ByteArrayOutputStream()
            // Old TIT2
            writeV23TextFrame(frames, "TIT2", "Aapka Kya Hoga (Dhanno)")
            // Artist TPE1 (must be preserved)
            writeV23TextFrame(frames, "TPE1", "Mika Singh")
            // Fake APIC cover art frame (must be preserved byte-for-byte)
            val fakeApicPayload = byteArrayOf(0x00, 'i'.code.toByte(), 'm'.code.toByte(), 'g'.code.toByte(), 0x00, 0x03, 0x00, 0x11, 0x22, 0x33)
            writeV23RawFrame(frames, "APIC", fakeApicPayload)

            val fakeAudio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00, 0x01, 0x02, 0x03, 0x04)
            val id3v1 = ByteArray(128).apply {
                this[0] = 'T'.code.toByte(); this[1] = 'A'.code.toByte(); this[2] = 'G'.code.toByte()
                val oldT = "OldV1Title".toByteArray(StandardCharsets.ISO_8859_1)
                System.arraycopy(oldT, 0, this, 3, oldT.size)
                val art = "Mika".toByteArray(StandardCharsets.ISO_8859_1)
                System.arraycopy(art, 0, this, 33, art.size)
            }

            val frameBytes = frames.toByteArray()
            src.writeBytes(
                byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0) +
                    toSynchsafe(frameBytes.size) +
                    frameBytes +
                    fakeAudio +
                    id3v1
            )

            assertTrue(LocalAudioTagUpdater.updateTitle(src, "mp3", "Aapka Kya Hoga", dst))
            val out = dst.readBytes()

            // Verify ID3v2 header
            assertEquals('I'.code.toByte(), out[0])
            assertEquals(3.toByte(), out[3])
            val tagSize = fromSynchsafe(out, 6)
            val body = out.copyOfRange(10, 10 + tagSize)
            val parsed = parseV23Frames(body)

            // Verify new TIT2
            val tit2 = parsed.getValue("TIT2")
            assertEquals(0x01.toByte(), tit2[0])
            assertEquals("Aapka Kya Hoga", String(tit2, 3, tit2.size - 3, Charsets.UTF_16LE))

            // Verify preserved TPE1 and APIC byte-for-byte
            assertTrue(parsed.containsKey("TPE1"))
            assertArrayEquals(fakeApicPayload, parsed.getValue("APIC"))

            // Verify audio bytes unchanged
            val audioStart = 10 + tagSize
            assertArrayEquals(fakeAudio, out.copyOfRange(audioStart, audioStart + fakeAudio.size))

            // Verify ID3v1 title updated while artist preserved
            val outV1 = out.copyOfRange(out.size - 128, out.size)
            val v1Title = String(outV1, 3, 30, StandardCharsets.ISO_8859_1).trimEnd('\u0000')
            val v1Artist = String(outV1, 33, 30, StandardCharsets.ISO_8859_1).trimEnd('\u0000')
            assertEquals("Aapka Kya Hoga", v1Title)
            assertEquals("Mika", v1Artist)
        } finally {
            src.delete()
            dst.delete()
        }
    }

    @Test
    fun flacPreservesPictureBlockAndOtherComments() {
        val src = File.createTempFile("echo_flac_src", ".flac")
        val dst = File.createTempFile("echo_flac_dst", ".flac")
        try {
            val streamInfo = ByteArray(34) { 0x42 }
            val picture = ByteArray(20) { (it + 1).toByte() }
            val vorbis = buildVorbisBlock("vendor", listOf("TITLE=Old Name", "ARTIST=Test Artist", "ALBUM=Test Album"))
            val audio = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte())

            val out = ByteArrayOutputStream()
            out.write("fLaC".toByteArray(StandardCharsets.US_ASCII))
            writeFlacBlock(out, type = 0, isLast = false, streamInfo)
            writeFlacBlock(out, type = 4, isLast = false, vorbis)
            writeFlacBlock(out, type = 6, isLast = true, picture)
            out.write(audio)
            src.writeBytes(out.toByteArray())

            assertTrue(LocalAudioTagUpdater.updateTitle(src, "flac", "New Name", dst))
            val result = dst.readBytes()
            val blocks = parseFlacBlocks(result)

            assertArrayEquals(streamInfo, blocks.first { it.first == 0 }.second)
            assertArrayEquals(picture, blocks.first { it.first == 6 }.second)

            val comments = parseVorbisComments(blocks.first { it.first == 4 }.second)
            assertTrue("TITLE=New Name" in comments)
            assertTrue("ARTIST=Test Artist" in comments)
            assertTrue("ALBUM=Test Album" in comments)
            assertTrue(comments.none { it.startsWith("TITLE=Old") })

            assertArrayEquals(audio, result.copyOfRange(result.size - audio.size, result.size))
        } finally {
            src.delete()
            dst.delete()
        }
    }

    private fun writeV23TextFrame(out: ByteArrayOutputStream, id: String, value: String) {
        val utf16 = value.toByteArray(Charsets.UTF_16LE)
        val payload = byteArrayOf(0x01, 0xFF.toByte(), 0xFE.toByte()) + utf16
        writeV23RawFrame(out, id, payload)
    }

    private fun writeV23RawFrame(out: ByteArrayOutputStream, id: String, payload: ByteArray) {
        out.write(id.toByteArray(StandardCharsets.US_ASCII))
        val s = payload.size
        out.write((s ushr 24) and 0xFF); out.write((s ushr 16) and 0xFF)
        out.write((s ushr 8) and 0xFF); out.write(s and 0xFF)
        out.write(0); out.write(0)
        out.write(payload)
    }

    private fun parseV23Frames(body: ByteArray): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        var pos = 0
        while (pos + 10 <= body.size) {
            val id = String(body, pos, 4, StandardCharsets.US_ASCII)
            val size = ((body[pos + 4].toInt() and 0xFF) shl 24) or
                ((body[pos + 5].toInt() and 0xFF) shl 16) or
                ((body[pos + 6].toInt() and 0xFF) shl 8) or
                (body[pos + 7].toInt() and 0xFF)
            map[id] = body.copyOfRange(pos + 10, pos + 10 + size)
            pos += 10 + size
        }
        return map
    }

    private fun toSynchsafe(v: Int) = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte()
    )

    private fun fromSynchsafe(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or
            ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or
            (b[off + 3].toInt() and 0x7F)

    private fun buildVorbisBlock(vendor: String, entries: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        fun le(v: Int) {
            out.write(v and 0xFF); out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF); out.write((v ushr 24) and 0xFF)
        }
        val vb = vendor.toByteArray(StandardCharsets.UTF_8)
        le(vb.size); out.write(vb)
        le(entries.size)
        entries.forEach { e ->
            val eb = e.toByteArray(StandardCharsets.UTF_8)
            le(eb.size); out.write(eb)
        }
        return out.toByteArray()
    }

    private fun writeFlacBlock(out: ByteArrayOutputStream, type: Int, isLast: Boolean, data: ByteArray) {
        out.write((if (isLast) 0x80 else 0) or type)
        out.write((data.size ushr 16) and 0xFF)
        out.write((data.size ushr 8) and 0xFF)
        out.write(data.size and 0xFF)
        out.write(data)
    }

    private fun parseFlacBlocks(bytes: ByteArray): List<Pair<Int, ByteArray>> {
        val res = mutableListOf<Pair<Int, ByteArray>>()
        var pos = 4
        var last = false
        while (!last) {
            val b0 = bytes[pos].toInt() and 0xFF
            last = (b0 and 0x80) != 0
            val type = b0 and 0x7F
            val len = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            res.add(type to bytes.copyOfRange(pos + 4, pos + 4 + len))
            pos += 4 + len
        }
        return res
    }

    private fun parseVorbisComments(bytes: ByteArray): List<String> {
        fun le(off: Int): Int = (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)
        var pos = 0
        val vLen = le(pos); pos += 4 + vLen
        val count = le(pos); pos += 4
        return List(count) {
            val len = le(pos); pos += 4
            String(bytes, pos, len, StandardCharsets.UTF_8).also { pos += len }
        }
    }
}
