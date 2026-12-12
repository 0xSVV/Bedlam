package ru.shapovalov.bedlam.feature.settings.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.openUrl
import ru.shapovalov.bedlam.ui.markdown.MarkdownBlock
import ru.shapovalov.bedlam.ui.markdown.MarkdownBlockContent
import ru.shapovalov.bedlam.ui.markdown.MarkdownParser
import ru.shapovalov.bedlam.ui.markdown.markdownBlockSpacing
import ru.shapovalov.bedlam.ui.theme.spacing
import ru.shapovalov.hysteria.api.HysteriaCore

@Composable
fun AboutContent(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val appVersion = remember(context) { context.appVersionName() }
    val readme by produceState(initialValue = emptyList<MarkdownBlock>(), context) {
        value = withContext(Dispatchers.IO) { context.readReadme() }
    }
    AboutPage(
        appVersion = appVersion,
        hysteriaVersion = HysteriaCore.VERSION,
        readme = readme,
        onBack = onBack,
        onOpenUrl = remember(context) { { url: String -> context.openUrl(url) } },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutPage(
    appVersion: String,
    hysteriaVersion: String,
    readme: List<MarkdownBlock>,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val topBarBottomPx = WindowInsets.safeDrawing.getTop(density) +
        with(density) { TopAppBarDefaults.TopAppBarExpandedHeight.roundToPx() }
    val fadeDistancePx = with(density) { AboutTopBarFadeDistance.toPx() }
    val collapseProgressState = remember(listState, topBarBottomPx, fadeDistancePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                val headerItem = listState.layoutInfo.visibleItemsInfo.firstOrNull()
                if (headerItem == null) {
                    0f
                } else {
                    val headerBottom = headerItem.offset + headerItem.size
                    ((topBarBottomPx + fadeDistancePx - headerBottom) / fadeDistancePx)
                        .coerceIn(0f, 1f)
                }
            }
        }
    }
    val isLightTopBar = MaterialTheme.colorScheme.surfaceContainer.luminance() > 0.5f
    val darkStatusBarIcons by remember(collapseProgressState, isLightTopBar) {
        derivedStateOf { isLightTopBar && collapseProgressState.value > 0.5f }
    }
    val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues()
    var readmeExpanded by rememberSaveable { mutableStateOf(false) }

    StatusBarIconsEffect(darkIcons = darkStatusBarIcons)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomInset.calculateBottomPadding() + spacing.xLarge),
        ) {
            item(key = "header", contentType = "header") {
                AboutHeader(
                    appVersion = appVersion,
                    hysteriaVersion = hysteriaVersion,
                )
            }
            item(key = "links", contentType = "links") {
                Column(
                    modifier = Modifier
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                        .fillMaxWidth()
                        .padding(horizontal = spacing.large)
                        .padding(top = spacing.large),
                    verticalArrangement = Arrangement.spacedBy(AboutLinkGap),
                ) {
                    AboutLinkItem(
                        icon = R.drawable.ic_code,
                        title = stringResource(R.string.settings_about_github_title),
                        subtitle = stringResource(R.string.settings_about_github_subtitle),
                        isFirst = true,
                        isLast = false,
                        onClick = { onOpenUrl(SOURCE_URL) },
                    )
                    AboutLinkItem(
                        icon = R.drawable.ic_balance,
                        title = stringResource(R.string.settings_about_license_title),
                        subtitle = stringResource(R.string.settings_about_license_subtitle),
                        isFirst = false,
                        isLast = true,
                        onClick = { onOpenUrl(LICENSE_URL) },
                    )
                }
            }
            if (readme.isNotEmpty()) {
                item(key = "readme-toggle", contentType = "readme-toggle") {
                    AboutReadmeToggle(
                        expanded = readmeExpanded,
                        onToggle = { readmeExpanded = !readmeExpanded },
                        modifier = Modifier
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                            )
                            .fillMaxWidth()
                            .padding(horizontal = spacing.large)
                            .padding(top = spacing.large),
                    )
                }
                if (readmeExpanded) {
                    itemsIndexed(
                        items = readme,
                        key = { index, _ -> index },
                        contentType = { _, block -> block::class },
                    ) { index, block ->
                        MarkdownBlockContent(
                            block = block,
                            onOpenUrl = onOpenUrl,
                            modifier = Modifier
                                .animateItem()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                                )
                                .fillMaxWidth()
                                .padding(horizontal = spacing.large)
                                .padding(top = if (index == 0) spacing.large else markdownBlockSpacing(block)),
                        )
                    }
                }
            }
        }
        AboutTopBar(
            collapseProgress = { collapseProgressState.value },
            onBack = onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutReadmeToggle(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "about-readme-chevron",
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AboutLinkOuterRadius),
        color = colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AboutLinkMinHeight)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(AboutLinkBadgeSize)
                    .clip(CircleShape)
                    .background(colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_notes),
                    contentDescription = null,
                    tint = colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(AboutLinkBadgeIconSize),
                )
            }
            Spacer(Modifier.width(spacing.large))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AboutLinkSubtitleGap),
            ) {
                Text(
                    text = stringResource(R.string.settings_about_readme_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        if (expanded) {
                            R.string.settings_about_readme_subtitle_expanded
                        } else {
                            R.string.settings_about_readme_subtitle_collapsed
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(spacing.small))
            Icon(
                painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(AboutLinkTrailingIconSize)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutLinkItem(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val colorScheme = MaterialTheme.colorScheme
    val topRadius = if (isFirst) AboutLinkOuterRadius else AboutLinkInnerRadius
    val bottomRadius = if (isLast) AboutLinkOuterRadius else AboutLinkInnerRadius
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            topStart = topRadius,
            topEnd = topRadius,
            bottomStart = bottomRadius,
            bottomEnd = bottomRadius,
        ),
        color = colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AboutLinkMinHeight)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(AboutLinkBadgeSize)
                    .clip(CircleShape)
                    .background(colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(AboutLinkBadgeIconSize),
                )
            }
            Spacer(Modifier.width(spacing.large))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AboutLinkSubtitleGap),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(spacing.small))
            Icon(
                painter = painterResource(R.drawable.ic_open_in_new),
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AboutLinkTrailingIconSize),
            )
        }
    }
}

@Composable
private fun AboutHeader(
    appVersion: String,
    hysteriaVersion: String,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val backgroundColor = MaterialTheme.colorScheme.background
    val isDarkSurface = backgroundColor.luminance() < 0.5f
    val appLabel = stringResource(R.string.settings_about_version_app, appVersion)
    val hysteriaLabel = stringResource(R.string.settings_about_version_hysteria, hysteriaVersion)
    val labelStyle = MaterialTheme.typography.labelLarge.copy(shadow = AboutHeaderTextShadow)
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val windowHeight = with(density) { windowSize.height.toDp() }
    val maxHeight = minOf(AboutHeaderMaxHeight, windowHeight * ABOUT_HEADER_MAX_WINDOW_FRACTION)
    val headerImageWidth = with(density) { (maxHeight * ABOUT_HEADER_ASPECT_RATIO).roundToPx() }
    val targetWidth = minOf(windowSize.width, headerImageWidth).coerceAtLeast(1)
    val resources = LocalResources.current
    val bitmap by produceState(AboutHeaderImage.cached(targetWidth), resources, targetWidth) {
        value = AboutHeaderImage.load(resources, targetWidth)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(AboutHeaderBackdrop)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            ),
    ) {
        Box(
            modifier = Modifier.headerSize(
                maxHeight = maxHeight,
            ),
        ) {
            bitmap?.let { image ->
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .aspectRatio(ABOUT_HEADER_ASPECT_RATIO, matchHeightConstraintsFirst = true),
                    contentScale = ContentScale.Crop,
                )
            }
            if (isDarkSurface) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(AboutHeaderBottomFadeHeight)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, backgroundColor),
                            )
                        ),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = spacing.large, bottom = spacing.xLarge),
            ) {
                Text(text = appLabel, color = AboutHeaderContentColor, style = labelStyle)
                Text(
                    text = hysteriaLabel,
                    color = AboutHeaderContentColor.copy(alpha = SECONDARY_VERSION_ALPHA),
                    style = labelStyle,
                )
            }
        }
    }
}

private fun Modifier.headerSize(maxHeight: Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = minOf((width / ABOUT_HEADER_ASPECT_RATIO).toInt(), maxHeight.roundToPx())
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

@Composable
private fun StatusBarIconsEffect(darkIcons: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, darkIcons) {
            val window = view.context.findActivity()?.window ?: return@DisposableEffect onDispose {}
            val controller = WindowCompat.getInsetsController(window, view)
            val previous = controller.isAppearanceLightStatusBars
            controller.isAppearanceLightStatusBars = darkIcons
            onDispose { controller.isAppearanceLightStatusBars = previous }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutTopBar(
    collapseProgress: () -> Float,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surfaceContainer = colors.surfaceContainer
    val titleSlidePx = with(LocalDensity.current) { AboutTopBarTitleSlide.toPx() }

    TopAppBar(
        modifier = Modifier.drawBehind {
            val progress = collapseProgress()
            if (progress > 0f) {
                drawRect(surfaceContainer.copy(alpha = progress))
            }
        },
        title = {
            Text(
                text = stringResource(R.string.settings_about_title),
                modifier = Modifier.graphicsLayer {
                    val progress = collapseProgress()
                    alpha = progress
                    translationY = (1f - progress) * titleSlidePx
                },
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                AboutBackIcon(
                    collapseProgress = collapseProgress,
                    collapsedColor = colors.onSurface,
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            titleContentColor = colors.onSurface,
        ),
    )
}

@Composable
private fun AboutBackIcon(
    collapseProgress: () -> Float,
    collapsedColor: Color,
) {
    val tint = lerp(AboutHeaderContentColor, collapsedColor, collapseProgress())
    Icon(
        painter = painterResource(R.drawable.ic_arrow_back),
        contentDescription = stringResource(R.string.action_back),
        tint = tint,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun Context.appVersionName(): String = runCatching {
    packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
}.getOrDefault("")

private fun Context.readReadme(): List<MarkdownBlock> = runCatching {
    assets.open(README_ASSET).bufferedReader().use { MarkdownParser(README_URL).parse(it.readText()) }
}.getOrDefault(emptyList())

private const val SOURCE_URL = "https://github.com/0xSVV/Bedlam"
private const val LICENSE_URL = "$SOURCE_URL/blob/master/LICENSE"
internal const val README_URL = "$SOURCE_URL/blob/master/README.md"
private const val README_ASSET = "README.md"
private const val ABOUT_HEADER_ASPECT_RATIO = 2f
private const val ABOUT_HEADER_MAX_WINDOW_FRACTION = 0.5f
private const val SECONDARY_VERSION_ALPHA = 0.72f
private val AboutHeaderMaxHeight = 320.dp
private val AboutHeaderBottomFadeHeight = 28.dp
private val AboutTopBarFadeDistance = 72.dp
private val AboutTopBarTitleSlide = 8.dp
private val AboutHeaderBackdrop = Color(0xFF030003)
private val AboutHeaderContentColor = Color.White
private val AboutHeaderTextShadow = Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 8f)
private val AboutLinkOuterRadius = 20.dp
private val AboutLinkInnerRadius = 4.dp
private val AboutLinkGap = 2.dp
private val AboutLinkMinHeight = 68.dp
private val AboutLinkBadgeSize = 40.dp
private val AboutLinkBadgeIconSize = 22.dp
private val AboutLinkTrailingIconSize = 20.dp
private val AboutLinkSubtitleGap = 2.dp
