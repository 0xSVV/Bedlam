package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

internal class RosePalette(private val colors: ColorScheme, private val dynamicColor: Boolean) {
    private val dark = colors.surface.luminance() < 0.5f
    private val deep = if (dark) colors.onPrimary else colors.onPrimaryContainer
    private val bright = if (dark) colors.primary else colors.inversePrimary
    private val primaryHighlight = if (dark) colors.onPrimaryContainer else colors.primaryContainer
    private val tertiaryHighlight = if (dark) colors.onTertiaryContainer else colors.tertiaryContainer

    val pigment = if (dark) colors.inversePrimary else colors.primary
    val ink = if (dynamicColor) {
        // Keep the heart dark enough for the white glyph in both theme modes.
        lerp(deep, if (dark) colors.surface else colors.onSurface, 0.36f)
    } else {
        lerp(Color(0xFF3B1024), deep, 0.45f)
    }
    val rimClosed = primaryHighlight
    val rimOpen = if (dynamicColor) {
        // The bright primary and container tones can be close on muted wallpapers.
        val highlight = lerp(primaryHighlight, tertiaryHighlight, 0.24f)
        lerp(highlight, if (dark) colors.onSurface else colors.surface, 0.32f)
    } else {
        tertiaryHighlight
    }

    // The dynamic bud starts muted, then opens into the wallpaper's primary hue.
    private val bud = if (dynamicColor) {
        lerp(pigment, colors.secondary, if (dark) 0.24f else 0.46f)
    } else {
        lerp(pigment, BedlamBloom, 0.26f)
    }
    private val bloom = if (dynamicColor) {
        lerp(pigment, bright, if (dark) 0.62f else 0.34f)
    } else {
        BedlamBloom
    }

    fun accent(stage: ConnectionButtonStage): Color = when (stage) {
        ConnectionButtonStage.Idle -> if (dynamicColor) bud else lerp(bud, bright, 0.22f)
        ConnectionButtonStage.Connecting -> lerp(bud, bloom, 0.44f)
        ConnectionButtonStage.Waiting -> lerp(bud, bloom, 0.33f)
        ConnectionButtonStage.Connected -> if (dynamicColor) bloom else lerp(bud, bloom, 0.83f)
        ConnectionButtonStage.Reconnecting -> lerp(colors.tertiary, colors.tertiaryContainer, 0.4f)
        ConnectionButtonStage.Failed -> lerp(colors.errorContainer, colors.error, if (dark) 0.28f else 0.76f)
    }
}

private val BedlamBloom = Color(0xFFDE4373)
