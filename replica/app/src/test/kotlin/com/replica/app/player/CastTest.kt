package com.replica.app.player

import com.replica.app.ui.UiVideoFile
import com.replica.core.common.AppDispatchers
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.entity.HistoryEntity
import com.replica.core.data.local.entity.PlaybackStateEntity
import com.replica.core.data.local.entity.PreferenceEntity
import com.replica.core.data.local.entity.RecentPlayEntity
import com.replica.core.network.dlna.DlnaProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 投屏状态机：发现、空结果、投屏成功/失败、停止（纯逻辑，用假 CastController）。 */
@OptIn(ExperimentalCoroutinesApi::class)
class CastTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun device(name: String) = DlnaProtocol.DlnaDevice(
        friendlyName = name,
        location = "http://192.168.1.50:8080/desc.xml",
        baseUrl = "http://192.168.1.50:8080",
        controlUrl = "/ctl",
        avTransportControlUrl = "http://192.168.1.50:8080/ctl/AV",
        renderingControlUrl = "http://192.168.1.50:8080/ctl/RC",
    )

    private fun vm(cast: CastController) = PlayerViewModel(
        FakeGateway(), FakeDao(), TestDispatchers(), null, cast,
    )

    private fun queue() = PlaybackQueue(listOf(UiVideoFile(1, "/x/a.mp4", "a.mp4", 1000, 500)), 0)

    private class FakeCast(
        var discoverResult: CastController.DiscoverResult = CastController.DiscoverResult.Success(emptyList()),
    ) : CastController {
        var castOk = true
        var stopOk = true
        var lastMediaUrl: String? = null
        var lastTitle: String? = null
        var discoverCalls = 0

        override suspend fun discover(): CastController.DiscoverResult {
            discoverCalls++
            return discoverResult
        }

        override suspend fun cast(device: DlnaProtocol.DlnaDevice, mediaUrl: String, title: String): Boolean {
            lastMediaUrl = mediaUrl
            lastTitle = title
            return castOk
        }

        override suspend fun stop(device: DlnaProtocol.DlnaDevice): Boolean = stopOk
    }

    @Test
    fun `opening cast sheet triggers discovery`() = runTest {
        val cast = FakeCast()
        val vm = vm(cast)
        vm.openCastSheet()
        assertTrue(vm.state.value.castSheetVisible)
        assertEquals(1, cast.discoverCalls)
        assertFalse(vm.state.value.castDiscovering)
        assertNotNull(vm.state.value.castMessage) // 空结果提示
    }

    @Test
    fun `discovered devices are shown and empty message cleared`() = runTest {
        val tv = device("客厅电视")
        val cast = FakeCast(CastController.DiscoverResult.Success(listOf(tv)))
        val vm = vm(cast)
        vm.openCastSheet()
        assertEquals(1, vm.state.value.castDevices.size)
        assertEquals("客厅电视", vm.state.value.castDevices.first().friendlyName)
        assertNull(vm.state.value.castMessage)
    }

    @Test
    fun `discovery failure surfaces reason`() = runTest {
        val cast = FakeCast(CastController.DiscoverResult.Failure("多播不可用"))
        val vm = vm(cast)
        vm.openCastSheet()
        assertEquals("多播不可用", vm.state.value.castMessage)
        assertFalse(vm.state.value.castDiscovering)
    }

    @Test
    fun `casting selects device and passes title and url`() = runTest {
        val cast = FakeCast()
        val tv = device("卧室盒子")
        val vm = vm(cast)
        vm.start(queue())
        vm.castTo(tv)
        assertEquals(tv, vm.state.value.castActiveDevice)
        assertEquals("a.mp4", cast.lastTitle)
        assertNotNull(cast.lastMediaUrl)
        assertTrue(vm.state.value.castMessage!!.contains("已投屏"))
    }

    @Test
    fun `failed cast does not mark device active`() = runTest {
        val cast = FakeCast().apply { castOk = false }
        val tv = device("tv")
        val vm = vm(cast)
        vm.start(queue())
        vm.castTo(tv)
        assertNull(vm.state.value.castActiveDevice)
        assertTrue(vm.state.value.castMessage!!.contains("失败"))
    }

    @Test
    fun `stop cast clears active device`() = runTest {
        val cast = FakeCast()
        val tv = device("tv")
        val vm = vm(cast)
        vm.start(queue())
        vm.castTo(tv)
        vm.stopCast()
        assertNull(vm.state.value.castActiveDevice)
        assertTrue(vm.state.value.castMessage!!.contains("已停止"))
    }

    // ---------- 测试替身 ----------

    private class TestDispatchers : AppDispatchers {
        override val io = Dispatchers.Unconfined
        override val default = Dispatchers.Unconfined
        override val main = Dispatchers.Unconfined
    }

    private class FakeGateway : PlaybackGateway {
        override var positionMs = 0L
        override var durationMs = 60_000L
        override val isPlaying = true
        override var speed = 1.0f
        override var repeatMode = 0
        override var resizeMode = 0
        override val zoomScale = 1.0f
        override val volume = 1f
        override val brightness = 0.5f
        override val decoderPreference = DecoderPreference.AUTO

        override fun play(index: Int) {}
        override fun togglePlayPause() {}
        override fun next() {}
        override fun previous() {}
        override fun seekTo(positionMs: Long) {}
        override fun seekBy(deltaMs: Long) {}
        override fun cycleSpeed() {}
        override fun cycleResizeMode() {}
        override fun toggleRepeat() {}
        override fun restoreState(positionMs: Long) {}
        override fun availableTracks(isText: Boolean) = emptyList<TrackChoice>()
        override fun selectTrack(choice: TrackChoice) {}
        override fun setDecoderPreference(preference: DecoderPreference) = true
        override fun attachExternalSubtitle(path: String, mimeType: String, languageTag: String?, label: String) = true
        override fun applyZoom(factor: Float) = 1.0f
        override fun setZoom(scale: Float) {}
        override fun setVolume(fraction: Float) {}
        override fun setBrightness(fraction: Float) = true
        override fun resetZoom() {}
    }

    private class FakeDao : PlaybackDao {
        override suspend fun upsertState(state: PlaybackStateEntity) {}
        override suspend fun stateFor(uri: String): PlaybackStateEntity? = null
        override fun observePosition(uri: String): Flow<Long?> = flowOf(null)
        override fun observeRecent(limit: Int): Flow<List<RecentPlayEntity>> = flowOf(emptyList())
        override suspend fun upsertRecent(entity: RecentPlayEntity) {}
        override suspend fun deleteRecent(uri: String) {}
        override suspend fun clearRecent() {}
        override suspend fun clearPlaybackState() {}
        override suspend fun recentCount(): Int = 0
        override suspend fun insertHistory(item: HistoryEntity) {}
        override suspend fun historyFor(audioId: Long): HistoryEntity? = null
        override suspend fun updateHistory(item: HistoryEntity) {}
        override suspend fun putPreference(entity: PreferenceEntity) {}
        override suspend fun preference(key: String): PreferenceEntity? = null
    }
}
