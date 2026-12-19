package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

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
        containerColor = WeezzyTheme.colors.background,
        tonalElevation = 0.dp,
    ) {
        val active = WeezzyTheme.colors.onBackground
        val inactive = active.copy(alpha = 0.57f)
        val colors = NavigationBarItemDefaults.colors(
            selectedIconColor = active,
            selectedTextColor = active,
            indicatorColor = Color.Transparent,
            unselectedIconColor = inactive,
            unselectedTextColor = inactive,
        )
        items.forEach { item ->
            val isSelected = item.key == selected
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelect(item.key) },
                colors = colors,
                label = {
                    Text(
                        item.label,
                        style = WeezzyTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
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
                        Icon(item.icon, contentDescription = null, modifier = Modifier.size(25.dp))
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
