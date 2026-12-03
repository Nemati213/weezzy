package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

data class WeezzyNavItem<K>(
    val key: K,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Long = 0,
    val badgeDescription: String? = null,
)

@Composable
fun <K> WeezzyBottomBar(
    items: List<WeezzyNavItem<K>>,
    selected: K?,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(
        modifier = modifier,
        containerColor = WeezzyTheme.colors.surfaceContainer,
    ) {
        items.forEach { item ->
            NavigationBarItem(
                selected = item.key == selected,
                onClick = { onSelect(item.key) },
                label = { Text(item.label) },
                icon = {
                    val badge = formatBadgeCount(item.badgeCount)
                    BadgedBox(
                        badge = {
                            if (badge != null) {
                                Badge(
                                    modifier = item.badgeDescription?.let { description ->
                                        Modifier.semantics { contentDescription = description }
                                    } ?: Modifier,
                                ) { Text(badge) }
                            }
                        },
                    ) {
                        Icon(item.icon, contentDescription = null)
                    }
                },
            )
        }
    }
}

fun formatBadgeCount(count: Long): String? = when {
    count <= 0 -> null
    count > 99 -> "99+"
    else -> count.toString()
}
