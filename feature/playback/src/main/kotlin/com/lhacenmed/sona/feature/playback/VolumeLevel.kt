package com.lhacenmed.sona.feature.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.lhacenmed.sona.core.datastore.VolumeLevelling
import kotlin.math.pow

/** A song's ReplayGain, in decibels, as its tags give it - null where a tag is missing. */
internal data class ReplayGain(val trackDb: Float?, val albumDb: Float?) {
    companion object {
        val NONE = ReplayGain(null, null)
    }
}

/** The ReplayGain of the audio [this] plays, read from the selected audio track's tags - [ReplayGain.NONE] without any. */
@OptIn(UnstableApi::class)
internal fun Tracks.replayGain(): ReplayGain {
    val group = groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return ReplayGain.NONE
    val format = (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) ?: return ReplayGain.NONE
    return format.metadata.replayGain()
}

/**
 * The ReplayGain [this] holds: ID3's TXXX frames (MP3), Vorbis comments (FLAC, Ogg, Opus) and iTunes' freeform atoms (M4A), the
 * tags Auxio reads. Opus's own R128 gains are a Q7.8 number against -23 LUFS, ReplayGain's against -18, hence the 5 dB more.
 */
@OptIn(UnstableApi::class)
internal fun Metadata?.replayGain(): ReplayGain {
    if (this == null) return ReplayGain.NONE
    var track: Float? = null
    var album: Float? = null
    for (index in 0 until length()) {
        val (key, value) = when (val entry = get(index)) {
            is TextInformationFrame -> (entry.description ?: continue) to (entry.values.firstOrNull() ?: continue)
            is VorbisComment -> entry.key to entry.value
            is InternalFrame -> entry.description to entry.text
            else -> continue
        }
        when (key.uppercase()) {
            "REPLAYGAIN_TRACK_GAIN" -> track = track ?: value.decibels()
            "REPLAYGAIN_ALBUM_GAIN" -> album = album ?: value.decibels()
            "R128_TRACK_GAIN" -> track = track ?: value.trim().toIntOrNull()?.let { it / 256f + 5f }
            "R128_ALBUM_GAIN" -> album = album ?: value.trim().toIntOrNull()?.let { it / 256f + 5f }
        }
    }
    return ReplayGain(track, album)
}

/** "-6.54 dB" as -6.54 - and "+2,1 dB", as some taggers write it, as 2.1. */
private fun String.decibels(): Float? =
    Regex("""[-+]?\d+(?:[.,]\d+)?""").find(this)?.value?.replace(',', '.')?.toFloatOrNull()

/**
 * The player volume that levels a song of [gain] as [levelling] asks, [preAmpDb] added - its album's gain where [playsAlbum].
 * A song with no tag that applies plays as it is. The player cannot play louder than its file, so a song the tags would
 * raise plays at full volume instead.
 */
internal fun levelledVolume(gain: ReplayGain, levelling: VolumeLevelling, preAmpDb: Int, playsAlbum: Boolean): Float {
    val db = when (levelling) {
        VolumeLevelling.OFF -> null
        VolumeLevelling.TRACK -> gain.trackDb ?: gain.albumDb
        VolumeLevelling.ALBUM -> gain.albumDb ?: gain.trackDb
        VolumeLevelling.AUTO -> (if (playsAlbum) gain.albumDb else null) ?: gain.trackDb
    } ?: return 1f
    return 10f.pow((db + preAmpDb) / 20f).coerceIn(0f, 1f)
}
