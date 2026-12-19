package top.yg.monetplayer.fill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun `standard lrc parses timestamps and drops metadata tags`() {
        val lyric = MetadataFiller.parseLrc(
            """
            [ar:Artist]
            [ti:Title]
            [00:01.00]Hello
            [00:02.5]World
            [00:03.123]Last
            """.trimIndent()
        )

        assertEquals(3, lyric.lines.size)
        assertEquals(listOf(1000L, 2500L, 3123L), lyric.lines.map { it.timeMs })
        assertEquals(listOf("Hello", "World", "Last"), lyric.lines.map { it.text })
        assertTrue(lyric.synced)
    }

    @Test
    fun `multiple timestamps expand into lines sorted by time`() {
        val lyric = MetadataFiller.parseLrc(
            "[00:20.00][00:10.00]Chorus\n[00:15.00]Verse"
        )

        assertEquals(listOf(10000L, 15000L, 20000L), lyric.lines.map { it.timeMs })
        assertEquals(listOf("Chorus", "Verse", "Chorus"), lyric.lines.map { it.text })
    }

    @Test
    fun `second line at the same timestamp becomes translation`() {
        val lyric = MetadataFiller.parseLrc(
            "[00:05.00]Hello\n[00:05.00]你好"
        )

        assertEquals(1, lyric.lines.size)
        assertEquals("Hello", lyric.lines.single().text)
        assertEquals("你好", lyric.lines.single().translation)
        assertTrue(lyric.hasTranslation)
    }

    @Test
    fun `enhanced lrc word tags build karaoke words`() {
        val lyric = MetadataFiller.parseLrc(
            "[00:10.00]<00:10.00>Hello <00:10.50>world"
        )
        val line = lyric.lines.single()

        assertEquals("Hello world", line.text)
        assertEquals(listOf(10000L, 10500L), line.words.map { it.timeMs })
        assertEquals("Hello world", line.words.joinToString("") { it.text }.trim())
        assertTrue(lyric.hasWords)
    }

    @Test
    fun `offset shifts both line and word timestamps`() {
        val lyric = MetadataFiller.parseLrc(
            "[offset:500]\n[00:01.00]<00:01.00>Hi"
        )
        val line = lyric.lines.single()

        assertEquals(500L, line.timeMs)
        assertEquals(500L, line.words.single().timeMs)
    }

    @Test
    fun `plain text without timestamps keeps every line`() {
        val lyric = MetadataFiller.parseLrc(
            "First line\nSecond line\nThird line"
        )

        assertEquals(listOf("First line", "Second line", "Third line"), lyric.lines.map { it.text })
        assertEquals(listOf(null, null, null), lyric.lines.map { it.timeMs })
        assertFalse(lyric.synced)
    }

    @Test
    fun `srt subtitles use start time and the second body line as translation`() {
        val lyric = MetadataFiller.parseLrc(
            """
            1
            00:00:01,500 --> 00:00:03,000
            Hello
            Second

            2
            00:00:04,000 --> 00:00:05,000
            Next
            """.trimIndent()
        )

        assertEquals(2, lyric.lines.size)
        assertEquals(1500L, lyric.lines[0].timeMs)
        assertEquals("Hello", lyric.lines[0].text)
        assertEquals("Second", lyric.lines[0].translation)
        assertEquals(4000L, lyric.lines[1].timeMs)
        assertEquals("Next", lyric.lines[1].text)
    }

    @Test
    fun `krc format keeps per-word timings`() {
        val lyric = MetadataFiller.parseLrc(
            "[1000,2000](0,500)你(500,500)好"
        )
        val line = lyric.lines.single()

        assertEquals(1000L, line.timeMs)
        assertEquals("你好", line.text)
        assertEquals(listOf(0L, 500L), line.words.map { it.timeMs })
        assertEquals(listOf("你", "好"), line.words.map { it.text })
        assertTrue(lyric.hasWords)
    }
}
