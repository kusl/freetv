package io.github.kusl.freetv

import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.log.redactUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class AppLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun removesPathsQueriesAndCredentials() {
        assertEquals(
            "GET https://example.com/… and http://example.com:8080",
            redactUrls("GET https://user:secret@example.com/live.m3u8?token=1 and http://example.com:8080"),
        )
    }

    @Test
    fun recordsErrorsWithoutPrivateAddresses() {
        AppLog.start(folder.newFolder())
        AppLog.info("Test", "hello")
        AppLog.error("Test", "failed", IOException("https://example.com/private?token=1"))
        val log = AppLog.read()
        assertTrue("I Test: hello" in log)
        assertTrue("IOException" in log)
        assertFalse("token" in log)
        AppLog.clear()
        assertEquals("", AppLog.read())
    }

    @Test
    fun rotatesBeforeTheLogGrowsTooLarge() {
        val directory = folder.newFolder()
        AppLog.start(directory)
        repeat(5) { AppLog.info("Test", "$it".repeat(700_000)) }
        AppLog.flush()
        assertEquals(2, directory.listFiles().orEmpty().size)
        assertTrue(directory.listFiles().orEmpty().sumOf { it.length() } < 3_000_000)
    }
}
