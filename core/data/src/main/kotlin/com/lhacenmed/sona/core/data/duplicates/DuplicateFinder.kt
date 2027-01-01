package com.lhacenmed.sona.core.data.duplicates

import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.fingerprint.MediaFingerprints
import com.lhacenmed.sona.core.data.itemsOrNull
import com.lhacenmed.sona.core.database.dao.CleanUpDao
import com.lhacenmed.sona.core.database.dao.TrackDao
import com.lhacenmed.sona.core.database.entity.DifferentTracksEntity
import com.lhacenmed.sona.core.database.entity.SoundPrintEntity
import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.Track
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The least sure two tracks must be one for them to be offered. */
private const val LEAST_MATCH_PERCENT = 80

/** The surest two silent videos are one: their pictures alone say so, and two recordings of one screen can look much alike. */
private const val MOST_SURE_BY_PICTURE = 90

/** SQLite's limit of what one query may be given is above this everywhere. */
private const val PATHS_PER_QUERY = 900

/** The longest one file may take. One Android's decoder never answers about would otherwise hold up every other. */
private const val LONGEST_LOOK_MS = 30_000L

/** How many files are listened to before the time the rest will take is told: the first few say little of it. */
private const val LISTENED_BEFORE_ESTIMATE = 12

/** How many of the last files it is told by: how fast they go changes with whatever else the phone is doing. */
private const val LISTENED_FOR_ESTIMATE = 50

/** What a search for copies is doing. */
enum class CopySearchStep {
    /** Comparing files of one size, byte for byte. */
    SAME_FILES,

    /** Listening to files, and comparing each with those before it. */
    LISTENING,

    /** Stopped before its end: started again, it goes on from there. */
    STOPPED,
    DONE,
}

/**
 * A search for copies, and what it found so far: of [total] files to listen to, [done] are - [current] being one listened to now -
 * and [unreadCount] of those could not be. [secondsLeft] is null until it can be told.
 */
data class CopySearch(
    val groups: List<CopyGroup> = emptyList(),
    val step: CopySearchStep = CopySearchStep.SAME_FILES,
    val done: Int = 0,
    val total: Int = 0,
    val current: Track? = null,
    val unreadCount: Int = 0,
    val secondsLeft: Int? = null,
) {
    val isLooking: Boolean get() = step == CopySearchStep.SAME_FILES || step == CopySearchStep.LISTENING
}

/**
 * Finds the songs and videos kept more than once: the same file twice, by its bytes, and the same recording in another format,
 * quality or name, by what it sounds like - and, a video, looks like - never by names alone. Files are only listened to where
 * another is about as long, a few at a time, and each once: what was heard is kept until the file changes.
 *
 * Each file is listened to and compared with those before it in one go, so what is found shows at once, and a search that has been
 * through every file is over. It runs on the application's own time, and from where it was the next time.
 */
@Singleton
class DuplicateFinder @Inject constructor(
    private val repository: LibraryRepository,
    private val fingerprints: MediaFingerprints,
    private val cleanUpDao: CleanUpDao,
    private val trackDao: TrackDao,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val found = MutableStateFlow(CopySearch())
    private var searching: Job? = null

    /** Files listened to at once: all the processors but two, left to the app. Much of listening is waiting for the decoder. */
    private val listenerCount = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6)

    /** The tracks the user told apart, by their ids, the lower first. */
    private val different: MutableSet<Pair<Long, Long>> = ConcurrentHashMap.newKeySet()

    /** What the last search found alike, shown until this one has been through it all. */
    private var lastLikenesses = emptyList<Likeness>()

    /** What the last search to end went through: each track's id and size. */
    private var seen = emptySet<Pair<Long, Long>>()

    /** What is found, less the tracks gone from the library since. */
    val search: Flow<CopySearch> = combine(found, repository.tracksById) { search, library ->
        search.copy(
            groups = search.groups.mapNotNull { group ->
                group.copy(tracks = group.tracks.mapNotNull { library[it.id] }).takeIf { it.tracks.size > 1 }
            },
        )
    }

    /** What is found, without the library's own changes: what a notification says of it. */
    val progress: StateFlow<CopySearch> = found.asStateFlow()

    /** Looks again - what has not changed since the last time costs nothing - unless it is looking already. */
    @Synchronized
    fun start() {
        if (searching?.isActive == true) return
        val stopped = searching
        val last = found.value
        found.update { CopySearch(it.groups) }
        searching = scope.launch(Dispatchers.Default) {
            try {
                // One just stopped still says so as it ends.
                stopped?.join()
                if (last.step == CopySearchStep.DONE && isAllSeen()) {
                    found.update { last.copy(groups = it.groups) }
                    return@launch
                }
                do {
                    found.update { CopySearch(it.groups) }
                    seen = look()
                    // Added to the library meanwhile, as by a scan still running: looked through as well, the rest known by now.
                } while (!isAllSeen())
                found.update { it.copy(step = CopySearchStep.DONE) }
            } finally {
                setStopped(coroutineContext.job)
            }
        }
    }

    /** Says [search] is over before its end, where it is - and no other has started since. */
    @Synchronized
    private fun setStopped(search: Job) {
        if (searching == search) found.update { if (it.isLooking) it.copy(step = CopySearchStep.STOPPED, current = null, secondsLeft = null) else it }
    }

    /** Stops looking, what was heard and found so far kept. */
    @Synchronized
    fun stop() {
        searching?.cancel()
    }

    /** Never offers [tracks] as copies of each other again. */
    suspend fun setDifferent(tracks: List<Track>) {
        val ids = tracks.map { it.id }.sorted()
        val pairs = ids.flatMapIndexed { index, first -> ids.drop(index + 1).map { first to it } }
        different += pairs
        cleanUpDao.insertDifferent(pairs.map { (first, second) -> DifferentTracksEntity(first, second) })
        found.update { search -> search.copy(groups = search.groups.filterNot { group -> group.tracks.all { it.id in ids } }) }
    }

    private fun mayBeOne(a: Long, b: Long) = different.isEmpty() || (minOf(a, b) to maxOf(a, b)) !in different

    private suspend fun libraryNow(): List<Track> = listOf(repository.tracks, repository.videos).flatMap { list -> list.mapNotNull { it.itemsOrNull }.first() }

    /** Whether the library holds nothing new, or changed, since it was last gone through. */
    private suspend fun isAllSeen(): Boolean = libraryNow().all { it.id to it.sizeBytes in seen }

    /** Goes through the library as it is now, telling what it holds - see [seen]. */
    private suspend fun look(): Set<Pair<Long, Long>> {
        val songs = repository.tracks.mapNotNull { it.itemsOrNull }.first()
        val videos = repository.videos.mapNotNull { it.itemsOrNull }.first()
        val use = CopyUse(trackDao.observeIdsInPlaylists().first().toHashSet(), repository.playCounts.first())
        cleanUpDao.differentTracks().mapTo(different) { it.firstId to it.secondId }

        val exact = listOf(songs, videos).flatMap { exactCopiesIn(it, use) }
        // One of each group of exact copies stands for it: the rest go with them.
        val spoken = exact.flatMapTo(HashSet()) { group -> group.tracks.drop(1).map { it.id } }
        val lineups = listOf(
            Lineup(songs.filterNot { it.id in spoken }, MAX_LENGTH_DIFFERENCE_MS) { a, b -> mayBeOne(a.id, b.id) },
            Lineup(videos.filterNot { it.id in spoken }, MAX_VIDEO_LENGTH_DIFFERENCE_MS) { a, b -> mayBeOne(a.id, b.id) },
        )

        fun groupsWith(likenesses: List<Likeness>) = exact.filter { it.isStillOne() } +
            groupsOf(songs + videos, likenesses.filter { mayBeOne(it.first, it.second) }, use).sortedByDescending { it.matchPercent }

        found.update { it.copy(groups = groupsWith(lastLikenesses), step = CopySearchStep.LISTENING) }
        val likenesses = likenessesIn(lineups) { sofar -> found.update { it.copy(groups = groupsWith(lastLikenesses + sofar)) } }
        lastLikenesses = likenesses
        found.update { it.copy(groups = groupsWith(likenesses), current = null, secondsLeft = null) }
        return (songs + videos).mapTo(HashSet()) { it.id to it.sizeBytes }
    }

    private fun CopyGroup.isStillOne() = tracks.any { a -> tracks.any { b -> a.id != b.id && mayBeOne(a.id, b.id) } }

    private suspend fun exactCopiesIn(tracks: List<Track>, use: CopyUse): List<CopyGroup> =
        tracks.filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }.values.filter { it.size > 1 }
            .flatMap { sameSize -> sameSize.mapNotNull { track -> fingerprints.of(track.path)?.let { it to track } }.groupBy({ it.first }, { it.second }).values }
            .filter { it.size > 1 }
            .map { CopyGroup(it.bestFirst(use), CopyGroup.EXACT_MATCH_PERCENT) }
            .filter { it.isStillOne() }

    /**
     * The pairs of [lineups] found alike, told to [onFound] as they are. Each file is listened to, then compared with those near it
     * in length listened to before: whichever of two comes last finds the other. Those heard another time come first, so what is
     * left is what takes time.
     */
    private suspend fun likenessesIn(lineups: List<Lineup>, onFound: (List<Likeness>) -> Unit): List<Likeness> {
        val places = lineups.flatMap { lineup -> lineup.placesWithOthers().map { lineup to it } }
        val kept = places.map { (lineup, index) -> lineup.byLength[index].path }.chunked(PATHS_PER_QUERY)
            .flatMap { cleanUpDao.soundPrints(it) }.associateBy { it.path }
        val (known, unknown) = places.partition { (lineup, index) -> lineup.byLength[index].let { kept[it.path]?.signature == signatureOf(it.path) } }
        found.update { it.copy(total = places.size) }

        val finding = Any()
        // All of these only within [finding].
        val sounds = HashMap<Long, List<SoundPrint>>()
        val likenesses = mutableListOf<Likeness>()
        val checked = LinkedHashSet<Track>()

        suspend fun check(lineup: Lineup, index: Int) {
            val track = lineup.byLength[index]
            val sound = soundsOf(track, kept[track.path], partCount = 1)?.take(1) ?: return found.update { it.copy(unreadCount = it.unreadCount + 1) }
            // In one step, so that of two heard at once exactly one finds the other.
            val others = synchronized(finding) {
                sounds[track.id] = sound
                lineup.othersAround(index).mapNotNull { other -> sounds[other.id]?.let { other to it } }.toList()
            }
            for ((other, otherSound) in others) {
                currentCoroutineContext().ensureActive()
                val percent = if (mayBeAlike(track, sound, otherSound)) percentOf(track, other) else null
                if (percent == null || percent < LEAST_MATCH_PERCENT) continue
                synchronized(finding) {
                    likenesses += Likeness(track.id, other.id, percent)
                    onFound(likenesses.toList())
                }
            }
        }

        suspend fun checkEach(places: List<Pair<Lineup, Int>>, isListening: Boolean) {
            var checkedCount = 0
            val lastChecked = ArrayDeque<TimeMark>()
            places.forEachAtOnce { (lineup, index) ->
                val track = lineup.byLength[index]
                synchronized(finding) {
                    checked += track
                    found.update { it.copy(current = track) }
                }
                check(lineup, index)
                synchronized(finding) {
                    checked -= track
                    checkedCount++
                    lastChecked += TimeSource.Monotonic.markNow()
                    if (lastChecked.size > LISTENED_FOR_ESTIMATE) lastChecked.removeFirst()
                    val secondsLeft = if (isListening && checkedCount >= LISTENED_BEFORE_ESTIMATE) {
                        (lastChecked.first().elapsedNow() / (lastChecked.size - 1) * (places.size - checkedCount)).inWholeSeconds.toInt()
                    } else {
                        null
                    }
                    // One that takes long is told once the others are done: it is what is waited for.
                    found.update { it.copy(done = it.done + 1, current = checked.lastOrNull(), secondsLeft = secondsLeft) }
                }
            }
        }

        checkEach(known, isListening = false)
        checkEach(unknown, isListening = true)
        return likenesses
    }

    /** Has each of these files gone through by [check], a few at a time. */
    private suspend fun <T> List<T>.forEachAtOnce(check: suspend (T) -> Unit) = coroutineScope {
        val next = AtomicInteger()
        repeat(listenerCount) {
            launch {
                while (true) check(getOrNull(next.getAndIncrement()) ?: break)
            }
        }
    }

    /** Two silent videos are left to their pictures. */
    private fun mayBeAlike(track: Track, soundOfA: List<SoundPrint>, soundOfB: List<SoundPrint>): Boolean =
        differenceBetween(soundOfA, soundOfB)?.let { matchPercentOf(it) >= LEAST_MATCH_PERCENT } ?: (track.isVideo && soundOfA.isEmpty() && soundOfB.isEmpty())

    /**
     * What the first [partCount] parts of [track] sound like: as [kept], where the file has not changed, the rest listened to now.
     * None for one without sound, null for one that could not be read, which is tried again the next time.
     */
    private suspend fun soundsOf(track: Track, kept: SoundPrintEntity?, partCount: Int): List<SoundPrint>? {
        val signature = signatureOf(track.path)
        val current = kept?.takeIf { it.signature == signature }
        val heard = current?.let { soundsIn(it.sound) }
        // One with no sound is not listened to for more of it.
        if (heard?.isEmpty() == true) return heard
        val parts = partsOf(track.durationMs).take(partCount).drop(heard.orEmpty().size)
        if (parts.isEmpty()) return heard.orEmpty()
        val more = withinLimit { isWanted -> listenTo(track.path, parts, isWanted) } ?: return null
        // Silent in a part of it, it can be told from no other that is.
        val sounds = if (more.isEmpty()) emptyList() else heard.orEmpty() + more
        cleanUpDao.upsert(SoundPrintEntity(track.path, signature, sounds.toBytes(), current?.picture))
        return sounds
    }

    /**
     * What [look] finds of a file, or null where it takes longer than [LONGEST_LOOK_MS]. It is then left behind rather than waited
     * for: a call into Android's decoder that never returns cannot be stopped, only asked to by `isWanted`.
     */
    private suspend fun <T> withinLimit(look: (isWanted: () -> Boolean) -> T): T? {
        val looking = scope.async(ioDispatcher) { look { isActive } }
        return try {
            withTimeoutOrNull(LONGEST_LOOK_MS.milliseconds) { looking.await() }
        } finally {
            looking.cancel()
        }
    }

    /** How sure it is that [a] and [b], alike in their first part, are one - null where nothing says. A video must look the same too: songs have many. */
    private suspend fun percentOf(a: Track, b: Track): Int? {
        val soundOfA = wholeSoundOf(a) ?: return null
        val soundOfB = wholeSoundOf(b) ?: return null
        val sound = differenceBetween(soundOfA, soundOfB)?.let(::matchPercentOf)
        if (!a.isVideo) return sound
        if (sound == null && (soundOfA.isNotEmpty() || soundOfB.isNotEmpty())) return null
        val picture = pictureOf(a).differenceFrom(pictureOf(b))?.let(::matchPercentOf) ?: return null
        return minOf(sound ?: MOST_SURE_BY_PICTURE, picture)
    }

    private suspend fun wholeSoundOf(track: Track): List<SoundPrint>? =
        soundsOf(track, cleanUpDao.soundPrints(listOf(track.path)).firstOrNull(), partCount = Int.MAX_VALUE)

    private suspend fun pictureOf(track: Track): PicturePrint {
        val kept = cleanUpDao.soundPrints(listOf(track.path)).firstOrNull() ?: return PicturePrint(LongArray(0))
        kept.picture?.let { return PicturePrint.of(it) }
        // None, where it takes too long, and kept so: it would be looked at again for every video as long as it.
        return (withinLimit { isWanted -> lookAt(track.path, track.durationMs, isWanted) } ?: PicturePrint(LongArray(0)))
            .also { cleanUpDao.upsert(SoundPrintEntity(kept.path, kept.signature, kept.sound, it.toBytes())) }
    }
}

/** [tracks] by length, each beside the others up to [maxDifferenceMs] longer that may be one with it: none the user told apart. */
internal class Lineup(tracks: List<Track>, private val maxDifferenceMs: Long, private val mayBeOne: (Track, Track) -> Boolean) {
    val byLength: List<Track> = tracks.filter { it.durationMs > 0 }.sortedBy { it.durationMs }
    private val versions = byLength.map { it.versionWords() }

    /** Those before and after the one at [index] it may be one with. Asked for as they are needed: a large library has millions. */
    fun othersAround(index: Int): Sequence<Track> =
        ((index - 1 downTo 0).asSequence().takeWhile { isNear(index, it) } + (index + 1..byLength.lastIndex).asSequence().takeWhile { isNear(index, it) })
            .filter { mayBeOneVersion(byLength[index], versions[index], byLength[it], versions[it]) && mayBeOne(byLength[index], byLength[it]) }
            .map(byLength::get)

    private fun isNear(index: Int, other: Int) = abs(byLength[other].durationMs - byLength[index].durationMs) <= maxDifferenceMs

    /** Where in [byLength] the tracks with any other they may be one with are: the rest are never listened to. */
    fun placesWithOthers(): List<Int> = byLength.indices.filter { othersAround(it).any() }
}

/** What changes whenever the file at [path] does. */
private fun signatureOf(path: String): Long = File(path).let { it.lastModified() * 31 + it.length() }

/** How much two files differ in sound: the most of the places both are listened to at, as one song must be the same all along. */
internal fun differenceBetween(a: List<SoundPrint>, b: List<SoundPrint>): Float? = when {
    a.isEmpty() || b.isEmpty() -> null
    a.size == b.size -> a.zip(b) { first, second -> first.differenceFrom(second) }.max()
    // One just short enough to be listened to once, the other just not.
    else -> a.minOf { first -> b.minOf { second -> first.differenceFrom(second) } }
}

/** The prints of one file in one piece, each after how long it is. */
internal fun List<SoundPrint>.toBytes(): ByteArray {
    val parts = map(SoundPrint::toBytes)
    return ByteBuffer.allocate(parts.sumOf { it.size + Int.SIZE_BYTES }).apply { parts.forEach { putInt(it.size).put(it) } }.array()
}

internal fun soundsIn(bytes: ByteArray): List<SoundPrint> {
    val buffer = ByteBuffer.wrap(bytes)
    return buildList { while (buffer.hasRemaining()) add(SoundPrint.of(ByteArray(buffer.getInt()).also(buffer::get))) }
}
