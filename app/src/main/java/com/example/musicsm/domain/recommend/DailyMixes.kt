package com.example.musicsm.domain.recommend

import com.example.musicsm.domain.match.ArtistMatching
import com.example.musicsm.domain.model.Song

/**
 * A personal mix built out from one track the listener has on rotation.
 *
 * @param artists the acts heard most in it, for the card's "A, B and more" line.
 * @param covers up to four distinct covers for the card's collage.
 */
data class DailyMix(
    val number: Int,
    val songs: List<Song>,
    val artists: List<String>,
    val covers: List<String> = DailyMixes.pickCovers(songs, emptySet()),
)

/**
 * Daily mixes: a few queues, each grown from a different favourite of the listener's, that change
 * from one day to the next and stay put within a day.
 */
object DailyMixes {

    /** How many of the listener's top artists the day's mixes rotate through. */
    const val ANCHOR_POOL = 8

    /** A mix shorter than this isn't worth a card. */
    const val MIN_SONGS = 8

    /** One act may not take over a mix built around them. */
    const val MAX_PER_ARTIST = 4

    /** Tiles in a card's collage. */
    const val COVER_COUNT = 4

    /**
     * The tracks today's mixes start from: the listener's most-played, one per artist so every mix
     * has its own centre, with the day picking which of the top [ANCHOR_POOL] get a mix and each
     * [spin] (a manual refresh) moving on to the next ones.
     */
    fun anchors(profile: TasteProfile, count: Int, epochDay: Long = DailyRotation.today(), spin: Int = 0): List<Song> {
        val onePerArtist = (profile.heavyRotation + profile.seeds)
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .distinctBy { ArtistMatching.normalize(it.artist).ifEmpty { it.id } }
            .take(ANCHOR_POOL)
        return DailyRotation.pick(onePerArtist, count, epochDay, spin)
    }

    /**
     * All of the day's mixes at once, one per anchor, with [related] holding each anchor's
     * candidates in relevance order.
     *
     * Anchors in the same corner of someone's taste get near-identical related lists, so building
     * each mix on its own produced mixes with the same songs and the same collage. Here every track
     * goes to exactly one mix, drafted in turns: each mix in turn takes its best track no other mix
     * has taken yet, so even identical lists are split evenly. Covers are never reused across cards.
     */
    fun assembleAll(anchors: List<Song>, related: List<List<Song>>, limit: Int): List<DailyMix> {
        val claimed = anchors.mapTo(HashSet()) { it.id }
        val candidates = anchors.indices.map { related.getOrNull(it).orEmpty() }
        val pools = anchors.map { mutableListOf<Song>() }
        val artistCounts = anchors.map { anchor -> mutableMapOf(artistKey(anchor) to 1) }
        val cursors = IntArray(anchors.size)
        var drafting = true
        while (drafting) {
            drafting = false
            for (index in anchors.indices) {
                // The anchor opens the mix, so its related tracks fill the rest.
                if (pools[index].size >= limit - 1) continue
                val list = candidates[index]
                val counts = artistCounts[index]
                while (cursors[index] < list.size) {
                    val song = list[cursors[index]++]
                    if (song.id.isBlank() || song.id in claimed) continue
                    // Left unclaimed rather than taken and capped away, so another mix can use it.
                    val artist = artistKey(song)
                    if (counts.getOrDefault(artist, 0) >= MAX_PER_ARTIST) continue
                    claimed += song.id
                    counts[artist] = counts.getOrDefault(artist, 0) + 1
                    pools[index] += song
                    drafting = true
                    break
                }
            }
        }
        val usedCovers = HashSet<String>()
        val mixes = mutableListOf<DailyMix>()
        anchors.forEachIndexed { index, anchor ->
            val mix = assemble(mixes.size + 1, anchor, pools[index], limit, avoidCovers = usedCovers) ?: return@forEachIndexed
            usedCovers += mix.covers
            mixes += mix
        }
        return mixes
    }

    /** Mix [number]: [seed] first, then what plays well after it, capped per artist. */
    fun assemble(
        number: Int,
        seed: Song,
        related: List<Song>,
        limit: Int,
        avoidCovers: Set<String> = emptySet(),
    ): DailyMix? {
        val songs = TasteProfiles.capPerArtist(
            (listOf(seed) + related).filter { it.id.isNotBlank() }.distinctBy { it.id },
            MAX_PER_ARTIST,
        ).take(limit)
        if (songs.size < MIN_SONGS) return null
        // Most-heard first; ties keep the order they first appear in, which puts the seed's act first.
        // Only commas split a credit here: names such as "AC/DC" or "Simon & Garfunkel" stay whole.
        val artists = songs
            .mapNotNull { song ->
                ArtistMatching.displayName(song.artist).split(',').first().trim().takeIf { it.isNotEmpty() }
            }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)
        return DailyMix(number, songs, artists, pickCovers(songs, avoidCovers))
    }

    private fun artistKey(song: Song): String = ArtistMatching.normalize(song.artist).ifEmpty { song.id }

    /**
     * The collage for a mix: the seed's cover first, then one per artist so the card shows the
     * mix's range, skipping anything in [avoid] (covers already on another card) while it can.
     */
    internal fun pickCovers(songs: List<Song>, avoid: Set<String>): List<String> {
        val withArt = songs.filter { !it.artworkUrl.isNullOrBlank() }
        val fresh = withArt.filter { it.artworkUrl !in avoid }
        val onePerArtist = fresh.distinctBy(::artistKey)
        return (onePerArtist + fresh + withArt)
            .mapNotNull { it.artworkUrl }
            .distinct()
            .take(COVER_COUNT)
    }
}
