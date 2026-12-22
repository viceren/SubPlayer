package com.replica.app.di

import androidx.room.Room
import com.replica.core.common.AppDispatchers
import com.replica.core.common.DefaultAppDispatchers
import com.replica.core.data.local.AppDatabase
import com.replica.core.data.local.dao.DownloadDao
import com.replica.core.data.local.dao.PlaybackDao
import com.replica.core.data.local.dao.SubtitleDao
import com.replica.core.download.engine.DirectChunkEngine
import com.replica.core.download.engine.DownloadEngine
import com.replica.core.download.engine.HlsM3u8Engine
import com.replica.core.network.proxy.LocalStreamProxy
import com.replica.core.network.NetworkRepository
import com.replica.core.network.client.ClientFactory
import com.replica.app.ui.LocalFilesViewModel
import com.replica.app.ui.LocalMediaScanner
import com.replica.app.ui.FolderContentsViewModel
import com.replica.app.ui.RecentPlayViewModel
import com.replica.core.subtitle.SubtitleProvider
import com.replica.core.subtitle.ApiKeyStore
import com.replica.core.subtitle.SubtitleRepository
import com.replica.core.subtitle.providers.HttpSubtitleClient
import com.replica.core.subtitle.providers.OpenSubtitlesProvider
import com.replica.core.subtitle.providers.SubdlProvider
import com.replica.core.subtitle.providers.WyzieProvider
import com.replica.core.subtitle.providers.XunleiProvider
import com.replica.core.ai.AiHttpClient
import com.replica.core.ai.OpenAiCompatibleProvider
import com.replica.app.security.EncryptedApiKeyStore
import com.replica.app.subtitle.SubtitleCacheImpl
import org.koin.core.module.dsl.viewModel
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {

    single<AppDispatchers> { DefaultAppDispatchers() }

    single {
        OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    single {
        Room.databaseBuilder(get(), AppDatabase::class.java, AppDatabase.NAME)
            // v1 → v2 显式迁移：只加表，不清用户已存的播放记录
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
    }

    single<DownloadDao> { get<AppDatabase>().downloadDao() }
    single<SubtitleDao> { get<AppDatabase>().subtitleDao() }
    single<PlaybackDao> { get<AppDatabase>().playbackDao() }
    single { get<AppDatabase>().networkConnectionDao() }

    single { DirectChunkEngine(get()) }

    single<DownloadEngine> { get<DirectChunkEngine>() }

    single { HlsM3u8Engine(get()) }

    // DLNA 投屏：SSDP 发现 + SOAP 控制，OkHttp 走同一个超时客户端配置
    single { com.replica.core.network.dlna.DlnaController() }

    // 下载中心：任务落 download_items，字节搬运交给服务里的两个引擎
    single { com.replica.app.download.DownloadManager(androidContext(), get()) }
    viewModel {
        com.replica.app.ui.download.DownloadViewModel(get(), get())
    }

    // 复刻文档 7.3：只绑回环、只服务已注册任务
    single { LocalStreamProxy() }

    // ---- 本地文件主界面：真实扫描 MediaStore 视频目录（替代示例数据） ----
    single { LocalMediaScanner(get(), get()) }
    viewModel { com.replica.app.ui.mpv.MpvKernelViewModel(androidContext(), get()) }
    viewModel { LocalFilesViewModel(get()) }
    viewModel { FolderContentsViewModel(get()) }
    viewModel { RecentPlayViewModel(get(), get()) }

    // ---- 本地网络浏览（WebDAV/SMB/FTP/SFTP） ----
    // 凭据经 ApiKeyStore 按 secretRef 取用，不落 Room
    single {
        ClientFactory(
            secretProvider = { get<ApiKeyStore>().get(it).orEmpty() },
            okHttpClient = get(),
        )
    }
    single { NetworkRepository(get(), get(), get()) }
    viewModel { com.replica.app.ui.network.NetworkViewModel(get(), get()) }
    // 远程播放闭环：把网络文件经只绑回环的 LocalStreamProxy 喂给播放器
    single {
        com.replica.app.player.RemotePlaybackController(
            context = androidContext(),
            repository = get(),
            proxy = get(),
        )
    }

    // ---- 密钥与缓存（凭据加密存储，排除出备份，见 manifest） ----
    // 凭据存储只留一个实例；字幕四源/网络凭据/云端 AI 全部按 ApiKeyStore 接口取用
    single<ApiKeyStore> { EncryptedApiKeyStore(androidContext()) }
    // 必须按接口注册：SubtitleRepository 构造参数是 SubtitleCache 接口，
    // 只注册实现类 Koin 解析不到（播放器一开检索就崩，模拟器实测）。
    single<com.replica.core.subtitle.SubtitleRepository.SubtitleCache> { SubtitleCacheImpl(get()) }

    // ---- 字幕四源 ----
    single { HttpSubtitleClient.create() }
    single { java.io.File(get<android.content.Context>().filesDir, "subtitles").apply { mkdirs() } }
    single<SubtitleProvider>(named("opensubtitles")) { OpenSubtitlesProvider(apiKeyStore = get(), client = get(), cacheDir = get()) }
    single<SubtitleProvider>(named("subdl")) { SubdlProvider(apiKeyStore = get(), client = get(), cacheDir = get()) }
    single<SubtitleProvider>(named("wyzie")) { WyzieProvider(apiKeyStore = get(), client = get(), cacheDir = get()) }
    single<SubtitleProvider>(named("xunlei")) { XunleiProvider(apiKeyStore = get(), client = get(), cacheDir = get()) }
    single {
        SubtitleRepository(
            providers = listOf(
                get<SubtitleProvider>(named("opensubtitles")),
                get<SubtitleProvider>(named("subdl")),
                get<SubtitleProvider>(named("wyzie")),
                get<SubtitleProvider>(named("xunlei")),
            ),
            apiKeyStore = get(),
            cache = get(),
        )
    }

    // ---- 云端 AI（key 用户自备；端侧模型下载属于后续里程碑） ----
    single { AiHttpClient.create() }
    // 端侧 ASR 模型目录：app 专属目录，凭证/模型都不随包发布
    single {
        java.io.File(androidContext().filesDir, "asr_models").apply { mkdirs() }
    }
    single { com.replica.core.ai.AsrModelManager(get(), get()) }
    single { com.replica.core.ai.AsrModelPackManager(get(), get()) }
    single { com.replica.app.ui.ai.OnDeviceAsr() }
    viewModel { com.replica.app.ui.asr.AsrModelsViewModel(get()) }
    single<OpenAiCompatibleProvider>(named("openai")) {
        OpenAiCompatibleProvider(
            id = "openai",
            baseUrl = "https://api.openai.com",
            apiKeyProvider = { get<ApiKeyStore>().get("openai") },
            client = get(),
        )
    }
    viewModel {
        com.replica.app.ui.ai.AiSubtitleViewModel(
            androidContext(),
            get<com.replica.core.ai.OpenAiCompatibleProvider>(named("openai")),
            get(),
            get(),
            get(),
        )
    }

    // ---- 弹幕（dandanplay 兼容）----
    single { com.replica.core.danmu.DanmakuClient() }
    viewModel { com.replica.app.ui.danmu.DanmakuViewModel(get(), get()) }
    viewModel { com.replica.app.ui.danmu.DanmakuOverlayViewModel(get(), get()) }

    // ---- 设置中心 ----
    viewModel { com.replica.app.settings.SettingsViewModel(androidContext(), get(), get()) }

    // ---- 隐私与数据管理 ----
    viewModel { com.replica.app.ui.privacy.PrivacyViewModel(get()) }

}
