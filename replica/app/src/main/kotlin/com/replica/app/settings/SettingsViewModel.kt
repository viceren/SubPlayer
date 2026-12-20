package com.replica.app.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.replica.app.player.DecoderPreference
import com.replica.app.player.PlaybackKernel
import com.replica.app.player.PlayerHolder
import com.replica.core.common.AppDispatchers
import com.replica.core.data.local.dao.PlaybackDao
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 设置中心：深色模式、播放内核、解码档位等只读/可改偏好。 */
class SettingsViewModel(
    private val context: Context,
    private val dao: PlaybackDao,
    private val dispatchers: AppDispatchers,
) : ViewModel() {

    data class UiState(
        val darkTheme: Boolean = false,
        val kernel: PlaybackKernel = PlaybackKernel.EXOPLAYER,
        val decoder: DecoderPreference = DecoderPreference.AUTO,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = _state.value.copy(darkTheme = AppPrefs.isDarkTheme(context))
        viewModelScope.launch(dispatchers.io) {
            val kernel = runCatching { dao.preference(PlaybackKernel.PREFERENCE_KEY)?.stringValue }.getOrNull()
            val decoder = runCatching { dao.preference(PlayerHolder.KEY_DECODER)?.stringValue }.getOrNull()
            _state.value = _state.value.copy(
                kernel = PlaybackKernel.fromKey(kernel),
                decoder = DecoderPreference.fromKey(decoder),
            )
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        AppPrefs.setDarkTheme(context, enabled)
        _state.value = _state.value.copy(darkTheme = enabled)
    }
}
