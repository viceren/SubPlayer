package com.replica.app.ui.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.replica.app.MainActivity
import com.replica.app.R

/**
 * 桌面音乐小组件（SPEC 音乐线）：展示当前/最近曲目，点按打开音乐页。
 * 播放状态由 [MusicWidgetProvider.update] 主动推送（不需要定时轮询）。
 */
class MusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
    }

    override fun onEnabled(context: Context) {
        updateAll(context, null, null)
    }

    companion object {
        private const val PREFS = "subplayer_music_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_SUBTITLE = "subtitle"

        /** 由音乐播放器在切歌/播放状态变化时调用，刷新所有小组件。 */
        fun updateAll(context: Context, title: String?, subtitle: String?) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_TITLE, title.orEmpty())
                .putString(KEY_SUBTITLE, subtitle.orEmpty())
                .apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, MusicWidgetProvider::class.java))
            ids.forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val title = prefs.getString(KEY_TITLE, "").orEmpty()
                .ifBlank { context.getString(R.string.widget_music_title) }
            val subtitle = prefs.getString(KEY_SUBTITLE, "").orEmpty()
                .ifBlank { context.getString(R.string.widget_music_subtitle) }
            val views = RemoteViews(context.packageName, R.layout.widget_music).apply {
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_subtitle, subtitle)
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, 0,
                        Intent(context, MainActivity::class.java).apply {
                            action = Intent.ACTION_MAIN
                            addCategory(Intent.CATEGORY_LAUNCHER)
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra("open_music", true)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            manager.updateAppWidget(id, views)
        }
    }
}
