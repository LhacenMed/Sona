package com.lhacenmed.sona.core.model

/**
 * Where one genre tag names several: at ";" - as Auxio's semicolon separator, "\;" escaping one that is part of a name -
 * and at the null character a tag holding several values joins them with. Never at "/" or ",", which stand inside a
 * single genre's name: "R&B/Soul", "Folk, World, & Country".
 */
private val GenreSeparator = Regex("""\s*(?:(?<!\\);|\u0000)\s*""")

/** [names] as [Track.genre] holds them: one text, read back apart by [genreNamesIn] - a ";" within a name escaped. */
fun joinedGenreNames(names: List<String>): String = names.joinToString("; ") { it.replace(";", "\\;") }

/** The genres [tag] names, in its order, each once - none for a tag naming none. The one place a tag is read so. */
fun genreNamesIn(tag: String?): List<String> =
    tag.orEmpty().split(GenreSeparator).map { it.replace("\\;", ";").trim() }.filter(String::isNotEmpty).distinctBy { it.lowercase() }

/** Every genre [this] track is in, as [Track.genre] names them. */
val Track.genres: List<String> get() = genreNamesIn(genre)
