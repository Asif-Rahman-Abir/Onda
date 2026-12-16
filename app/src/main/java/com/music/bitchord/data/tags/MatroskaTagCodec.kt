package com.music.bitchord.data.tags

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Pure-Kotlin streaming Matroska / WebM (`.webm`, `.mka`) `Tags` rewriter.
 *
 * Preserves `Attachments` (cover art), `LYRICS`, word lyrics, `Cues`, `SeekHead`, and every
 * audio `Cluster` without shifting offsets:
 * - Trailing `Tags` elements at the end of `Segment` are cleanly replaced.
 * - Inline `Tags` elements sitting before `Cluster` are overwritten in-place with an exact-length
 *   Matroska `Void` (`0xEC`) element so zero byte offsets move, and updated `Tags` are appended.
 */
internal object MatroskaTagCodec : AudioTagCodec {
    override val name: String = "Matroska"

    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_TAGS = 0x1254C367L
    private const val ID_TAG = 0x7373L
    private const val ID_TARGETS = 0x63C0L
    private const val ID_SIMPLETAG = 0x67C8L
    private const val ID_TAGNAME = 0x45A3L
    private const val ID_TAGSTRING = 0x4487L
    private const val ID_VOID = 0xECL

    private val BYTES_TAGS = byteArrayOf(0x12, 0x54, 0xC3.toByte(), 0x67)
    private val BYTES_TAG = byteArrayOf(0x73, 0x73)
    private val BYTES_TARGETS = byteArrayOf(0x63, 0xC0.toByte())
    private val BYTES_SIMPLETAG = byteArrayOf(0x67, 0xC8.toByte())
    private val BYTES_TAGNAME = byteArrayOf(0x45, 0xA3.toByte())
    private val BYTES_TAGSTRING = byteArrayOf(0x44, 0x87.toByte())

    private val REPLACED_NAMES = setOf(
        "TITLE", "ARTIST", "ALBUM", "ALBUM_ARTIST", "ALBUMARTIST",
        "PART_NUMBER", "TRACK", "DISCNUMBER", "DISC", "GENRE", "DATE_RELEASED", "DATE", "YEAR",
    )

    private data class Vint(val value: Long, val width: Int, val isUnknown: Boolean = false)
    private data class ElementSpan(val offset: Long, val totalSize: Long, val id: Long)

    override fun rewrite(inputFile: File, outputFile: File, tags: EditableTags): Boolean {
        val fileLen = inputFile.length()
        if (fileLen < 16L) return false

        val existingTags = ArrayList<Pair<String, String>>()
        val spans = ArrayList<ElementSpan>()
        val segmentSizeOffset: Long
        val segmentSize: Vint
        val segmentContentStart: Long

        RandomAccessFile(inputFile, "r").use { raf ->
            val ebmlId = readElementId(raf, fileLen) ?: return false
            if (ebmlId.value != ID_EBML) return false
            val ebmlSize = readVintSize(raf, fileLen) ?: return false
            if (ebmlSize.isUnknown) return false
            val segStart = raf.filePointer + ebmlSize.value
            if (segStart + 5L > fileLen) return false

            raf.seek(segStart)
            val segId = readElementId(raf, fileLen) ?: return false
            if (segId.value != ID_SEGMENT) return false
            segmentSizeOffset = raf.filePointer
            segmentSize = readVintSize(raf, fileLen) ?: return false
            segmentContentStart = raf.filePointer

            val segEnd = if (segmentSize.isUnknown) {
                fileLen
            } else {
                val end = segmentContentStart + segmentSize.value
                if (end != fileLen) return false
                end
            }

            var pos = segmentContentStart
            var count = 0
            var reachedUnknownTail = false
            while (pos < segEnd && ++count <= 65_536) {
                raf.seek(pos)
                val id = readElementId(raf, segEnd) ?: return false
                val sz = readVintSize(raf, segEnd) ?: return false
                if (sz.isUnknown) {
                    // Unknown-size Cluster running to EOF: cannot safely seek past it unless Segment is unknown.
                    if (!segmentSize.isUnknown) return false
                    spans.add(ElementSpan(pos, segEnd - pos, id.value))
                    reachedUnknownTail = true
                    break
                }
                val contentPos = raf.filePointer
                val elemEnd = contentPos + sz.value
                if (elemEnd > segEnd) return false
                spans.add(ElementSpan(pos, elemEnd - pos, id.value))
                if (id.value == ID_TAGS && sz.value <= TagCodecLimits.MAX_METADATA_BYTES) {
                    val buf = ByteArray(sz.value.toInt())
                    raf.readFully(buf)
                    parseTagsPayload(buf, existingTags)
                }
                pos = elemEnd
            }
            if (!reachedUnknownTail && pos != segEnd) return false
        }

        // Strip any trailing Tags/Void elements cleanly; void any inline Tags elements in place.
        var stripCount = 0
        for (i in spans.lastIndex downTo 0) {
            if (spans[i].id == ID_TAGS || spans[i].id == ID_VOID) stripCount++ else break
        }
        val keptSpans = spans.subList(0, spans.size - stripCount)
        val copyEnd = if (keptSpans.isEmpty()) segmentContentStart else keptSpans.last().let { it.offset + it.totalSize }
        val inlineVoidRanges = keptSpans.filter { it.id == ID_TAGS }

        val newTagsElem = buildTagsElement(existingTags, tags)
        val newSegmentSize = (copyEnd - segmentContentStart) + newTagsElem.size.toLong()
        if (!segmentSize.isUnknown) {
            val maxForWidth = (1L shl (7 * segmentSize.width)) - 2L
            if (newSegmentSize > maxForWidth) return false
        }

        BufferedInputStream(FileInputStream(inputFile), TagCodecLimits.COPY_BUFFER_BYTES).use { input ->
            BufferedOutputStream(FileOutputStream(outputFile), TagCodecLimits.COPY_BUFFER_BYTES).use { output ->
                var cursor = 0L
                for (span in inlineVoidRanges) {
                    val gap = span.offset - cursor
                    if (gap > 0L && !TagIo.copyExact(input, output, gap)) return false
                    if (!TagIo.skipExact(input, span.totalSize)) return false
                    val voidBytes = buildExactVoidElement(span.totalSize) ?: return false
                    output.write(voidBytes)
                    cursor = span.offset + span.totalSize
                }
                val remain = copyEnd - cursor
                if (remain > 0L && !TagIo.copyExact(input, output, remain)) return false
                output.write(newTagsElem)
                output.flush()
            }
        }

        if (!segmentSize.isUnknown) {
            RandomAccessFile(outputFile, "rw").use { raf ->
                raf.seek(segmentSizeOffset)
                val vintBytes = ByteArray(segmentSize.width)
                writeVint(vintBytes, 0, newSegmentSize, segmentSize.width)
                raf.write(vintBytes)
            }
        }
        return true
    }

    private fun buildExactVoidElement(totalBytes: Long): ByteArray? {
        if (totalBytes < 2L || totalBytes > TagCodecLimits.MAX_METADATA_BYTES) return null
        // 1 byte ID (0xEC) + W bytes VINT size + payload = totalBytes.
        for (w in 1..8) {
            val payloadLen = totalBytes - 1L - w.toLong()
            if (payloadLen < 0L) return null
            val maxForW = (1L shl (7 * w)) - 2L
            if (payloadLen <= maxForW) {
                val out = ByteArray(totalBytes.toInt())
                out[0] = 0xEC.toByte()
                writeVint(out, 1, payloadLen, w)
                return out
            }
        }
        return null
    }

    private fun parseTagsPayload(buf: ByteArray, out: MutableList<Pair<String, String>>) {
        var pos = 0
        while (pos < buf.size) {
            val (id, idW) = readMemElementId(buf, pos) ?: break
            pos += idW
            val (sz, szW) = readMemVintSize(buf, pos) ?: break
            pos += szW
            if (sz < 0L || pos + sz > buf.size) break
            val end = pos + sz.toInt()
            if (id == ID_TAG) {
                parseTagChildren(buf, pos, end, out)
            }
            pos = end
        }
    }

    private fun parseTagChildren(buf: ByteArray, start: Int, end: Int, out: MutableList<Pair<String, String>>) {
        var pos = start
        while (pos < end) {
            val (id, idW) = readMemElementId(buf, pos) ?: break
            pos += idW
            val (sz, szW) = readMemVintSize(buf, pos) ?: break
            pos += szW
            if (sz < 0L || pos + sz > end) break
            val elemEnd = pos + sz.toInt()
            if (id == ID_SIMPLETAG) {
                parseSimpleTag(buf, pos, elemEnd)?.let(out::add)
            }
            pos = elemEnd
        }
    }

    private fun parseSimpleTag(buf: ByteArray, start: Int, end: Int): Pair<String, String>? {
        var pos = start
        var name: String? = null
        var value: String? = null
        while (pos < end) {
            val (id, idW) = readMemElementId(buf, pos) ?: break
            pos += idW
            val (sz, szW) = readMemVintSize(buf, pos) ?: break
            pos += szW
            if (sz < 0L || pos + sz > end) break
            val elemEnd = pos + sz.toInt()
            when (id) {
                ID_TAGNAME -> name = String(buf, pos, sz.toInt(), Charsets.UTF_8)
                ID_TAGSTRING -> value = String(buf, pos, sz.toInt(), Charsets.UTF_8)
            }
            pos = elemEnd
        }
        return if (!name.isNullOrBlank() && value != null) name to value else null
    }

    private fun buildTagsElement(existing: List<Pair<String, String>>, tags: EditableTags): ByteArray {
        val simpleElems = ArrayList<ByteArray>()
        for ((k, v) in existing) {
            if (k.uppercase(Locale.ROOT) !in REPLACED_NAMES) {
                simpleElems.add(simpleTag(k, v))
            }
        }
        fun add(name: String, value: String?) {
            val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return
            simpleElems.add(simpleTag(name, v))
        }
        add("TITLE", tags.title)
        add("ARTIST", tags.artist)
        add("ALBUM", tags.album)
        add("ALBUM_ARTIST", tags.albumArtist)
        add("PART_NUMBER", tags.trackNumber?.toString())
        add("DISCNUMBER", tags.discNumber?.toString())
        add("GENRE", tags.genre)
        add("DATE_RELEASED", tags.year)

        val payload = ByteArrayOutputStream()
        payload.write(elem(BYTES_TARGETS, ByteArray(0)))
        for (s in simpleElems) payload.write(s)
        return elem(BYTES_TAGS, elem(BYTES_TAG, payload.toByteArray()))
    }

    private fun simpleTag(name: String, value: String): ByteArray {
        val nameElem = elem(BYTES_TAGNAME, name.toByteArray(Charsets.UTF_8))
        val valElem = elem(BYTES_TAGSTRING, value.toByteArray(Charsets.UTF_8))
        return elem(BYTES_SIMPLETAG, nameElem + valElem)
    }

    private fun elem(id: ByteArray, payload: ByteArray): ByteArray =
        id + encodeVint(payload.size.toLong()) + payload

    private fun readElementId(raf: RandomAccessFile, limit: Long): Vint? {
        if (raf.filePointer >= limit) return null
        val first = raf.read()
        if (first < 0) return null
        var width = 1
        var mask = 0x80
        while (mask != 0 && (first and mask) == 0) {
            mask = mask shr 1
            width++
        }
        if (mask == 0 || width > 4 || raf.filePointer + (width - 1) > limit) return null
        var value = first.toLong()
        for (i in 1 until width) {
            val b = raf.read()
            if (b < 0) return null
            value = (value shl 8) or (b.toLong() and 0xFF)
        }
        return Vint(value, width)
    }

    private fun readVintSize(raf: RandomAccessFile, limit: Long): Vint? {
        if (raf.filePointer >= limit) return null
        val first = raf.read()
        if (first < 0) return null
        var width = 1
        var mask = 0x80
        while (mask != 0 && (first and mask) == 0) {
            mask = mask shr 1
            width++
        }
        if (mask == 0 || width > 8 || raf.filePointer + (width - 1) > limit) return null
        var value = (first and (mask - 1)).toLong()
        for (i in 1 until width) {
            val b = raf.read()
            if (b < 0) return null
            value = (value shl 8) or (b.toLong() and 0xFF)
        }
        val maxVal = (1L shl (7 * width)) - 1L
        return Vint(value, width, value == maxVal)
    }

    private fun readMemElementId(buf: ByteArray, off: Int): Pair<Long, Int>? {
        if (off >= buf.size) return null
        val first = buf[off].toInt() and 0xFF
        var width = 1
        var mask = 0x80
        while (mask != 0 && (first and mask) == 0) {
            mask = mask shr 1
            width++
        }
        if (mask == 0 || width > 4 || off + width > buf.size) return null
        var value = first.toLong()
        for (i in 1 until width) value = (value shl 8) or (buf[off + i].toLong() and 0xFF)
        return value to width
    }

    private fun readMemVintSize(buf: ByteArray, off: Int): Pair<Long, Int>? {
        if (off >= buf.size) return null
        val first = buf[off].toInt() and 0xFF
        var width = 1
        var mask = 0x80
        while (mask != 0 && (first and mask) == 0) {
            mask = mask shr 1
            width++
        }
        if (mask == 0 || width > 8 || off + width > buf.size) return null
        var value = (first and (mask - 1)).toLong()
        for (i in 1 until width) value = (value shl 8) or (buf[off + i].toLong() and 0xFF)
        val maxVal = (1L shl (7 * width)) - 1L
        return (if (value == maxVal) -1L else value) to width
    }

    private fun encodeVint(value: Long): ByteArray {
        var width = 1
        while (width < 8 && value > (1L shl (7 * width)) - 2L) width++
        return ByteArray(width).also { writeVint(it, 0, value, width) }
    }

    private fun writeVint(buf: ByteArray, offset: Int, value: Long, width: Int) {
        var v = value
        for (i in width - 1 downTo 0) {
            buf[offset + i] = (v and 0xFF).toByte()
            v = v ushr 8
        }
        buf[offset] = (buf[offset].toInt() or (0x80 shr (width - 1))).toByte()
    }
}
