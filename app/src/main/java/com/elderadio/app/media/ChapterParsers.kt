package com.elderadio.app.media

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

data class ParsedChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long? = null
)

/**
 * Parses podcast/audiobook chapter markers embedded in plain text metadata
 * (e.g. show notes, ID3 COMM/USLT, or MP4 desc/ldes) such as:
 *   00:00 Intro
 *   (05:32) Zone 2 training
 *   [1:04:15] - Q&A
 */
object TimestampChapterParser {
    private val lineRegex = Regex(
        """^\s*[\[\(]?(\d{1,2}):(\d{2})(?::(\d{2}))?[\]\)]?\s*[-–—:|•]?\s*(.+?)\s*$"""
    )

    fun parseFromText(text: String): List<ParsedChapter> {
        if (text.isBlank()) return emptyList()
        val parsed = mutableListOf<ParsedChapter>()
        for (rawLine in text.lineSequence()) {
            val match = lineRegex.matchEntire(rawLine) ?: continue
            val p1 = match.groupValues[1].toLongOrNull() ?: continue
            val p2 = match.groupValues[2].toLongOrNull() ?: continue
            val p3Str = match.groupValues[3]
            val title = match.groupValues[4].trim()
            if (title.isBlank()) continue

            val totalSeconds = if (p3Str.isNotEmpty()) {
                val p3 = p3Str.toLongOrNull() ?: continue
                if (p2 >= 60 || p3 >= 60) continue
                p1 * 3600L + p2 * 60L + p3
            } else {
                if (p2 >= 60) continue
                p1 * 60L + p2
            }
            val startMs = totalSeconds * 1000L
            if (parsed.isEmpty() || startMs > parsed.last().startMs) {
                parsed.add(ParsedChapter(title = title, startMs = startMs))
            }
        }
        // Require at least 2 distinct chapters so stray clock times in a description aren't mistaken for chapters
        return if (parsed.size >= 2) parsed else emptyList()
    }
}

/**
 * Lightweight, allocation-safe parser for MP4/M4B/M4A chapters.
 * Supports:
 * 1. Nero chapters (`moov -> udta -> chpl`)
 * 2. QuickTime chapter tracks (`moov -> trak` referenced by `tref -> chap`)
 * 3. Fallback timestamped chapter lists in MP4 `ilst` description/comment/lyrics atoms
 */
object Mp4ChapterParser {

    private data class BoxHeader(
        val type: String,
        val startOffset: Long,
        val dataOffset: Long,
        val endOffset: Long
    ) {
        val dataSize: Long get() = (endOffset - dataOffset).coerceAtLeast(0L)
    }

    private data class TrackInfo(
        val trackId: Int,
        val handlerType: String,
        val chapterRefTrackIds: List<Int>,
        val timescale: Long,
        val sttsEntries: List<Pair<Int, Long>>,
        val chunkOffsets: List<Long>,
        val sampleSizes: List<Int>,
        val samplesPerChunk: List<Triple<Int, Int, Int>>
    )

    fun parseChapters(file: File): List<ParsedChapter> {
        if (!file.exists() || !file.isFile || file.length() < 16) return emptyList()
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                parseFromRaf(raf, raf.length())
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseFromRaf(raf: RandomAccessFile, fileSize: Long): List<ParsedChapter> {
        val moov = findChildBox(raf, 0L, fileSize, "moov") ?: return emptyList()

        // 1. Prefer Nero chpl chapters if present (moov -> udta -> chpl)
        val udta = findChildBox(raf, moov.dataOffset, moov.endOffset, "udta")
        if (udta != null) {
            val chpl = findChildBox(raf, udta.dataOffset, udta.endOffset, "chpl")
            if (chpl != null) {
                val neroChapters = parseChplBox(raf, chpl)
                if (neroChapters.isNotEmpty()) return neroChapters
            }
        }

        // 2. QuickTime chapter track (tref -> chap)
        val tracks = parseTracks(raf, moov)
        val referencedChapterIds = tracks.flatMap { it.chapterRefTrackIds }.toSet()
        val chapterTrack = tracks.firstOrNull { it.trackId in referencedChapterIds }
            ?: tracks.firstOrNull { it.handlerType == "text" || it.handlerType == "sbtl" }
        if (chapterTrack != null) {
            val qtChapters = readQuickTimeChapterTrack(raf, fileSize, chapterTrack)
            if (qtChapters.isNotEmpty()) return qtChapters
        }

        // 3. Fallback: timestamped chapters inside MP4 metadata description/comment/lyrics atoms
        if (udta != null) {
            val meta = findChildBox(raf, udta.dataOffset, udta.endOffset, "meta")
            if (meta != null && meta.dataSize > 4) {
                // FullBox 'meta' starts with 4 bytes version+flags before child atoms
                val ilst = findChildBox(raf, meta.dataOffset + 4, meta.endOffset, "ilst")
                if (ilst != null) {
                    val textChapters = parseIlstTimestampChapters(raf, ilst)
                    if (textChapters.isNotEmpty()) return textChapters
                }
            }
        }

        return emptyList()
    }

    /**
     * Direct binary fallback for extracting embedded cover artwork (`moov -> udta -> meta -> ilst -> covr -> data`)
     * from `.m4b` / `.m4a` files when Android's MediaMetadataRetriever fails to read it.
     */
    fun extractCoverArt(file: File): ByteArray? {
        if (!file.exists() || !file.isFile || file.length() < 32) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                val moov = findChildBox(raf, 0L, fileSize, "moov") ?: return null
                val udta = findChildBox(raf, moov.dataOffset, moov.endOffset, "udta") ?: return null
                val meta = findChildBox(raf, udta.dataOffset, udta.endOffset, "meta") ?: return null
                if (meta.dataSize <= 4) return null
                // Some encoders write 'meta' as a FullBox (4-byte version/flags), others omit it — check both!
                val ilst = findChildBox(raf, meta.dataOffset + 4, meta.endOffset, "ilst")
                    ?: findChildBox(raf, meta.dataOffset, meta.endOffset, "ilst")
                    ?: return null
                val covr = findChildBox(raf, ilst.dataOffset, ilst.endOffset, "covr") ?: return null
                val dataBox = findChildBox(raf, covr.dataOffset, covr.endOffset, "data") ?: return null
                // 'data' box has 8-byte header (4-byte type indicator + 4-byte locale) before image bytes
                val imgLen = dataBox.dataSize - 8L
                if (imgLen <= 32L || imgLen > 12L * 1024L * 1024L) return null
                val bytes = ByteArray(imgLen.toInt())
                raf.seek(dataBox.dataOffset + 8L)
                raf.readFully(bytes)
                bytes
            }
        }.getOrNull()
    }

    private fun parseIlstTimestampChapters(raf: RandomAccessFile, ilst: BoxHeader): List<ParsedChapter> {
        val candidateAtomTypes = setOf("ldes", "desc", "\u00A9cmt", "\u00A9lyr")
        for (item in listChildBoxes(raf, ilst.dataOffset, ilst.endOffset)) {
            if (item.type !in candidateAtomTypes) continue
            val dataBox = findChildBox(raf, item.dataOffset, item.endOffset, "data") ?: continue
            if (dataBox.dataSize <= 8 || dataBox.dataSize > 512 * 1024) continue
            val bytes = ByteArray((dataBox.dataSize - 8).toInt())
            raf.seek(dataBox.dataOffset + 8)
            raf.readFully(bytes)
            val text = String(bytes, StandardCharsets.UTF_8)
            val parsed = TimestampChapterParser.parseFromText(text)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseChplBox(raf: RandomAccessFile, chpl: BoxHeader): List<ParsedChapter> {
        if (chpl.dataSize < 5 || chpl.dataSize > 4 * 1024 * 1024) return emptyList()
        val bytes = ByteArray(chpl.dataSize.toInt())
        raf.seek(chpl.dataOffset)
        raf.readFully(bytes)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)

        val version = buf.get().toInt() and 0xFF
        buf.position(buf.position() + 3) // flags
        val count = if (version == 1) {
            if (buf.remaining() < 5) return emptyList()
            buf.get() // reserved byte in v1
            buf.int
        } else {
            if (buf.remaining() < 1) return emptyList()
            buf.get().toInt() and 0xFF
        }

        if (count <= 0 || count > 10_000) return emptyList()
        val result = ArrayList<ParsedChapter>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 9) break
            // chpl timestamps are in 100-nanosecond units (10,000 units = 1 ms)
            val start100ns = buf.long
            val titleLen = buf.get().toInt() and 0xFF
            if (buf.remaining() < titleLen) break
            val titleBytes = ByteArray(titleLen)
            buf.get(titleBytes)
            val rawTitle = String(titleBytes, StandardCharsets.UTF_8).trim()
            val title = rawTitle.ifBlank { "Chapter ${i + 1}" }
            result.add(ParsedChapter(title = title, startMs = (start100ns / 10_000L).coerceAtLeast(0L)))
        }
        return result.sortedBy { it.startMs }
    }

    private fun parseTracks(raf: RandomAccessFile, moov: BoxHeader): List<TrackInfo> {
        val tracks = mutableListOf<TrackInfo>()
        for (box in listChildBoxes(raf, moov.dataOffset, moov.endOffset)) {
            if (box.type == "trak") {
                parseTrack(raf, box)?.let { tracks.add(it) }
            }
        }
        return tracks
    }

    private fun parseTrack(raf: RandomAccessFile, trak: BoxHeader): TrackInfo? {
        var trackId = -1
        var handlerType = ""
        val chapterRefs = mutableListOf<Int>()
        var timescale = 1000L
        var stts = emptyList<Pair<Int, Long>>()
        var chunkOffsets = emptyList<Long>()
        var sampleSizes = emptyList<Int>()
        var stsc = emptyList<Triple<Int, Int, Int>>()

        for (child in listChildBoxes(raf, trak.dataOffset, trak.endOffset)) {
            when (child.type) {
                "tkhd" -> trackId = parseTkhdTrackId(raf, child)
                "tref" -> {
                    val chap = findChildBox(raf, child.dataOffset, child.endOffset, "chap")
                    if (chap != null && chap.dataSize in 4..4096) {
                        val b = ByteArray(chap.dataSize.toInt())
                        raf.seek(chap.dataOffset)
                        raf.readFully(b)
                        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
                        while (buf.remaining() >= 4) {
                            chapterRefs.add(buf.int)
                        }
                    }
                }
                "mdia" -> {
                    for (mdiaChild in listChildBoxes(raf, child.dataOffset, child.endOffset)) {
                        when (mdiaChild.type) {
                            "mdhd" -> timescale = parseMdhdTimescale(raf, mdiaChild)
                            "hdlr" -> handlerType = parseHdlrType(raf, mdiaChild)
                            "minf" -> {
                                val stbl = findChildBox(raf, mdiaChild.dataOffset, mdiaChild.endOffset, "stbl")
                                if (stbl != null) {
                                    for (stblChild in listChildBoxes(raf, stbl.dataOffset, stbl.endOffset)) {
                                        when (stblChild.type) {
                                            "stts" -> stts = parseStts(raf, stblChild)
                                            "stco" -> chunkOffsets = parseStco(raf, stblChild, is64Bit = false)
                                            "co64" -> chunkOffsets = parseStco(raf, stblChild, is64Bit = true)
                                            "stsz" -> sampleSizes = parseStsz(raf, stblChild)
                                            "stsc" -> stsc = parseStsc(raf, stblChild)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (trackId < 0) return null
        return TrackInfo(
            trackId = trackId,
            handlerType = handlerType,
            chapterRefTrackIds = chapterRefs,
            timescale = timescale.coerceAtLeast(1L),
            sttsEntries = stts,
            chunkOffsets = chunkOffsets,
            sampleSizes = sampleSizes,
            samplesPerChunk = stsc
        )
    }

    private fun readQuickTimeChapterTrack(
        raf: RandomAccessFile,
        fileSize: Long,
        track: TrackInfo
    ): List<ParsedChapter> {
        if (track.chunkOffsets.isEmpty() || track.sampleSizes.isEmpty() || track.sttsEntries.isEmpty()) {
            return emptyList()
        }

        val sampleDurations = mutableListOf<Long>()
        for ((count, delta) in track.sttsEntries) {
            repeat(count.coerceAtMost(10_000)) { sampleDurations.add(delta) }
            if (sampleDurations.size >= 10_000) break
        }

        val sampleOffsets = mutableListOf<Pair<Long, Int>>()
        var sampleIdx = 0
        val totalChunks = track.chunkOffsets.size
        for (chunkZeroIdx in 0 until totalChunks) {
            val chunkNumber1Based = chunkZeroIdx + 1
            val samplesInThisChunk = samplesInChunk(chunkNumber1Based, track.samplesPerChunk)
            var currentOffset = track.chunkOffsets[chunkZeroIdx]
            for (s in 0 until samplesInThisChunk) {
                if (sampleIdx >= track.sampleSizes.size) break
                val size = track.sampleSizes[sampleIdx]
                sampleOffsets.add(currentOffset to size)
                currentOffset += size
                sampleIdx++
            }
        }

        val count = minOf(sampleDurations.size, sampleOffsets.size)
        if (count == 0) return emptyList()

        val chapters = ArrayList<ParsedChapter>(count)
        var currentTimeUnits = 0L
        for (i in 0 until count) {
            val (offset, size) = sampleOffsets[i]
            val startMs = (currentTimeUnits * 1000L) / track.timescale
            val durationMs = (sampleDurations[i] * 1000L) / track.timescale
            currentTimeUnits += sampleDurations[i]

            val title = readQuickTimeTextSample(raf, fileSize, offset, size)
                .ifBlank { "Chapter ${i + 1}" }
            chapters.add(
                ParsedChapter(
                    title = title,
                    startMs = startMs.coerceAtLeast(0L),
                    endMs = (startMs + durationMs).coerceAtLeast(startMs)
                )
            )
        }
        return chapters
    }

    private fun readQuickTimeTextSample(
        raf: RandomAccessFile,
        fileSize: Long,
        offset: Long,
        size: Int
    ): String {
        if (size < 2 || size > 65536 || offset < 0 || offset + size > fileSize) return ""
        val bytes = ByteArray(size)
        raf.seek(offset)
        raf.readFully(bytes)
        val textLen = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        if (textLen <= 0 || 2 + textLen > bytes.size) return ""
        return decodeTextWithBom(bytes, 2, textLen).trim()
    }

    private fun decodeTextWithBom(bytes: ByteArray, offset: Int, length: Int): String {
        if (length >= 2) {
            val b0 = bytes[offset].toInt() and 0xFF
            val b1 = bytes[offset + 1].toInt() and 0xFF
            if (b0 == 0xFE && b1 == 0xFF) {
                return String(bytes, offset + 2, length - 2, StandardCharsets.UTF_16BE)
            }
            if (b0 == 0xFF && b1 == 0xFE) {
                return String(bytes, offset + 2, length - 2, StandardCharsets.UTF_16LE)
            }
        }
        return String(bytes, offset, length, StandardCharsets.UTF_8)
    }

    private fun samplesInChunk(chunkNumber1Based: Int, stsc: List<Triple<Int, Int, Int>>): Int {
        if (stsc.isEmpty()) return 1
        var spc = stsc.first().second
        for (entry in stsc) {
            if (chunkNumber1Based >= entry.first) {
                spc = entry.second
            } else {
                break
            }
        }
        return spc.coerceAtLeast(1)
    }

    private fun parseTkhdTrackId(raf: RandomAccessFile, box: BoxHeader): Int {
        if (box.dataSize < 24) return -1
        val b = ByteArray(minOf(box.dataSize, 32L).toInt())
        raf.seek(box.dataOffset)
        raf.readFully(b)
        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        val version = buf.get().toInt() and 0xFF
        val trackIdOffset = if (version == 1) 20 else 12
        if (b.size < trackIdOffset + 4) return -1
        buf.position(trackIdOffset)
        return buf.int
    }

    private fun parseMdhdTimescale(raf: RandomAccessFile, box: BoxHeader): Long {
        if (box.dataSize < 20) return 1000L
        val b = ByteArray(minOf(box.dataSize, 28L).toInt())
        raf.seek(box.dataOffset)
        raf.readFully(b)
        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        val version = buf.get().toInt() and 0xFF
        val timescaleOffset = if (version == 1) 20 else 12
        if (b.size < timescaleOffset + 4) return 1000L
        buf.position(timescaleOffset)
        return buf.int.toLong() and 0xFFFFFFFFL
    }

    private fun parseHdlrType(raf: RandomAccessFile, box: BoxHeader): String {
        if (box.dataSize < 12) return ""
        val b = ByteArray(12)
        raf.seek(box.dataOffset)
        raf.readFully(b)
        return String(b, 8, 4, StandardCharsets.ISO_8859_1)
    }

    private fun parseStts(raf: RandomAccessFile, box: BoxHeader): List<Pair<Int, Long>> {
        if (box.dataSize < 8 || box.dataSize > 2 * 1024 * 1024) return emptyList()
        val b = ByteArray(box.dataSize.toInt())
        raf.seek(box.dataOffset)
        raf.readFully(b)
        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val count = buf.int.coerceIn(0, 10_000)
        val out = ArrayList<Pair<Int, Long>>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 8) break
            val sampleCount = buf.int
            val sampleDelta = buf.int.toLong() and 0xFFFFFFFFL
            out.add(sampleCount to sampleDelta)
        }
        return out
    }

    private fun parseStco(raf: RandomAccessFile, box: BoxHeader, is64Bit: Boolean): List<Long> {
        if (box.dataSize < 8 || box.dataSize > 2 * 1024 * 1024) return emptyList()
        val b = ByteArray(box.dataSize.toInt())
        raf.seek(box.dataOffset)
        raf.readFully(b)
        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val count = buf.int.coerceIn(0, 100_000)
        val out = ArrayList<Long>(count)
        val entryBytes = if (is64Bit) 8 else 4
        for (i in 0 until count) {
            if (buf.remaining() < entryBytes) break
            out.add(if (is64Bit) buf.long else (buf.int.toLong() and 0xFFFFFFFFL))
        }
        return out
    }

    private fun parseStsz(raf: RandomAccessFile, box: BoxHeader): List<Int> {
        if (box.dataSize < 12 || box.dataSize > 2 * 1024 * 1024) return emptyList()
        val b = ByteArray(box.dataSize.toInt())
        raf.seek(box.dataOffset)
        raf.readFully(b)
        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val uniformSize = buf.int
        val count = buf.int.coerceIn(0, 100_000)
        if (uniformSize != 0) {
            return List(count) { uniformSize }
        }
        val out = ArrayList<Int>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 4) break
            out.add(buf.int)
        }
        return out
    }

    private fun parseStsc(raf: RandomAccessFile, box: BoxHeader): List<Triple<Int, Int, Int>> {
        if (box.dataSize < 8 || box.dataSize > 2 * 1024 * 1024) return emptyList()
        val b = ByteArray(box.dataSize.toInt())
        raf.seek(box.dataOffset)
        raf.readFully(b)
        val buf = ByteBuffer.wrap(b).order(ByteOrder.BIG_ENDIAN)
        buf.position(4)
        val count = buf.int.coerceIn(0, 100_000)
        val out = ArrayList<Triple<Int, Int, Int>>(count)
        for (i in 0 until count) {
            if (buf.remaining() < 12) break
            out.add(Triple(buf.int, buf.int, buf.int))
        }
        return out
    }

    private fun findChildBox(
        raf: RandomAccessFile,
        start: Long,
        end: Long,
        targetType: String
    ): BoxHeader? {
        for (box in listChildBoxes(raf, start, end)) {
            if (box.type == targetType) return box
        }
        return null
    }

    private fun listChildBoxes(raf: RandomAccessFile, start: Long, end: Long): List<BoxHeader> {
        val boxes = mutableListOf<BoxHeader>()
        var offset = start
        val headerBuf = ByteArray(8)
        val extSizeBuf = ByteArray(8)
        while (offset + 8 <= end) {
            raf.seek(offset)
            raf.readFully(headerBuf)
            val size32 = ByteBuffer.wrap(headerBuf, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
            val type = String(headerBuf, 4, 4, StandardCharsets.ISO_8859_1)

            val dataOffset: Long
            val boxSize: Long
            when (size32) {
                0L -> {
                    dataOffset = offset + 8
                    boxSize = end - offset
                }
                1L -> {
                    if (offset + 16 > end) break
                    raf.readFully(extSizeBuf)
                    dataOffset = offset + 16
                    boxSize = ByteBuffer.wrap(extSizeBuf).order(ByteOrder.BIG_ENDIAN).long
                }
                else -> {
                    dataOffset = offset + 8
                    boxSize = size32
                }
            }
            if (boxSize < (dataOffset - offset)) break
            val boxEnd = (offset + boxSize).coerceAtMost(end)
            boxes.add(BoxHeader(type, offset, dataOffset, boxEnd))
            if (boxEnd <= offset) break
            offset = boxEnd
        }
        return boxes
    }
}

/**
 * Parser for MP3 chapters:
 * 1. ID3v2.3 / ID3v2.4 `CHAP` frames (handling unsynchronisation and inconsistent v2.4 frame sizes)
 * 2. Fallback: timestamped chapter lists in ID3 `COMM`, `USLT`, or `TXXX` metadata frames
 */
object Mp3ChapterParser {

    fun parseChapters(file: File): List<ParsedChapter> {
        if (!file.exists() || !file.isFile || file.length() < 10) return emptyList()
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(10)
                raf.readFully(header)
                if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                    return emptyList()
                }
                val majorVersion = header[3].toInt() and 0xFF
                if (majorVersion != 3 && majorVersion != 4) return emptyList()
                val flags = header[5].toInt() and 0xFF
                val tagSize = readSynchsafeInt(header, 6)
                if (tagSize <= 0 || tagSize > 32 * 1024 * 1024) return emptyList()

                val rawTagBytes = ByteArray(minOf(tagSize.toLong(), raf.length() - 10).toInt())
                raf.readFully(rawTagBytes)
                val tagBytes = if ((flags and 0x80) != 0) removeUnsynchronisation(rawTagBytes) else rawTagBytes
                parseId3Tag(tagBytes, majorVersion, flags)
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseId3Tag(tagBytes: ByteArray, majorVersion: Int, flags: Int): List<ParsedChapter> {
        var pos = 0
        if ((flags and 0x40) != 0 && tagBytes.size >= 4) {
            val extSize = if (majorVersion == 4) {
                readSynchsafeInt(tagBytes, 0)
            } else {
                readBigEndianInt(tagBytes, 0) + 4
            }
            pos += extSize.coerceAtLeast(0)
        }

        val chapFrames = mutableListOf<ParsedChapter>()
        val fallbackTexts = mutableListOf<String>()

        while (pos + 10 <= tagBytes.size) {
            if (tagBytes[pos] == 0.toByte()) break
            val frameId = String(tagBytes, pos, 4, StandardCharsets.ISO_8859_1)
            if (!isValidFrameId(frameId)) break

            val frameSize = resolveFrameSize(tagBytes, pos, tagBytes.size, majorVersion)
            val frameFlagsLow = tagBytes[pos + 9].toInt() and 0xFF
            pos += 10
            if (frameSize <= 0 || pos + frameSize > tagBytes.size) break

            val frameData: ByteArray
            val frameOffset: Int
            val frameLen: Int
            if (majorVersion == 4 && (frameFlagsLow and 0x02) != 0) {
                // Per-frame unsynchronisation
                val slice = tagBytes.copyOfRange(pos, pos + frameSize)
                frameData = removeUnsynchronisation(slice)
                frameOffset = 0
                frameLen = frameData.size
            } else {
                frameData = tagBytes
                frameOffset = pos
                frameLen = frameSize
            }

            when (frameId) {
                "CHAP" -> {
                    parseChapFrame(frameData, frameOffset, frameLen, majorVersion, chapFrames.size + 1)?.let {
                        chapFrames.add(it)
                    }
                }
                "COMM", "USLT" -> {
                    decodeLangTextFrame(frameData, frameOffset, frameLen)?.let { fallbackTexts.add(it) }
                }
                "TXXX" -> {
                    decodeTxxxFrame(frameData, frameOffset, frameLen)?.let { fallbackTexts.add(it) }
                }
            }
            pos += frameSize
        }

        if (chapFrames.isNotEmpty()) {
            return chapFrames.sortedBy { it.startMs }
        }

        // Fallback to timestamped chapter notes in COMM / USLT / TXXX
        for (text in fallbackTexts) {
            val parsed = TimestampChapterParser.parseFromText(text)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    /**
     * Direct binary fallback for extracting embedded ID3v2 APIC cover art from MP3 files.
     */
    fun extractCoverArt(file: File): ByteArray? {
        if (!file.exists() || !file.isFile || file.length() < 16) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(10)
                raf.readFully(header)
                if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                    return null
                }
                val majorVersion = header[3].toInt() and 0xFF
                if (majorVersion != 3 && majorVersion != 4) return null
                val flags = header[5].toInt() and 0xFF
                val tagSize = readSynchsafeInt(header, 6)
                if (tagSize <= 0 || tagSize > 32 * 1024 * 1024) return null

                val rawTagBytes = ByteArray(minOf(tagSize.toLong(), raf.length() - 10).toInt())
                raf.readFully(rawTagBytes)
                val tagBytes = if ((flags and 0x80) != 0) removeUnsynchronisation(rawTagBytes) else rawTagBytes

                var pos = 0
                if ((flags and 0x40) != 0 && tagBytes.size >= 4) {
                    val extSize = if (majorVersion == 4) readSynchsafeInt(tagBytes, 0) else readBigEndianInt(tagBytes, 0) + 4
                    pos += extSize.coerceAtLeast(0)
                }

                while (pos + 10 <= tagBytes.size) {
                    if (tagBytes[pos] == 0.toByte()) break
                    val frameId = String(tagBytes, pos, 4, StandardCharsets.ISO_8859_1)
                    if (!isValidFrameId(frameId)) break
                    val frameSize = resolveFrameSize(tagBytes, pos, tagBytes.size, majorVersion)
                    val frameFlagsLow = tagBytes[pos + 9].toInt() and 0xFF
                    pos += 10
                    if (frameSize <= 0 || pos + frameSize > tagBytes.size) break

                    if (frameId == "APIC") {
                        val rawFrame = if (majorVersion == 4 && (frameFlagsLow and 0x02) != 0) {
                            removeUnsynchronisation(tagBytes.copyOfRange(pos, pos + frameSize))
                        } else {
                            tagBytes.copyOfRange(pos, pos + frameSize)
                        }
                        val pic = parseApicFrame(rawFrame)
                        if (pic != null && pic.size > 32) return pic
                    }
                    pos += frameSize
                }
                null
            }
        }.getOrNull()
    }

    private fun parseApicFrame(data: ByteArray): ByteArray? {
        if (data.size < 8) return null
        val encoding = data[0].toInt() and 0xFF
        var p = 1
        // Skip null-terminated MIME type
        while (p < data.size && data[p] != 0.toByte()) p++
        p++ // skip null
        if (p >= data.size) return null
        p++ // skip picture type byte
        // Skip null-terminated description
        p = skipNullTerminatedString(data, p, data.size, encoding)
        if (p >= data.size) return null
        return data.copyOfRange(p, data.size)
    }

    private fun parseChapFrame(
        data: ByteArray,
        offset: Int,
        length: Int,
        majorVersion: Int,
        fallbackIndex: Int
    ): ParsedChapter? {
        val end = offset + length
        var p = offset
        val idStart = p
        while (p < end && data[p] != 0.toByte()) p++
        val elementId = String(data, idStart, (p - idStart).coerceAtLeast(0), StandardCharsets.ISO_8859_1).trim()
        p++ // skip null
        if (p + 16 > end) return null

        val startMs = readBigEndianInt(data, p).toLong() and 0xFFFFFFFFL
        val endMs = readBigEndianInt(data, p + 4).toLong() and 0xFFFFFFFFL
        p += 16

        var title = ""
        while (p + 10 <= end) {
            if (data[p] == 0.toByte()) break
            val subId = String(data, p, 4, StandardCharsets.ISO_8859_1)
            if (!isValidFrameId(subId)) break
            val subSize = resolveFrameSize(data, p, end, majorVersion)
            p += 10
            if (subSize <= 0 || p + subSize > end) break
            if (subId == "TIT2" || (subId == "TIT3" && title.isBlank())) {
                title = decodeId3Text(data, p, subSize).trim()
                if (subId == "TIT2" && title.isNotBlank()) break
            }
            p += subSize
        }

        val finalTitle = title.ifBlank {
            if (elementId.isNotBlank() && !elementId.matches(Regex("(?i)^(chp?|chap|chapter)?\\d+$"))) {
                elementId
            } else {
                "Chapter $fallbackIndex"
            }
        }

        return ParsedChapter(
            title = finalTitle,
            startMs = startMs,
            endMs = if (endMs > startMs) endMs else null
        )
    }

    /**
     * Resolves ID3 frame size, handling ID3v2.4 encoders that mistakenly write
     * standard big-endian sizes instead of synchsafe integers.
     */
    private fun resolveFrameSize(data: ByteArray, headerOffset: Int, containerEnd: Int, majorVersion: Int): Int {
        val bigEndian = readBigEndianInt(data, headerOffset + 4)
        if (majorVersion != 4) return bigEndian

        val synchsafe = readSynchsafeInt(data, headerOffset + 4)
        if (synchsafe == bigEndian) return synchsafe

        val afterSynchsafe = headerOffset + 10 + synchsafe
        val synchsafeLooksValid = synchsafe > 0 && afterSynchsafe <= containerEnd &&
            (afterSynchsafe == containerEnd || data[afterSynchsafe] == 0.toByte() ||
                (afterSynchsafe + 4 <= containerEnd && isValidFrameId(String(data, afterSynchsafe, 4, StandardCharsets.ISO_8859_1))))

        if (synchsafeLooksValid) return synchsafe

        val afterBigEndian = headerOffset + 10 + bigEndian
        val bigEndianLooksValid = bigEndian > 0 && afterBigEndian <= containerEnd &&
            (afterBigEndian == containerEnd || data[afterBigEndian] == 0.toByte() ||
                (afterBigEndian + 4 <= containerEnd && isValidFrameId(String(data, afterBigEndian, 4, StandardCharsets.ISO_8859_1))))

        return if (bigEndianLooksValid) bigEndian else synchsafe
    }

    private fun isValidFrameId(id: String): Boolean {
        return id.length == 4 && id.all { it in 'A'..'Z' || it in '0'..'9' }
    }

    private fun decodeLangTextFrame(data: ByteArray, offset: Int, length: Int): String? {
        if (length <= 5) return null
        val encoding = data[offset].toInt() and 0xFF
        val bodyStart = offset + 4 // encoding(1) + lang(3)
        val end = offset + length
        val textStart = skipNullTerminatedString(data, bodyStart, end, encoding)
        if (textStart >= end) return null
        return decodeTextWithEncoding(data, textStart, end - textStart, encoding).trim().ifBlank { null }
    }

    private fun decodeTxxxFrame(data: ByteArray, offset: Int, length: Int): String? {
        if (length <= 2) return null
        val encoding = data[offset].toInt() and 0xFF
        val end = offset + length
        val valueStart = skipNullTerminatedString(data, offset + 1, end, encoding)
        if (valueStart >= end) return null
        return decodeTextWithEncoding(data, valueStart, end - valueStart, encoding).trim().ifBlank { null }
    }

    private fun skipNullTerminatedString(data: ByteArray, start: Int, end: Int, encoding: Int): Int {
        var p = start
        if (encoding == 1 || encoding == 2) {
            while (p + 1 < end) {
                if (data[p] == 0.toByte() && data[p + 1] == 0.toByte()) return p + 2
                p += 2
            }
            return end
        } else {
            while (p < end) {
                if (data[p] == 0.toByte()) return p + 1
                p++
            }
            return end
        }
    }

    private fun decodeId3Text(data: ByteArray, offset: Int, length: Int): String {
        if (length <= 1) return ""
        val encoding = data[offset].toInt() and 0xFF
        return decodeTextWithEncoding(data, offset + 1, length - 1, encoding)
    }

    private fun decodeTextWithEncoding(data: ByteArray, textOffset: Int, textLen: Int, encoding: Int): String {
        if (textLen <= 0) return ""
        val raw = when (encoding) {
            0 -> String(data, textOffset, textLen, StandardCharsets.ISO_8859_1)
            1 -> decodeUtf16WithBom(data, textOffset, textLen)
            2 -> String(data, textOffset, textLen, StandardCharsets.UTF_16BE)
            3 -> String(data, textOffset, textLen, StandardCharsets.UTF_8)
            else -> String(data, textOffset, textLen, StandardCharsets.UTF_8)
        }
        return raw.trimEnd('\u0000')
    }

    private fun decodeUtf16WithBom(data: ByteArray, offset: Int, length: Int): String {
        if (length < 2) return ""
        val b0 = data[offset].toInt() and 0xFF
        val b1 = data[offset + 1].toInt() and 0xFF
        val charset: Charset = when {
            b0 == 0xFE && b1 == 0xFF -> StandardCharsets.UTF_16BE
            b0 == 0xFF && b1 == 0xFE -> StandardCharsets.UTF_16LE
            else -> return String(data, offset, length, StandardCharsets.UTF_16)
        }
        return String(data, offset + 2, length - 2, charset)
    }

    private fun removeUnsynchronisation(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            out.write(input[i].toInt())
            if (input[i] == 0xFF.toByte() && i + 1 < input.size && input[i + 1] == 0x00.toByte()) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    private fun readSynchsafeInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)
    }

    private fun readBigEndianInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }
}
