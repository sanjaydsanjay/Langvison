package com.linguavision.ai.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.BrandGradientBrush
import com.linguavision.ai.core.designsystem.theme.NavySurface
import com.linguavision.ai.core.designsystem.theme.NavySurfaceBorder
import com.linguavision.ai.core.designsystem.theme.TextMuted
import com.linguavision.ai.core.designsystem.theme.TextPrimary

data class BottomTabItem(
    val route: Route,
    val label: String,
    val icon: ImageVector
)

val mainBottomTabs = listOf(
    BottomTabItem(Route.Home, "Home", Icons.Rounded.Home),
    BottomTabItem(Route.ProjectHistory, "History", Icons.Rounded.History),
    BottomTabItem(Route.Downloads, "Downloads", Icons.Rounded.Download),
    BottomTabItem(Route.Profile, "Profile", Icons.Rounded.Person)
)

@Composable
fun LinguaBottomBar(
    isTabSelected: (Route) -> Boolean,
    onTabSelected: (Route) -> Unit,
    onCreateClick: () -> Unit
) {
    Surface(
        color = NavySurface,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, NavySurfaceBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(72.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            mainBottomTabs.take(2).forEach { tab ->
                BottomTabButton(
                    tab = tab,
                    selected = isTabSelected(tab.route),
                    onClick = { onTabSelected(tab.route) }
                )
            }

            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(BrandGradientBrush)
                    .clickable(onClick = onCreateClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "New video project",
                    tint = TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }

            mainBottomTabs.drop(2).forEach { tab ->
                BottomTabButton(
                    tab = tab,
                    selected = isTabSelected(tab.route),
                    onClick = { onTabSelected(tab.route) }
                )
            }
        }
    }
}

@Composable
private fun BottomTabButton(
    tab: BottomTabItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tint = if (selected) AccentCyanBright else TextMuted
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}
