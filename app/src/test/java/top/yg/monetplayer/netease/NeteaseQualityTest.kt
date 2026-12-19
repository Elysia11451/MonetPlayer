package top.yg.monetplayer.netease

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NeteaseQualityTest {

    @Test
    fun `fromKey maps known keys and falls back to default`() {
        assertEquals(NeteaseQuality.MASTER, NeteaseQuality.fromKey("jymaster"))
        assertEquals(NeteaseQuality.HIRES, NeteaseQuality.fromKey("hires"))
        assertEquals(NeteaseQuality.default, NeteaseQuality.fromKey(null))
        assertEquals(NeteaseQuality.default, NeteaseQuality.fromKey("not-a-level"))
    }

    @Test
    fun `nextLower walks down to standard and then stops`() {
        val chain = generateSequence(NeteaseQuality.MASTER) { it.nextLower }.toList()

        assertEquals(
            listOf(
                NeteaseQuality.MASTER,
                NeteaseQuality.IMMERSIVE,
                NeteaseQuality.HD,
                NeteaseQuality.HIRES,
                NeteaseQuality.LOSSLESS,
                NeteaseQuality.EXHIGH,
                NeteaseQuality.HIGHER,
                NeteaseQuality.STANDARD,
            ),
            chain,
        )
        assertNull(NeteaseQuality.STANDARD.nextLower)
    }
}
