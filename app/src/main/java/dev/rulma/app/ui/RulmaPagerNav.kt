package dev.rulma.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

enum class RulmaTab(val title: String, val icon: ImageVector) {
    Today("Today", Icons.Filled.Home),
    Schedule("Schedule", Icons.Filled.DateRange),
    Messages("Messages", Icons.Filled.Email),
    More("More", Icons.Filled.MoreVert)
}

@Composable
fun RulmaMainPagerScreen(
    selectedTab: Int,
    onSelectedTabChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (RulmaTab) -> Unit
) {
    val tabs = RulmaTab.entries
    val pagerState = rememberPagerState(
        initialPage = selectedTab.coerceIn(0, tabs.lastIndex),
        pageCount = { tabs.size }
    )

    LaunchedEffect(selectedTab) {
        val clamped = selectedTab.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != clamped) {
            pagerState.animateScrollToPage(clamped)
        }
    }

    // Report the settled page only, so a fling does not recompose the whole
    // scaffold on every intermediate page.
    val latestSelectedTab by rememberUpdatedState(selectedTab)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != latestSelectedTab) {
                onSelectedTabChange(page)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 0,
            key = { tabs[it] }
        ) { page ->
            content(tabs[page])
        }
    }
}

@Composable
fun RulmaBottomBar(
    selectedTab: Int,
    unreadMessages: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        RulmaTab.entries.forEachIndexed { index, tab ->
            NavigationBarItem(
                selected = index == selectedTab,
                onClick = { onSelectTab(index) },
                icon = {
                    if (tab == RulmaTab.Messages && unreadMessages > 0) {
                        BadgedBox(badge = { Badge { Text(unreadMessages.toString()) } }) {
                            Icon(tab.icon, contentDescription = null)
                        }
                    } else {
                        Icon(tab.icon, contentDescription = null)
                    }
                },
                label = { Text(tab.title) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}
