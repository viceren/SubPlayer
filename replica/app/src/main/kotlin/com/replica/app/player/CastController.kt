package com.replica.app.player

import com.replica.core.network.dlna.DlnaController
import com.replica.core.network.dlna.DlnaProtocol

/**
 * 播放器侧的投屏抽象：发现设备 + 把当前媒体交给渲染端。
 * 单测用假实现覆盖状态机，真实实现是 [DlnaCastController]。
 */
interface CastController {
    suspend fun discover(): DiscoverResult
    suspend fun cast(device: DlnaProtocol.DlnaDevice, mediaUrl: String, title: String): Boolean
    suspend fun stop(device: DlnaProtocol.DlnaDevice): Boolean

    sealed interface DiscoverResult {
        data class Success(val devices: List<DlnaProtocol.DlnaDevice>) : DiscoverResult
        data class Failure(val reason: String) : DiscoverResult
    }
}

/** 把 core:network 的 DLNA 控制器接成播放器侧接口。 */
class DlnaCastController(
    private val controller: DlnaController,
) : CastController {

    override suspend fun discover(): CastController.DiscoverResult =
        when (val r = controller.discover()) {
            is DlnaController.DiscoverResult.Success ->
                CastController.DiscoverResult.Success(r.devices)
            is DlnaController.DiscoverResult.Failure ->
                CastController.DiscoverResult.Failure(r.reason)
        }

    override suspend fun cast(
        device: DlnaProtocol.DlnaDevice,
        mediaUrl: String,
        title: String,
    ): Boolean = controller.play(device, mediaUrl, title)

    override suspend fun stop(device: DlnaProtocol.DlnaDevice): Boolean = controller.stop(device)
}
