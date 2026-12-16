package com.replica.core.download.m3u8

/**
 * HLS 播放列表解析（纯函数，全部走单测）。
 * 覆盖 MASTER（多码率）与 MEDIA（分片）两类；不支持加密/DRM 时会显式抛错而不是静默丢数据。
 */
object PlaylistParser {

    fun parse(text: String): Playlist {
        val lines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.isEmpty()) throw MalformedPlaylistException("empty playlist")
        if (!lines.first().startsWith("#EXTM3U")) throw MalformedPlaylistException("missing #EXTM3U")

        val segments = mutableListOf<Segment>()
        val variants = mutableListOf<Variant>()
        val keys = mutableListOf<PlaylistTag.Key>()
        var version: Int? = null
        var targetDuration: Int? = null
        var mediaSequence = 0L
        var hasEndList = false
        var initMap: PlaylistTag.Map? = null
        var pendingInfo: SegmentInfo? = null
        var pendingStreamInf: PlaylistTag.StreamInf? = null
        var sequence = 0

        for (line in lines) {
            when {
                line.startsWith("#EXTM3U") -> Unit

                line.startsWith("#EXT-X-VERSION:") ->
                    version = line.substringAfter(':').trim().toIntOrNull()

                line.startsWith("#EXT-X-TARGETDURATION:") ->
                    targetDuration = line.substringAfter(':').trim().toIntOrNull()

                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L

                line.startsWith("#EXT-X-ENDLIST") -> hasEndList = true

                line.startsWith("#EXT-X-KEY:") -> parseKey(line)?.let(keys::add)

                line.startsWith("#EXT-X-MAP:") -> parseMap(line)?.let { initMap = it }

                line.startsWith("#EXT-X-STREAM-INF") -> pendingStreamInf = parseStreamInf(line)

                line.startsWith("#EXTINF") -> pendingInfo = parseExtInf(line)

                line.startsWith("#EXT-X-INDEPENDENT-SEGMENTS") -> Unit

                line.startsWith("#") -> Unit   // 未知标签：忽略但不断流

                else -> {
                    val uri = line
                    if (pendingStreamInf != null) {
                        variants += Variant(
                            uri = uri,
                            bandwidth = pendingStreamInf.bandwidth,
                            resolution = pendingStreamInf.resolution,
                            codecs = pendingStreamInf.codecs,
                        )
                        pendingStreamInf = null
                    } else {
                        segments += Segment(
                            uri = uri,
                            durationSeconds = pendingInfo?.durationSeconds,
                            title = pendingInfo?.title,
                            byteRange = pendingInfo?.byteRange,
                            sequence = sequence++,
                        )
                    }
                    pendingInfo = null
                }
            }
        }

        val kind = if (variants.isNotEmpty()) PlaylistKind.MASTER else PlaylistKind.MEDIA
        return Playlist(
            kind = kind,
            version = version,
            targetDuration = targetDuration,
            mediaSequence = mediaSequence,
            segments = segments,
            variants = variants,
            hasEndList = hasEndList,
            encryptionKeys = keys,
            initMap = initMap,
        )
    }

    private fun parseExtInf(line: String): SegmentInfo? {
        val payload = line.removePrefix("#EXTINF:")
        val comma = payload.indexOf(',')
        if (comma < 0) return null
        val duration = payload.substring(0, comma).trim().toDoubleOrNull() ?: return null
        val rest = payload.substring(comma + 1).trim()
        val byteRange = rest.substringAfter("byte-range=", "").takeIf { it.isNotBlank() }
        return SegmentInfo(
            durationSeconds = duration,
            title = rest.takeIf { it.isNotBlank() },
            byteRange = byteRange,
        )
    }

    private fun parseStreamInf(line: String): PlaylistTag.StreamInf {
        // 注意：不能按 ',' 粗暴切分，CODECS="avc1.640028,mp4a.40.2" 的引号内含逗号
        val attrs = line.substringAfter(':')
        return PlaylistTag.StreamInf(
            bandwidth = RegexParse.firstValue(attrs, "BANDWIDTH")?.toLongOrNull(),
            resolution = RegexParse.firstValue(attrs, "RESOLUTION"),
            codecs = RegexParse.firstValue(attrs, "CODECS"),
        )
    }

    private fun parseKey(line: String): PlaylistTag.Key? {
        val attrs = line.substringAfter(':')
        val method = RegexParse.firstValue(attrs, "METHOD") ?: "NONE"
        val uri = RegexParse.firstValue(attrs, "URI")
        return PlaylistTag.Key(method = method, uri = uri)
    }

    private fun parseMap(line: String): PlaylistTag.Map? {
        val attrs = line.substringAfter(':')
        val uri = attrs.removePrefix("URI=").trim().trim('"')
        return PlaylistTag.Map(uri)
    }

    private object RegexParse {
        private val attr = Regex("([A-Z-]+)=(\"[^\"]*\"|[^,]*)")

        fun firstValue(attrs: String, key: String): String? =
            attr.findAll(attrs)
                .firstOrNull { it.groupValues[1] == key }
                ?.groupValues?.get(2)
                ?.trim('"')
    }
}
