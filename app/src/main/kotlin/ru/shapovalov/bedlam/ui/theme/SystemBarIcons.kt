package ru.shapovalov.bedlam.ui.theme

import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.view.WindowCompat

private data class BarIcons(val darkStatus: Boolean, val darkNavigation: Boolean?)

private val LocalBarOverrides = staticCompositionLocalOf<SnapshotStateList<State<BarIcons>>?> { null }

/** One writer for the window. An outgoing screen can only remove its own override. */
@Composable
internal fun ProvideSystemBarIcons(
    window: Window,
    darkIcons: Boolean,
    content: @Composable () -> Unit,
) {
    val overrides = remember { mutableStateListOf<State<BarIcons>>() }
    val current = overrides.lastOrNull()?.value
    val controller = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    SideEffect {
        controller.isAppearanceLightStatusBars = current?.darkStatus ?: darkIcons
        controller.isAppearanceLightNavigationBars = current?.darkNavigation ?: darkIcons
    }
    CompositionLocalProvider(LocalBarOverrides provides overrides, content = content)
}

@Composable
internal fun SystemBarIcons(darkStatus: Boolean, darkNavigation: Boolean? = null) {
    val overrides = LocalBarOverrides.current ?: return
    val icons = rememberUpdatedState(BarIcons(darkStatus, darkNavigation))
    DisposableEffect(overrides) {
        overrides.add(icons)
        onDispose { overrides.remove(icons) }
    }
}
