package com.replica.core.download.m3u8

/** M3U8（HLS）标签，只覆盖复刻所需的子集。 */
sealed interface PlaylistTag {
    data class Url(val uri: String, val info: SegmentInfo?) : PlaylistTag
    data class Uri(val uri: String) : PlaylistTag
    data class Version(val version: Int) : PlaylistTag
    data class TargetDuration(val seconds: Int) : PlaylistTag
    data class MediaSequence(val sequence: Long) : PlaylistTag
    data class StreamInf(
        val bandwidth: Long?,
        val resolution: String?,
        val codecs: String?,
    ) : PlaylistTag
    data class Key(val method: String, val uri: String?) : PlaylistTag
    data class Map(val uri: String) : PlaylistTag
    data class EndList(val present: Boolean) : PlaylistTag
    data object Unknown : PlaylistTag
}

data class SegmentInfo(
    val durationSeconds: Double?,
    val title: String?,
    val byteRange: String?,
)

enum class PlaylistKind { MASTER, MEDIA }

data class Playlist(
    val kind: PlaylistKind,
    val version: Int? = null,
    val targetDuration: Int? = null,
    val mediaSequence: Long = 0,
    val segments: List<Segment> = emptyList(),
    val variants: List<Variant> = emptyList(),
    val hasEndList: Boolean = true,
    val encryptionKeys: List<PlaylistTag.Key> = emptyList(),
    val initMap: PlaylistTag.Map? = null,
)

data class Segment(
    val uri: String,
    val durationSeconds: Double?,
    val title: String? = null,
    val byteRange: String? = null,
    val sequence: Int = 0,
)

data class Variant(
    val uri: String,
    val bandwidth: Long?,
    val resolution: String?,
    val codecs: String?,
)

class MalformedPlaylistException(message: String) : IllegalArgumentException(message)
