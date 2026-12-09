package com.subplayer.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Design tokens sampled from the reference app's screens (see docs/SPEC.md §4).
 *
 * The properties are Compose state so a theme switch repaints every screen that
 * reads them; palettes are swapped by [applyPalette] from [SubPlayerTheme].
 * (A CompositionLocal would be cleaner; this keeps the existing call sites.)
 */
object Tokens {
  var Bg by mutableStateOf(LIGHT_BG)
    internal set
  var Title by mutableStateOf(LIGHT_TITLE)
    internal set
  var TextPrimary by mutableStateOf(LIGHT_TEXT_PRIMARY)
    internal set
  var TextSecondary by mutableStateOf(LIGHT_TEXT_SECONDARY)
    internal set
  var TextTertiary by mutableStateOf(LIGHT_TEXT_TERTIARY)
    internal set
  var IconIdle by mutableStateOf(LIGHT_ICON_IDLE)
    internal set
  var AccentSoft by mutableStateOf(LIGHT_ACCENT_SOFT)
    internal set
  var AccentDeep by mutableStateOf(LIGHT_ACCENT_DEEP)
    internal set
  var AccentText by mutableStateOf(LIGHT_ACCENT_TEXT)
    internal set
  var ChipBg by mutableStateOf(LIGHT_CHIP_BG)
    internal set
  var FolderIconBg by mutableStateOf(LIGHT_FOLDER_BG)
    internal set
  var FolderIcon by mutableStateOf(LIGHT_FOLDER_ICON)
    internal set
  var PlayerAccent by mutableStateOf(LIGHT_PLAYER_ACCENT)
    internal set
  var Divider by mutableStateOf(LIGHT_DIVIDER)
    internal set
  var CardBg by mutableStateOf(LIGHT_CARD_BG)
    internal set
}

// Light palette — sampled from the original screens.
private val LIGHT_BG = Color(0xFFFAF8FE)
private val LIGHT_TITLE = Color(0xFF505D87)
private val LIGHT_TEXT_PRIMARY = Color(0xFF303239)
private val LIGHT_TEXT_SECONDARY = Color(0xFF5D5F67)
private val LIGHT_TEXT_TERTIARY = Color(0xFF7C7F8C)
private val LIGHT_ICON_IDLE = Color(0xFF4C5162)
private val LIGHT_ACCENT_SOFT = Color(0xFFBCCAFB)
private val LIGHT_ACCENT_DEEP = Color(0xFF4B3886)
private val LIGHT_ACCENT_TEXT = Color(0xFF34426B)
private val LIGHT_CHIP_BG = Color(0xFFE7E7F0)
private val LIGHT_FOLDER_BG = Color(0xFFDDE3F0)
private val LIGHT_FOLDER_ICON = Color(0xFF747FA1)
private val LIGHT_PLAYER_ACCENT = Color(0xFF4F5D87)
private val LIGHT_DIVIDER = Color(0xFFE4E6F0)
private val LIGHT_CARD_BG = Color(0xFFFFFFFF)

// Dark palette — same hue family, inverted lightness.
private val DARK_BG = Color(0xFF12121A)
private val DARK_TITLE = Color(0xFFB6C1E4)
private val DARK_TEXT_PRIMARY = Color(0xFFE7E9F2)
private val DARK_TEXT_SECONDARY = Color(0xFFB6BAC9)
private val DARK_TEXT_TERTIARY = Color(0xFF878C9C)
private val DARK_ICON_IDLE = Color(0xFFC3C8D8)
private val DARK_ACCENT_SOFT = Color(0xFF3A4470)
private val DARK_ACCENT_DEEP = Color(0xFF9A86E0)
private val DARK_ACCENT_TEXT = Color(0xFFE2E7FA)
private val DARK_CHIP_BG = Color(0xFF23242F)
private val DARK_FOLDER_BG = Color(0xFF2A2C3B)
private val DARK_FOLDER_ICON = Color(0xFF9AA5C6)
private val DARK_PLAYER_ACCENT = Color(0xFF7C8CC0)
private val DARK_DIVIDER = Color(0xFF2B2D3A)
private val DARK_CARD_BG = Color(0xFF1A1B24)

private fun applyPalette(dark: Boolean) {
  if (dark) {
    Tokens.Bg = DARK_BG
    Tokens.Title = DARK_TITLE
    Tokens.TextPrimary = DARK_TEXT_PRIMARY
    Tokens.TextSecondary = DARK_TEXT_SECONDARY
    Tokens.TextTertiary = DARK_TEXT_TERTIARY
    Tokens.IconIdle = DARK_ICON_IDLE
    Tokens.AccentSoft = DARK_ACCENT_SOFT
    Tokens.AccentDeep = DARK_ACCENT_DEEP
    Tokens.AccentText = DARK_ACCENT_TEXT
    Tokens.ChipBg = DARK_CHIP_BG
    Tokens.FolderIconBg = DARK_FOLDER_BG
    Tokens.FolderIcon = DARK_FOLDER_ICON
    Tokens.PlayerAccent = DARK_PLAYER_ACCENT
    Tokens.Divider = DARK_DIVIDER
    Tokens.CardBg = DARK_CARD_BG
  } else {
    Tokens.Bg = LIGHT_BG
    Tokens.Title = LIGHT_TITLE
    Tokens.TextPrimary = LIGHT_TEXT_PRIMARY
    Tokens.TextSecondary = LIGHT_TEXT_SECONDARY
    Tokens.TextTertiary = LIGHT_TEXT_TERTIARY
    Tokens.IconIdle = LIGHT_ICON_IDLE
    Tokens.AccentSoft = LIGHT_ACCENT_SOFT
    Tokens.AccentDeep = LIGHT_ACCENT_DEEP
    Tokens.AccentText = LIGHT_ACCENT_TEXT
    Tokens.ChipBg = LIGHT_CHIP_BG
    Tokens.FolderIconBg = LIGHT_FOLDER_BG
    Tokens.FolderIcon = LIGHT_FOLDER_ICON
    Tokens.PlayerAccent = LIGHT_PLAYER_ACCENT
    Tokens.Divider = LIGHT_DIVIDER
    Tokens.CardBg = LIGHT_CARD_BG
  }
}

private val LightColors = lightColorScheme(
  primary = LIGHT_ACCENT_DEEP,
  onPrimary = Color.White,
  primaryContainer = LIGHT_ACCENT_SOFT,
  onPrimaryContainer = LIGHT_ACCENT_TEXT,
  secondary = LIGHT_PLAYER_ACCENT,
  background = LIGHT_BG,
  onBackground = LIGHT_TEXT_PRIMARY,
  surface = LIGHT_BG,
  onSurface = LIGHT_TEXT_PRIMARY,
  surfaceVariant = LIGHT_CHIP_BG,
  onSurfaceVariant = LIGHT_TEXT_SECONDARY,
  outline = LIGHT_DIVIDER,
)

private val DarkColors = darkColorScheme(
  primary = DARK_ACCENT_DEEP,
  onPrimary = Color(0xFF14121F),
  primaryContainer = DARK_ACCENT_SOFT,
  onPrimaryContainer = DARK_ACCENT_TEXT,
  secondary = DARK_PLAYER_ACCENT,
  background = DARK_BG,
  onBackground = DARK_TEXT_PRIMARY,
  surface = DARK_BG,
  onSurface = DARK_TEXT_PRIMARY,
  surfaceVariant = DARK_CHIP_BG,
  onSurfaceVariant = DARK_TEXT_SECONDARY,
  outline = DARK_DIVIDER,
)

private val SubPlayerTypography = Typography(
  headlineLarge = TextStyle(
    fontWeight = FontWeight.Bold,
    fontSize = 34.sp,
    letterSpacing = 0.sp,
  ),
  titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 17.sp),
  bodyMedium = TextStyle(fontSize = 14.sp),
)

@Composable
fun SubPlayerTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
  SideEffect { applyPalette(darkTheme) }
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColors else LightColors,
    typography = SubPlayerTypography,
    content = content,
  )
}
