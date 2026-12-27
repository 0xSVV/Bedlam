package ru.shapovalov.bedlam.feature.profileconfig.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.ui.layout.windowWidth
import ru.shapovalov.bedlam.ui.theme.spacing

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SectionCard(title: String, caution: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val spacing = MaterialTheme.spacing
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(vertical = spacing.medium)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(horizontal = spacing.large, vertical = spacing.small)
                    .semantics { heading() },
            )
            if (caution != null) {
                Text(
                    text = caution,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.large, vertical = spacing.small),
                )
            }
            Column(content = content)
        }
    }
}

@Composable
internal fun TextFieldRow(
    label: String,
    value: String,
    editMode: Boolean,
    onChange: (String) -> Unit,
    singleLine: Boolean = true,
    caution: String? = null,
    showDivider: Boolean = true,
    secret: Boolean = false,
    isError: Boolean = false,
    errorMessage: String? = null,
    autoCorrectEnabled: Boolean = false,
) {
    var revealed by remember(editMode, LocalProfileEditorResetGeneration.current) { mutableStateOf(false) }
    val masked = secret && !revealed
    val canReveal = secret && value.isNotBlank()
    FieldRowFrame(
        label = label,
        caution = caution,
        editMode = editMode,
        showDivider = showDivider,
        labelInField = true,
        labelTrailing = if (canReveal) {
            { RevealToggle(label = label, revealed = revealed, onToggle = { revealed = !revealed }) }
        } else {
            null
        },
    ) {
        AnimatedFieldContent(editMode = editMode) { isEditing ->
            if (isEditing) {
                if (secret && singleLine) {
                    ConfigSecretTextField(
                        label = label,
                        value = value,
                        onValueChange = onChange,
                        masked = masked,
                        trailingIcon = if (canReveal) {
                            { RevealToggle(label = label, revealed = revealed, onToggle = { revealed = !revealed }) }
                        } else {
                            null
                        },
                    )
                } else if (secret) {
                    @Suppress("DEPRECATION")
                    ConfigTextField(
                        label = label,
                        value = value,
                        onValueChange = onChange,
                        singleLine = false,
                        isError = isError,
                        errorMessage = errorMessage,
                        visualTransformation = if (masked) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        trailingIcon = if (canReveal) {
                            { RevealToggle(label = label, revealed = revealed, onToggle = { revealed = !revealed }) }
                        } else {
                            null
                        },
                    )
                } else {
                    ConfigTextField(
                        label = label,
                        value = value,
                        onValueChange = onChange,
                        singleLine = singleLine,
                        isError = isError,
                        errorMessage = errorMessage,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = autoCorrectEnabled),
                    )
                }
            } else {
                ReadOnlyValue(value = readOnlyFieldText(value, masked))
            }
        }
    }
}

private const val MASKED_VALUE = "••••••••"

@Composable
private fun RevealToggle(label: String, revealed: Boolean, onToggle: () -> Unit) {
    val toggleCd = stringResource(
        if (revealed) R.string.profile_config_hide_field_cd else R.string.profile_config_reveal_field_cd,
        label,
    )
    TextButton(
        onClick = onToggle,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = Modifier.semantics { contentDescription = toggleCd },
    ) {
        Text(
            text = stringResource(
                if (revealed) {
                    R.string.profile_config_action_hide
                } else {
                    R.string.profile_config_action_reveal
                },
            ),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
internal fun IntFieldRow(
    label: String,
    value: Int,
    editMode: Boolean,
    onChange: (Int) -> Unit,
    caution: String? = null,
    showDivider: Boolean = true,
    zeroLabel: String? = null,
    onValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    NumericFieldRow(
        label = label,
        text = value.toString(),
        zeroLabel = zeroLabel,
        editMode = editMode,
        caution = caution,
        showDivider = showDivider,
        parse = { it.toIntOrNull()?.takeIf { n -> n >= 0 } },
        onChange = onChange,
        onValidityChanged = onValidityChanged,
    )
}

@Composable
internal fun LongFieldRow(
    label: String,
    value: Long,
    editMode: Boolean,
    onChange: (Long) -> Unit,
    caution: String? = null,
    showDivider: Boolean = true,
    zeroLabel: String? = null,
    onValidityChanged: (String, Boolean) -> Unit = { _, _ -> },
) {
    NumericFieldRow(
        label = label,
        text = value.toString(),
        zeroLabel = zeroLabel,
        editMode = editMode,
        caution = caution,
        showDivider = showDivider,
        parse = { it.toLongOrNull()?.takeIf { n -> n >= 0L } },
        onChange = onChange,
        onValidityChanged = onValidityChanged,
    )
}

internal val LocalProfileEditorResetGeneration = compositionLocalOf { 0L }
internal val LocalInlineProfileLabels = compositionLocalOf { false }

@Composable
private fun <T> NumericFieldRow(
    label: String,
    text: String,
    zeroLabel: String?,
    editMode: Boolean,
    caution: String?,
    showDivider: Boolean,
    parse: (String) -> T?,
    onChange: (T) -> Unit,
    onValidityChanged: (String, Boolean) -> Unit,
) {
    FieldRowFrame(
        label = label,
        caution = caution,
        editMode = editMode,
        showDivider = showDivider,
        labelInField = true,
    ) {
        AnimatedFieldContent(editMode = editMode) { isEditing ->
            if (isEditing) {
                val resetGeneration = LocalProfileEditorResetGeneration.current
                var local by rememberSaveable(resetGeneration) { mutableStateOf(text) }
                var focused by remember { mutableStateOf(false) }
                val isValid = parse(local.ifEmpty { "0" }) != null
                SideEffect(label, isValid) { onValidityChanged(label, isValid) }
                SideEffect(text, focused) {
                    local = numericFieldText(local, text, focused, parse)
                }
                ConfigTextField(
                    label = label,
                    value = local,
                    onValueChange = { entry ->
                        local = entry
                        val parsed = parse(entry.ifEmpty { "0" })
                        onValidityChanged(label, parsed != null)
                        parsed?.let(onChange)
                    },
                    isError = !isValid,
                    errorMessage = if (isValid) null else stringResource(R.string.profile_config_number_error),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.onFocusChanged { focused = it.isFocused },
                )
            } else {
                val unset = stringResource(R.string.profile_config_value_unset)
                ReadOnlyValue(
                    value = if (text == "0") "0 · ${zeroLabel ?: unset}" else text,
                )
            }
        }
    }
}

internal fun <T> numericFieldText(
    local: String,
    stored: String,
    focused: Boolean,
    parse: (String) -> T?,
): String {
    val parsed = parse(local.ifEmpty { "0" })
    return if (focused || parsed == null || parsed == parse(stored)) local else stored
}

@Composable
internal fun ListFieldRow(
    label: String,
    values: List<String>,
    editMode: Boolean,
    onChange: (List<String>) -> Unit,
    caution: String? = null,
    showDivider: Boolean = true,
) {
    FieldRowFrame(
        label = label,
        caution = caution,
        editMode = editMode,
        showDivider = showDivider,
        labelInField = true,
    ) {
        AnimatedFieldContent(editMode = editMode) { isEditing ->
            if (isEditing) {
                val resetGeneration = LocalProfileEditorResetGeneration.current
                var local by rememberSaveable(resetGeneration) { mutableStateOf(formatListField(values)) }
                var focused by remember { mutableStateOf(false) }
                SideEffect(values, focused) {
                    local = listFieldText(local, values, focused)
                }
                ConfigTextField(
                    label = label,
                    value = local,
                    onValueChange = { entry ->
                        local = entry
                        onChange(parseListField(entry))
                    },
                    modifier = Modifier.onFocusChanged { focused = it.isFocused },
                )
            } else {
                ReadOnlyValue(value = formatListField(values))
            }
        }
    }
}

internal fun parseListField(text: String): List<String> =
    text.split(',', '\n').map(String::trim).filter(String::isNotEmpty)

internal fun formatListField(values: List<String>): String = values.joinToString(", ")

internal fun listFieldText(local: String, stored: List<String>, focused: Boolean): String =
    if (focused || parseListField(local) == stored) local else formatListField(stored)

internal fun readOnlyFieldText(value: String, masked: Boolean): String =
    if (masked && value.isNotBlank()) MASKED_VALUE else value

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SwitchRow(
    label: String,
    value: Boolean,
    editMode: Boolean,
    onChange: (Boolean) -> Unit,
    caution: String? = null,
    showDivider: Boolean = true,
) {
    val motion = MaterialTheme.motionScheme
    val spacing = MaterialTheme.spacing
    FieldRowFrame(
        label = label,
        caution = caution,
        editMode = editMode,
        showDivider = showDivider,
        modifier = if (editMode) {
            Modifier.toggleable(value = value, role = Role.Switch, onValueChange = onChange)
        } else {
            Modifier
        },
        labelTrailing = {
            AnimatedVisibility(
                visible = editMode,
                enter = fadeIn(motion.defaultEffectsSpec()) +
                        expandVertically(motion.fastSpatialSpec()) +
                        scaleIn(motion.fastSpatialSpec()),
                exit = fadeOut(motion.defaultEffectsSpec()) +
                        shrinkVertically(motion.fastSpatialSpec()) +
                        scaleOut(motion.fastSpatialSpec()),
            ) {
                Switch(
                    checked = value,
                    onCheckedChange = null,
                )
            }
        },
    ) {
        AnimatedVisibility(
            visible = !editMode,
            enter = fadeIn(motion.defaultEffectsSpec()) +
                    expandVertically(motion.fastSpatialSpec()),
            exit = fadeOut(motion.defaultEffectsSpec()) +
                    shrinkVertically(motion.fastSpatialSpec()),
        ) {
            ReadOnlyValue(
                value = value.toString(),
                modifier = Modifier.padding(top = spacing.small),
            )
        }
    }
}

@Composable
private fun ConfigFieldLabel(label: String, inlineLabel: Boolean = false) {
    Text(
        text = label,
        fontFamily = FontFamily.Monospace,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = if (inlineLabel) MaterialTheme.typography.labelSmall else LocalTextStyle.current,
        modifier = if (inlineLabel) {
            // Reserve room for the caret and value even for long advanced field names.
            Modifier.widthIn(max = windowWidth() / 4).padding(end = MaterialTheme.spacing.small)
        } else {
            Modifier
        },
    )
}

@Composable
private fun ConfigSecretTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    masked: Boolean,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    // Only an explicit reset replaces the editor buffer. A draft echo can lag behind
    // the IME by several edits, so writing it back here would drop characters.
    val fieldState = remember(LocalProfileEditorResetGeneration.current) {
        TextFieldState(initialText = value)
    }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(fieldState) {
        var published = value
        snapshotFlow { fieldState.text.toString() }.collect { text ->
            if (text != published) {
                published = text
                latestOnValueChange(text)
            }
        }
    }
    val inlineLabel = LocalInlineProfileLabels.current
    OutlinedSecureTextField(
        state = fieldState,
        label = if (inlineLabel) null else { { ConfigFieldLabel(label) } },
        prefix = if (inlineLabel) { { ConfigFieldLabel(label, inlineLabel = true) } } else null,
        trailingIcon = trailingIcon,
        textObfuscationMode = if (masked) {
            TextObfuscationMode.Hidden
        } else {
            TextObfuscationMode.Visible
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = FontFamily.Monospace,
        ),
        shape = MaterialTheme.shapes.large,
        placeholder = {
            Text(
                text = stringResource(R.string.profile_config_field_empty),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = configTextFieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}

@Suppress("DEPRECATION")
@Composable
private fun ConfigTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    isError: Boolean = false,
    errorMessage: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val inlineLabel = LocalInlineProfileLabels.current && singleLine
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = if (inlineLabel) null else { { ConfigFieldLabel(label) } },
        prefix = if (inlineLabel) { { ConfigFieldLabel(label, inlineLabel = true) } } else null,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        isError = isError,
        supportingText = errorMessage?.let { message -> { Text(message) } },
        minLines = if (singleLine) 1 else 3,
        maxLines = if (singleLine) 1 else 6,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = FontFamily.Monospace,
        ),
        shape = MaterialTheme.shapes.large,
        placeholder = {
            Text(
                text = stringResource(R.string.profile_config_field_empty),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = configTextFieldColors(),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun configTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
    focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.0f),
    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.0f),
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FieldRowFrame(
    label: String,
    caution: String?,
    editMode: Boolean,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
    labelInField: Boolean = false,
    labelTrailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val motion = MaterialTheme.motionScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.large, vertical = spacing.small),
    ) {
        AnimatedVisibility(
            visible = !(editMode && labelInField),
            enter = fadeIn(motion.defaultEffectsSpec()) +
                    expandVertically(motion.fastSpatialSpec()),
            exit = fadeOut(motion.defaultEffectsSpec()) +
                    shrinkVertically(motion.fastSpatialSpec()),
        ) {
            if (labelTrailing != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FieldLabel(label, modifier = Modifier.weight(1f))
                    labelTrailing()
                }
            } else {
                FieldLabel(label)
            }
        }
        content()
        AnimatedHint(hint = caution, visible = editMode && !caution.isNullOrBlank())
        AnimatedDivider(visible = showDivider && !editMode)
    }
}

@Composable
private fun FieldLabel(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnimatedHint(hint: String?, visible: Boolean) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.fastSpatialSpec()),
        exit = fadeOut(motion.defaultEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
    ) {
        HintLabel(hint.orEmpty())
    }
}

@Composable
private fun HintLabel(hint: String) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.small),
        horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = stringResource(R.string.profile_config_hint_prefix),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.tertiary,
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ReadOnlyValue(value: String, modifier: Modifier = Modifier) {
    val displayValue = value.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.profile_config_field_empty)
    val isEmpty = value.isBlank()

    Text(
        text = displayValue,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = FontFamily.Monospace,
        color = if (isEmpty) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        maxLines = 6,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnimatedDivider(visible: Boolean) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(motion.fastSpatialSpec()),
        exit = fadeOut(motion.defaultEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec()),
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(top = MaterialTheme.spacing.small),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.16f),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnimatedFieldContent(
    editMode: Boolean,
    content: @Composable (Boolean) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = editMode,
        transitionSpec = {
            (fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec()))
                .using(SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() })
        },
        modifier = Modifier.padding(top = MaterialTheme.spacing.small),
        label = "profile-field-content",
    ) { isEditing ->
        content(isEditing)
    }
}
