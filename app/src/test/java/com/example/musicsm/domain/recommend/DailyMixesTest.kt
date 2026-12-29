package com.example.musicsm.domain.recommend

import com.example.musicsm.domain.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyMixesTest {

    private fun song(id: String, artist: String) = Song(id = id, title = "Song $id", artist = artist, artworkUrl = "https://art/$id")

    private val profile = TasteProfile(
        heavyRotation = listOf(
            song("a1", "Arijit Singh"),
            song("a2", "Arijit Singh"),
            song("b1", "Atif Aslam"),
            song("c1", "Lady Gaga"),
            song("d1", "Taylor Swift"),
            song("e1", "The Weeknd"),
        ),
        seeds = listOf(song("f1", "Dua Lipa"), song("a1", "Arijit Singh")),
    )

    @Test
    fun `each day's mixes start from different artists and hold for the whole day`() {
        val today = DailyMixes.anchors(profile, count = 3, epochDay = 20_000)

        assertEquals(3, today.size)
        assertEquals(3, today.map { it.artist }.toSet().size)
        assertEquals(today, DailyMixes.anchors(profile, count = 3, epochDay = 20_000))
        assertNotEquals(today, DailyMixes.anchors(profile, count = 3, epochDay = 20_001))
    }

    @Test
    fun `a mix opens on its seed, has no repeats and caps any one artist`() {
        val seed = song("s", "Arijit Singh")
        val related = List(10) { song("x$it", "Arijit Singh") } + List(10) { song("y$it", "Atif Aslam, Shreya Ghoshal") } +
            song("z", "AC/DC") + seed

        val mix = DailyMixes.assemble(number = 1, seed = seed, related = related, limit = 30)!!

        assertEquals("s", mix.songs.first().id)
        assertEquals(mix.songs.size, mix.songs.map { it.id }.toSet().size)
        assertTrue(mix.songs.count { it.artist == "Arijit Singh" } <= DailyMixes.MAX_PER_ARTIST)
        assertEquals(listOf("Arijit Singh", "Atif Aslam", "AC/DC"), mix.artists)
        assertEquals(4, mix.covers.size)
    }

    @Test
    fun `too few tracks make no mix`() {
        val seed = song("s", "Arijit Singh")
        assertNull(DailyMixes.assemble(number = 1, seed = seed, related = listOf(song("x", "Atif Aslam")), limit = 30))
    }

    @Test
    fun `mixes from anchors with overlapping related lists share no songs and no covers`() {
        val anchors = listOf(song("a", "Arijit Singh"), song("b", "Atif Aslam"))
        // Both anchors get the same related list, as close favourites often do.
        val shared = List(20) { song("s$it", "Artist $it") }

        val mixes = DailyMixes.assembleAll(anchors, listOf(shared, shared), limit = 30)

        assertEquals(listOf(1, 2), mixes.map { it.number })
        assertEquals(listOf("a", "b"), mixes.map { it.songs.first().id })
        val first = mixes[0].songs.map { it.id }.toSet()
        val second = mixes[1].songs.map { it.id }.toSet()
        assertTrue(first.intersect(second).isEmpty())
        assertEquals(10, first.size - 1)
        assertTrue(mixes[0].covers.intersect(mixes[1].covers.toSet()).isEmpty())
    }

    @Test
    fun `a mix that runs short is dropped and the rest are renumbered`() {
        val anchors = listOf(song("a", "A"), song("b", "B"), song("c", "C"))
        val related = listOf(
            List(10) { song("x$it", "X$it") },
            emptyList(),
            List(10) { song("y$it", "Y$it") },
        )

        val mixes = DailyMixes.assembleAll(anchors, related, limit = 30)

        assertEquals(listOf(1, 2), mixes.map { it.number })
        assertEquals(listOf("a", "c"), mixes.map { it.songs.first().id })
    }
}
