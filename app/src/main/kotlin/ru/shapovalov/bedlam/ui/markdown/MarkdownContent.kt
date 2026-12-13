package ru.shapovalov.bedlam.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import ru.shapovalov.bedlam.ui.theme.spacing

@Composable
fun MarkdownBlockContent(
    block: MarkdownBlock,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BlockContent(block = block, depth = 0, onOpenUrl = onOpenUrl, modifier = modifier)
}

@Composable
fun markdownBlockSpacing(block: MarkdownBlock): Dp = when {
    block is MarkdownBlock.Heading && block.level <= 2 -> MaterialTheme.spacing.xLarge
    block is MarkdownBlock.Heading -> MaterialTheme.spacing.large
    else -> MaterialTheme.spacing.medium
}

@Composable
private fun BlockContent(
    block: MarkdownBlock,
    depth: Int,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    when (block) {
        is MarkdownBlock.Heading -> InlineText(
            content = block.content,
            style = headingStyle(block.level),
            color = colors.onSurface,
            onOpenUrl = onOpenUrl,
            modifier = modifier.semantics { heading() },
        )

        is MarkdownBlock.Paragraph -> InlineText(
            content = block.content,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            onOpenUrl = onOpenUrl,
            modifier = modifier,
        )

        is MarkdownBlock.CodeBlock -> CodeBlockContent(code = block.code, modifier = modifier)
        is MarkdownBlock.Quote -> QuoteContent(block.blocks, depth, onOpenUrl, modifier)
        is MarkdownBlock.BulletList -> ListContent(block.items, depth, onOpenUrl, modifier) {
            BULLETS[depth % BULLETS.size]
        }

        is MarkdownBlock.OrderedList -> ListContent(block.items, depth, onOpenUrl, modifier) { index ->
            "${block.start + index}."
        }

        is MarkdownBlock.Table -> TableContent(block, onOpenUrl, modifier)
        MarkdownBlock.Rule -> HorizontalDivider(modifier = modifier, color = colors.outlineVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun headingStyle(level: Int): TextStyle = when (level) {
    1 -> MaterialTheme.typography.headlineMediumEmphasized
    2 -> MaterialTheme.typography.titleLargeEmphasized
    3 -> MaterialTheme.typography.titleMediumEmphasized
    else -> MaterialTheme.typography.titleSmallEmphasized
}

@Composable
private fun InlineText(
    content: List<MarkdownInline>,
    style: TextStyle,
    color: Color,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val text = remember(content, colors, onOpenUrl) { inlineText(content, colors, onOpenUrl) }
    Text(
        text = text,
        modifier = modifier,
        color = color,
        softWrap = softWrap,
        maxLines = if (softWrap) Int.MAX_VALUE else 1,
        overflow = if (softWrap) TextOverflow.Clip else TextOverflow.Ellipsis,
        style = style,
    )
}

private fun inlineText(
    content: List<MarkdownInline>,
    colors: ColorScheme,
    onOpenUrl: (String) -> Unit,
): AnnotatedString = buildAnnotatedString { appendInlines(content, colors, onOpenUrl) }

private fun AnnotatedString.Builder.appendInlines(
    content: List<MarkdownInline>,
    colors: ColorScheme,
    onOpenUrl: (String) -> Unit,
) {
    content.forEach { inline ->
        when (inline) {
            is MarkdownInline.Text -> append(inline.text)
            is MarkdownInline.Code -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = CODE_FONT_SCALE.em,
                    color = colors.onSurface,
                    background = colors.surfaceContainerHighest,
                ),
            ) {
                append('\u2009')
                append(inline.code)
                append('\u2009')
            }

            is MarkdownInline.Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlines(inline.content, colors, onOpenUrl)
            }

            is MarkdownInline.Strong -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                appendInlines(inline.content, colors, onOpenUrl)
            }

            is MarkdownInline.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(inline.content, colors, onOpenUrl)
            }

            is MarkdownInline.Link -> withLink(
                LinkAnnotation.Url(
                    url = inline.url,
                    styles = TextLinkStyles(
                        style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline),
                        pressedStyle = SpanStyle(background = colors.primary.copy(alpha = PRESSED_LINK_ALPHA)),
                    ),
                    linkInteractionListener = { onOpenUrl(inline.url) },
                ),
            ) {
                appendInlines(inline.content, colors, onOpenUrl)
            }

            MarkdownInline.LineBreak -> append('\n')
        }
    }
}

@Composable
private fun CodeBlockContent(code: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        SelectionContainer {
            Text(
                text = code,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(MaterialTheme.spacing.large),
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = false,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
}

@Composable
private fun QuoteContent(
    blocks: List<MarkdownBlock>,
    depth: Int,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val barColor = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = modifier
            .drawBehind {
                val barWidth = QuoteBarWidth.toPx()
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - barWidth else 0f
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(left, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = CornerRadius(barWidth / 2),
                )
            }
            .padding(start = QuoteBarWidth + MaterialTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
    ) {
        blocks.forEach { BlockContent(block = it, depth = depth, onOpenUrl = onOpenUrl) }
    }
}

@Composable
private fun ListContent(
    items: List<List<MarkdownBlock>>,
    depth: Int,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    marker: (Int) -> String,
) {
    val spacing = MaterialTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.small)) {
        items.forEachIndexed { index, item ->
            Row {
                Text(
                    text = marker(index),
                    modifier = Modifier
                        .widthIn(min = ListMarkerMinWidth)
                        .padding(end = spacing.small),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    item.forEach { BlockContent(block = it, depth = depth + 1, onOpenUrl = onOpenUrl) }
                }
            }
        }
    }
}

@Composable
private fun TableContent(
    table: MarkdownBlock.Table,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val colCount = table.alignments.size
    if (colCount == 0) return
    val rowCount = 1 + table.rows.size
    val headerBg = colors.surfaceContainerHigh
    val lineColor = colors.outlineVariant

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        border = BorderStroke(TableLineWidth, lineColor),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val minTableWidthPx = constraints.maxWidth
            val rowOffsets = remember(rowCount) { IntArray(rowCount + 1) }
            Layout(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .drawBehind {
                        if (rowOffsets.size > 1) {
                            val headerH = rowOffsets[1].toFloat()
                            if (headerH > 0f) {
                                drawRect(
                                    color = headerBg,
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, headerH),
                                )
                            }
                            val strokePx = TableLineWidth.toPx()
                            for (r in 1 until rowCount) {
                                val y = rowOffsets[r].toFloat()
                                drawLine(
                                    color = lineColor,
                                    start = Offset(0f, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = strokePx,
                                )
                            }
                        }
                    },
                content = {
                    // Emit cells row-by-row so TalkBack traverses across columns within each row.
                    for (c in 0 until colCount) {
                        TableCell(
                            content = table.header[c],
                            alignment = table.alignments[c],
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                            onOpenUrl = onOpenUrl,
                        )
                    }
                    table.rows.forEach { row ->
                        for (c in 0 until colCount) {
                            TableCell(
                                content = row[c],
                                alignment = table.alignments[c],
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                onOpenUrl = onOpenUrl,
                            )
                        }
                    }
                },
            ) { measurables, _ ->
                val colWidths = IntArray(colCount)
                for (r in 0 until rowCount) {
                    for (c in 0 until colCount) {
                        val idx = r * colCount + c
                        val intrinsic = measurables[idx].maxIntrinsicWidth(Constraints.Infinity)
                        if (intrinsic > colWidths[c]) colWidths[c] = intrinsic
                    }
                }
                val naturalWidth = colWidths.sum()
                if (naturalWidth < minTableWidthPx && colCount > 0) {
                    val extra = minTableWidthPx - naturalWidth
                    val perCol = extra / colCount
                    var remainder = extra % colCount
                    for (c in 0 until colCount) {
                        colWidths[c] += perCol + if (remainder > 0) {
                            remainder--
                            1
                        } else {
                            0
                        }
                    }
                }
                val placeables = Array(measurables.size) { idx ->
                    val col = idx % colCount
                    measurables[idx].measure(
                        Constraints(
                            minWidth = colWidths[col],
                            maxWidth = colWidths[col],
                            minHeight = 0,
                            maxHeight = Constraints.Infinity,
                        )
                    )
                }
                val heights = IntArray(rowCount)
                for (r in 0 until rowCount) {
                    var maxH = 0
                    for (c in 0 until colCount) {
                        val h = placeables[r * colCount + c].height
                        if (h > maxH) maxH = h
                    }
                    heights[r] = maxH
                }
                rowOffsets[0] = 0
                for (r in 0 until rowCount) {
                    rowOffsets[r + 1] = rowOffsets[r] + heights[r]
                }
                val totalWidth = colWidths.sum()
                val totalHeight = rowOffsets[rowCount]
                layout(totalWidth, totalHeight) {
                    for (r in 0 until rowCount) {
                        val rowTop = rowOffsets[r]
                        val rowH = heights[r]
                        var x = 0
                        for (c in 0 until colCount) {
                            val p = placeables[r * colCount + c]
                            val y = rowTop + (rowH - p.height) / 2
                            p.placeRelative(x, y)
                            x += colWidths[c]
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    content: List<MarkdownInline>,
    alignment: TableAlignment,
    style: TextStyle,
    color: Color,
    onOpenUrl: (String) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Box(
        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
        contentAlignment = when (alignment) {
            TableAlignment.Start -> Alignment.CenterStart
            TableAlignment.Center -> Alignment.Center
            TableAlignment.End -> Alignment.CenterEnd
        },
    ) {
        InlineText(content = content, style = style, color = color, onOpenUrl = onOpenUrl, softWrap = false)
    }
}

private val BULLETS = listOf("•", "◦", "▪")
private const val CODE_FONT_SCALE = 0.9f
private const val PRESSED_LINK_ALPHA = 0.12f
private val QuoteBarWidth = 4.dp
private val ListMarkerMinWidth = 16.dp
private val TableLineWidth = 1.dp
