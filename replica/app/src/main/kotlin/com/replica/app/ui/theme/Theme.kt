package com.replica.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat

/**
 * 颜色取自真机 NeoPlayer 1.8.5 的截屏采样：
 * 背景近白 #F6F8FC、标题深蓝 #16233D、当前导航项淡紫圆 #D9D5F3、文件图标石板蓝 #7C93BC、chip #E7ECF5。
 * 暗色主题做同构降级，保持对比度。
 */
object NeoColors {
    val Background = Color(0xFFF6F8FC)
    val OnBackground = Color(0xFF16233D)
    val SecondaryText = Color(0xFF6B7789)
    val NavActive = Color(0xFFD9D5F3)
    val Chip = Color(0xFFE7ECF5)
    val ChipText = Color(0xFF44506B)
    val FolderIcon = Color(0xFF7C93BC)
    val FolderSolid = Color(0xFF7891BC)
    val ServerIcon = Color(0xFFB6B2CC)
    val FilledIcon = Color(0xFF2F3A52)

    val DarkBackground = Color(0xFF101623)
    val DarkOnBackground = Color(0xFFE8EDF7)
    val DarkSecondary = Color(0xFF98A3B8)
    val DarkNavActive = Color(0xFF33355A)
    val DarkChip = Color(0xFF222A3D)
    val DarkFolderIcon = Color(0xFF5C7196)

    val Primary = Color(0xFF2B5ACF)
}

private val LightScheme = lightColorScheme(
    primary = NeoColors.Primary,
    onPrimary = Color.White,
    secondary = NeoColors.SecondaryText,
    background = NeoColors.Background,
    onBackground = NeoColors.OnBackground,
    surface = NeoColors.Background,
    onSurface = NeoColors.OnBackground,
    surfaceVariant = NeoColors.Chip,
    onSurfaceVariant = NeoColors.ChipText,
    outline = Color(0xFFD4DCEA),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7FA7F5),
    onPrimary = Color(0xFF06142E),
    secondary = NeoColors.DarkSecondary,
    background = NeoColors.DarkBackground,
    onBackground = NeoColors.DarkOnBackground,
    surface = NeoColors.DarkBackground,
    onSurface = NeoColors.DarkOnBackground,
    surfaceVariant = NeoColors.DarkChip,
    onSurfaceVariant = NeoColors.DarkSecondary,
    outline = Color(0xFF39435C),
)

@Composable
fun SubPlayerTheme(
    // 原版固定浅色主题（manifest 里是 Theme.mpvex，未用 DayNight）；真机截屏即浅色。
    // 保留 darkTheme 参数，将来加“深色模式”开关时再打开。
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DarkScheme else LightScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = scheme.background.toArgb()
            window.navigationBarColor = scheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** 当前主题下的语义色，避免在每个界面里反复判断 darkTheme。 */
@Composable
fun neoColors(darkTheme: Boolean = false): NeoPalette {
    val base = if (darkTheme) DarkPalette else LightPalette
    if (darkTheme) return base // 深色主题下壁纸色不适用，保持暗色语义
    val context = LocalContext.current
    val wallpaper = com.replica.app.settings.AppPrefs.wallpaper(context)
    val bg = com.replica.app.settings.AppPrefs.wallpaperBackgroundColor(wallpaper)
    return base.copy(background = Color(bg))
}

private val LightPalette = NeoPalette(
    background = NeoColors.Background,
    title = NeoColors.OnBackground,
    secondaryText = NeoColors.SecondaryText,
    navActive = NeoColors.NavActive,
    chip = NeoColors.Chip,
    chipText = NeoColors.ChipText,
    iconTint = NeoColors.FolderIcon,
    serverIcon = NeoColors.ServerIcon,
    filledIcon = NeoColors.FilledIcon,
    folderIcon = NeoColors.FolderSolid,
    folderGlyph = Color(0xFFF2F6FF),
)

private val DarkPalette = NeoPalette(
    background = NeoColors.DarkBackground,
    title = NeoColors.DarkOnBackground,
    secondaryText = NeoColors.DarkSecondary,
    navActive = NeoColors.DarkNavActive,
    chip = NeoColors.DarkChip,
    chipText = NeoColors.DarkSecondary,
    iconTint = NeoColors.DarkFolderIcon,
    serverIcon = NeoColors.DarkFolderIcon,
    filledIcon = NeoColors.DarkSecondary,
    folderIcon = NeoColors.DarkFolderIcon,
    folderGlyph = NeoColors.DarkOnBackground,
)

data class NeoPalette(
    val background: Color,
    val title: Color,
    val secondaryText: Color,
    val navActive: Color,
    val chip: Color,
    val chipText: Color,
    val iconTint: Color,
    val serverIcon: Color,
    val filledIcon: Color,
    /** 文件夹：容器实心石板蓝 + 白色字形，对齐原版截屏里的实心方块。 */
    val folderIcon: Color,
    val folderGlyph: Color,
)
