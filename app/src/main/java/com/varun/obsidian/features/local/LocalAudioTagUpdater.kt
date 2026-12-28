package com.varun.obsidian.features.local

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Surgical, zero-loss embedded TITLE updater for local audio files.
 *
 * Unlike full-rewrite taggers, this updater preserves every existing frame, atom,
 * Vorbis comment, embedded cover art, lyrics, ReplayGain tag, and custom metadata
 * byte-for-byte — modifying ONLY the track's title field.
 *
 * Supported containers:
 * - MP3 (ID3v2.2 `TT2`, ID3v2.3/v2.4 `TIT2`, plus trailing ID3v1 `TAG` title if present)
 * - FLAC (`VORBIS_COMMENT` `TITLE=`, preserving all other metadata blocks including `PICTURE`)
 * - MP4 / M4A / ALAC / AAC (`moov -> [udta ->] meta -> ilst -> ©nam`, shifting `stco`/`co64`/`tfhd`)
 * - OGG Vorbis / Opus (`VORBIS` / `OpusTags` comment packet `TITLE=`, preserving `METADATA_BLOCK_PICTURE`)
 *
 * Always writes to a separate [outputFile] and verifies the result so [sourceFile] is never
 * touched on failure or unsupported formats.
 */
object LocalAudioTagUpdater {

    fun updateTitle(
        sourceFile: File,
        extension: String,
        newTitle: String,
        outputFile: File,
    ): Boolean {
        val cleanTitle = newTitle.replace("\u0000", "").trim()
        if (cleanTitle.isEmpty() || !sourceFile.exists() || sourceFile.length() <= 0L) {
            return false
        }
        val ext = extension.lowercase(Locale.ROOT)
        return runCatching {
            val ok = when {
                ext == "mp3" || hasMagic(sourceFile, "ID3") ->
                    updateMp3Title(sourceFile, outputFile, cleanTitle)
                ext == "flac" || hasMagic(sourceFile, "fLaC") ->
                    updateFlacTitle(sourceFile, outputFile, cleanTitle)
                ext in setOf("m4a", "mp4", "alac", "aac") || isMp4Container(sourceFile) ->
                    updateMp4Title(sourceFile, outputFile, cleanTitle)
                ext in setOf("ogg", "opus") || hasMagic(sourceFile, "OggS") ->
                    updateOggTitle(sourceFile, outputFile, cleanTitle)
                else -> false
            }
            ok && outputFile.exists() && outputFile.length() > 0L
        }.getOrDefault(false)
    }

    /** Formats supported for in-file embedded title updates. */
    fun isSupportedExtension(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in setOf("mp3", "flac", "m4a", "mp4", "alac", "aac", "ogg", "opus")

    // ───────────────────────────────────────────────────────────────────────────
    // 1. MP3 (ID3v2.2 / v2.3 / v2.4 + optional trailing ID3v1)
    // ───────────────────────────────────────────────────────────────────────────

    private fun updateMp3Title(sourceFile: File, outputFile: File, newTitle: String): Boolean {
        val fileLen = sourceFile.length()
        if (fileLen < 4L) return false

        var majorVersion = 3
        var flags = 0
        var audioStart = 0L
        var extendedHeaderBytes = ByteArray(0)
        val preservedFrames = ByteArrayOutputStream()
        var hadId3v2 = false

        RandomAccessFile(sourceFile, "r").use { raf ->
            if (fileLen >= 10L) {
                val hdr = ByteArray(10)
                raf.readFully(hdr)
                if (hdr[0] == 'I'.code.toByte() && hdr[1] == 'D'.code.toByte() && hdr[2] == '3'.code.toByte()) {
                    hadId3v2 = true
                    majorVersion = hdr[3].toInt() and 0xFF
                    flags = hdr[5].toInt() and 0xFF
                    if (majorVersion !in 2..4) return false
                    // Bail out safely if global unsynchronisation is set to avoid corrupting frames.
                    if ((flags and 0x80) != 0) return false

                    val tagSize = fromSynchsafe(hdr, 6)
                    if (tagSize < 0) return false
                    val tagBodyEnd = 10L + tagSize.toLong()
                    val footerSize = if (majorVersion == 4 && (flags and 0x10) != 0) 10L else 0L
                    if (tagBodyEnd + footerSize > fileLen) return false
                    audioStart = tagBodyEnd + footerSize

                    val tagBody = ByteArray(tagSize)
                    raf.readFully(tagBody)

                    var pos = 0
                    // Preserve extended header (v2.3 or v2.4) verbatim if present.
                    if ((majorVersion == 3 || majorVersion == 4) && (flags and 0x40) != 0) {
                        if (pos + 4 > tagBody.size) return false
                        val extTotalSize = if (majorVersion == 4) {
                            fromSynchsafe(tagBody, pos)
                        } else {
                            4 + readBeInt32(tagBody, pos)
                        }
                        if (extTotalSize < 4 || pos + extTotalSize > tagBody.size) return false
                        extendedHeaderBytes = tagBody.copyOfRange(pos, pos + extTotalSize)
                        pos += extTotalSize
                    }

                    val titleFrameId = if (majorVersion == 2) "TT2" else "TIT2"
                    if (majorVersion == 2) {
                        while (pos + 6 <= tagBody.size) {
                            if (tagBody[pos] == 0.toByte() && tagBody[pos + 1] == 0.toByte() && tagBody[pos + 2] == 0.toByte()) {
                                break
                            }
                            val frameId = String(tagBody, pos, 3, StandardCharsets.US_ASCII)
                            if (!isValidFrameId(frameId)) break
                            val frameSize = ((tagBody[pos + 3].toInt() and 0xFF) shl 16) or
                                ((tagBody[pos + 4].toInt() and 0xFF) shl 8) or
                                (tagBody[pos + 5].toInt() and 0xFF)
                            val frameEnd = pos + 6 + frameSize
                            if (frameSize < 0 || frameEnd > tagBody.size) return false
                            if (frameId != titleFrameId) {
                                preservedFrames.write(tagBody, pos, frameEnd - pos)
                            }
                            pos = frameEnd
                        }
                    } else {
                        while (pos + 10 <= tagBody.size) {
                            if (tagBody[pos] == 0.toByte() && tagBody[pos + 1] == 0.toByte() &&
                                tagBody[pos + 2] == 0.toByte() && tagBody[pos + 3] == 0.toByte()
                            ) {
                                break
                            }
                            val frameId = String(tagBody, pos, 4, StandardCharsets.US_ASCII)
                            if (!isValidFrameId(frameId)) break
                            val rawSize = readBeInt32(tagBody, pos + 4)
                            val frameSize = if (majorVersion == 4) {
                                val looksSynchsafe = (tagBody[pos + 4].toInt() and 0x80) == 0 &&
                                    (tagBody[pos + 5].toInt() and 0x80) == 0 &&
                                    (tagBody[pos + 6].toInt() and 0x80) == 0 &&
                                    (tagBody[pos + 7].toInt() and 0x80) == 0
                                val ss = fromSynchsafe(tagBody, pos + 4)
                                if (looksSynchsafe && ss >= 0 && pos + 10 + ss <= tagBody.size) ss else rawSize
                            } else {
                                rawSize
                            }
                            val frameEnd = pos + 10 + frameSize
                            if (frameSize < 0 || frameEnd > tagBody.size) return false
                            if (frameId != titleFrameId) {
                                preservedFrames.write(tagBody, pos, frameEnd - pos)
                            }
                            pos = frameEnd
                        }
                    }
                }
            }
            if (!hadId3v2) {
                // Only prepend a new ID3v2.3 header if the file looks like raw MPEG audio.
                raf.seek(0L)
                val b0 = raf.read()
                val b1 = raf.read()
                if (!(b0 == 0xFF && (b1 and 0xE0) == 0xE0)) return false
            }
        }

        val newBody = ByteArrayOutputStream()
        if (extendedHeaderBytes.isNotEmpty()) {
            newBody.write(extendedHeaderBytes)
        }
        when (majorVersion) {
            2 -> {
                val utf16 = newTitle.toByteArray(Charsets.UTF_16LE)
                val payload = ByteArray(3 + utf16.size)
                payload[0] = 0x01 // UTF-16 with BOM
                payload[1] = 0xFF.toByte()
                payload[2] = 0xFE.toByte()
                System.arraycopy(utf16, 0, payload, 3, utf16.size)
                newBody.write("TT2".toByteArray(StandardCharsets.US_ASCII))
                newBody.write((payload.size ushr 16) and 0xFF)
                newBody.write((payload.size ushr 8) and 0xFF)
                newBody.write(payload.size and 0xFF)
                newBody.write(payload)
            }
            4 -> {
                val utf8 = newTitle.toByteArray(StandardCharsets.UTF_8)
                val payload = ByteArray(1 + utf8.size)
                payload[0] = 0x03 // UTF-8
                System.arraycopy(utf8, 0, payload, 1, utf8.size)
                newBody.write("TIT2".toByteArray(StandardCharsets.US_ASCII))
                newBody.write(toSynchsafe(payload.size))
                newBody.write(0x00)
                newBody.write(0x00)
                newBody.write(payload)
            }
            else -> {
                val utf16 = newTitle.toByteArray(Charsets.UTF_16LE)
                val payload = ByteArray(3 + utf16.size)
                payload[0] = 0x01 // UTF-16 with BOM (LE for widest compatibility)
                payload[1] = 0xFF.toByte()
                payload[2] = 0xFE.toByte()
                System.arraycopy(utf16, 0, payload, 3, utf16.size)
                newBody.write("TIT2".toByteArray(StandardCharsets.US_ASCII))
                writeBeInt32(newBody, payload.size)
                newBody.write(0x00)
                newBody.write(0x00)
                newBody.write(payload)
            }
        }
        newBody.write(preservedFrames.toByteArray())
        val bodyBytes = newBody.toByteArray()
        // Clear footer bit since we don't emit a footer.
        val outFlags = flags and 0x10.inv()

        val audioLen = fileLen - audioStart
        val hasId3v1 = audioLen >= 128L && checkId3v1(sourceFile, fileLen)

        FileOutputStream(outputFile).use { out ->
            out.write("ID3".toByteArray(StandardCharsets.US_ASCII))
            out.write(majorVersion)
            out.write(0x00)
            out.write(outFlags)
            out.write(toSynchsafe(bodyBytes.size))
            out.write(bodyBytes)

            FileInputStream(sourceFile).use { input ->
                skipExact(input, audioStart)
                if (hasId3v1) {
                    copyExactBytes(input, out, audioLen - 128L)
                    val tag128 = ByteArray(128)
                    if (!readExactBytes(input, tag128)) return false
                    // Replace only bytes [3..32] (ID3v1 title field)
                    for (i in 3 until 33) tag128[i] = 0x00
                    val isoTitle = newTitle.toByteArray(StandardCharsets.ISO_8859_1)
                    val copyLen = isoTitle.size.coerceAtMost(30)
                    System.arraycopy(isoTitle, 0, tag128, 3, copyLen)
                    out.write(tag128)
                } else {
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
        }

        // Verify output size and magic
        return outputFile.length() == 10L + bodyBytes.size.toLong() + audioLen && hasMagic(outputFile, "ID3")
    }

    private fun checkId3v1(file: File, fileLen: Long): Boolean {
        if (fileLen < 128L) return false
        return RandomAccessFile(file, "r").use { raf ->
            raf.seek(fileLen - 128L)
            val b0 = raf.read()
            val b1 = raf.read()
            val b2 = raf.read()
            b0 == 'T'.code && b1 == 'A'.code && b2 == 'G'.code
        }
    }

    private fun isValidFrameId(id: String): Boolean =
        id.all { (it in 'A'..'Z') || (it in '0'..'9') }

    // ───────────────────────────────────────────────────────────────────────────
    // 2. FLAC (fLaC): Preserve every block & comment except TITLE=
    // ───────────────────────────────────────────────────────────────────────────

    private fun updateFlacTitle(sourceFile: File, outputFile: File, newTitle: String): Boolean {
        val fileLen = sourceFile.length()
        val blocks = mutableListOf<Pair<Int, ByteArray>>()
        var audioOffset = 4L

        RandomAccessFile(sourceFile, "r").use { raf ->
            val magic = ByteArray(4)
            if (raf.read(magic) != 4 || String(magic, StandardCharsets.US_ASCII) != "fLaC") return false
            var isLast = false
            while (!isLast && raf.filePointer + 4L <= fileLen) {
                val hdr = ByteArray(4)
                if (raf.read(hdr) != 4) return false
                val b0 = hdr[0].toInt() and 0xFF
                isLast = (b0 and 0x80) != 0
                val blockType = b0 and 0x7F
                val blockLen = ((hdr[1].toInt() and 0xFF) shl 16) or
                    ((hdr[2].toInt() and 0xFF) shl 8) or
                    (hdr[3].toInt() and 0xFF)
                if (raf.filePointer + blockLen > fileLen) return false
                val data = ByteArray(blockLen)
                raf.readFully(data)
                blocks.add(blockType to data)
            }
            audioOffset = raf.filePointer
        }

        if (blocks.none { it.first == 0 }) return false // STREAMINFO missing

        var replacedComment = false
        val outBlocks = ArrayList<Pair<Int, ByteArray>>(blocks.size + 1)
        for ((type, data) in blocks) {
            if (type == 4) {
                val updated = replaceTitleInVorbisComment(
                    existing = data,
                    prefixBytes = ByteArray(0),
                    appendFramingBit = false,
                    newTitle = newTitle,
                ) ?: return false
                outBlocks.add(4 to updated)
                replacedComment = true
            } else {
                outBlocks.add(type to data)
            }
        }
        if (!replacedComment) {
            val fresh = buildMinimalVorbisComment(ByteArray(0), appendFramingBit = false, newTitle = newTitle)
            val insertAt = (outBlocks.indexOfFirst { it.first == 0 } + 1).coerceAtLeast(1)
            outBlocks.add(insertAt, 4 to fresh)
        }

        val audioLen = fileLen - audioOffset
        FileOutputStream(outputFile).use { out ->
            out.write("fLaC".toByteArray(StandardCharsets.US_ASCII))
            outBlocks.forEachIndexed { idx, (type, payload) ->
                if (payload.size > 0xFFFFFF) return false
                val lastFlag = if (idx == outBlocks.lastIndex) 0x80 else 0x00
                out.write(lastFlag or (type and 0x7F))
                out.write((payload.size ushr 16) and 0xFF)
                out.write((payload.size ushr 8) and 0xFF)
                out.write(payload.size and 0xFF)
                out.write(payload)
            }
            FileInputStream(sourceFile).use { input ->
                skipExact(input, audioOffset)
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        }

        val expectedSize = 4L + outBlocks.sumOf { 4L + it.second.size.toLong() } + audioLen
        return outputFile.length() == expectedSize && hasMagic(outputFile, "fLaC")
    }

    // ───────────────────────────────────────────────────────────────────────────
    // 3. MP4 / M4A / ALAC / AAC: Preserve every atom except ©nam
    // ───────────────────────────────────────────────────────────────────────────

    private data class Mp4BoxHeader(
        val startOffset: Long,
        val headerSize: Int,
        val totalSize: Long,
        val type: String,
    )

    private val ATOM_NAM = byteArrayOf(0xA9.toByte(), 'n'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte())

    private fun readBoxHeader(raf: RandomAccessFile, endLimit: Long): Mp4BoxHeader? {
        val pos = raf.filePointer
        if (pos + 8 > endLimit) return null
        val size32 = readBeUInt32(raf)
        val typeBytes = ByteArray(4)
        raf.readFully(typeBytes)
        val type = String(typeBytes, StandardCharsets.US_ASCII)
        val (hdrSize, totalSize) = when (size32) {
            1L -> {
                if (pos + 16 > endLimit) return null
                16 to raf.readLong()
            }
            0L -> 8 to (endLimit - pos)
            else -> 8 to size32
        }
        if (totalSize < hdrSize || pos + totalSize > endLimit) return null
        return Mp4BoxHeader(pos, hdrSize, totalSize, type)
    }

    private fun updateMp4Title(sourceFile: File, outputFile: File, newTitle: String): Boolean {
        val fileLen = sourceFile.length()
        val topBoxes = mutableListOf<Mp4BoxHeader>()
        RandomAccessFile(sourceFile, "r").use { raf ->
            while (raf.filePointer + 8 <= fileLen) {
                val box = readBoxHeader(raf, fileLen) ?: break
                topBoxes.add(box)
                raf.seek(box.startOffset + box.totalSize)
            }
        }
        val moovBox = topBoxes.firstOrNull { it.type == "moov" } ?: return false
        if (moovBox.totalSize > 32L * 1024L * 1024L) return false

        val oldMoov = ByteArray(moovBox.totalSize.toInt())
        RandomAccessFile(sourceFile, "r").use { raf ->
            raf.seek(moovBox.startOffset)
            raf.readFully(oldMoov)
        }

        val newNamAtom = buildItunesTextAtom(ATOM_NAM, newTitle)
        val newMoov = rebuildMoovPreservingAllAtoms(oldMoov, moovBox.headerSize, newNamAtom) ?: return false

        val delta = newMoov.size.toLong() - moovBox.totalSize
        val moovOldEnd = moovBox.startOffset + moovBox.totalSize
        if (delta != 0L) {
            if (!shiftMp4ChunkOffsetsInPlace(newMoov, moovBox.headerSize, newMoov.size, moovOldEnd, delta)) {
                return false
            }
        }

        FileOutputStream(outputFile).use { out ->
            FileInputStream(sourceFile).use { input ->
                copyExactBytes(input, out, moovBox.startOffset)
                out.write(newMoov)
                skipExact(input, moovBox.totalSize)
                if (delta != 0L && topBoxes.any { it.type == "moof" && it.startOffset >= moovOldEnd }) {
                    for (box in topBoxes) {
                        if (box.startOffset < moovOldEnd) continue
                        if (box.type == "moof" && box.totalSize <= 4L * 1024L * 1024L) {
                            val moofBytes = ByteArray(box.totalSize.toInt())
                            if (!readExactBytes(input, moofBytes)) return false
                            shiftMoofBaseDataOffsetsInPlace(moofBytes, box.headerSize, moofBytes.size, moovOldEnd, delta)
                            out.write(moofBytes)
                        } else {
                            copyExactBytes(input, out, box.totalSize)
                        }
                    }
                } else {
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
        }

        return outputFile.length() == fileLen + delta && isMp4Container(outputFile)
    }

    private fun rebuildMoovPreservingAllAtoms(
        oldMoov: ByteArray,
        moovHdrSize: Int,
        newNamAtom: ByteArray,
    ): ByteArray? {
        val childrenOut = ByteArrayOutputStream(oldMoov.size + newNamAtom.size)
        var foundUdta = false
        var foundDirectMeta = false
        var pos = moovHdrSize

        // First check whether moov has udta vs direct meta
        val hasUdta = hasChildBox(oldMoov, moovHdrSize, oldMoov.size, "udta")

        while (pos + 8 <= oldMoov.size) {
            val childSize = readBoxSizeInArray(oldMoov, pos, oldMoov.size) ?: return null
            val childType = String(oldMoov, pos + 4, 4, StandardCharsets.US_ASCII)
            val hdrSize = if (readBeUInt32Array(oldMoov, pos) == 1L) 16 else 8
            when {
                childType == "udta" -> {
                    foundUdta = true
                    val updatedUdta = rebuildUdtaPreservingAllAtoms(oldMoov, pos + hdrSize, pos + childSize, newNamAtom)
                        ?: return null
                    childrenOut.write(updatedUdta)
                }
                !hasUdta && childType == "meta" -> {
                    foundDirectMeta = true
                    val updatedMeta = rebuildMetaPreservingAllAtoms(oldMoov, pos + hdrSize, pos + childSize, newNamAtom)
                        ?: return null
                    childrenOut.write(updatedMeta)
                }
                else -> childrenOut.write(oldMoov, pos, childSize)
            }
            pos += childSize
        }

        if (!foundUdta && !foundDirectMeta) {
            val freshMeta = buildFreshMetaBox(newNamAtom)
            val freshUdta = wrapBox("udta", freshMeta)
            childrenOut.write(freshUdta)
        }
        return wrapBox("moov", childrenOut.toByteArray())
    }

    private fun rebuildUdtaPreservingAllAtoms(
        buf: ByteArray,
        start: Int,
        end: Int,
        newNamAtom: ByteArray,
    ): ByteArray? {
        val out = ByteArrayOutputStream((end - start) + newNamAtom.size)
        var foundMeta = false
        var pos = start
        while (pos + 8 <= end) {
            val childSize = readBoxSizeInArray(buf, pos, end) ?: return null
            val childType = String(buf, pos + 4, 4, StandardCharsets.US_ASCII)
            val hdrSize = if (readBeUInt32Array(buf, pos) == 1L) 16 else 8
            if (childType == "meta") {
                foundMeta = true
                val updatedMeta = rebuildMetaPreservingAllAtoms(buf, pos + hdrSize, pos + childSize, newNamAtom)
                    ?: return null
                out.write(updatedMeta)
            } else {
                out.write(buf, pos, childSize)
            }
            pos += childSize
        }
        if (!foundMeta) {
            out.write(buildFreshMetaBox(newNamAtom))
        }
        return wrapBox("udta", out.toByteArray())
    }

    private fun rebuildMetaPreservingAllAtoms(
        buf: ByteArray,
        payloadStart: Int,
        end: Int,
        newNamAtom: ByteArray,
    ): ByteArray? {
        if (payloadStart + 4 > end) return null
        val out = ByteArrayOutputStream((end - payloadStart) + newNamAtom.size)
        // Preserve fullbox version+flags (4 bytes)
        out.write(buf, payloadStart, 4)

        var pos = payloadStart + 4
        var foundIlst = false
        var foundHdlr = false
        while (pos + 8 <= end) {
            val childSize = readBoxSizeInArray(buf, pos, end) ?: return null
            val childType = String(buf, pos + 4, 4, StandardCharsets.US_ASCII)
            val hdrSize = if (readBeUInt32Array(buf, pos) == 1L) 16 else 8
            when (childType) {
                "ilst" -> {
                    foundIlst = true
                    val updatedIlst = rebuildIlstReplacingNam(buf, pos + hdrSize, pos + childSize, newNamAtom)
                        ?: return null
                    out.write(updatedIlst)
                }
                "hdlr" -> {
                    foundHdlr = true
                    out.write(buf, pos, childSize)
                }
                else -> out.write(buf, pos, childSize)
            }
            pos += childSize
        }
        if (!foundHdlr) {
            out.write(buildStandardMdirHdlr())
        }
        if (!foundIlst) {
            out.write(wrapBox("ilst", newNamAtom))
        }
        return wrapBox("meta", out.toByteArray())
    }

    private fun rebuildIlstReplacingNam(
        buf: ByteArray,
        start: Int,
        end: Int,
        newNamAtom: ByteArray,
    ): ByteArray? {
        val out = ByteArrayOutputStream((end - start) + newNamAtom.size)
        var pos = start
        while (pos + 8 <= end) {
            val childSize = readBoxSizeInArray(buf, pos, end) ?: return null
            val isNam = buf[pos + 4] == ATOM_NAM[0] &&
                buf[pos + 5] == ATOM_NAM[1] &&
                buf[pos + 6] == ATOM_NAM[2] &&
                buf[pos + 7] == ATOM_NAM[3]
            if (!isNam) {
                out.write(buf, pos, childSize)
            }
            pos += childSize
        }
        out.write(newNamAtom)
        return wrapBox("ilst", out.toByteArray())
    }

    private fun hasChildBox(buf: ByteArray, start: Int, end: Int, targetType: String): Boolean {
        var pos = start
        while (pos + 8 <= end) {
            val childSize = readBoxSizeInArray(buf, pos, end) ?: return false
            val childType = String(buf, pos + 4, 4, StandardCharsets.US_ASCII)
            if (childType == targetType) return true
            pos += childSize
        }
        return false
    }

    private fun buildFreshMetaBox(ilstChild: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0, 0)) // version + flags
        out.write(buildStandardMdirHdlr())
        out.write(wrapBox("ilst", ilstChild))
        return wrapBox("meta", out.toByteArray())
    }

    private fun buildStandardMdirHdlr(): ByteArray {
        val out = ByteArrayOutputStream(33)
        writeBeInt32(out, 33)
        out.write("hdlr".toByteArray(StandardCharsets.US_ASCII))
        writeBeInt32(out, 0)
        writeBeInt32(out, 0)
        out.write("mdir".toByteArray(StandardCharsets.US_ASCII))
        out.write("appl".toByteArray(StandardCharsets.US_ASCII))
        writeBeInt32(out, 0)
        writeBeInt32(out, 0)
        out.write(0x00)
        return out.toByteArray()
    }

    private fun buildItunesTextAtom(fourCc: ByteArray, value: String): ByteArray {
        val textBytes = value.toByteArray(StandardCharsets.UTF_8)
        val dataSize = 16 + textBytes.size
        val out = ByteArrayOutputStream(8 + dataSize)
        writeBeInt32(out, 8 + dataSize)
        out.write(fourCc)
        writeBeInt32(out, dataSize)
        out.write("data".toByteArray(StandardCharsets.US_ASCII))
        writeBeInt32(out, 1) // UTF-8
        writeBeInt32(out, 0) // locale
        out.write(textBytes)
        return out.toByteArray()
    }

    private fun wrapBox(type: String, inner: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(8 + inner.size)
        writeBeInt32(out, 8 + inner.size)
        out.write(type.toByteArray(StandardCharsets.US_ASCII))
        out.write(inner)
        return out.toByteArray()
    }

    private fun shiftMp4ChunkOffsetsInPlace(
        moovBytes: ByteArray,
        offset: Int,
        limit: Int,
        minOffsetToShift: Long,
        delta: Long,
    ): Boolean {
        var pos = offset
        while (pos + 8 <= limit) {
            val rawSize = readBeUInt32Array(moovBytes, pos)
            val hdrSize = if (rawSize == 1L) 16 else 8
            val boxSize = readBoxSizeInArray(moovBytes, pos, limit) ?: return false
            val type = String(moovBytes, pos + 4, 4, StandardCharsets.US_ASCII)
            val boxEnd = pos + boxSize
            when (type) {
                "trak", "mdia", "minf", "stbl" -> {
                    if (!shiftMp4ChunkOffsetsInPlace(moovBytes, pos + hdrSize, boxEnd, minOffsetToShift, delta)) {
                        return false
                    }
                }
                "stco" -> {
                    val dataStart = pos + hdrSize
                    if (dataStart + 8 <= boxEnd) {
                        val entryCount = readBeUInt32Array(moovBytes, dataStart + 4).toInt()
                        var ePos = dataStart + 8
                        for (i in 0 until entryCount) {
                            if (ePos + 4 > boxEnd) break
                            val chunkOff = readBeUInt32Array(moovBytes, ePos)
                            if (chunkOff >= minOffsetToShift) {
                                val next = chunkOff + delta
                                if (next < 0L || next > 0xFFFFFFFFL) return false
                                writeBeInt32ToArray(moovBytes, ePos, next.toInt())
                            }
                            ePos += 4
                        }
                    }
                }
                "co64" -> {
                    val dataStart = pos + hdrSize
                    if (dataStart + 8 <= boxEnd) {
                        val entryCount = readBeUInt32Array(moovBytes, dataStart + 4).toInt()
                        var ePos = dataStart + 8
                        for (i in 0 until entryCount) {
                            if (ePos + 8 > boxEnd) break
                            val chunkOff = readBeInt64Array(moovBytes, ePos)
                            if (chunkOff >= minOffsetToShift) {
                                val next = chunkOff + delta
                                if (next < 0L) return false
                                writeBeInt64ToArray(moovBytes, ePos, next)
                            }
                            ePos += 8
                        }
                    }
                }
            }
            pos = boxEnd
        }
        return true
    }

    private fun shiftMoofBaseDataOffsetsInPlace(
        moofBytes: ByteArray,
        offset: Int,
        limit: Int,
        minOffsetToShift: Long,
        delta: Long,
    ) {
        var pos = offset
        while (pos + 8 <= limit) {
            val rawSize = readBeUInt32Array(moofBytes, pos)
            val hdrSize = if (rawSize == 1L) 16 else 8
            val boxSize = readBoxSizeInArray(moofBytes, pos, limit) ?: break
            val type = String(moofBytes, pos + 4, 4, StandardCharsets.US_ASCII)
            val boxEnd = pos + boxSize
            when (type) {
                "traf" -> shiftMoofBaseDataOffsetsInPlace(moofBytes, pos + hdrSize, boxEnd, minOffsetToShift, delta)
                "tfhd" -> {
                    val dataStart = pos + hdrSize
                    if (dataStart + 16 <= boxEnd) {
                        val versionAndFlags = readBeUInt32Array(moofBytes, dataStart).toInt()
                        val tfFlags = versionAndFlags and 0x00FFFFFF
                        if ((tfFlags and 0x000001) != 0) {
                            val baseDataOff = readBeInt64Array(moofBytes, dataStart + 8)
                            if (baseDataOff >= minOffsetToShift) {
                                writeBeInt64ToArray(moofBytes, dataStart + 8, baseDataOff + delta)
                            }
                        }
                    }
                }
            }
            pos = boxEnd
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // 4. OGG / Opus (OggS): Preserve all comments & pictures except TITLE=
    // ───────────────────────────────────────────────────────────────────────────

    private data class OggPage(
        val headerType: Int,
        val granulePos: Long,
        val serial: Int,
        val pageSeq: Int,
        val segments: List<Int>,
        val body: ByteArray,
    )

    private fun readOggPage(raf: RandomAccessFile): OggPage? {
        if (raf.filePointer + 27 > raf.length()) return null
        val hdr = ByteArray(27)
        raf.readFully(hdr)
        if (hdr[0] != 'O'.code.toByte() || hdr[1] != 'g'.code.toByte() ||
            hdr[2] != 'g'.code.toByte() || hdr[3] != 'S'.code.toByte()
        ) return null
        val headerType = hdr[5].toInt() and 0xFF
        val granulePos = readLeInt64Array(hdr, 6)
        val serial = readLeInt32Array(hdr, 14)
        val pageSeq = readLeInt32Array(hdr, 18)
        val numSegments = hdr[26].toInt() and 0xFF
        if (raf.filePointer + numSegments > raf.length()) return null
        val segTable = ByteArray(numSegments)
        raf.readFully(segTable)
        var bodySize = 0
        val segs = ArrayList<Int>(numSegments)
        for (b in segTable) {
            val s = b.toInt() and 0xFF
            segs.add(s)
            bodySize += s
        }
        if (raf.filePointer + bodySize > raf.length()) return null
        val body = ByteArray(bodySize)
        raf.readFully(body)
        return OggPage(headerType, granulePos, serial, pageSeq, segs, body)
    }

    private fun updateOggTitle(sourceFile: File, outputFile: File, newTitle: String): Boolean {
        val page0Bytes: ByteArray
        val oldCommentBytes: ByteArray
        val trailingSetupBytes: ByteArray
        val streamSerial: Int
        val audioPagesStartOffset: Long
        val isOpus: Boolean
        val isVorbis: Boolean

        RandomAccessFile(sourceFile, "r").use { raf ->
            val page0 = readOggPage(raf) ?: return false
            streamSerial = page0.serial
            val bos = page0.body
            isOpus = bos.size >= 8 && String(bos, 0, 8, StandardCharsets.US_ASCII) == "OpusHead"
            isVorbis = bos.size >= 7 && bos[0] == 0x01.toByte() &&
                String(bos, 1, 6, StandardCharsets.US_ASCII) == "vorbis"
            if (!isOpus && !isVorbis) return false

            page0Bytes = buildOggPageBytes(page0.headerType, page0.granulePos, page0.serial, 0, page0.segments, page0.body)

            val commentOut = ByteArrayOutputStream()
            val trailingOut = ByteArrayOutputStream()
            var p1Ended = false
            var firstPage = true
            while (!p1Ended) {
                val page = readOggPage(raf) ?: return false
                if (firstPage) {
                    val b = page.body
                    val matches = (isOpus && b.size >= 8 && String(b, 0, 8, StandardCharsets.US_ASCII) == "OpusTags") ||
                        (isVorbis && b.size >= 7 && b[0] == 0x03.toByte() && String(b, 1, 6, StandardCharsets.US_ASCII) == "vorbis")
                    if (!matches) return false
                    firstPage = false
                }
                var consumed = 0
                for (seg in page.segments) {
                    consumed += seg
                    if (seg < 255) {
                        p1Ended = true
                        break
                    }
                }
                if (consumed > 0) commentOut.write(page.body, 0, consumed)
                if (p1Ended && consumed < page.body.size) {
                    trailingOut.write(page.body, consumed, page.body.size - consumed)
                }
            }
            oldCommentBytes = commentOut.toByteArray()
            trailingSetupBytes = trailingOut.toByteArray()
            audioPagesStartOffset = raf.filePointer
        }

        val prefixLen = if (isOpus) 8 else 7
        if (oldCommentBytes.size < prefixLen + 8) return false
        val prefix = oldCommentBytes.copyOfRange(0, prefixLen)
        val commentBody = oldCommentBytes.copyOfRange(prefixLen, oldCommentBytes.size)
        val newCommentPacket = replaceTitleInVorbisComment(
            existing = commentBody,
            prefixBytes = prefix,
            appendFramingBit = isVorbis,
            newTitle = newTitle,
        ) ?: return false

        val pages = mutableListOf<ByteArray>()
        var seq = 1
        pages += packetizeSingleOggPacket(newCommentPacket, streamSerial, seq++).also { seq += it.size - 1 }
        if (trailingSetupBytes.isNotEmpty()) {
            pages += packetizeSingleOggPacket(trailingSetupBytes, streamSerial, seq++).also { seq += it.size - 1 }
        }

        FileOutputStream(outputFile).use { out ->
            out.write(page0Bytes)
            pages.forEach { out.write(it) }
            RandomAccessFile(sourceFile, "r").use { raf ->
                raf.seek(audioPagesStartOffset)
                while (raf.filePointer < raf.length()) {
                    val page = readOggPage(raf) ?: return false
                    out.write(buildOggPageBytes(page.headerType, page.granulePos, page.serial, seq++, page.segments, page.body))
                }
            }
        }
        return hasMagic(outputFile, "OggS")
    }

    private fun packetizeSingleOggPacket(packet: ByteArray, serial: Int, startSeq: Int): List<ByteArray> {
        val allSegs = ArrayList<Int>()
        var rem = packet.size
        while (rem >= 255) {
            allSegs.add(255)
            rem -= 255
        }
        allSegs.add(rem)

        val pages = ArrayList<ByteArray>()
        var segIdx = 0
        var byteOff = 0
        var seq = startSeq
        var continued = false
        while (segIdx < allSegs.size) {
            val pageSegs = ArrayList<Int>(250)
            var pageBytes = 0
            while (segIdx < allSegs.size && pageSegs.size < 250) {
                val s = allSegs[segIdx++]
                pageSegs.add(s)
                pageBytes += s
            }
            val slice = ByteArray(pageBytes)
            if (pageBytes > 0) {
                System.arraycopy(packet, byteOff, slice, 0, pageBytes)
                byteOff += pageBytes
            }
            pages.add(buildOggPageBytes(if (continued) 0x01 else 0x00, 0L, serial, seq++, pageSegs, slice))
            continued = true
        }
        return pages
    }

    private fun buildOggPageBytes(
        headerType: Int,
        granulePos: Long,
        serial: Int,
        pageSeq: Int,
        lacing: List<Int>,
        body: ByteArray,
    ): ByteArray {
        val page = ByteArray(27 + lacing.size + body.size)
        page[0] = 'O'.code.toByte()
        page[1] = 'g'.code.toByte()
        page[2] = 'g'.code.toByte()
        page[3] = 'S'.code.toByte()
        page[4] = 0
        page[5] = headerType.toByte()
        writeLeInt64ToArray(page, 6, granulePos)
        writeLeInt32ToArray(page, 14, serial)
        writeLeInt32ToArray(page, 18, pageSeq)
        // checksum bytes [22..25] remain 0 during calculation
        page[26] = lacing.size.toByte()
        for (i in lacing.indices) page[27 + i] = lacing[i].toByte()
        System.arraycopy(body, 0, page, 27 + lacing.size, body.size)
        writeLeInt32ToArray(page, 22, oggCrc32(page))
        return page
    }

    private fun oggCrc32(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 24)
            repeat(8) {
                crc = if ((crc and 0x80000000.toInt()) != 0) (crc shl 1) xor 0x04C11DB7 else crc shl 1
            }
        }
        return crc
    }

    // ───────────────────────────────────────────────────────────────────────────
    // Shared Vorbis Comment editor
    // ───────────────────────────────────────────────────────────────────────────

    private fun replaceTitleInVorbisComment(
        existing: ByteArray,
        prefixBytes: ByteArray,
        appendFramingBit: Boolean,
        newTitle: String,
    ): ByteArray? {
        if (existing.size < 8) return null
        var pos = 0
        val vendorLen = readLeInt32Array(existing, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > existing.size) return null
        val vendorBytes = existing.copyOfRange(pos, pos + vendorLen)
        pos += vendorLen

        val entryCount = readLeInt32Array(existing, pos)
        pos += 4
        if (entryCount < 0) return null

        val keptEntries = ArrayList<ByteArray>(entryCount + 1)
        repeat(entryCount) {
            if (pos + 4 > existing.size) return null
            val len = readLeInt32Array(existing, pos)
            pos += 4
            if (len < 0 || pos + len > existing.size) return null
            val rawEntry = existing.copyOfRange(pos, pos + len)
            pos += len
            val entryStr = String(rawEntry, StandardCharsets.UTF_8)
            val eqIdx = entryStr.indexOf('=')
            val isTitle = eqIdx > 0 && entryStr.substring(0, eqIdx).equals("TITLE", ignoreCase = true)
            if (!isTitle) {
                keptEntries.add(rawEntry)
            }
        }
        keptEntries.add(0, "TITLE=$newTitle".toByteArray(StandardCharsets.UTF_8))

        val out = ByteArrayOutputStream(existing.size + newTitle.length + 16)
        out.write(prefixBytes)
        writeLeInt32(out, vendorBytes.size)
        out.write(vendorBytes)
        writeLeInt32(out, keptEntries.size)
        for (entry in keptEntries) {
            writeLeInt32(out, entry.size)
            out.write(entry)
        }
        if (appendFramingBit) out.write(0x01)
        return out.toByteArray()
    }

    private fun buildMinimalVorbisComment(
        prefixBytes: ByteArray,
        appendFramingBit: Boolean,
        newTitle: String,
    ): ByteArray {
        val vendor = "Echo".toByteArray(StandardCharsets.UTF_8)
        val entry = "TITLE=$newTitle".toByteArray(StandardCharsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(prefixBytes)
        writeLeInt32(out, vendor.size)
        out.write(vendor)
        writeLeInt32(out, 1)
        writeLeInt32(out, entry.size)
        out.write(entry)
        if (appendFramingBit) out.write(0x01)
        return out.toByteArray()
    }

    // ───────────────────────────────────────────────────────────────────────────
    // Byte / IO helpers
    // ───────────────────────────────────────────────────────────────────────────

    private fun hasMagic(file: File, magicAscii: String): Boolean {
        val magic = magicAscii.toByteArray(StandardCharsets.US_ASCII)
        if (file.length() < magic.size) return false
        return FileInputStream(file).use { input ->
            val buf = ByteArray(magic.size)
            input.read(buf) == magic.size && buf.contentEquals(magic)
        }
    }

    private fun isMp4Container(file: File): Boolean {
        if (file.length() < 12) return false
        return FileInputStream(file).use { input ->
            val buf = ByteArray(8)
            if (input.read(buf) < 8) return@use false
            val type = String(buf, 4, 4, StandardCharsets.US_ASCII)
            type == "ftyp" || type == "moov" || type == "mdat" || type == "free"
        }
    }

    private fun fromSynchsafe(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)

    private fun toSynchsafe(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun readBeInt32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readBeUInt32(raf: RandomAccessFile): Long = raf.readInt().toLong() and 0xFFFFFFFFL

    private fun readBeUInt32Array(b: ByteArray, off: Int): Long = readBeInt32(b, off).toLong() and 0xFFFFFFFFL

    private fun readBeInt64Array(b: ByteArray, off: Int): Long {
        var r = 0L
        for (i in 0 until 8) r = (r shl 8) or (b[off + i].toLong() and 0xFFL)
        return r
    }

    private fun readBoxSizeInArray(b: ByteArray, off: Int, limit: Int): Int? {
        if (off + 8 > limit) return null
        val s = readBeUInt32Array(b, off)
        if (s == 1L) {
            if (off + 16 > limit) return null
            val s64 = readBeInt64Array(b, off + 8)
            return if (s64 in 16L..(limit - off).toLong()) s64.toInt() else null
        }
        val actual = if (s == 0L) (limit - off).toLong() else s
        return if (actual in 8L..(limit - off).toLong()) actual.toInt() else null
    }

    private fun writeBeInt32(out: OutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeBeInt32ToArray(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 24) and 0xFF).toByte()
        b[off + 1] = ((v ushr 16) and 0xFF).toByte()
        b[off + 2] = ((v ushr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }

    private fun writeBeInt64ToArray(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) b[off + i] = ((v ushr (56 - i * 8)) and 0xFFL).toByte()
    }

    private fun readLeInt32Array(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun readLeInt64Array(b: ByteArray, off: Int): Long {
        var r = 0L
        for (i in 0 until 8) r = r or ((b[off + i].toLong() and 0xFFL) shl (i * 8))
        return r
    }

    private fun writeLeInt32(out: OutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun writeLeInt32ToArray(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte()
        b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun writeLeInt64ToArray(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) b[off + i] = ((v ushr (i * 8)) and 0xFFL).toByte()
    }

    private fun skipExact(input: InputStream, count: Long) {
        var rem = count
        while (rem > 0L) {
            val skipped = input.skip(rem)
            if (skipped > 0L) {
                rem -= skipped
            } else {
                if (input.read() < 0) break
                rem -= 1L
            }
        }
    }

    private fun copyExactBytes(input: InputStream, out: OutputStream, count: Long) {
        val buf = ByteArray(64 * 1024)
        var rem = count
        while (rem > 0L) {
            val toRead = rem.coerceAtMost(buf.size.toLong()).toInt()
            val n = input.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            rem -= n.toLong()
        }
    }

    private fun readExactBytes(input: InputStream, dest: ByteArray): Boolean {
        var off = 0
        while (off < dest.size) {
            val n = input.read(dest, off, dest.size - off)
            if (n <= 0) return false
            off += n
        }
        return true
    }
}
