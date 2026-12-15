package com.garulf.musicassistanttv.update

import android.content.Intent
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TvUpdaterTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun sharesOnlyThePrivateUpdateDirectoryWithReadAccess() {
        val installer = UpdateInstaller(app)
        val apk = File(app.cacheDir, "updates/update.apk")
        val intent = installer.installIntent(apk)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("content", intent.data?.scheme)
        assertEquals(app.packageName + ".updates", intent.data?.authority)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        assertThrows(IllegalArgumentException::class.java) {
            installer.installIntent(File(app.cacheDir, "unrelated.apk"))
        }
    }

    @Test
    fun automaticCheckIsThrottledAndChannelChangeClearsThePendingRelease() = runBlocking {
        var requests = 0
        val feed = fakeFeed { request ->
            requests++
            request.reply(metadata("209.0.0"))
        }
        val updater = TvUpdater(app, this, feed)
        updater.check(force = false)
        updater.check()
        val result = updater.idle()
        assertEquals(1, requests)
        assertEquals("209.0.0", result.version)
        assertEquals("New music", result.notes)
        assertNull(result.error)
        updater.check(force = false)
        assertFalse(updater.state.value.busy)
        updater.setBeta(true)
        assertNull(updater.state.value.version)
        assertNull(updater.state.value.checkedAt)
        assertTrue(TvUpdater(app, this, feed).state.value.beta)
    }

    @Test
    fun reportsRateLimitsAndRecoversOnTheNextCheck() = runBlocking {
        var limit = true
        val feed = fakeFeed { request ->
            if (limit) request.reply(code = 429) else request.reply(metadata("209.0.0"))
        }
        val updater = TvUpdater(app, this, feed)
        updater.check()
        assertNotNull(updater.idle().error)
        limit = false
        updater.check()
        assertNull(updater.idle().error)
        assertNotNull(updater.state.value.checkedAt)
    }

    @Test
    fun invalidDownloadNeverBecomesInstallable() = runBlocking {
        val feed = fakeFeed { request ->
            if (request.url.encodedPath.endsWith("latest")) request.reply(metadata("209.0.0"))
            else request.reply("bad")
        }
        val updater = TvUpdater(app, this, feed)
        updater.check()
        assertNotNull(updater.idle().version)
        updater.download()
        val result = updater.idle()
        assertFalse(result.ready)
        assertNotNull(result.error)
        assertNull(result.progress)
    }

    private suspend fun TvUpdater.idle(): UpdateState =
        withTimeout(5000) { state.first { !it.busy } }
}
