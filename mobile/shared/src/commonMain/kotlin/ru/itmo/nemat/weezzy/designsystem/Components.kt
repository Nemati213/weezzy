package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
fun WeezzyScreen(
    modifier: Modifier = Modifier,
    applyInsets: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (applyInsets) Modifier.safeDrawingPadding() else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = WeezzyTheme.spacing.lg,
                    vertical = WeezzyTheme.spacing.xl,
                ),
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
            content = content,
        )
    }
}

@Composable
fun WeezzyFormScreen(
    modifier: Modifier = Modifier,
    navigation: @Composable () -> Unit = {},
    action: @Composable () -> Unit = {},
    bottom: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            WeezzyTopBar(navigation, action)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = WeezzyTheme.spacing.lg,
                        end = WeezzyTheme.spacing.lg,
                        top = WeezzyTheme.spacing.md,
                        bottom = WeezzyTheme.spacing.lg,
                    ),
                verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
                content = content,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = WeezzyTheme.spacing.lg,
                        end = WeezzyTheme.spacing.lg,
                        bottom = WeezzyTheme.spacing.md,
                    ),
                verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
                content = bottom,
            )
        }
    }
}

@Composable
fun WeezzyListScreen(
    modifier: Modifier = Modifier,
    navigation: @Composable () -> Unit = {},
    action: @Composable () -> Unit = {},
    error: String? = null,
    content: LazyListScope.() -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(modifier = Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            WeezzyTopBar(navigation, action)
            if (error != null) {
                WeezzyMessage(
                    text = error,
                    modifier = Modifier.padding(horizontal = WeezzyTheme.spacing.lg),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = WeezzyTheme.spacing.lg,
                    end = WeezzyTheme.spacing.lg,
                    top = WeezzyTheme.spacing.md,
                    bottom = WeezzyTheme.spacing.lg,
                ),
                content = content,
            )
        }
    }
}

@Composable
fun WeezzyListLoading() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(WeezzyTheme.spacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
fun WeezzyLoadingMore() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(WeezzyTheme.spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Загружаем…",
            style = WeezzyTheme.typography.labelMedium,
            color = WeezzyTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
fun WeezzyRetry(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.padding(vertical = WeezzyTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
    ) {
        WeezzyMessage(message)
        WeezzySecondaryButton(text = "Повторить", onClick = onRetry)
    }
}

@Composable
private fun WeezzyTopBar(navigation: @Composable () -> Unit, action: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = WeezzyTheme.spacing.sm + WeezzyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        navigation()
        Box(modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
fun WeezzyProgressBar(progress: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth(),
        color = WeezzyTheme.colors.tertiary,
        trackColor = WeezzyTheme.colors.surfaceContainerHigh,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
fun WeezzyLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    WeezzyTextButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.offset(x = -(WeezzyTheme.spacing.sm + WeezzyTheme.spacing.xs)),
    )
}

@Composable
fun WeezzyHeader(title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier.padding(bottom = WeezzyTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
    ) {
        Text(
            text = title,
            style = WeezzyTheme.typography.headlineMedium,
            color = WeezzyTheme.colors.onBackground,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = WeezzyTheme.typography.bodyLarge,
                color = WeezzyTheme.colors.onSurfaceVariant,
            )
        }
    }
}

private val WeezzyButtonHeight = 54.dp

@Composable
fun WeezzyPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = WeezzyTheme.shapes.large,
        modifier = modifier.fillMaxWidth().heightIn(min = WeezzyButtonHeight),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = WeezzyTheme.colors.onPrimary,
            )
        } else {
            Text(text)
        }
    }
}

@Composable
fun WeezzyTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = WeezzyTheme.colors.tertiary,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.textButtonColors(contentColor = color),
    ) {
        Text(text, textAlign = TextAlign.Center)
    }
}

enum class WeezzyFieldType { TEXT, USERNAME, EMAIL, PASSWORD, NEW_PASSWORD }

@Composable
fun WeezzyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    type: WeezzyFieldType = WeezzyFieldType.TEXT,
    error: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
) {
    val isPassword = type == WeezzyFieldType.PASSWORD || type == WeezzyFieldType.NEW_PASSWORD
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    val autofillType = when (type) {
        WeezzyFieldType.EMAIL -> ContentType.EmailAddress
        WeezzyFieldType.PASSWORD -> ContentType.Password
        WeezzyFieldType.NEW_PASSWORD -> ContentType.NewPassword
        WeezzyFieldType.TEXT, WeezzyFieldType.USERNAME -> null
    }

    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        prefix = if (type == WeezzyFieldType.USERNAME) {
            { Text("@") }
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (autofillType != null) {
                    Modifier.semantics { contentType = autofillType }
                } else {
                    Modifier
                }
            )
            .then(if (singleLine) Modifier else Modifier.keepAboveKeyboard()),
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = when {
            singleLine -> 1
            LocalDensity.current.fontScale > LargeFontScale -> LargeFontMaxLines
            else -> MaxLines
        }.coerceAtLeast(minLines),
        isError = error != null,
        shape = WeezzyTheme.shapes.medium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = WeezzyTheme.colors.surfaceContainerHigh,
            unfocusedContainerColor = WeezzyTheme.colors.surfaceContainerHigh,
            disabledContainerColor = WeezzyTheme.colors.surfaceContainerHigh,
            errorContainerColor = WeezzyTheme.colors.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
            focusedLabelColor = WeezzyTheme.colors.onSurfaceVariant,
            cursorColor = WeezzyTheme.colors.onSurface,
        ),
        supportingText = (error ?: supportingText)?.let { text -> { Text(text) } },
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (isPassword) {
            {
                TextButton(
                    onClick = { passwordVisible = !passwordVisible },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = WeezzyTheme.colors.tertiary,
                    ),
                ) {
                    Text(if (passwordVisible) "Скрыть" else "Показать")
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = when (type) {
                WeezzyFieldType.EMAIL -> KeyboardType.Email
                WeezzyFieldType.PASSWORD, WeezzyFieldType.NEW_PASSWORD -> KeyboardType.Password
                WeezzyFieldType.USERNAME -> KeyboardType.Ascii
                WeezzyFieldType.TEXT -> KeyboardType.Text
            },
            imeAction = imeAction,
            autoCorrectEnabled = type == WeezzyFieldType.TEXT,
        ),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
    )
}

@Composable
private fun Modifier.keepAboveKeyboard(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var height by remember { mutableStateOf(0) }
    val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, height, keyboardHeight) {
        if (!focused) return@LaunchedEffect
        withFrameNanos {}
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester)
        .onFocusChanged { focused = it.hasFocus }
        .onSizeChanged { height = it.height }
}

private const val MaxLines = 6
private const val LargeFontMaxLines = 3
private const val LargeFontScale = 1.5f

enum class WeezzyMessageKind { ERROR, INFO, SUCCESS }

@Composable
fun WeezzyMessage(
    text: String,
    kind: WeezzyMessageKind = WeezzyMessageKind.ERROR,
    modifier: Modifier = Modifier,
) {
    val (container, content) = when (kind) {
        WeezzyMessageKind.ERROR ->
            WeezzyTheme.colors.errorContainer to WeezzyTheme.colors.onErrorContainer
        WeezzyMessageKind.INFO ->
            WeezzyTheme.colors.surfaceContainerHigh to WeezzyTheme.colors.onSurface
        WeezzyMessageKind.SUCCESS ->
            WeezzyTheme.colors.primaryContainer to WeezzyTheme.colors.onPrimaryContainer
    }
    Surface(
        color = container,
        contentColor = content,
        shape = WeezzyTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = WeezzyTheme.typography.bodyMedium,
            modifier = Modifier.padding(WeezzyTheme.spacing.md),
        )
    }
}

@Composable
fun WeezzySectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = WeezzyTheme.typography.titleMedium,
        color = WeezzyTheme.colors.onBackground,
        modifier = modifier.padding(top = WeezzyTheme.spacing.sm),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeezzyChipGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
    ) {
        content()
    }
}

@Composable
fun WeezzyChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = {
            Text(
                text = text,
                style = WeezzyTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = WeezzyTheme.spacing.md),
            )
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = WeezzyTheme.colors.surfaceContainerHigh,
            labelColor = WeezzyTheme.colors.onSurface,
            selectedContainerColor = WeezzyTheme.colors.primary,
            selectedLabelColor = WeezzyTheme.colors.onPrimary,
        ),
        border = null,
    )
}

@Composable
fun WeezzyTag(text: String, highlighted: Boolean = false, maxLines: Int = Int.MAX_VALUE) {
    val colors = WeezzyTheme.colors
    Surface(
        color = if (highlighted) colors.tertiary else colors.secondaryContainer,
        contentColor = if (highlighted) colors.onTertiary else colors.onSecondaryContainer,
        shape = CircleShape,
    ) {
        Text(
            text = text,
            style = WeezzyTheme.typography.bodyMedium,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = WeezzyTheme.spacing.md - WeezzyTheme.spacing.xs,
                vertical = WeezzyTheme.spacing.xs + 2.dp,
            ),
        )
    }
}

@Composable
fun WeezzySecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = WeezzyTheme.shapes.large,
        colors = ButtonDefaults.buttonColors(
            containerColor = WeezzyTheme.colors.surfaceContainerHigh,
            contentColor = WeezzyTheme.colors.onSurface,
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = WeezzyButtonHeight),
    ) {
        Text(text)
    }
}

@Composable
fun WeezzyListRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    showArrow: Boolean = onClick != null,
    icon: ImageVector = WeezzyIcons.Forward,
    leading: (@Composable () -> Unit)? = null,
    caption: String? = null,
    titleMaxLines: Int = Int.MAX_VALUE,
    subtitleMaxLines: Int = Int.MAX_VALUE,
    marked: Boolean = false,
    minHeight: Dp = 72.dp,
) {
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(
                if (onClick == null) {
                    Modifier.semantics(mergeDescendants = true) {}
                } else {
                    Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f).padding(vertical = WeezzyTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
        ) {
            Text(
                text = title,
                style = WeezzyTheme.typography.titleSmall,
                color = if (destructive) {
                    WeezzyTheme.colors.error
                } else {
                    WeezzyTheme.colors.onBackground
                }.copy(alpha = alpha),
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = WeezzyTheme.typography.bodyMedium,
                    color = WeezzyTheme.colors.onSurfaceVariant.copy(alpha = alpha),
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (caption != null) {
                Text(
                    text = caption,
                    style = WeezzyTheme.typography.bodySmall,
                    color = WeezzyTheme.colors.onSurfaceVariant.copy(alpha = alpha),
                )
            }
        }
        if (marked) {
            Box(
                modifier = Modifier
                    .size(WeezzyTheme.spacing.sm)
                    .background(WeezzyTheme.colors.tertiary, CircleShape),
            )
        }
        if (showArrow) {
            Icon(
                icon,
                contentDescription = null,
                tint = WeezzyTheme.colors.onBackground.copy(alpha = 0.6f * alpha),
                modifier = Modifier.size(18.dp),
            )
        } else if (marked) {
            Box(modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun WeezzyBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = WeezzyTheme.colors.onBackground,
) {
    WeezzyIconButton(
        WeezzyIcons.Back,
        contentDescription = "Назад",
        onClick = onClick,
        modifier = modifier,
        tint = tint,
        iconSize = 24.dp,
    )
}

@Composable
fun WeezzyLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun WeezzyIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = WeezzyTheme.colors.onBackground,
    iconSize: Dp = 28.dp,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(48.dp)) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun WeezzyLogo(
    modifier: Modifier = Modifier,
    tint: Color = WeezzyTheme.colors.onBackground,
) {
    Icon(WeezzyIcons.Logo, contentDescription = "weezzy", tint = tint, modifier = modifier)
}

@Composable
fun WeezzyPhotoScrim(modifier: Modifier = Modifier) {
    val photo = WeezzyTheme.photo
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to photo.scrimMedium,
                    0.14f to photo.scrimMedium,
                    0.28f to Color.Transparent,
                    0.5f to Color.Transparent,
                    0.63f to photo.scrimLight,
                    1f to photo.scrimStrong,
                ),
            ),
    )
}

@Composable
fun WeezzyAvatar(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    placeholder: ImageVector? = null,
    background: Color = WeezzyTheme.colors.surfaceContainerHigh,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null && placeholder != null) {
            Icon(
                placeholder,
                contentDescription = null,
                tint = WeezzyTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(size / 2),
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}

@Composable
fun WeezzyConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmText,
                    color = if (destructive) WeezzyTheme.colors.error else WeezzyTheme.colors.tertiary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = WeezzyTheme.colors.onSurfaceVariant)
            }
        },
        shape = WeezzyTheme.shapes.extraLarge,
        containerColor = WeezzyTheme.colors.surfaceContainer,
        titleContentColor = WeezzyTheme.colors.onSurface,
        textContentColor = WeezzyTheme.colors.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeezzyBottomSheet(
    onDismiss: () -> Unit,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = bottom != null),
        containerColor = WeezzyTheme.colors.surfaceContainer,
        contentColor = WeezzyTheme.colors.onSurface,
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = WeezzyTheme.spacing.lg,
                    end = WeezzyTheme.spacing.lg,
                    bottom = WeezzyTheme.spacing.lg,
                ),
            verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.md),
            content = content,
        )
        if (bottom != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = WeezzyTheme.spacing.lg,
                        end = WeezzyTheme.spacing.lg,
                        bottom = WeezzyTheme.spacing.md,
                    ),
                verticalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.sm),
                content = bottom,
            )
        }
    }
}
