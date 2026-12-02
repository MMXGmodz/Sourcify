package com.metrolist.music.soundcloud

import android.app.Application
import android.content.Context
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import com.metrolist.music.utils.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OfflineCanvasPlaybackTest {
    @get:Rule val temporary = TemporaryFolder()
    @Test fun downloadedCanvasBytesRemainReadableWithRemoteLoadingDenied() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(CanvasNetworkPolicy.get(context).mayLoadRemote())
        val store = DownloadCompanionStore(temporary.newFolder())
        store.retain("downloaded-song")
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val file = temporary.newFile().apply { writeBytes(bytes) }
        assertTrue(store.saveCanvas("downloaded-song", null, file, 0, 1000))
        val local = requireNotNull(store.playbackSelection("downloaded-song", null, automaticEnabled = false))
        assertEquals("file", local.uri?.scheme)
        val source = CanvasVideoCache.dataSource(context, CanvasVideoSource(requireNotNull(local.uri), local.startMs, local.endMs)).createDataSource()
        val actual = DataSourceInputStream(source, DataSpec.Builder().setUri(local.uri).build()).use { it.readBytes() }
        assertArrayEquals(bytes, actual)
    }
}
