package com.cipherwallet.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

object Cw {
    val Ink = Color(0xFF0B0B09)
    val Panel = Color(0xFF141411)
    val Panel2 = Color(0xFF1B1B17)
    val Panel3 = Color(0xFF24241E)
    val Line = Color(0xFF2B2A24)
    val Line2 = Color(0xFF3A3930)
    val Bone = Color(0xFFF2EFE5)
    val BoneDim = Color(0xFFD4D0C2)
    val Muted = Color(0xFF989486)
    val Dim = Color(0xFF646158)
    val Sand = Color(0xFFD6B58A)
    val SandBg = Color(0x1CD6B58A)
    val Danger = Color(0xFFE26856)
    val DangerBg = Color(0x1CE26856)
    val Ok = Color(0xFFA9C08B)
    val OkBg = Color(0x1CA9C08B)
}

val DisplayFont = FontFamily.Default
val MonoFont = FontFamily.Monospace
val HeavyWeight = FontWeight.Black

@Composable
fun CipherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cw.Bone,
            onPrimary = Cw.Ink,
            background = Cw.Ink,
            onBackground = Cw.Bone,
            surface = Cw.Panel,
            onSurface = Cw.Bone,
            secondary = Cw.Sand,
            onSecondary = Cw.Ink,
            error = Cw.Danger,
            onError = Cw.Ink
        ),
        content = content
    )
}
