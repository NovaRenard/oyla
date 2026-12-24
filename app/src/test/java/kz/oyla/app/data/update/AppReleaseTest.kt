package kz.oyla.app.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReleaseTest {
    private fun release(code: Long = 12, file: String = "oyla-2.5.1.apk") = AppRelease(code, "2.5.1", file, "00")

    @Test
    fun `only a newer version is offered`() {
        assertTrue(release().suits(11)); assertFalse(release().suits(12)); assertFalse(release().suits(13))
    }

    @Test
    fun `the APK cannot come from another place`() {
        listOf("https://example.com/a.apk", "//example.com/a.apk", "../a.apk", "dir/a.apk", ".apk", "oyla.zip", "").forEach { assertFalse(it, release(file = it).suits(1)) }
    }
}
