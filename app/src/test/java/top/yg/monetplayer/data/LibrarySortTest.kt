package top.yg.monetplayer.data

import org.junit.Assert.assertEquals
import org.junit.Test
import top.yg.monetplayer.model.Track

class LibrarySortTest {

    private fun track(
        id: Long,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        durationMs: Long = 0L,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
    )

    @Test
    fun `title sort ignores case and breaks ties by id`() {
        val tracks = listOf(
            track(2, "beta"),
            track(3, "alpha"),
            track(1, "Alpha"),
        )

        assertEquals(listOf(1L, 3L, 2L), sortTracks(tracks, LibrarySort.TITLE).map { it.id })
    }

    @Test
    fun `duration sort is ascending`() {
        val tracks = listOf(
            track(1, "long", durationMs = 3000),
            track(2, "short", durationMs = 1000),
            track(3, "middle", durationMs = 2000),
        )

        assertEquals(
            listOf(2L, 3L, 1L),
            sortTracks(tracks, LibrarySort.DURATION).map { it.id },
        )
    }

    @Test
    fun `artist and album sorts are case insensitive`() {
        val byArtist = listOf(
            track(1, "song", artist = "beta"),
            track(2, "song", artist = "Alpha"),
        )
        assertEquals(listOf(2L, 1L), sortTracks(byArtist, LibrarySort.ARTIST).map { it.id })

        val byAlbum = listOf(
            track(1, "song", album = "zeta"),
            track(2, "song", album = "Beta"),
        )
        assertEquals(listOf(2L, 1L), sortTracks(byAlbum, LibrarySort.ALBUM).map { it.id })
    }
}
