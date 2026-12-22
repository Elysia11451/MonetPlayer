package top.yg.monetplayer.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {

    @Test
    fun numericSegmentsAreComparedNumerically() {
        assertTrue(AppUpdate.isNewerVersion("0.10.0", "0.9.2"))
        assertTrue(AppUpdate.isNewerVersion("v0.9.10", "v0.9.2"))
        assertTrue(AppUpdate.isNewerVersion("1.0", "0.99.99"))
        assertFalse(AppUpdate.isNewerVersion("0.9.2", "0.9.2"))
        assertFalse(AppUpdate.isNewerVersion("0.9.2", "0.10.0"))
    }

    @Test
    fun prereleaseSuffixDoesNotHideNewerBaseVersion() {
        assertTrue(AppUpdate.isNewerVersion("v0.10.0-rc1", "0.9.2"))
        assertFalse(AppUpdate.isNewerVersion("v0.9.2-beta", "0.9.2"))
    }

    @Test
    fun unparseableVersionNeverReportsAnUpdate() {
        assertFalse(AppUpdate.isNewerVersion("latest", "0.10.0"))
        assertFalse(AppUpdate.isNewerVersion("", "0.10.0"))
        assertFalse(AppUpdate.isNewerVersion("0.10.0", "unknown"))
    }
}
