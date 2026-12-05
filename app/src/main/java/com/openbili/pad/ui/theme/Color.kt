package com.openbili.pad.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val BiliPink = Color(0xFFFB7299)
val BiliBlue = Color(0xFF00AEEC)

/** 自定义调色板，避免依赖 Material3 各版本会变动的颜色角色 */
data class BiliPalette(
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val pink: Color,
    val blue: Color,
    // 深色模式/浮层/气泡等补充角色（带默认值，旧调用点无需一次改全）
    val surfaceElevated: Color = surfaceAlt,
    val bubbleOther: Color = surfaceAlt,
    val bubbleMine: Color = pink,
    val onAccent: Color = Color.White,
    val pinkContainer: Color = Color(0xFFFFE4EC),
    val danger: Color = Color(0xFFE5484D),
    val dangerContainer: Color = Color(0xFFFFE8E8),
    val success: Color = Color(0xFF2BA471),
    val outlineVariant: Color = divider,
    val scrim: Color = Color(0x99000000),
    val qrBackground: Color = Color.White,
)

val LightPalette = BiliPalette(
    background = Color(0xFFF6F7F8),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFF1F2F3),
    textPrimary = Color(0xFF18191C),
    textSecondary = Color(0xFF9499A0),
    divider = Color(0xFFE3E5E7),
    pink = BiliPink,
    blue = BiliBlue,
    surfaceElevated = Color(0xFFFFFFFF),
    bubbleOther = Color(0xFFF1F2F3),
    bubbleMine = BiliPink,
    onAccent = Color.White,
    pinkContainer = Color(0xFFFFE4EC),
    danger = Color(0xFFE5484D),
    dangerContainer = Color(0xFFFFE8E8),
    success = Color(0xFF2BA471),
    outlineVariant = Color(0xFFE3E5E7),
    scrim = Color(0x99000000),
    qrBackground = Color.White,
)

val DarkPalette = BiliPalette(
    background = Color(0xFF17181A),
    surface = Color(0xFF212225),
    surfaceAlt = Color(0xFF2B2D31),
    textPrimary = Color(0xFFE3E5E7),
    textSecondary = Color(0xFF7C838B),
    divider = Color(0xFF2F3134),
    pink = BiliPink,
    blue = BiliBlue,
    surfaceElevated = Color(0xFF2B2D31),
    bubbleOther = Color(0xFF2B2D31),
    bubbleMine = BiliPink,
    onAccent = Color.White,
    pinkContainer = Color(0xFF3A2530),
    danger = Color(0xFFFF6B6B),
    dangerContainer = Color(0xFF3A2325),
    success = Color(0xFF4CC38A),
    outlineVariant = Color(0xFF3A3C40),
    scrim = Color(0xB3000000),
    qrBackground = Color(0xFFFFFFFF),
)

val LocalBiliPalette = staticCompositionLocalOf { LightPalette }
