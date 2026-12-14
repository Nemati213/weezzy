package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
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
        shape = WeezzyTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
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
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Text(text, textAlign = TextAlign.Center)
    }
}

enum class WeezzyFieldType { TEXT, EMAIL, PASSWORD, NEW_PASSWORD }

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
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
) {
    val isPassword = type == WeezzyFieldType.PASSWORD || type == WeezzyFieldType.NEW_PASSWORD
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    val autofillType = when (type) {
        WeezzyFieldType.EMAIL -> ContentType.EmailAddress
        WeezzyFieldType.PASSWORD -> ContentType.Password
        WeezzyFieldType.NEW_PASSWORD -> ContentType.NewPassword
        WeezzyFieldType.TEXT -> null
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (autofillType != null) {
                    Modifier.semantics { contentType = autofillType }
                } else {
                    Modifier
                }
            ),
        enabled = enabled,
        singleLine = singleLine,
        isError = error != null,
        shape = WeezzyTheme.shapes.medium,
        supportingText = (error ?: supportingText)?.let { text -> { Text(text) } },
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (isPassword) {
            {
                TextButton(onClick = { passwordVisible = !passwordVisible }) {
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
                WeezzyFieldType.TEXT -> KeyboardType.Text
            },
            imeAction = imeAction,
            autoCorrectEnabled = type == WeezzyFieldType.TEXT,
        ),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
    )
}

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
            WeezzyTheme.colors.secondaryContainer to WeezzyTheme.colors.onSecondaryContainer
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
        label = { Text(text) },
        shape = WeezzyTheme.shapes.small,
    )
}

@Composable
fun WeezzyTag(text: String) {
    Surface(
        color = WeezzyTheme.colors.secondaryContainer,
        contentColor = WeezzyTheme.colors.onSecondaryContainer,
        shape = WeezzyTheme.shapes.small,
    ) {
        Text(
            text = text,
            style = WeezzyTheme.typography.labelLarge,
            modifier = Modifier.padding(
                horizontal = WeezzyTheme.spacing.md - WeezzyTheme.spacing.xs,
                vertical = WeezzyTheme.spacing.xs + 2.dp,
            ),
        )
    }
}

@Composable
fun WeezzyOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = WeezzyTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(text)
    }
}

@Composable
fun WeezzyLoading(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

enum class WeezzyRoundButtonKind { POSITIVE, NEGATIVE }

val WeezzyRoundButtonSize = 72.dp

@Composable
fun WeezzyRoundIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    kind: WeezzyRoundButtonKind,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val (container, content) = when (kind) {
        WeezzyRoundButtonKind.POSITIVE ->
            WeezzyTheme.colors.primary to WeezzyTheme.colors.onPrimary
        WeezzyRoundButtonKind.NEGATIVE ->
            WeezzyTheme.colors.surfaceContainerHigh to WeezzyTheme.colors.error
    }
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(WeezzyRoundButtonSize),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = container,
            contentColor = content,
        ),
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(32.dp))
    }
}

@Composable
fun WeezzyAvatar(url: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(WeezzyTheme.colors.surfaceContainerHigh),
    ) {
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
                    color = if (destructive) WeezzyTheme.colors.error else WeezzyTheme.colors.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeezzyBottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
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
    }
}
