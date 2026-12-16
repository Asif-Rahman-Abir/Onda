package com.music.bitchord.data.tags

import com.music.bitchord.data.FastAudioTagReader
import com.music.bitchord.data.FastAudioTagReader.FastTags
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Seek-backed, zero-truncation file tag readers paired with our streaming tag codecs so
 * every format ReChord writes (WAV, AIFF, DSF, DFF, WavPack, APE, Ogg Vorbis/Opus, WebM/MKA)
 * is read back accurately even after 100+ MB audio chunks or multi-page embedded covers.
 */
internal object ExtendedFastTagReaders {

    private val VORBIS_ID = byteArrayOf(0x01, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
    private val VORBIS_COMMENT = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
    private val OPUS_HEAD = "OpusHead".toByteArray(Charsets.US_ASCII)
    private val OPUS_TAGS = "OpusTags".toByteArray(Charsets.US_ASCII)
    private val APE_PREAMBLE = "APETAGEX".toByteArray(Charsets.US_ASCII)

    fun readWavFile(file: File): FastTags? = RandomAccessFile(file, "r").use { raf ->
        val fileLen = raf.length()
        if (fileLen < 12L) return null
        val hdr = ByteArray(12)
        raf.readFully(hdr)
        if (String(hdr, 0, 4, Charsets.ISO_8859_1) != "RIFF" ||
            String(hdr, 8, 4, Charsets.ISO_8859_1) != "WAVE"
        ) return null

        var byteRate = 0
        var dataSize = 0L
        var sampleRateHz: Int? = null
        var bitsPerSample: Int? = null
        var channels: Int? = null
        var infoTitle: String? = null
        var infoArtist: String? = null
        var infoAlbum: String? = null
        var infoTrack: Int? = null
        var infoGenre: String? = null
        var infoYear: Int? = null
        var hasInfo = false
        var id3Tags: FastTags? = null
        var hasId3 = false

        val chunkHdr = ByteArray(8)
        var pos = 12L
        var chunks = 0
        while (pos + 8L <= fileLen && ++chunks <= 4096) {
            raf.seek(pos)
            raf.readFully(chunkHdr)
            val id = String(chunkHdr, 0, 4, Charsets.ISO_8859_1)
            val size = TagIo.le32(chunkHdr, 4).toLong() and 0xFFFFFFFFL
            val payloadStart = pos + 8L
            val nextPos = payloadStart + size + (size and 1L)
            if (payloadStart + size > fileLen) break

            when (id) {
                "fmt " -> if (size in 16L..4096L) {
                    val fmt = ByteArray(size.toInt())
                    raf.readFully(fmt)
                    val ch = (fmt[2].toInt() and 0xFF) or ((fmt[3].toInt() and 0xFF) shl 8)
                    val sr = TagIo.le32(fmt, 4)
                    byteRate = TagIo.le32(fmt, 8)
                    val bps = (fmt[14].toInt() and 0xFF) or ((fmt[15].toInt() and 0xFF) shl 8)
                    if (ch in 1..16) channels = ch
                    if (sr > 0) sampleRateHz = sr
                    if (bps in 1..64) bitsPerSample = bps
                }
                "data" -> dataSize = size
                "LIST" -> if (size in 4L..1_048_576L) {
                    val listData = ByteArray(size.toInt())
                    raf.readFully(listData)
                    if (String(listData, 0, 4, Charsets.ISO_8859_1) == "INFO") {
                        hasInfo = true
                        var p = 4
                        while (p + 8 <= listData.size) {
                            val subId = String(listData, p, 4, Charsets.ISO_8859_1)
                            val subSz = TagIo.le32(listData, p + 4)
                            p += 8
                            if (subSz < 0 || p + subSz > listData.size) break
                            val value = String(listData, p, subSz, Charsets.UTF_8)
                                .trim { it == '\u0000' || it.isWhitespace() }
                                .takeIf { it.isNotEmpty() }
                            when (subId) {
                                "INAM" -> infoTitle = value ?: infoTitle
                                "IART" -> infoArtist = value ?: infoArtist
                                "IPRD" -> infoAlbum = value ?: infoAlbum
                                "ITRK" -> infoTrack = FastAudioTagReader.parseNumber(value) ?: infoTrack
                                "IGNR" -> infoGenre = value ?: infoGenre
                                "ICRD" -> infoYear = FastAudioTagReader.parseYear(value) ?: infoYear
                            }
                            p += subSz + (subSz and 1)
                        }
                    }
                }
                "id3 ", "ID3 " -> if (size in 10L..TagCodecLimits.MAX_METADATA_BYTES.toLong()) {
                    val raw = ByteArray(size.toInt())
                    raf.readFully(raw)
                    hasId3 = true
                    id3Tags = FastAudioTagReader.readId3v2(ByteArrayInputStream(raw))
                }
            }
            pos = nextPos
        }

        val durationMs = if (byteRate > 0 && dataSize > 0L) (dataSize * 1_000L) / byteRate else null
        val hasMeta = hasId3 || hasInfo
        if (!hasMeta && durationMs == null && sampleRateHz == null) return null
        FastTags(
            title = id3Tags?.title ?: infoTitle,
            artist = id3Tags?.artist ?: infoArtist,
            album = id3Tags?.album ?: infoAlbum,
            albumArtist = id3Tags?.albumArtist,
            durationMs = durationMs,
            trackNumber = id3Tags?.trackNumber ?: infoTrack,
            discNumber = id3Tags?.discNumber,
            sampleRateHz = sampleRateHz,
            bitsPerSample = bitsPerSample,
            channels = channels,
            genre = id3Tags?.genre ?: infoGenre,
            year = id3Tags?.year ?: infoYear,
            replayGainTrackDb = id3Tags?.replayGainTrackDb,
            replayGainAlbumDb = id3Tags?.replayGainAlbumDb,
            replayGainTrackPeak = id3Tags?.replayGainTrackPeak,
            replayGainAlbumPeak = id3Tags?.replayGainAlbumPeak,
            hasMetadataBlock = hasMeta,
        )
    }

    fun readAiffFile(file: File): FastTags? = RandomAccessFile(file, "r").use { raf ->
        val fileLen = raf.length()
        if (fileLen < 12L) return null
        val hdr = ByteArray(12)
        raf.readFully(hdr)
        val magic = String(hdr, 0, 4, Charsets.ISO_8859_1)
        val formType = String(hdr, 8, 4, Charsets.ISO_8859_1)
        if (magic != "FORM" || (formType != "AIFF" && formType != "AIFC")) return null

        var durationMs: Long? = null
        var sampleRateHz: Int? = null
        var bitsPerSample: Int? = null
        var channels: Int? = null
        var nameTitle: String? = null
        var authArtist: String? = null
        var hasBasic = false
        var id3Tags: FastTags? = null
        var hasId3 = false

        val chunkHdr = ByteArray(8)
        var pos = 12L
        var chunks = 0
        while (pos + 8L <= fileLen && ++chunks <= 4096) {
            raf.seek(pos)
            raf.readFully(chunkHdr)
            val id = String(chunkHdr, 0, 4, Charsets.ISO_8859_1)
            val size = TagIo.be32(chunkHdr, 4).toLong() and 0xFFFFFFFFL
            val payloadStart = pos + 8L
            val nextPos = payloadStart + size + (size and 1L)
            if (payloadStart + size > fileLen) break

            when (id) {
                "COMM" -> if (size in 18L..4096L) {
                    val comm = ByteArray(size.toInt())
                    raf.readFully(comm)
                    val ch = ((comm[0].toInt() and 0xFF) shl 8) or (comm[1].toInt() and 0xFF)
                    val frames = TagIo.be32(comm, 2).toLong() and 0xFFFFFFFFL
                    val bps = ((comm[6].toInt() and 0xFF) shl 8) or (comm[7].toInt() and 0xFF)
                    val sr = FastAudioTagReader.parseExtended80(comm, 8)
                    if (ch in 1..16) channels = ch
                    if (bps in 1..64) bitsPerSample = bps
                    if (sr > 0.0) sampleRateHz = sr.toInt()
                    if (frames > 0L && sr > 0.0) durationMs = ((frames.toDouble() / sr) * 1_000.0).toLong()
                }
                "NAME" -> if (size in 1L..4096L) {
                    val raw = ByteArray(size.toInt())
                    raf.readFully(raw)
                    nameTitle = String(raw, Charsets.UTF_8).trim { it == '\u0000' || it.isWhitespace() }.ifEmpty { null }
                    hasBasic = true
                }
                "AUTH" -> if (size in 1L..4096L) {
                    val raw = ByteArray(size.toInt())
                    raf.readFully(raw)
                    authArtist = String(raw, Charsets.UTF_8).trim { it == '\u0000' || it.isWhitespace() }.ifEmpty { null }
                    hasBasic = true
                }
                "ID3 ", "id3 " -> if (size in 10L..TagCodecLimits.MAX_METADATA_BYTES.toLong()) {
                    val raw = ByteArray(size.toInt())
                    raf.readFully(raw)
                    hasId3 = true
                    id3Tags = FastAudioTagReader.readId3v2(ByteArrayInputStream(raw))
                }
            }
            pos = nextPos
        }

        val hasMeta = hasId3 || hasBasic
        if (!hasMeta && durationMs == null && sampleRateHz == null) return null
        FastTags(
            title = id3Tags?.title ?: nameTitle,
            artist = id3Tags?.artist ?: authArtist,
            album = id3Tags?.album,
            albumArtist = id3Tags?.albumArtist,
            durationMs = durationMs,
            trackNumber = id3Tags?.trackNumber,
            discNumber = id3Tags?.discNumber,
            sampleRateHz = sampleRateHz,
            bitsPerSample = bitsPerSample,
            channels = channels,
            genre = id3Tags?.genre,
            year = id3Tags?.year,
            replayGainTrackDb = id3Tags?.replayGainTrackDb,
            replayGainAlbumDb = id3Tags?.replayGainAlbumDb,
            replayGainTrackPeak = id3Tags?.replayGainTrackPeak,
            replayGainAlbumPeak = id3Tags?.replayGainAlbumPeak,
            hasMetadataBlock = hasMeta,
        )
    }

    fun readDsfFile(file: File): FastTags? = RandomAccessFile(file, "r").use { raf ->
        val fileLen = raf.length()
        if (fileLen < 80L) return null
        val dsdHdr = ByteArray(28)
        raf.readFully(dsdHdr)
        if (String(dsdHdr, 0, 4, Charsets.ISO_8859_1) != "DSD ") return null
        val metadataOffset = TagIo.le64(dsdHdr, 20)

        val fmtChunk = ByteArray(52)
        raf.readFully(fmtChunk)
        var durationMs: Long? = null
        var sampleRateHz: Int? = null
        var channels: Int? = null
        var bitsPerSample: Int? = null
        if (String(fmtChunk, 0, 4, Charsets.ISO_8859_1) == "fmt ") {
            val ch = TagIo.le32(fmtChunk, 24)
            val freq = TagIo.le32(fmtChunk, 28)
            val bps = TagIo.le32(fmtChunk, 32)
            val sampleCount = TagIo.le64(fmtChunk, 36)
            if (ch in 1..16) channels = ch
            if (freq > 0) sampleRateHz = freq
            if (bps in 1..64) bitsPerSample = bps
            if (freq > 0 && sampleCount > 0L) durationMs = (sampleCount * 1_000L) / freq
        }

        var id3: FastTags? = null
        var hasId3 = false
        if (metadataOffset in 80L until fileLen) {
            val id3Len = fileLen - metadataOffset
            if (id3Len in 10L..TagCodecLimits.MAX_METADATA_BYTES.toLong()) {
                val raw = ByteArray(id3Len.toInt())
                raf.seek(metadataOffset)
                raf.readFully(raw)
                if (raw[0] == 'I'.code.toByte() && raw[1] == 'D'.code.toByte() && raw[2] == '3'.code.toByte()) {
                    hasId3 = true
                    id3 = FastAudioTagReader.readId3v2(ByteArrayInputStream(raw))
                }
            }
        }

        if (!hasId3 && durationMs == null && sampleRateHz == null) return null
        (id3 ?: FastTags()).copy(
            durationMs = durationMs ?: id3?.durationMs,
            sampleRateHz = sampleRateHz ?: id3?.sampleRateHz,
            channels = channels ?: id3?.channels,
            bitsPerSample = bitsPerSample ?: id3?.bitsPerSample,
            hasMetadataBlock = hasId3,
        )
    }

    fun readDffFile(file: File): FastTags? = RandomAccessFile(file, "r").use { raf ->
        val fileLen = raf.length()
        if (fileLen < 16L) return null
        val hdr = ByteArray(16)
        raf.readFully(hdr)
        if (String(hdr, 0, 4, Charsets.ISO_8859_1) != "FRM8" ||
            String(hdr, 12, 4, Charsets.ISO_8859_1) != "DSD "
        ) return null

        var sampleRateHz: Int? = null
        var channels: Int? = null
        var dsdDataBytes = 0L
        var diinTitle: String? = null
        var diinArtist: String? = null
        var hasDiin = false
        var id3: FastTags? = null
        var hasId3 = false

        val chunkHdr = ByteArray(12)
        var pos = 16L
        var chunks = 0
        while (pos + 12L <= fileLen && ++chunks <= 4096) {
            raf.seek(pos)
            raf.readFully(chunkHdr)
            val id = String(chunkHdr, 0, 4, Charsets.ISO_8859_1)
            val size = TagIo.be64(chunkHdr, 4)
            val payloadStart = pos + 12L
            if (size < 0L || payloadStart + size > fileLen) break
            val nextPos = payloadStart + size + (size and 1L)

            when (id) {
                "PROP" -> if (size in 4L..65_536L) {
                    val buf = ByteArray(size.toInt())
                    raf.readFully(buf)
                    if (String(buf, 0, 4, Charsets.ISO_8859_1) == "SND ") {
                        var p = 4
                        while (p + 12 <= buf.size) {
                            val subId = String(buf, p, 4, Charsets.ISO_8859_1)
                            val subSz = TagIo.be64(buf, p + 4)
                            p += 12
                            if (subSz < 0L || p + subSz > buf.size) break
                            when (subId) {
                                "FS  " -> if (subSz >= 4L) {
                                    val sr = TagIo.be32(buf, p)
                                    if (sr > 0) sampleRateHz = sr
                                }
                                "CHNL" -> if (subSz >= 2L) {
                                    val ch = ((buf[p].toInt() and 0xFF) shl 8) or (buf[p + 1].toInt() and 0xFF)
                                    if (ch in 1..16) channels = ch
                                }
                            }
                            p += (subSz + (subSz and 1L)).toInt()
                        }
                    }
                }
                "DSD " -> dsdDataBytes = size
                "DIIN" -> if (size in 12L..65_536L) {
                    val buf = ByteArray(size.toInt())
                    raf.readFully(buf)
                    var p = 0
                    while (p + 12 <= buf.size) {
                        val subId = String(buf, p, 4, Charsets.ISO_8859_1)
                        val subSz = TagIo.be64(buf, p + 4)
                        p += 12
                        if (subSz < 0L || p + subSz > buf.size) break
                        if ((subId == "DITI" || subId == "DIAR") && subSz >= 4L) {
                            val strLen = TagIo.be32(buf, p)
                            if (strLen in 1..(subSz - 4L).toInt()) {
                                val text = String(buf, p + 4, strLen, Charsets.UTF_8).trimEnd('\u0000').trim()
                                if (text.isNotEmpty()) {
                                    hasDiin = true
                                    if (subId == "DITI") diinTitle = text else diinArtist = text
                                }
                            }
                        }
                        p += (subSz + (subSz and 1L)).toInt()
                    }
                }
                "ID3 ", "id3 " -> if (size in 10L..TagCodecLimits.MAX_METADATA_BYTES.toLong()) {
                    val raw = ByteArray(size.toInt())
                    raf.readFully(raw)
                    hasId3 = true
                    id3 = FastAudioTagReader.readId3v2(ByteArrayInputStream(raw))
                }
            }
            pos = nextPos
        }

        val durationMs = if (dsdDataBytes > 0L && sampleRateHz != null && channels != null && sampleRateHz!! > 0 && channels!! > 0) {
            ((dsdDataBytes * 8L) / channels!!) * 1_000L / sampleRateHz!!
        } else {
            null
        }
        val hasMeta = hasId3 || hasDiin
        if (!hasMeta && durationMs == null && sampleRateHz == null) return null
        FastTags(
            title = id3?.title ?: diinTitle,
            artist = id3?.artist ?: diinArtist,
            album = id3?.album,
            albumArtist = id3?.albumArtist,
            durationMs = durationMs,
            trackNumber = id3?.trackNumber,
            discNumber = id3?.discNumber,
            sampleRateHz = sampleRateHz,
            bitsPerSample = 1,
            channels = channels,
            genre = id3?.genre,
            year = id3?.year,
            replayGainTrackDb = id3?.replayGainTrackDb,
            replayGainAlbumDb = id3?.replayGainAlbumDb,
            replayGainTrackPeak = id3?.replayGainTrackPeak,
            replayGainAlbumPeak = id3?.replayGainAlbumPeak,
            hasMetadataBlock = hasMeta,
        )
    }

    fun readApeV2File(file: File): FastTags? = RandomAccessFile(file, "r").use { raf ->
        val fileLen = raf.length()
        if (fileLen < 32L) return null

        var tailEnd = fileLen
        if (tailEnd >= 128L) {
            val id3v1 = ByteArray(3)
            raf.seek(tailEnd - 128L)
            raf.readFully(id3v1)
            if (id3v1[0] == 'T'.code.toByte() && id3v1[1] == 'A'.code.toByte() && id3v1[2] == 'G'.code.toByte()) {
                tailEnd -= 128L
            }
        }
        if (tailEnd < 32L) return null

        val footer = ByteArray(32)
        raf.seek(tailEnd - 32L)
        raf.readFully(footer)
        for (i in APE_PREAMBLE.indices) if (footer[i] != APE_PREAMBLE[i]) return null

        val version = TagIo.le32(footer, 8)
        val tagSize = TagIo.le32(footer, 12).toLong() and 0xFFFFFFFFL
        val itemCount = TagIo.le32(footer, 16)
        if ((version != 1000 && version != 2000) || tagSize < 32L || tagSize > tailEnd ||
            tagSize > TagCodecLimits.MAX_METADATA_BYTES
        ) return null

        val itemsLen = (tagSize - 32L).toInt()
        val map = HashMap<String, String>()
        if (itemsLen > 0) {
            val buf = ByteArray(itemsLen)
            raf.seek(tailEnd - tagSize)
            raf.readFully(buf)
            var pos = 0
            for (i in 0 until itemCount.coerceIn(0, 4096)) {
                if (pos + 8 > buf.size) break
                val valLen = TagIo.le32(buf, pos)
                val flags = TagIo.le32(buf, pos + 4)
                pos += 8
                if (valLen < 0) break
                var keyEnd = pos
                while (keyEnd < buf.size && buf[keyEnd] != 0.toByte()) keyEnd++
                if (keyEnd >= buf.size) break
                val key = String(buf, pos, keyEnd - pos, Charsets.US_ASCII).uppercase(Locale.ROOT)
                pos = keyEnd + 1
                if (pos + valLen > buf.size) break
                val itemType = (flags ushr 1) and 0x03
                if (itemType == 0) { // UTF-8 text
                    val text = String(buf, pos, valLen, Charsets.UTF_8)
                        .substringBefore('\u0000')
                        .trim()
                    if (text.isNotEmpty() && key !in map) map[key] = text
                }
                pos += valLen
            }
        }

        FastTags(
            title = map["TITLE"],
            artist = map["ARTIST"],
            album = map["ALBUM"],
            albumArtist = map["ALBUM ARTIST"] ?: map["ALBUMARTIST"],
            trackNumber = FastAudioTagReader.parseNumber(map["TRACK"]),
            discNumber = FastAudioTagReader.parseNumber(map["DISC"]),
            genre = FastAudioTagReader.cleanId3Genre(map["GENRE"]),
            year = FastAudioTagReader.parseYear(map["YEAR"] ?: map["DATE"]),
            replayGainTrackDb = FastAudioTagReader.parseReplayGainDb(map["REPLAYGAIN_TRACK_GAIN"]),
            replayGainAlbumDb = FastAudioTagReader.parseReplayGainDb(map["REPLAYGAIN_ALBUM_GAIN"]),
            replayGainTrackPeak = FastAudioTagReader.parseReplayGainPeak(map["REPLAYGAIN_TRACK_PEAK"]),
            replayGainAlbumPeak = FastAudioTagReader.parseReplayGainPeak(map["REPLAYGAIN_ALBUM_PEAK"]),
            hasMetadataBlock = true,
        )
    }

    /** Multi-page Ogg Vorbis / Opus reader without 64 KB truncation on large embedded covers. */
    fun readOggFile(file: File): FastTags? = BufferedInputStream(FileInputStream(file), 32 * 1024).use { input ->
        fun readPagePayload(): Pair<ByteArray, ByteArray>? {
            val hdr = TagIo.readExact(input, 27) ?: return null
            if (hdr[0] != 'O'.code.toByte() || hdr[1] != 'g'.code.toByte() ||
                hdr[2] != 'g'.code.toByte() || hdr[3] != 'S'.code.toByte()
            ) return null
            val segCount = hdr[26].toInt() and 0xFF
            val segs = TagIo.readExact(input, segCount) ?: return null
            var total = 0
            for (s in segs) total += s.toInt() and 0xFF
            val payload = TagIo.readExact(input, total) ?: return null
            return segs to payload
        }

        val (_, page0) = readPagePayload() ?: return null
        var sampleRateHz: Int? = null
        var channels: Int? = null
        val isOpus = startsWith(page0, OPUS_HEAD)
        val isVorbis = !isOpus && startsWith(page0, VORBIS_ID)
        if (!isOpus && !isVorbis) return null

        if (isOpus && page0.size >= 16) {
            val ch = page0[9].toInt() and 0xFF
            if (ch in 1..16) channels = ch
            sampleRateHz = 48_000
        } else if (isVorbis && page0.size >= 16) {
            val ch = page0[11].toInt() and 0xFF
            val sr = TagIo.le32(page0, 12)
            if (ch in 1..16) channels = ch
            if (sr in 8_000..768_000) sampleRateHz = sr
        }

        // Assemble complete comment packet (packet #1) across any number of Ogg pages.
        val pktOut = ByteArrayOutputStream()
        var done = false
        var pagesRead = 0
        while (!done && ++pagesRead <= 512) {
            val (segs, payload) = readPagePayload() ?: break
            var off = 0
            for (s in segs) {
                val len = s.toInt() and 0xFF
                if (off + len > payload.size) return null
                if (pktOut.size() + len > TagCodecLimits.MAX_METADATA_BYTES) return null
                if (len > 0) pktOut.write(payload, off, len)
                off += len
                if (len < 255) {
                    done = true
                    break
                }
            }
        }
        val packet = pktOut.toByteArray()
        val commentOffset = when {
            isOpus && startsWith(packet, OPUS_TAGS) -> OPUS_TAGS.size
            isVorbis && startsWith(packet, VORBIS_COMMENT) -> VORBIS_COMMENT.size
            else -> -1
        }
        val hasComments = commentOffset >= 0 && commentOffset + 8 <= packet.size
        val comments = if (hasComments) {
            FastAudioTagReader.parseVorbisComment(packet.copyOfRange(commentOffset, packet.size))
        } else {
            emptyMap()
        }
        if (!hasComments && sampleRateHz == null) return null

        val r128Track = comments["R128_TRACK_GAIN"]?.trim()?.toIntOrNull()?.let { it / 256.0f + 5.0f }
        val r128Album = comments["R128_ALBUM_GAIN"]?.trim()?.toIntOrNull()?.let { it / 256.0f + 5.0f }
        FastTags(
            title = comments["TITLE"],
            artist = comments["ARTIST"],
            album = comments["ALBUM"],
            albumArtist = comments["ALBUMARTIST"] ?: comments["ALBUM ARTIST"],
            trackNumber = FastAudioTagReader.parseNumber(comments["TRACKNUMBER"]),
            discNumber = FastAudioTagReader.parseNumber(comments["DISCNUMBER"]),
            sampleRateHz = sampleRateHz,
            channels = channels,
            genre = comments["GENRE"],
            year = FastAudioTagReader.parseYear(comments["DATE"] ?: comments["YEAR"] ?: comments["ORIGINALDATE"]),
            replayGainTrackDb = FastAudioTagReader.parseReplayGainDb(comments["REPLAYGAIN_TRACK_GAIN"]) ?: r128Track,
            replayGainAlbumDb = FastAudioTagReader.parseReplayGainDb(comments["REPLAYGAIN_ALBUM_GAIN"]) ?: r128Album,
            replayGainTrackPeak = FastAudioTagReader.parseReplayGainPeak(comments["REPLAYGAIN_TRACK_PEAK"]),
            replayGainAlbumPeak = FastAudioTagReader.parseReplayGainPeak(comments["REPLAYGAIN_ALBUM_PEAK"]),
            hasMetadataBlock = hasComments,
        )
    }

    fun readWebmFile(file: File): FastTags? = RandomAccessFile(file, "r").use { raf ->
        val fileLen = raf.length()
        if (fileLen < 16L) return null

        fun readElemId(limit: Long): Long? {
            if (raf.filePointer >= limit) return null
            val first = raf.read()
            if (first < 0) return null
            var w = 1
            var mask = 0x80
            while (mask != 0 && (first and mask) == 0) { mask = mask shr 1; w++ }
            if (mask == 0 || w > 4 || raf.filePointer + (w - 1) > limit) return null
            var v = first.toLong()
            for (i in 1 until w) {
                val b = raf.read()
                if (b < 0) return null
                v = (v shl 8) or (b.toLong() and 0xFF)
            }
            return v
        }

        fun readSize(limit: Long): Long? {
            if (raf.filePointer >= limit) return null
            val first = raf.read()
            if (first < 0) return null
            var w = 1
            var mask = 0x80
            while (mask != 0 && (first and mask) == 0) { mask = mask shr 1; w++ }
            if (mask == 0 || w > 8 || raf.filePointer + (w - 1) > limit) return null
            var v = (first and (mask - 1)).toLong()
            for (i in 1 until w) {
                val b = raf.read()
                if (b < 0) return null
                v = (v shl 8) or (b.toLong() and 0xFF)
            }
            val maxVal = (1L shl (7 * w)) - 1L
            return if (v == maxVal) -1L else v
        }

        if (readElemId(fileLen) != 0x1A45DFA3L) return null
        val ebmlSz = readSize(fileLen) ?: return null
        if (ebmlSz < 0L) return null
        val segPos = raf.filePointer + ebmlSz
        if (segPos + 5L > fileLen) return null
        raf.seek(segPos)
        if (readElemId(fileLen) != 0x18538067L) return null
        val segSz = readSize(fileLen) ?: return null
        val segEnd = if (segSz < 0L) fileLen else minOf(fileLen, raf.filePointer + segSz)

        val map = HashMap<String, String>()
        var hasTagsElem = false
        var pos = raf.filePointer
        var elems = 0
        while (pos < segEnd && ++elems <= 65_536) {
            raf.seek(pos)
            val id = readElemId(segEnd) ?: break
            val sz = readSize(segEnd) ?: break
            if (sz < 0L) break
            val next = raf.filePointer + sz
            if (next > segEnd) break
            if (id == 0x1254C367L && sz <= TagCodecLimits.MAX_METADATA_BYTES) {
                hasTagsElem = true
                val buf = ByteArray(sz.toInt())
                raf.readFully(buf)
                parseMatroskaTags(buf, map)
            }
            pos = next
        }

        if (!hasTagsElem) return null
        FastTags(
            title = map["TITLE"],
            artist = map["ARTIST"],
            album = map["ALBUM"],
            albumArtist = map["ALBUM_ARTIST"] ?: map["ALBUMARTIST"],
            trackNumber = FastAudioTagReader.parseNumber(map["PART_NUMBER"] ?: map["TRACK"]),
            discNumber = FastAudioTagReader.parseNumber(map["DISCNUMBER"] ?: map["DISC"]),
            genre = map["GENRE"],
            year = FastAudioTagReader.parseYear(map["DATE_RELEASED"] ?: map["DATE"] ?: map["YEAR"]),
            replayGainTrackDb = FastAudioTagReader.parseReplayGainDb(map["REPLAYGAIN_TRACK_GAIN"]),
            replayGainAlbumDb = FastAudioTagReader.parseReplayGainDb(map["REPLAYGAIN_ALBUM_GAIN"]),
            replayGainTrackPeak = FastAudioTagReader.parseReplayGainPeak(map["REPLAYGAIN_TRACK_PEAK"]),
            replayGainAlbumPeak = FastAudioTagReader.parseReplayGainPeak(map["REPLAYGAIN_ALBUM_PEAK"]),
            hasMetadataBlock = true,
        )
    }

    private fun parseMatroskaTags(buf: ByteArray, out: MutableMap<String, String>) {
        fun readId(off: Int): Pair<Long, Int>? {
            if (off >= buf.size) return null
            val first = buf[off].toInt() and 0xFF
            var w = 1
            var mask = 0x80
            while (mask != 0 && (first and mask) == 0) { mask = mask shr 1; w++ }
            if (mask == 0 || w > 4 || off + w > buf.size) return null
            var v = first.toLong()
            for (i in 1 until w) v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
            return v to w
        }
        fun readSz(off: Int): Pair<Long, Int>? {
            if (off >= buf.size) return null
            val first = buf[off].toInt() and 0xFF
            var w = 1
            var mask = 0x80
            while (mask != 0 && (first and mask) == 0) { mask = mask shr 1; w++ }
            if (mask == 0 || w > 8 || off + w > buf.size) return null
            var v = (first and (mask - 1)).toLong()
            for (i in 1 until w) v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
            return v to w
        }

        fun walk(start: Int, end: Int, depth: Int) {
            if (depth > 4) return
            var p = start
            while (p < end) {
                val (id, iw) = readId(p) ?: break
                p += iw
                val (sz, sw) = readSz(p) ?: break
                p += sw
                if (sz < 0L || p + sz > end) break
                val childEnd = p + sz.toInt()
                when (id) {
                    0x7373L -> walk(p, childEnd, depth + 1) // Tag
                    0x67C8L -> { // SimpleTag
                        var sp = p
                        var name: String? = null
                        var value: String? = null
                        while (sp < childEnd) {
                            val (sid, siw) = readId(sp) ?: break
                            sp += siw
                            val (ssz, ssw) = readSz(sp) ?: break
                            sp += ssw
                            if (ssz < 0L || sp + ssz > childEnd) break
                            val se = sp + ssz.toInt()
                            when (sid) {
                                0x45A3L -> name = String(buf, sp, ssz.toInt(), Charsets.UTF_8).uppercase(Locale.ROOT)
                                0x4487L -> value = String(buf, sp, ssz.toInt(), Charsets.UTF_8).trim()
                            }
                            sp = se
                        }
                        if (!name.isNullOrBlank() && !value.isNullOrEmpty()) {
                            out[name] = value
                        }
                    }
                }
                p = childEnd
            }
        }
        walk(0, buf.size, 0)
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) if (data[i] != prefix[i]) return false
        return true
    }
}
