package ru.shapovalov.bedlam.feature.dashboard.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.ExperimentalDecomposeApi
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.predictiveBackAnimation
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardContainerComponent
import ru.shapovalov.bedlam.feature.dashboard.presentation.DashboardContainerComponent.Child
import ru.shapovalov.bedlam.feature.profileconfig.ui.ProfileConfigContent
import ru.shapovalov.bedlam.feature.session.ui.SessionContent
import ru.shapovalov.bedlam.feature.session.ui.SpeedTestScreen

@OptIn(ExperimentalDecomposeApi::class)
@Composable
fun DashboardContainerContent(
    component: DashboardContainerComponent,
    modifier: Modifier = Modifier,
    rootChrome: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    var sessionMasked by rememberSaveable { mutableStateOf(false) }
    Children(
        stack = component.childStack,
        modifier = modifier.fillMaxSize(),
        animation = predictiveBackAnimation(
            backHandler = component.backHandler,
            fallbackAnimation = stackAnimation(fade()),
            onBack = component::onBack,
        ),
    ) { created ->
        when (val child = created.instance) {
            is Child.Root -> rootChrome { DashboardContent(child.component) }
            is Child.Session -> SubScreenMaxWidth {
                SessionContent(
                    component = child.component,
                    masked = sessionMasked,
                    onMaskedChange = { sessionMasked = it },
                )
            }
            is Child.SpeedTest -> SpeedTestScreen(onBack = child.onBack)
            is Child.ProfileConfig -> SubScreenMaxWidth { ProfileConfigContent(child.component) }
        }
    }
    DashboardImportSheet(component.dashboard)
}

@Composable
private fun SubScreenMaxWidth(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(modifier = Modifier.widthIn(max = SubScreenContentMaxWidth).fillMaxSize()) {
            content()
        }
    }
}

private val SubScreenContentMaxWidth = 840.dp
