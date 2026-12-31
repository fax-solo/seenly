package com.seenly.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R

internal class BottomTab(val route: String, val icon: ImageVector, @param:StringRes val label: Int)

/** Line drawings on a 24-unit grid, in the same strokes as the logo's tapes. */
private fun icon(name: String, path: String, turns: Boolean = false) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = turns)
    .addPath(pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2.4f)
    .build()

internal val bottomTabs = listOf(
    BottomTab(Routes.NOW, icon("now", "M4 5h16M4 12h10M4 19h16", turns = true), R.string.nav_now),
    BottomTab(Routes.LIBRARY, icon("shelf", "M4 3v18M10 3v18M15 4l5 17M2 22h20", turns = true), R.string.nav_shelf),
    BottomTab(Routes.DISCOVER, icon("find", "M10 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14M15 16l6 6"), R.string.nav_find),
    BottomTab(Routes.YOU, icon("diary", "M4 21v-7M10 21V5M16 21v-10M21 21H2"), R.string.nav_diary),
)

internal fun isTab(route: String?) = bottomTabs.any { it.route == route }

/** Four places. The open one is inverted, so it does not rely on colour. */
@Composable
internal fun BottomBar(open: String, onOpen: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.background(scheme.background).navigationBarsPadding()) {
        HorizontalDivider(color = scheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            bottomTabs.forEach { tab ->
                val selected = tab.route == open
                val ink = if (selected) scheme.background else scheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(if (selected) scheme.onBackground else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab) { onOpen(tab.route) }
                        .heightIn(min = 60.dp)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
