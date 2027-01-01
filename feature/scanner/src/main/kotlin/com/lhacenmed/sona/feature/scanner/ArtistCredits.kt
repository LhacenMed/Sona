package com.lhacenmed.sona.feature.scanner

/**
 * The artists a credit names - see `LibrarySettings.separateArtists`: a credit is parted at every separator it has,
 * "×", "x", "feat.", "ft.", "featuring", "vs.", ";", a comma, "&", "+" and "/", so "Sidi, Loubabe & Ediye" is three
 * artists. What a credit is read as depends on the credit alone - never on what else the library holds - so it is
 * the same on every track and album naming it, on every scan. But for one it cannot say itself: see [standingNames].
 *
 * A name that only looks like several stays one, in a list of others too: the acts known by such a name, in [NamesKeptWhole],
 * and one artist and their band, "Bob Marley & The Wailers" - unless who follows "The" stands on
 * their own, by [standingNames]. A comma before "The" is a list as any other: "Metro Boomin, The Weeknd & 21 Savage" is three.
 */
class ArtistCredits(private val separatesArtists: Boolean, credits: Collection<String> = emptyList()) {

    /** The names with "The" that stand on their own: those known to, and those credited alone, or in a list, somewhere in [credits]. */
    private val standingNames: Set<String> = NamesWithThe + credits.flatMap { credit ->
        credit.withFeaturesJoined().partsAt(JoiningSeparator).flatMap { part ->
            val names = part.partsAt(ListSeparator).map(::nameKey)
            names.filter { it.startsWith("the ") && (names.size == 1 || Commas.any(part::contains)) }
        }
    }

    /** The artists [credit] names, in the order it names them - [credit] alone while artists are not separated. */
    fun artistsOf(credit: String): List<String> {
        if (!separatesArtists) return listOf(credit)
        return credit.withFeaturesJoined().partsAt(JoiningSeparator)
            .flatMap(::listedIn)
            .distinctBy(::nameKey)
            .ifEmpty { listOf(credit) }
    }

    /** The names [list] parts into, each the longest that is known whole. */
    private fun listedIn(list: String): List<String> {
        val separators = ListSeparator.findAll(list).toList()
        val starts = listOf(0) + separators.map { it.range.last + 1 }
        val ends = separators.map { it.range.first } + list.length
        val isCommaList = separators.any { it.value.trim() in Commas }
        return buildList {
            var first = 0
            while (first <= separators.size) {
                val last = (separators.size downTo first + 1).firstOrNull { nameKey(list.substring(starts[first], ends[it])) in NamesKeptWhole }
                    ?: (first + 1).takeIf { next ->
                        !isCommaList && next <= separators.size && separators[first].value.trim() != "/" &&
                            nameKey(list.substring(starts[next], ends[next])).let { it.startsWith("the ") && it !in standingNames }
                    }
                    ?: first
                add(list.substring(starts[first], ends[last]).trim())
                first = last + 1
            }
        }.filter(String::isNotEmpty)
    }

    /** [credit] without the artists it only features: "Sia feat. Sean Paul" is "Sia". */
    internal fun withoutGuests(credit: String): String =
        credit.withFeaturesJoined().split(FeatureSeparator, limit = 2).first().trim().ifEmpty { credit }
}

/** A featured artist in brackets - "Song Artist (feat. Guest)" - read as any other "feat.". */
private val BracketedFeature = Regex("""[(\[]\s*((?:feat|ft)\.?|featuring)\s+([^)\]]+)[)\]]""", RegexOption.IGNORE_CASE)

/** What comes before the artists a credit only features. */
private val FeatureSeparator = Regex("""\s(?:feat\.?|ft\.?|featuring)\s""", RegexOption.IGNORE_CASE)

/** The separators only ever found between artists. */
private val JoiningSeparator = Regex("""\s*(?:;|×|\s[xX]\s|\s(?:feat\.?|ft\.?|featuring|vs\.?)\s)\s*""", RegexOption.IGNORE_CASE)

private val Commas = setOf(",", "،")

/** The separators of a list of artists, the Arabic comma among them. */
private val ListSeparator = Regex("""\s*(?:[,،/]|\s[&+]\s)\s*""")

/** The acts known by a name that reads as a list, by [nameKey]. One more only needs adding here. */
private val NamesKeptWhole = setOf(
    "ac/dc",
    "above & beyond",
    "angus & julia stone",
    "blood, sweat & tears",
    "bob marley & the wailers",
    "brooks & dunn",
    "chase & status",
    "crosby, stills & nash",
    "crosby, stills, nash & young",
    "dan + shay",
    "earth, wind & fire",
    "emerson, lake & palmer",
    "florence + the machine",
    "hall & oates",
    "kool & the gang",
    "mumford & sons",
    "peter, paul and mary",
    "sam & dave",
    "simon & garfunkel",
    "tom petty & the heartbreakers",
    "tyler, the creator",
)

/** The acts named with "The" who are no one's band, by [nameKey]: "Ariana Grande & The Weeknd" is two. One more only needs adding here. */
private val NamesWithThe = setOf(
    "the 1975",
    "the alchemist",
    "the beatles",
    "the black eyed peas",
    "the bloody beetroots",
    "the chainsmokers",
    "the game",
    "the kid laroi",
    "the killers",
    "the knocks",
    "the lumineers",
    "the martinez brothers",
    "the neighbourhood",
    "the notorious b.i.g.",
    "the rolling stones",
    "the roots",
    "the script",
    "the strokes",
    "the vamps",
    "the weeknd",
)

private fun String.withFeaturesJoined(): String = replace(BracketedFeature, " feat. $2")

private fun String.partsAt(separator: Regex): List<String> = split(separator).map(String::trim).filter(String::isNotEmpty)
