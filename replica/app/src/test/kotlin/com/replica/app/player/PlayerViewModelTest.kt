package com.replica.app.player

import com.replica.app.ui.UiVideoFile
import com.replica.core.common.AppDispatchers
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.entity.HistoryEntity
import com.replica.core.data.local.entity.PlaybackStateEntity
import com.replica.core.data.local.entity.PreferenceEntity
import com.replica.core.data.local.entity.RecentPlayEntity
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private lateinit var gateway: FakeGateway
    private lateinit var dao: FakePlaybackDao

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        gateway = FakeGateway()
        dao = FakePlaybackDao()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun vm() = PlayerViewModel(gateway, dao, TestDispatchers())

    private fun queue() = listOf(
        UiVideoFile(1, "/storage/emulated/0/DCIM/Camera/a.mp4", "a.mp4", 4_000, 10_000),
        UiVideoFile(2, "/storage/emulated/0/DCIM/Camera/b.mp4", "b.mp4", 10_000, 20_000),
        UiVideoFile(3, "/storage/emulated/0/DCIM/Camera/c.mp4", "c.mp4", 39_000, 30_000),
    )

    @Test
    fun `start plays selected index and sets header`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 1))
        assertEquals(1, gateway.lastPlayedIndex)
        assertEquals("2/3", vm.state.value.header)
        assertEquals("b.mp4", vm.state.value.title)
        assertTrue(vm.state.value.isPlaying)
    }

    @Test
    fun `next and previous walk the queue and clamp at edges`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        vm.previous()
        assertEquals(0, vm.state.value.queue.currentIndex)
        vm.next()
        assertEquals(1, vm.state.value.queue.currentIndex)
        assertEquals("2/3", vm.state.value.header)
        vm.next()
        vm.next()
        assertEquals(2, vm.state.value.queue.currentIndex)
        assertEquals(2, gateway.lastPlayedIndex)
    }

    @Test
    fun `toggle play pause reflects gateway state`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        assertTrue(vm.state.value.isPlaying)
        vm.togglePlayPause()
        assertFalse(vm.state.value.isPlaying)
        vm.togglePlayPause()
        assertTrue(vm.state.value.isPlaying)
    }

    @Test
    fun `speed cycles through steps`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        vm.cycleSpeed()
        assertEquals(1.25f, vm.state.value.speed, 0.001f)
        assertEquals(1.25f, gateway.speed, 0.001f)
        vm.cycleSpeed()
        assertEquals(1.5f, vm.state.value.speed, 0.001f)
    }

    @Test
    fun `seek clamps to duration`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        vm.seekTo(999_999L)
        assertEquals(gateway.durationMs, vm.state.value.positionMs)
        vm.seekTo(-100L)
        assertEquals(0L, vm.state.value.positionMs)
    }

    @Test
    fun `save position persists and restart resumes from saved position`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        gateway.positionMs = 7_500L
        gateway.durationMs = 20_000L
        vm.savePosition()
        val saved = dao.states["/storage/emulated/0/DCIM/Camera/a.mp4"]
        assertEquals(7_500L, saved?.positionMs)

        val vm2 = vm()
        vm2.start(PlaybackQueue(queue(), 0))
        assertEquals(7_500L, gateway.restoredAt)
    }

    @Test
    fun `recently played is recorded and count increments on replay`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        assertEquals(1, dao.recent.size)
        assertEquals("a.mp4", dao.recent.first().mediaTitle)
        val vm2 = vm()
        vm2.start(PlaybackQueue(queue(), 0))
        assertEquals(1, dao.recent.size)
        assertEquals(2, dao.recent.first().playCount)
    }

    @Test
    fun `seek by step uses gateway delta`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        gateway.positionMs = 15_000L
        gateway.durationMs = 60_000L
        vm.seekBackward()
        assertEquals(5_000L, gateway.positionMs)
        vm.seekForward()
        assertEquals(15_000L, gateway.positionMs)
    }

    // ---------- 在线字幕检索 ----------

    private class FakeSubtitleSource(
        private val results: List<com.replica.core.subtitle.SubtitleResult> = emptyList(),
        private val failSearch: Boolean = false,
        private val failDownload: Boolean = false,
    ) : OnlineSubtitleSource {
        var searchCalls = 0
        var lastQuery: String? = null
        var obtainCalls = 0

        override suspend fun search(
            mediaTitle: String,
            imdbId: String?,
        ): List<com.replica.core.subtitle.SubtitleResult> {
            searchCalls++
            lastQuery = mediaTitle
            if (failSearch) error("network down")
            return results
        }

        override suspend fun obtain(
            result: com.replica.core.subtitle.SubtitleResult,
            mediaTitle: String,
        ): com.replica.core.subtitle.SubtitleFile {
            obtainCalls++
            if (failDownload) error("download failed")
            return com.replica.core.subtitle.SubtitleFile(
                localPath = "/data/subtitles/${result.fileName}",
                language = result.language,
                format = result.format,
                providerId = result.providerId,
            )
        }
    }

    private fun subtitleResult(
        name: String = "流浪地球.zh.srt",
        language: String = "zh",
        languageName: String = "中文",
        provider: String = "opensubtitles",
        format: com.replica.core.subtitle.SubtitleFormat = com.replica.core.subtitle.SubtitleFormat.SRT,
    ) = com.replica.core.subtitle.SubtitleResult(
        providerId = provider,
        providerItemId = "item-1",
        language = language,
        languageName = languageName,
        format = format,
        fileName = name,
    )

    @Test
    fun `open subtitle search uses current title without extension`() = runTest {
        val vm = PlayerViewModel(gateway, dao, TestDispatchers(), FakeSubtitleSource())
        vm.start(PlaybackQueue(queue(), 0))
        vm.openSubtitleSearch()
        assertTrue(vm.state.value.subtitleSearchVisible)
        assertEquals("a", vm.state.value.subtitleSearchQuery)
    }

    @Test
    fun `search stores results and closes searching flag`() = runTest {
        val source = FakeSubtitleSource(results = listOf(subtitleResult()))
        val vm = PlayerViewModel(gateway, dao, TestDispatchers(), source)
        vm.start(PlaybackQueue(queue(), 0))
        vm.openSubtitleSearch()
        vm.updateSubtitleSearchQuery("流浪地球")
        vm.searchSubtitles()
        assertEquals(1, source.searchCalls)
        assertEquals("流浪地球", source.lastQuery)
        assertFalse(vm.state.value.subtitleSearching)
        assertEquals(1, vm.state.value.subtitleResults.size)
        assertTrue(vm.state.value.subtitleSearchMessage!!.contains("找到"))
    }

    @Test
    fun `empty query asks for a keyword instead of searching`() = runTest {
        val source = FakeSubtitleSource()
        val vm = PlayerViewModel(gateway, dao, TestDispatchers(), source)
        vm.start(PlaybackQueue(queue(), 0))
        vm.openSubtitleSearch()
        vm.updateSubtitleSearchQuery("   ")
        vm.searchSubtitles()
        assertEquals(0, source.searchCalls)
        assertEquals("请输入片名关键词", vm.state.value.subtitleSearchMessage)
    }

    @Test
    fun `search failure surfaces message`() = runTest {
        val source = FakeSubtitleSource(failSearch = true)
        val vm = PlayerViewModel(gateway, dao, TestDispatchers(), source)
        vm.start(PlaybackQueue(queue(), 0))
        vm.openSubtitleSearch()
        vm.updateSubtitleSearchQuery("x")
        vm.searchSubtitles()
        assertFalse(vm.state.value.subtitleSearching)
        assertTrue(vm.state.value.subtitleSearchMessage!!.contains("检索失败"))
    }

    @Test
    fun `choosing a result downloads and mounts subtitle`() = runTest {
        val source = FakeSubtitleSource(results = listOf(subtitleResult()))
        val vm = PlayerViewModel(gateway, dao, TestDispatchers(), source)
        vm.start(PlaybackQueue(queue(), 0))
        vm.openSubtitleSearch()
        vm.updateSubtitleSearchQuery("流浪地球")
        vm.searchSubtitles()
        vm.chooseSubtitleResult(vm.state.value.subtitleResults.first())

        assertEquals(1, source.obtainCalls)
        val attached = gateway.attached
        assertTrue(attached != null)
        assertEquals("/data/subtitles/流浪地球.zh.srt", attached!!.first)
        assertEquals("application/x-subrip", attached.second)
        assertEquals("zh", attached.third)
        // 面板关闭且给出成功提示
        assertFalse(vm.state.value.subtitleSearchVisible)
        assertTrue(vm.state.value.message!!.contains("已加载字幕"))
    }

    @Test
    fun `download failure keeps panel open with message`() = runTest {
        val source = FakeSubtitleSource(failDownload = true)
        val vm = PlayerViewModel(gateway, dao, TestDispatchers(), source)
        vm.start(PlaybackQueue(queue(), 0))
        vm.openSubtitleSearch()
        vm.updateSubtitleSearchQuery("流浪地球")
        vm.chooseSubtitleResult(subtitleResult())
        assertEquals(1, source.obtainCalls)
        assertTrue(vm.state.value.subtitleSearchVisible)
        assertTrue(vm.state.value.subtitleSearchMessage!!.contains("下载失败"))
        assertNull(gateway.attached)
    }

    // ---------- 解码档位 ----------

    @Test
    fun `decoder turns auto to hardware to software and back`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        assertEquals(DecoderPreference.AUTO, vm.state.value.decoderPreference)

        vm.cycleDecoder()
        assertEquals(DecoderPreference.HARDWARE, vm.state.value.decoderPreference)
        assertEquals(DecoderPreference.HARDWARE, gateway.lastDecoderRequest)
        assertTrue(vm.state.value.message!!.contains("解码"))

        vm.cycleDecoder()
        assertEquals(DecoderPreference.SOFTWARE, vm.state.value.decoderPreference)
        vm.cycleDecoder()
        assertEquals(DecoderPreference.AUTO, vm.state.value.decoderPreference)
    }

    @Test
    fun `failed decoder switch keeps previous preference and explains`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        gateway.decoderSwitchResult = false
        vm.cycleDecoder()
        assertEquals(DecoderPreference.AUTO, vm.state.value.decoderPreference)
        assertTrue(vm.state.value.message!!.contains("失败"))
    }

    @Test
    fun `decoder preference is persisted when switched`() = runTest {
        val vm = vm()
        vm.start(PlaybackQueue(queue(), 0))
        vm.applyDecoder(DecoderPreference.SOFTWARE)
        assertEquals("software", dao.preferences["player_decoder_preference"]?.stringValue)
    }

    // ---------- 测试替身 ----------

    private class TestDispatchers : AppDispatchers {
        override val io = Dispatchers.Unconfined
        override val default = Dispatchers.Unconfined
        override val main = Dispatchers.Unconfined
    }

    private class FakeGateway : PlaybackGateway {
        var lastPlayedIndex = -1
        var restoredAt = -1L
        override var positionMs = 0L
        override var durationMs = 60_000L
        override var isPlaying: Boolean = false
        override var speed: Float = 1.0f
        override var repeatMode: Int = 0
        override var resizeMode: Int = 0

        override fun play(index: Int) {
            lastPlayedIndex = index
            isPlaying = true
            positionMs = 0
        }

        override fun togglePlayPause() {
            isPlaying = !isPlaying
        }

        override fun next() {}
        override fun previous() {}

        override fun seekTo(positionMs: Long) {
            this.positionMs = positionMs
        }

        override fun seekBy(deltaMs: Long) {
            positionMs = (positionMs + deltaMs).coerceIn(0, durationMs)
        }

        override fun cycleSpeed() {
            val steps = PlaybackGateway.SPEED_STEPS
            val idx = steps.indexOf(speed).takeIf { it >= 0 } ?: steps.indexOf(1.0f)
            speed = steps[(idx + 1) % steps.size]
        }

        override fun cycleResizeMode() {
            resizeMode = (resizeMode + 1) % 3
        }

        override fun toggleRepeat() {
            repeatMode = (repeatMode + 1) % 3
        }

        override fun restoreState(positionMs: Long) {
            restoredAt = positionMs
        }

        var tracks: List<TrackChoice> = emptyList()
        var lastSelected: TrackChoice? = null
        var volumeValue = 1f
        var zoomValue = PlaybackGateway.MIN_ZOOM
        var brightnessOk = true

        override fun setZoom(scale: Float) {
            zoomValue = scale.coerceIn(PlaybackGateway.MIN_ZOOM, PlaybackGateway.MAX_ZOOM)
        }

        override fun availableTracks(isText: Boolean): List<TrackChoice> = tracks

        override fun selectTrack(choice: TrackChoice) {
            lastSelected = choice
        }

        var attached: Triple<String, String, String?>? = null
        var attachResult = true

        var decoderValue: DecoderPreference = DecoderPreference.AUTO
        override val decoderPreference: DecoderPreference get() = decoderValue
        var decoderSwitchResult = true
        var lastDecoderRequest: DecoderPreference? = null

        override fun setDecoderPreference(preference: DecoderPreference): Boolean {
            lastDecoderRequest = preference
            if (decoderSwitchResult) decoderValue = preference
            return decoderSwitchResult
        }

        override fun attachExternalSubtitle(
            path: String,
            mimeType: String,
            languageTag: String?,
            label: String,
        ): Boolean {
            attached = Triple(path, mimeType, languageTag)
            return attachResult
        }

        override val zoomScale: Float
            get() = zoomValue

        override fun applyZoom(factor: Float): Float {
            zoomValue = (zoomValue * factor).coerceIn(PlaybackGateway.MIN_ZOOM, PlaybackGateway.MAX_ZOOM)
            return zoomValue
        }

        override fun setVolume(fraction: Float) {
            volumeValue = fraction.coerceIn(0f, 1f)
        }

        override fun setBrightness(fraction: Float): Boolean = brightnessOk

        override val volume: Float get() = volumeValue
        override val brightness: Float get() = 0.5f

        override fun resetZoom() {
            zoomValue = PlaybackGateway.MIN_ZOOM
        }

    }

    private class FakePlaybackDao : PlaybackDao {
        val states = mutableMapOf<String, PlaybackStateEntity>()
        val recent = mutableListOf<RecentPlayEntity>()
        val preferences = mutableMapOf<String, PreferenceEntity>()
        private val positions = mutableMapOf<String, MutableStateFlow<Long?>>()

        override suspend fun upsertState(state: PlaybackStateEntity) {
            states[state.sourceUri] = state
        }

        override suspend fun stateFor(uri: String): PlaybackStateEntity? = states[uri]

        override fun observePosition(uri: String): Flow<Long?> =
            positions.getOrPut(uri) { MutableStateFlow(states[uri]?.positionMs) }

        override fun observeRecent(limit: Int): Flow<List<RecentPlayEntity>> =
            flowOf(recent.sortedByDescending { it.lastPlayedAt }.take(limit))

        override suspend fun upsertRecent(entity: RecentPlayEntity) {
            val i = recent.indexOfFirst { it.sourceUri == entity.sourceUri }
            if (i >= 0) recent[i] = entity else recent.add(entity)
        }

        override suspend fun deleteRecent(uri: String) {
            recent.removeAll { it.sourceUri == uri }
        }

        override suspend fun clearRecent() {
            recent.clear()
        }

        override suspend fun clearPlaybackState() {
            states.clear()
        }

        override suspend fun recentCount(): Int = recent.size

        override suspend fun insertHistory(item: HistoryEntity) {}
        override suspend fun historyFor(audioId: Long): HistoryEntity? = null
        override suspend fun updateHistory(item: HistoryEntity) {}
        override suspend fun putPreference(entity: PreferenceEntity) {
            preferences[entity.key] = entity
        }

        override suspend fun preference(key: String): PreferenceEntity? = preferences[key]
    }
}
